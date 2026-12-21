package com.lostworld.ww2;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

/** Copia de config.yml que se lee una vez (y otra vez con /ww2 recargar). */
public final class Rules {
    public record Gun(boolean active, int cooldown, double speed, double gravity, double spread, int life,
                      double playerDamage, double planeDamage) {
        static Gun of(ConfigurationSection s) {
            return of(s, new Gun(true, 3, 4, 0.006, 1, 30, 3, 8));
        }

        static Gun of(ConfigurationSection s, Gun d) {
            if (s == null) return d;
            return new Gun(s.getBoolean("activa", d.active), Math.max(1, s.getInt("cadencia-ticks", d.cooldown)),
                    s.getDouble("velocidad", d.speed), s.getDouble("gravedad", d.gravity), s.getDouble("dispersion", d.spread),
                    Math.max(1, s.getInt("vida-ticks", d.life)), s.getDouble("dano-jugador", d.playerDamage),
                    s.getDouble("dano-avion", d.planeDamage));
        }
    }

    /** Helicoptero (seccion helicoptero de config.yml). */
    public record Heli(double health, double maxSpeed, double accel, double climb, double turn, double maxAltitude,
                       double crashSpeed, double tilt, int spool, double fallSpeed, int maxPerTeam, String respawn,
                       int respawnSeconds, Gun gun) {
        static Heli of(ConfigurationSection s, ConfigurationSection gun) {
            if (s == null) s = new org.bukkit.configuration.MemoryConfiguration();
            return new Heli(s.getDouble("vida", 400), s.getDouble("velocidad.maxima", 0.7), s.getDouble("velocidad.aceleracion", 0.025),
                    s.getDouble("velocidad.subida", 0.3), s.getDouble("giro", 3.5), s.getDouble("altura-max", 300),
                    s.getDouble("choque-velocidad", 0.55), s.getDouble("inclinacion-max", 14), Math.max(1, s.getInt("arranque-ticks", 40)),
                    s.getDouble("caida-sin-piloto", 0.25), s.getInt("max-por-equipo", 5), mode(s.getString("reaparicion", "ambos")),
                    s.getInt("reaparicion-segundos", 40), Gun.of(gun, new Gun(true, 3, 4.5, 0.006, 1.0, 30, 3, 8)));
        }
    }

    /** Tanque (seccion tanque de config.yml). */
    public record Tank(double health, double maxSpeed, double reverse, double accel, double brake, double turn, double turretTurn,
                       double minElev, double maxElev, double step, int maxPerTeam, String respawn, int respawnSeconds,
                       Gun shell, double shellPower, double shellRadius, double shellVehicleDamage, Gun mg, double bulletFactor) {
        static Tank of(ConfigurationSection s, ConfigurationSection shell, ConfigurationSection mg) {
            if (s == null) s = new org.bukkit.configuration.MemoryConfiguration();
            ConfigurationSection sh = shell == null ? new org.bukkit.configuration.MemoryConfiguration() : shell;
            return new Tank(s.getDouble("vida", 1200), s.getDouble("velocidad.maxima", 0.32), s.getDouble("velocidad.reversa", 0.15),
                    s.getDouble("velocidad.aceleracion", 0.008), s.getDouble("velocidad.frenado", 0.03), s.getDouble("giro", 2.2),
                    s.getDouble("giro-torreta", 2.5), s.getDouble("elevacion-min", -8), s.getDouble("elevacion-max", 20),
                    s.getDouble("escalon", 1.0), s.getInt("max-por-equipo", 5), mode(s.getString("reaparicion", "ambos")),
                    s.getInt("reaparicion-segundos", 45), Gun.of(shell, new Gun(true, 80, 3.0, 0.03, 0.3, 80, 15, 250)), sh.getDouble("poder", 3.0), sh.getDouble("radio", 5),
                    sh.getDouble("dano-vehiculo", 250), Gun.of(mg, new Gun(true, 3, 4.5, 0.006, 1.5, 25, 3, 4)), s.getDouble("dano-balas", 0.25));
        }
    }

