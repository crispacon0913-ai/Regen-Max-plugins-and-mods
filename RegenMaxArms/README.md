# RegenMax Arms

Mod de armas modernas para **Minecraft 26.2 (Fabric)**, hecho para RegenMax.
Todo (código, modelos 3D, texturas y sonidos) está hecho desde cero. TaCZ se usó solo como referencia de ideas de diseño; no se copió código ni assets.

## Requisitos
- Minecraft **26.2**
- Fabric Loader **0.20.1** o superior
- Fabric API **0.161.2+26.2**
- Java **25**

El mod va en **cliente y servidor** (los dos necesitan el .jar).

## Controles
| Acción | Tecla |
|---|---|
| Disparar | Clic izquierdo (mantener en automático) |
| Apuntar (ADS) | Clic derecho (mantener) |
| Recargar | `R` |
| Cambiar modo de disparo (auto / ráfaga / semi) | `B` |
| Deslizarse | Correr (sprint) + agacharse |
| Lanzar granada | Clic derecho (agachado = lanzamiento rodado) |

Las teclas se cambian en *Opciones → Controles → RegenMax Arms*.

## Armas
| Arma | Tipo | Munición | Cargador | Modos |
|---|---|---|---|---|
| Pistola P9 | Pistola | 9 mm | 15 | Semi |
| Subfusil VX-9 | Subfusil | 9 mm | 30 | Auto / Ráfaga / Semi |
| Fusil XR-4 | Fusil de asalto | 5.56 | 30 | Auto / Ráfaga / Semi |
| Fusil K-47 | Fusil de asalto | 7.62 | 30 | Auto / Semi |
| Ametralladora LM-556 | Ametralladora ligera | 5.56 | 100 | Auto |
| Francotirador SR-338 | Cerrojo | .338 | 5 | Semi (cerrojo) |
| Escopeta S-12 | Bombeo, 9 perdigones | Calibre 12 | 6 | Semi (bombeo) |

Mecánicas:
- Disparo instantáneo (hitscan) calculado en el servidor, con control de cadencia anti-trampas.
- Tiros a la cabeza (x1.4 a x2.5 según el arma) y caída de daño con la distancia.
- Dispersión según la postura: apuntando, desde la cadera, corriendo, en el aire o agachado.
- Retroceso de cámara con recuperación parcial, más animación de retroceso del arma.
- Recarga por cargador; la escopeta carga cartucho a cartucho y puedes interrumpirla disparando.
- Las balas rompen vidrio y paneles de vidrio.
- Trazadoras, impactos con partículas, zumbido de bala cercana y marcador de impacto (blanco, amarillo si es a la cabeza, rojo si mata).
- HUD con munición, reserva, modo de disparo y barra de recarga; mira dinámica según la dispersión.

## Aditamentos
Para instalar: en el inventario, coge el aditamento y haz clic sobre el arma. Para quitar: clic derecho sobre el arma con el cursor vacío.

| Aditamento | Ranura | Efecto |
|---|---|---|
| Mira de punto rojo | Mira | Zoom 1.2x |
| Mira holográfica | Mira | Zoom 1.35x |
| Mira 4x | Mira | Zoom 4x con retícula |
| Mira telescópica 8x | Mira | Zoom 8x (solo francotirador) |
| Silenciador | Bocacha | Sin fogonazo ni trazadora, sonido corto, -10% retroceso |
| Compensador | Bocacha | -28% retroceso vertical |
| Empuñadura vertical | Empuñadura | -22% retroceso vertical, -12% dispersión |
| Empuñadura angulada | Empuñadura | Apunta 30% más rápido |
| Cargador ampliado | Cargador | +50% capacidad |

Los aditamentos se ven en el modelo 3D del arma.

## Granadas
- **Fragmentación**: explota a los 3 s, rebota en paredes y suelo. No rompe bloques.
- **Humo**: nube densa durante 20 s.
- **Cegadora**: ciega a los jugadores que la miran (sin pared en medio) y deja ciegos y lentos a los mobs.

## Deslizamiento
Corre y pulsa agacharse: te deslizas unos 4–5 bloques. La cámara baja y el arma se ladea; los demás jugadores ven la animación (cuerpo inclinado hacia atrás y piernas al frente). Si saltas durante el deslizamiento mantienes el impulso.

## Recetas
Todo se puede fabricar en supervivencia. La base son las **Piezas de arma** (4 lingotes de hierro + 1 de cobre → 2 piezas). Las recetas aparecen en el libro de recetas.

## Ajustar el balance
Todas las estadísticas están en `src/main/java/com/regenmax/arms/gun/Guns.java` (daño, cadencia, cargador, recarga, dispersión, retroceso, alcance, etc.) y los aditamentos en `AttachmentType.java`.

## Compilar
```
./gradlew build
```
El .jar queda en `build/libs/regenmax-arms-1.0.0.jar`.

### Regenerar modelos, sonidos y datos
Los modelos 3D se generan desde `tools/gun_designs.py` (diseños hechos con cajas):
```
python3 tools/gen_assets.py --preview   # modelos + vistas previas en build/preview
python3 tools/gen_sounds.py             # sonidos sintetizados (necesita ffmpeg)
python3 tools/gen_data.py               # idiomas, recetas, sounds.json, texturas de mira
```

### Prueba automática en el juego
`./gradlew runClientGameTest` abre el cliente, crea un mundo, prueba disparo, daño, granada, aditamentos y deslizamiento, y guarda capturas en `build/run/clientGameTest/screenshots`.

## Capturas
![Escopeta S-12](docs/capturas/captura-1.png)
![Fusil XR-4 en automatico](docs/capturas/captura-2.png)
![Captura 3](docs/capturas/captura-3.png)
![Captura 4](docs/capturas/captura-4.png)
![Captura 5](docs/capturas/captura-5.png)

## Licencia
Todos los derechos reservados (ver `LICENSE`). Los scripts de `tools/` generan los modelos, texturas y sonidos.
