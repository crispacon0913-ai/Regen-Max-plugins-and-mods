# Portafolio de plugins y mods de Minecraft / Minecraft plugins & mods portfolio

**ES:** Codigo fuente de plugins de servidor (Paper 1.21, Java 21, Maven) y mods (Fabric) de Minecraft, hechos por RegenMaxDev. No incluye mapas, datos de jugadores ni credenciales.

**EN:** Source code of Minecraft server plugins (Paper 1.21, Java 21, Maven) and Fabric mods by RegenMaxDev. It contains no maps, player data or credentials.

## Destacado: RegenMax Arms / Featured: RegenMax Arms

[![RegenMax Arms](RegenMaxArms/docs/capturas/captura-1.png)](RegenMaxArms)
[![RegenMax Arms](RegenMaxArms/docs/capturas/captura-2.png)](RegenMaxArms)

**[`RegenMaxArms/`](RegenMaxArms)** - Mod Fabric de armas modernas: aditamentos, modos de disparo, granadas y deslizamiento, con modelos, texturas y sonidos generados por scripts. / Fabric weapons mod: attachments, fire modes, grenades and sliding. Ver [`RegenMaxArms/README.md`](RegenMaxArms/README.md).

## Tambien / Also

1. **Practica PvP (motor de AKI PvP)** - [`PracticeArenaLite/`](PracticeArenaLite) (la edicion publicada en Modrinth) y [`LostWorldPractice/`](LostWorldPractice) (ultima version completa del codigo). Colas, duelos, ranked con ELO global, party, FFA, kits, arenas que se regeneran, eventos y menu principal; usado en una network en vivo con web de tiers. / PvP practice engine behind AKI PvP: queues, duels, global-ELO ranked, parties, FFA, kits, regenerating arenas, events and menus.
2. **[`LobbyScan/`](LobbyScan) + [`ConstructorSchematics/`](ConstructorSchematics)** - Mod Fabric de cliente que escanea los chunks cargados y exporta la construccion a `.schem`, junto con su visor 3D en el navegador. / Client-side Fabric mod that scans loaded chunks and exports builds to `.schem`, plus its in-browser 3D viewer.
3. **[OpenAkiUHC](https://github.com/crispacon0913-ai/open-aki-uhc)** (repositorio aparte / separate repo) - Plugin UHC de codigo abierto para Paper: mundos pregenerados, partidas grandes por equipos, kits, meetup, escenarios y API para scoreboards, stats y eventos. / Open-source UHC plugin for Paper with pregenerated worlds, team games, scenarios and a public API.

## Contenido / Contents

Cada carpeta es un proyecto independiente (plugins Maven con `pom.xml`, `src/main/java` y `plugin.yml`; los mods `LobbyScan` y `RegenMaxArms` con Gradle; y la herramienta web `ConstructorSchematics`). El codigo y los comentarios estan en espanol. / Each folder is an independent project; code and comments are in Spanish.

| Proyecto | Que hace / What it does |
|---|---|
| `RegenMaxArms/` | Mod Fabric (MC 26.2): armas modernas con aditamentos, modos de disparo, municion, granadas y deslizamiento. |
| `PracticeArenaLite/` | Edicion gratuita de la practica PvP: hasta 7 modos, ranked con ELO global, party, FFA, arenas que se regeneran, menu principal. |
| `LostWorldPractice/` | Practica PvP completa (v2.15.0): colas, duelos, kits, parties, arenas, ELO, eventos y base de datos. |
| `LobbyScan/` | Mod Fabric solo cliente (MC 26.2): escanea construcciones ya cargadas y las exporta como `.schem` (Sponge v3), por partes sin congelar el juego. |
| `ConstructorSchematics/` | Visor 3D de schematics en el navegador (three.js): lee `.schem`/`.schematic`, construye por codigo (fill, sphere, noise...) y exporta Sponge `.schem`. |
| `LostWorldFutbolTemprano/` | Version temprana del futbol: solo el balon (entidad display con fisica propia) que se lleva corriendo; sin patadas ni partidos. |
| `LostWorldCarros/` | Carros conducibles, Rocket League y carreras con poderes. |
| `LostWorldSalas/` | Minijuegos por salas: menu central, lobby fisico por modo, salas oficiales y personalizadas. |
| `Constructor/` | Herramientas de construccion: guardar y mover formas, carreteras con curvas, estadios. |
| `LostWorldBR/` | Battle Royale en ciudad (avion, paracaidas, loot, zona que cierra). |
| `LostWorldSkywars/` | SkyWars con mapas generados por codigo, cofres y borde final. |
| `LostWorldArcadeLobby/` | Constructor del lobby ARCADE (neon, gabinetes y estatuas 3D) con un comando. |
| `LostWorldNavidad/` | Decoraciones navidenas colocables (objetos 3D). |
| `WW2Armas/` | Armas de la Segunda Guerra Mundial (disparo, apuntar, recarga, granadas, cohetes). |
| `WW2/` | Vehiculos de guerra (aviones, helicopteros, tanques, torretas) hechos con entidades display y balistica. |

## Notas

- Plugins: `cd <plugin> && mvn -Dmaven.test.skip=true package` (Java 21, acceso a `repo.papermc.io`). Mods: `./gradlew build`.
- Se omitieron mapas, schematics, packs pesados y configuracion de despliegue. Los `config.yml` son valores por defecto, con las URLs de resource pack reemplazadas por marcadores.

## Licencia / License

Copyright (c) 2026 RegenMaxDev. **Todos los derechos reservados / All rights reserved.**
El codigo es visible como portafolio, pero no se concede permiso para copiarlo, modificarlo, distribuirlo ni usarlo, total o parcialmente, sin autorizacion escrita del autor. See [LICENSE](LICENSE).