    /** Lancha de abordaje (seccion lancha de config.yml). */
    public record Boat(double health, double maxSpeed, double reverse, double accel, double brake, double turn, double draft,
                       double boardHeight, int maxPerTeam, String respawn, int respawnSeconds) {
        static Boat of(ConfigurationSection s) {
            if (s == null) s = new org.bukkit.configuration.MemoryConfiguration();
            return new Boat(s.getDouble("vida", 300), s.getDouble("velocidad.maxima", 0.45), s.getDouble("velocidad.reversa", 0.15),
                    s.getDouble("velocidad.aceleracion", 0.01), s.getDouble("velocidad.frenado", 0.02), s.getDouble("giro", 2.5),
                    s.getDouble("calado", 0.3), s.getDouble("abordaje-altura", 12), s.getInt("max-por-equipo", 6),
                    mode(s.getString("reaparicion", "ambos")), s.getInt("reaparicion-segundos", 30));
        }
    }

    /**
     * Barco en modo libre (barco.navegacion: libre): gira a cualquier angulo y anda suave; mientras se mueve, la gente
     * de arriba va montada y camina con sus teclas sobre la forma del barco; al frenar se alinea a 90 grados.
     */
    public record ShipFree(boolean on, double turnRate, double turnAccel, int alignDelay, double alignRate,
                           double walk, double sprint, double sneak, double jump, double seatY, boolean dummy, boolean showCarpet,
                           double camBack, double camUp) {
        static ShipFree of(ConfigurationSection s) {
            if (s == null) s = new org.bukkit.configuration.MemoryConfiguration();
            boolean on = !"pasos".equalsIgnoreCase(s.getString("navegacion", "libre"));
            return new ShipFree(on, Math.max(0.05, Math.min(10, s.getDouble("libre.giro-grados", 1.2))),
                    Math.max(0.01, s.getDouble("libre.giro-aceleracion", 0.1)), Math.max(0, s.getInt("libre.alinear-espera-ticks", 30)),
                    Math.max(0.2, Math.min(15, s.getDouble("libre.alinear-grados", 2))),
                    s.getDouble("libre.caminar", 0.216), s.getDouble("libre.correr", 0.281), s.getDouble("libre.agachado", 0.07),
                    s.getDouble("libre.salto", 0.42), s.getDouble("libre.asiento-y", 0.6), s.getBoolean("libre.animacion", true),
                    s.getBoolean("libre.depurar", false),
                    Math.max(0, Math.min(6, s.getDouble("libre.camara-atras", 2.5))), Math.max(0, Math.min(4, s.getDouble("libre.camara-arriba", 1.0))));
        }
    }

    /** Barco caminable (seccion barco de config.yml). */
    public record Ship(double health, double maxSpeed, double reverse, double accel, int turnTicks, int turnCooldown,
                       double draft, int maxPerTeam, String respawn, int respawnSeconds, int smoothTicks, double viewRange,
                       String slab, String stairs, String stairMode, boolean dryInside, boolean carryTeleport, int graceTicks, boolean smoothDraw) {
        static Ship of(ConfigurationSection s) {
            if (s == null) s = new org.bukkit.configuration.MemoryConfiguration();
            String mode = s.getString("colision.escaleras", "escalera").toLowerCase(java.util.Locale.ROOT);
            return new Ship(s.getDouble("vida", 3000), Math.max(0.01, Math.min(1, s.getDouble("velocidad.maxima", 0.25))),
                    Math.max(0, Math.min(1, s.getDouble("velocidad.reversa", 0.1))), Math.max(0.0005, s.getDouble("velocidad.aceleracion", 0.004)),
                    Math.max(0, Math.min(40, s.getInt("giro.ticks", 10))), Math.max(0, s.getInt("giro.espera-ticks", 40)),
                    s.getDouble("calado", 2), s.getInt("max-por-equipo", 1), mode(s.getString("reaparicion", "boton")),
                    s.getInt("reaparicion-segundos", 60), Math.max(0, Math.min(10, s.getInt("suavizado-ticks", 1))),
                    Math.max(16, s.getDouble("colision.distancia", 64)), s.getString("colision.material-losa", "PETRIFIED_OAK_SLAB"),
                    s.getString("colision.material-escalera", "WAXED_WEATHERED_CUT_COPPER_STAIRS"),
                    mode.equals("bloque") ? "bloque" : "escalera", s.getBoolean("colision.seco-adentro", true),
                    s.getBoolean("teletransporte-relativo", true), Math.max(0, s.getInt("caida-gracia-ticks", 60)),
                    s.getBoolean("dibujo-suave", true));
        }
    }

