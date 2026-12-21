# LobbyScan: qué hace y cómo funciona el código

## Qué hace
LobbyScan es un mod de **Fabric solo para el cliente** (Minecraft 26.2). Lee los bloques
que tu juego **ya tiene cargados** alrededor de la cámara y los guarda como un archivo
`.schem` (formato Sponge v3) en `.minecraft/lobbyscan/`. Ese archivo lo abren el visor 3D,
WorldEdit, Amulet y otros programas.

No manda nada al servidor ni pone bloques: solo copia lo que tu cliente ya recibió para
dibujar el mundo. Funciona junto al mod **Freecam**: el centro del escaneo es la cámara,
no tu jugador. Así puedes volar por el lobby y escanear desde cualquier punto.

## Flujo cuando escribes `/lscan 250`
1. **Comando** (`LobbyScanClient`): toma la posición de la cámara y arma una caja de 250
   bloques hacia cada lado, desde el fondo hasta el techo del mundo.
2. **Medición** (`ScanJob`, fase 0): recorre chunk por chunk y busca dónde hay bloques que
   no son aire. Así sabe el tamaño real de la construcción y no guarda el vacío de alrededor.
3. **Control de memoria**: calcula cuánta RAM hace falta (unos 2 bytes por bloque). Si no
   alcanza, te avisa en lugar de crashear el juego.
4. **Copia** (`ScanJob`, fase 1): vuelve a recorrer los chunks y guarda cada bloque como un
   número que apunta a una paleta (`stone`, `oak_stairs[facing=north,...]`, etc.).
5. **Escritura** (`Capture` + `Nbt`, en otro hilo): escribe el `.schem` comprimido con gzip,
   sin congelar el juego.
6. **Resumen**: en el chat salen el tamaño, la ruta del archivo y los bloques más usados con
   su porcentaje.

Las fases 2 y 4 avanzan **unos 12 ms por tick**. Por eso el juego sigue fluido y ves el %
encima de la barra de objetos.

## Archivos del código

### `src/main/java/dev/lobbyscan/LobbyScanClient.java`: entrada del mod y comandos
- `onInitializeClient()`: registra el comando `/lscan` y un evento que corre cada tick
  (avanza el escaneo y dibuja la caja).
- `/lscan <radio> [nombre]`: escaneo rápido alrededor de la cámara (`radius()`).
- `/lscan pos1`, `pos2`, `guardar [nombre]`: escanea una caja hecha a mano.
- `cancelar`, `caja`, `borrar`, `carpeta`: utilidades.
- `cameraPos()`: usa `getCameraEntity()`. Con Freecam activo, eso es la cámara libre.
- `autoName()`: si no das nombre, usa `servidor_fecha_hora`.
- `stateString()`: convierte un bloque al texto estándar, como `minecraft:oak_stairs[facing=north,half=bottom]`.
- `paletteSummary()`: arma el top de bloques con su %, útil para compararlo con las reglas
  del estudio de construcciones (mezcla, familias de material).
- `drawBox()`: dibuja las aristas de la selección con partículas que solo ves tú.

### `ScanJob.java`: el escaneo por partes
- Recorre los chunks de la caja. Si un chunk no está cargado, lo cuenta y lo salta.
- Salta las secciones de 16x16x16 que son todo aire (`hasOnlyAir()`), lo que lo hace rápido.
- Fase 0 calcula la caja mínima que contiene bloques. Fase 1 los copia a `Capture`.
- Cachea cada estado de bloque → número (`IdentityHashMap`) para no repetir trabajo.
- `finishAsync()`: escribe el archivo en un hilo aparte y luego avisa en el chat.

### `Capture.java`: los datos y el formato .schem
- Guarda la caja como `char[]` (2 bytes por bloque) más una lista de paleta. El índice 0 es aire.
- `writeSchem()`: escribe Sponge Schematic v3: `Version`, `DataVersion`, `Width/Height/Length`,
  `Blocks.Palette` y `Blocks.Data` (índices en varint). Los datos van en streaming directo
  al archivo, para no duplicar memoria con capturas enormes.
- Límite del formato: 32767 bloques por lado.

### `Nbt.java`: escritor NBT propio
- NBT es el formato binario de Minecraft. Aquí hay una versión mínima (int, short, string,
  arrays, listas, compounds) que no depende de clases internas del juego. Así el formato
  no se rompe cuando Mojang cambia de versión.

### Archivos de proyecto
- `build.gradle`, `settings.gradle`, `gradle.properties`: configuración de compilación con
  Fabric Loom (Minecraft 26.2, Fabric API 0.161.1+26.2, Java 25).
- `src/main/resources/fabric.mod.json`: ficha del mod (id `lobbyscan`, solo cliente,
  depende de Fabric API, sugiere Freecam).
- `gradlew` / `gradlew.bat`: para compilar sin instalar Gradle.

## Compilar
Necesitas Java 25. En la carpeta del proyecto:
```
./gradlew build        (Windows: gradlew.bat build)
```
El `.jar` queda en `build/libs/`.

## Límites actuales
- Solo se captura lo que está cargado (depende de tu distancia de renderizado).
- No guarda entidades (hologramas, NPC, armor stands, marcos) ni texto de carteles o cabezas.
- Respeta las reglas de cada servidor sobre Freecam y sobre reutilizar sus construcciones.
