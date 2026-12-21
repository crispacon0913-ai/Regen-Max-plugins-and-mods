# LobbyScan 0.2.0 (mod Fabric, solo cliente, Minecraft 26.2)

Escanea las construcciones que tu cliente **ya tiene cargadas** y las guarda como
`.schem` (Sponge v3). Lo abre el visor 3D, WorldEdit (`//schem load`), Amulet, etc.
No envía nada al servidor ni coloca bloques: solo lee lo que ya ves.

## Instalar
1. Fabric Loader para 26.2 (0.20.1 o más nuevo).
2. En `.minecraft/mods`: `lobbyscan-0.2.0.jar`, **Fabric API** para 26.2 y, si quieres
   volar con la cámara, **Freecam** para 26.2 (Modrinth).
3. Java 25 (el launcher oficial ya lo trae).

## Uso rápido
```
/lscan 250              escanea 250 bloques alrededor de la cámara, de abajo a arriba del mundo
/lscan 250 spawn_pvphq  lo mismo, con nombre propio
```
Con Freecam activo, el centro es la cámara, no tu jugador. El juego no se congela:
el escaneo avanza por partes y ves el porcentaje encima de la barra de objetos.
Al terminar, el chat muestra el tamaño, la ruta y los bloques más usados con su %.

Los archivos se guardan en **`.minecraft/lobbyscan/`** (el mod crea la carpeta).
`/lscan carpeta` te dice la ruta exacta.

## Otros comandos
| Comando | Qué hace |
|---|---|
| `/lscan pos1` / `/lscan pos2` | Esquinas en la posición de la cámara |
| `/lscan guardar [nombre]` | Escanea la caja pos1–pos2 |
| `/lscan cancelar` | Para un escaneo en marcha |
| `/lscan caja` | Muestra/oculta las aristas con partículas |
| `/lscan borrar` | Borra la selección |

## Límites
- Radio hasta 4096 y hasta 32767 bloques por lado (máximo del formato .schem).
- Solo hay datos de chunks cargados: sube la distancia de renderizado y acércate con la
  cámara. Lo que no esté cargado queda vacío y el chat te avisa cuántos chunks faltaron.
- Usa ~2 bytes de RAM por bloque del volumen ocupado. Si no cabe, el mod te lo dice:
  baja el radio o dale más RAM a Minecraft en el launcher.
- Aún no guarda entidades (hologramas, NPC, armor stands) ni texto de carteles/cabezas.
- Respeta las reglas de cada servidor sobre Freecam y sobre reutilizar sus construcciones.

## Compilar
```
./gradlew build      # el .jar queda en build/libs/
```
