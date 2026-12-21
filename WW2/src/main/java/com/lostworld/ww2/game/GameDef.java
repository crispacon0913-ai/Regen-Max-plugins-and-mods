package com.lostworld.ww2.game;

import com.lostworld.ww2.Teams;
import com.lostworld.ww2.ai.Pilot;
import com.lostworld.ww2.util.Names;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Un modo de juego armado con /ww2 modo (modos/NOMBRE.yml):
 * <ul>
 *   <li>defensa: los jugadores (equipo azul) defienden un barco de oleadas de aviones y helicopteros de la IA.</li>
 *   <li>cruceros: rojo contra azul, cada uno con su barco y sus motores; gana el que destruye todos los motores del otro.
 *       La version Star Wars es el mismo modo con otros nombres y otro mapa.</li>
 * </ul>
 */
public final class GameDef {
    public enum Type {
        DEFENSA, CRUCEROS, HELICARRIERS;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Type of(String s) {
            return switch (Names.norm(s)) {
                case "defensa", "defender", "ia", "oleadas" -> DEFENSA;
                case "cruceros", "crucero", "guerra", "barcos", "starwars", "star-wars" -> CRUCEROS;
                case "helicarriers", "helicarrier", "portaaviones", "carriers", "naves" -> HELICARRIERS;
                default -> null;
            };
        }
    }

    /** Grupo de enemigos de una oleada: vehiculo, cuantos, patron (null = al azar), a quien atacan y su vida (0 = la normal). */
    public record Group(String vehicle, int count, Pilot.Pattern pattern, Pilot.Aim aim, double health) {
        public String text() {
            return count + "x " + vehicle + " (" + (pattern == null ? "al azar" : pattern.key()) + ", ataca " + (aim == null ? "mixto" : aim.key())
                    + (health > 0 ? ", vida " + Math.round(health) : "") + ")";
        }
    }

    public static final class Wave {
        public final List<Group> groups = new ArrayList<>();
        /** Descanso despues de esta oleada (segundos, -1 = el del modo). */
        public int rest = -1;
    }

    /** Un motor de un crucero: centro y radio (los bloques a esa distancia son el motor). */
    public record Engine(Spot center, double radius) {}

    /**
     * Algo puesto con la herramienta de colocar (helicarriers): un vehiculo de un equipo en su lugar, que reaparece
     * ahi mismo a los {@code respawn} segundos de que lo destruyan (-1 = lo de config).
     */
    public record Placed(String vehicle, String team, Spot at, int respawn) {
        public String text() {
            return vehicle + " (" + team + ") en " + at.text() + ", gira " + Math.round(at.yaw()) + "°, reaparece "
                    + (respawn < 0 ? "lo normal" : respawn + "s");
        }
    }

    /** Islotes y rocas que pasan al costado del barco para que parezca que navega. */
    public static final class Decor {
        public final List<String> models = new ArrayList<>();
        public int count = 5;
        public double speed = 0.3, length = 200, sideMin = 25, sideMax = 70;
        /** Hacia donde "navega" el barco (los islotes van al reves) y la altura del agua. null = sin marcar. */
        public Float heading;
        public double waterY;
        public boolean wake = true;
    }

    public final String name;
    public final Type type;
    public String display;
    public final Map<String, String> teamNames = new LinkedHashMap<>();
    public final Map<String, String> goals = new LinkedHashMap<>();
    public int minPlayers, maxPlayers, lives = 0, respawnSeconds = 5, timeLimit, registration = -1;
    public String warSet;
    public final Map<String, List<Spot>> spawns = new LinkedHashMap<>();
    public final Map<String, ItemStack[]> kits = new LinkedHashMap<>();
    /** A donde van todos al terminar (null = de vuelta a donde estaba cada uno). */
    public Spot exit;

    // defensa
    public Spot shipA, shipB;
    public double shipHealth = 3000;
    public final List<Spot> enemySpawns = new ArrayList<>();
    public final List<String> enemies = new ArrayList<>();
    public final List<Wave> waves = new ArrayList<>();
    public int autoWaves = 8, maxAlive = 8, rest = 15;
    /** Vida extra de los enemigos por cada oleada (0.1 = +10% por oleada). */
    public double hpGrowth = 0.1;
    public final Decor decor = new Decor();

    // cruceros
    public final Map<String, List<Engine>> engines = new LinkedHashMap<>();
    public double engineHealth = 1500;

    // helicarriers
    public final List<Placed> placed = new ArrayList<>();
    /** Bots de aviones: cuantos siempre, cuantos mas por jugador, tope, segundos para que salga otro, dificultad. */
    public int botBase = 4, botMax = 16, botRespawn = 4;
    public double botPerPlayer = 0.5;
    public String botLevel = "normal";
    /** "ia" = atacan a los dos equipos; "equipos" = mitad de cada equipo, atacan al otro. */
    public String botSide = "ia";
    /** Cuanto dano les hacen los bots a los puntos clave (0 = nada, 1 = igual que un jugador). */
    public double botPointDamage = 0;
    /** Explosiones, fuego antiaereo y humo en el aire para que se vea viva la batalla (0 = nada, 1 = normal, 2 = mucho). */
    public double effects = 1;