    /** Pilotos de la IA (seccion ia de config.yml). */
    public record Ai(Gun gun, int bombEvery, double fireCone, double fireRange, double minAltitude, double attackAltitude,
                     double aimError, double planeHealth, double heliHealth) {
        static Ai of(ConfigurationSection s) {
            if (s == null) s = new org.bukkit.configuration.MemoryConfiguration();
            return new Ai(Gun.of(s.getConfigurationSection("ametralladora"), new Gun(true, 4, 4.0, 0.006, 2.5, 30, 2.0, 8)),
                    Math.max(10, s.getInt("bomba-cada-ticks", 60)), s.getDouble("cono-disparo", 8), s.getDouble("distancia-disparo", 55),
                    s.getDouble("altura-minima", 8), s.getDouble("altura-ataque", 25), s.getDouble("error-punteria", 1.5),
                    s.getDouble("vida-avion", 0), s.getDouble("vida-helicoptero", 0));
        }
    }

    /** Un tipo de torreta: "antiaerea" o "ametralladora" en config.yml. */
    public record TurretKind(String key, double health, double turn, double minElev, double maxElev, double arc, Gun gun,
                             double proximity, int armTicks, double radius, String sound) {
        static TurretKind of(String key, ConfigurationSection s, boolean aa) {
            if (s == null) s = new org.bukkit.configuration.MemoryConfiguration();
            return new TurretKind(key, s.getDouble("vida", aa ? 1500 : 400), s.getDouble("giro", aa ? 2.5 : 8),
                    s.getDouble("elevacion-min", 0), s.getDouble("elevacion-max", aa ? 85 : 45),
                    s.getDouble("arco", aa ? 180 : 60), Gun.of(s), aa ? s.getDouble("proximidad", 2.5) : 0,
                    s.getInt("armado-ticks", 4), s.getDouble("radio", 4.5), s.getString("sonido", aa ? "minecraft:entity.generic.explode" : "minecraft:entity.firework_rocket.blast"));
        }
    }

    public final double health;
    public final int maxPerTeam, respawnSeconds;
    public final double cruise, maxSpeed, takeoff, stall, accel, brake, diveGain;
    public final double turnYaw, turnPitch, maxRoll, maxClimb, maxDive, groundTurn;
    public final double maxAltitude, landSpeed, landAngle;
    /** armas.dano-como: directo (dano comun + kill al que disparo), proyectil (como flecha) o golpe (como golpe, v0.3.3 y antes). */
    public String damageMode = "directo";
    public final boolean crashExplodes, waterKills, planeCollision, pilotCanJump, parachute, seatSwap, friendlyFire;
    public final double crashDamage, arrowDamage, explosionPower, seatOffsetY, viewRange;
    public final boolean explosionFire;
    public final Gun pilotGun, gunnerGun;
    public final boolean bombs;
    public final int bombCount, bombReloadSeconds;
    public final double bombGravity, bombPower, bombRadius, bombPlaneDamage;
    public final boolean bulletsIgnoreInvuln;
    public final String gunItem, bombItem;
    public final String soundGun, soundBomb, soundEngine, soundExplosion, soundHit;
    public final int interpolation;
    /** rendimiento.fusionar-bloques: todos | lisos | no, y el largo maximo de cada caja (0 = sin limite). */
    public final String mergeMode;
    public final int mergeMax;
    /** Cuantas entidades se pueden crear por tick al armar o rehacer modelos (el resto sigue el tick siguiente). */
    public final int spawnPerTick;
    /** Los vehiculos vacios y quietos no calculan fisica todos los ticks. */
    public final boolean sleepIdle;
    /** Los asientos se mueven sin teletransportar al jugador (asi su camara llega siempre y puede manejar). */
    public final boolean smoothSeats;
    public final int rotateEvery;
    public final double smallPartView, smallPartSize, trailRange, trailSpacing;
    public final String planeRespawn, turretRespawn;
    public final int buttonWaitSeconds, turretRespawnSeconds;
    public final boolean spawnOnStart, turretGunnerDies;
    public final double meleeFactor, turretArrowDamage;
    public final TurretKind aa, mg;
    public final Heli heli;
    public final Tank tank;
    public final Boat boat;
    public final Ship ship;
    public final ShipFree shipFree;
    public final Ai ai;
    public final boolean turretKeys;

