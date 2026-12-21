# Constructor de schematics

Visor 3D de construcciones de Minecraft que corre en el navegador, sin servidor.

- Lee `.schem` (Sponge v2/v3) y `.schematic` (MCEdit).
- Dibuja con los modelos y texturas reales leídos del `.jar` de tu propio Minecraft (no trae assets de Mojang).
- Construye por código: `set`, `fill`, `walls`, `hollow`, `sphere`, `cylinder`, `line`, `replace`, `mix`, `noise`, `rand`...
- Exporta Sponge `.schem` para `//schem load` + `//paste` en WorldEdit.

## Archivos
| Archivo | Qué hace |
|---|---|
| `src/core.js` | NBT (lectura/escritura), parser de schematics, exportador Sponge, ZIP, API de construcción, análisis |
| `src/res.js` | Lee blockstates/modelos/texturas del .jar, arma el atlas y "hornea" cada estado de bloque en caras |
| `src/ui.js` | Escena three.js, mallas con oclusión ambiental, controles, pestañas, ejemplos, exportación |
| `src/shell.html` | HTML y CSS |
| `index.html` | Página final ya armada (`./build.sh` la regenera) |

## Uso local
Sirve la carpeta con cualquier servidor estático (`python -m http.server`) y abre `index.html`.
Librerías por CDN: three.js r128, pako 2.1.0, fflate 0.8.2.
Las funciones de "Pedir a Claude", descargas y app de escritorio solo funcionan dentro de claude.ai; fuera de ahí se ocultan.
Los lobbies de la galería (`lobbies/*.b64.txt`) no van en este zip.
