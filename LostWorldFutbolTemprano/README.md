# LostWorldFutbolTemprano

Version temprana del plugin de futbol: **solo el balon**. Un `ItemDisplay` con textura de balon y fisica propia (gravedad, roce, rebote contra bloques, giro visual) que el jugador lleva corriendo con el (regate). No hay patadas, jugadas, canchas ni partidos.

- `/balon` pone un balon delante de ti; `/balon quitar` los borra.
- Compilar: `mvn -Dmaven.test.skip=true package` (Java 21, Paper 1.21.10).

Archivos: `Ball` (fisica), `BallLook` (dibujo del balon), `Mover` (mueve la entidad sin teletransportarla), `Ajustes` (valores), `FutbolTemprano` (plugin y regate).
Basado en el codigo de las primeras versiones del modulo de futbol, recortado a lo minimo.