    public GameDef(String name, Type type) {
        this.name = name;
        this.type = type;
        this.display = name;
        for (String t : Teams.NAMES) {
            spawns.put(t, new ArrayList<>());
            engines.put(t, new ArrayList<>());
        }
        if (type == Type.HELICARRIERS) {
            minPlayers = 2;
            maxPlayers = 40;
            timeLimit = 1200;
            engineHealth = 2000;
            teamNames.put("rojo", "Rojo");
            teamNames.put("azul", "Azul");
        } else if (type == Type.DEFENSA) {
            minPlayers = 1;
            maxPlayers = 4;
            teamNames.put("azul", "Defensores");
            teamNames.put("rojo", "IA");
        } else {
            minPlayers = 2;
            maxPlayers = 20;
            timeLimit = 1200;
            teamNames.put("rojo", "Eje");
            teamNames.put("azul", "Aliados");
        }
    }

    /** Rojo contra azul con puntos que destruir (cruceros y helicarriers). */
    public boolean versus() {
        return type != Type.DEFENSA;
    }

    /** Como se llaman los puntos que hay que destruir. */
    public String pointWord() {
        return type == Type.HELICARRIERS ? "punto clave" : "motor";
    }

    public String pointsWord() {
        return type == Type.HELICARRIERS ? "puntos clave" : "motores";
    }

    /** Como se llama lo que defiende cada equipo. */
    public String baseWord() {
        return type == Type.HELICARRIERS ? "helicarrier" : "barco";
    }

    /** Equipos con jugadores: en defensa solo azul. */
    public List<String> playerTeams() {
        return type == Type.DEFENSA ? List.of("azul") : Teams.NAMES;
    }

    public String teamName(String team) {
        return teamNames.getOrDefault(team, team);
    }

    public static String color(String team) {
        return "rojo".equals(team) ? "red" : "aqua";
    }

    public String goal(String team) {
        String g = goals.get(team);
        if (g != null && !g.isBlank()) return g;
        if (type == Type.DEFENSA) {
            int n = waves.isEmpty() ? autoWaves : waves.size();
            return "Defiende el barco de " + n + " oleadas de aviones enemigos";
        }
        String other = teamName("rojo".equals(team) ? "azul" : "rojo");
        int n = engines.get("rojo".equals(team) ? "azul" : "rojo").size();
        return "Destruye los " + (n == 0 ? 3 : n) + " " + pointsWord() + " del " + baseWord() + " " + other + " antes que ellos los tuyos";
    }

    public int waveCount() {
        return waves.isEmpty() ? autoWaves : waves.size();
    }

    /** Lo que falta para poder jugarlo (vacio = listo). */
    public List<String> problems(com.lostworld.ww2.WW2Plugin plugin) {
        List<String> out = new ArrayList<>();
        for (String t : playerTeams()) {
            List<Spot> s = spawns.get(t);
            if (s.isEmpty()) out.add("falta donde aparece el equipo " + teamName(t) + " (/ww2 modo " + name + " spawn " + t + ")");
            for (Spot sp : s) if (sp.location() == null) out.add("el mundo " + sp.world() + " no esta cargado");
        }
        if (warSet != null && plugin.sets().get(warSet) == null) out.add("no existe el set de guerra " + warSet);
        if (type == Type.DEFENSA) {
            if (shipA == null || shipB == null) out.add("falta marcar el barco (/ww2 modo " + name + " barco esquina1 y esquina2)");
            else if (!shipA.world().equals(shipB.world())) out.add("las dos esquinas del barco tienen que estar en el mismo mundo");
            else if (shipA.location() == null) out.add("el mundo " + shipA.world() + " del barco no esta cargado");
            if (enemySpawns.isEmpty()) out.add("falta donde aparecen los enemigos (/ww2 modo " + name + " aparicion agregar)");
            if (waves.isEmpty() && enemies.isEmpty()) out.add("faltan enemigos (/ww2 modo " + name + " enemigo agregar AVION) u oleadas");
            List<String> names = new ArrayList<>(enemies);
            for (Wave w : waves) for (Group g : w.groups) names.add(g.vehicle());
            for (String n : names) {
                var d = plugin.defs().get(n);
                if (d == null) out.add("no existe el vehiculo " + n);
                else if (d.kind != com.lostworld.ww2.vehicle.Kind.AVION && d.kind != com.lostworld.ww2.vehicle.Kind.HELICOPTERO)
                    out.add(n + " no es avion ni helicoptero (la IA solo maneja esos)");
                else if (d.missing() != null) out.add(n + ": " + d.missing());
            }
            for (String m : decor.models) if (plugin.defs().get(m) == null) out.add("no existe el decorado " + m);
        } else {
            String cmd = type == Type.HELICARRIERS ? "punto" : "motor";
            for (String t : Teams.NAMES) {
                if (engines.get(t).isEmpty()) out.add("faltan los " + pointsWord() + " del equipo " + teamName(t) + " (/ww2 modo " + name + " " + cmd + " " + t + ")");
            }
            if (type == Type.HELICARRIERS) {
                for (String n : enemies) {
                    var d = plugin.defs().get(n);
                    if (d == null) out.add("no existe el avion de los bots " + n);
                    else if (d.kind != com.lostworld.ww2.vehicle.Kind.AVION && d.kind != com.lostworld.ww2.vehicle.Kind.HELICOPTERO)
                        out.add(n + " no es avion ni helicoptero (los bots solo manejan esos)");
                    else if (d.missing() != null) out.add(n + ": " + d.missing());
                }
                for (Placed p : placed) if (plugin.defs().get(p.vehicle()) == null) out.add("no existe el vehiculo colocado " + p.vehicle());
            }
        }
        return out;
    }
}