    public Rules(FileConfiguration c) {
        health = c.getDouble("avion.vida", 500);
        maxPerTeam = c.getInt("avion.max-por-equipo", 5);
        respawnSeconds = c.getInt("avion.reaparicion-segundos", 30);
        cruise = c.getDouble("avion.velocidad.crucero", 0.8);
        maxSpeed = c.getDouble("avion.velocidad.maxima", 1.2);
        takeoff = c.getDouble("avion.velocidad.despegue", 0.55);
        stall = c.getDouble("avion.velocidad.perdida", 0.4);
        accel = c.getDouble("avion.velocidad.aceleracion", 0.012);
        brake = c.getDouble("avion.velocidad.frenado", 0.02);
        diveGain = c.getDouble("avion.velocidad.picada", 0.015);
        turnYaw = c.getDouble("avion.giro.horizontal", 2.6);
        turnPitch = c.getDouble("avion.giro.vertical", 2.0);
        maxRoll = c.getDouble("avion.giro.inclinacion-max", 40);
        maxClimb = c.getDouble("avion.giro.subida-max", 55);
        maxDive = c.getDouble("avion.giro.picada-max", 70);
        groundTurn = c.getDouble("avion.giro.en-pista", 1.5);
        maxAltitude = c.getDouble("avion.altura-max", 300);
        landSpeed = c.getDouble("avion.aterrizaje.velocidad-max", 0.75);
        landAngle = c.getDouble("avion.aterrizaje.angulo-max", 25);
        crashExplodes = c.getBoolean("avion.choque.explota", true);
        crashDamage = c.getDouble("avion.choque.dano", 150);
        waterKills = c.getBoolean("avion.agua-destruye", true);
        planeCollision = c.getBoolean("avion.colision-aviones", true);
        pilotCanJump = c.getBoolean("avion.piloto-puede-saltar", false);
        parachute = c.getBoolean("avion.paracaidas", true);
        seatSwap = c.getBoolean("avion.cambiar-asiento-con-f", false);
        friendlyFire = c.getBoolean("avion.fuego-amigo", false);
        arrowDamage = c.getDouble("avion.dano-por-flecha", 15);
        explosionPower = c.getDouble("avion.explosion.poder", 4);
        explosionFire = c.getBoolean("avion.explosion.fuego", false);
        seatOffsetY = c.getDouble("avion.asiento-ajuste-y", 0);
        viewRange = c.getDouble("avion.distancia-vision", 4);
        pilotGun = Gun.of(c.getConfigurationSection("armas.ametralladora-piloto"));
        gunnerGun = Gun.of(c.getConfigurationSection("armas.ametralladora-artillero"));
        bombs = c.getBoolean("armas.bombas.activa", true);
        bombCount = c.getInt("armas.bombas.cantidad", 3);
        bombReloadSeconds = c.getInt("armas.bombas.recarga-segundos", 25);
        bombGravity = c.getDouble("armas.bombas.gravedad", 0.04);
        bombPower = c.getDouble("armas.bombas.poder", 3.5);
        bombRadius = c.getDouble("armas.bombas.radio-avion", 6);
        bombPlaneDamage = c.getDouble("armas.bombas.dano-avion", 150);
        bulletsIgnoreInvuln = c.getBoolean("armas.balas-ignoran-invulnerabilidad", true);
        gunItem = c.getString("objetos.ametralladora", "BLAZE_ROD");
        bombItem = c.getString("objetos.bomba", "TNT");
        soundGun = c.getString("sonidos.ametralladora", "minecraft:entity.firework_rocket.blast");
        soundBomb = c.getString("sonidos.bomba-cae", "minecraft:entity.tnt.primed");
        soundEngine = c.getString("sonidos.motor", "minecraft:entity.minecart.riding");
        soundExplosion = c.getString("sonidos.explosion", "minecraft:entity.generic.explode");
        soundHit = c.getString("sonidos.impacto-avion", "minecraft:block.anvil.land");
        interpolation = Math.max(0, Math.min(10, c.getInt("rendimiento.interpolacion-ticks", 2)));
        mergeMode = com.lostworld.ww2.model.BlockMerge.mode(c.getString("rendimiento.fusionar-bloques", "todos"));
        mergeMax = Math.max(0, c.getInt("rendimiento.fusion-largo-max", 0));
        spawnPerTick = Math.max(20, c.getInt("rendimiento.entidades-por-tick", 400));
        sleepIdle = c.getBoolean("rendimiento.dormir-quietos", true);
        smoothSeats = c.getBoolean("rendimiento.asientos-sin-teletransporte", true);
        rotateEvery = Math.max(1, Math.min(5, c.getInt("rendimiento.giro-cada-ticks", 2)));
        smallPartView = Math.max(0.05, Math.min(1, c.getDouble("rendimiento.vista-piezas-chicas", 0.5)));
        smallPartSize = Math.max(0, c.getDouble("rendimiento.tamano-pieza-chica", 0.5));
        trailRange = Math.max(16, c.getDouble("rendimiento.rastro-distancia", 128));
        trailSpacing = Math.max(0.5, c.getDouble("rendimiento.rastro-espaciado", 2.0));
        planeRespawn = mode(c.getString("avion.reaparicion", "ambos"));
        turretRespawn = mode(c.getString("torretas.reaparicion", "ambos"));
        buttonWaitSeconds = c.getInt("sets.boton-espera-segundos", 10);
        spawnOnStart = c.getBoolean("sets.aparecen-al-iniciar", true);
        turretRespawnSeconds = c.getInt("torretas.reaparicion-segundos", 45);
        turretGunnerDies = c.getBoolean("torretas.muere-el-tirador", true);
        meleeFactor = c.getDouble("torretas.dano-golpe", 1.0);
        turretArrowDamage = c.getDouble("torretas.dano-por-flecha", 10);
        aa = TurretKind.of("aa", c.getConfigurationSection("torretas.antiaerea"), true);
        mg = TurretKind.of("mg", c.getConfigurationSection("torretas.ametralladora"), false);
        String dm = c.getString("armas.dano-como", "directo").toLowerCase(java.util.Locale.ROOT);
        damageMode = dm.equals("golpe") || dm.equals("proyectil") ? dm : "directo";
        turretKeys = !"camara".equalsIgnoreCase(c.getString("torretas.control", "teclas"));
        heli = Heli.of(c.getConfigurationSection("helicoptero"), c.getConfigurationSection("armas.ametralladora-helicoptero"));
        boat = Boat.of(c.getConfigurationSection("lancha"));
        ship = Ship.of(c.getConfigurationSection("barco"));
        shipFree = ShipFree.of(c.getConfigurationSection("barco"));
        ai = Ai.of(c.getConfigurationSection("ia"));
        tank = Tank.of(c.getConfigurationSection("tanque"), c.getConfigurationSection("armas.canon-tanque"),
                c.getConfigurationSection("armas.ametralladora-tanque"));
    }

    private static String mode(String s) {
        s = s == null ? "" : s.toLowerCase(java.util.Locale.ROOT);
        return s.equals("boton") || s.equals("auto") ? s : "ambos";
    }

    public TurretKind kind(String key) {
        return "aa".equals(key) ? aa : mg;
    }
}
