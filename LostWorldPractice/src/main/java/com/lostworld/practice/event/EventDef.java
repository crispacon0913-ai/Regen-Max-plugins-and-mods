package com.lostworld.practice.event;

import com.lostworld.practice.util.LocRef;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Definicion (plantilla) de un evento: equipos, zonas de spawn, kits, reglas y objetivos. */
public class EventDef {

    public static class Team {
        public String name;
        public String kit;
        public int respawns = -1; // -1 = usa el valor general del evento
        public final List<LocRef> spawns = new ArrayList<>();

        public Team(String name) {
            this.name = name;
        }
    }

    public static class Objective {
        public enum Type { DESTROY_BLOCK, ELIMINATE }

        public Type type = Type.ELIMINATE;
        public String team = "blue"; // el equipo que GANA al cumplirlo ("blue" o "red")
        public LocRef block;         // solo DESTROY_BLOCK
        public int hp = 20;          // golpes que aguanta el bloque (1 = se rompe a la primera)
    }

    /** Una toma de la presentacion: camara en espectador, texto y cuantos segundos dura. */
    public static class Scene {
        public LocRef camera;      // null = todavia sin posicion (se salta)
        public int seconds = 5;
        public String text = "";
    }

    /**
     * Carril de desembarco: una lancha (molde de bloques junto al barco) que viaja en linea recta
     * hasta su punto fijo de la playa y queda varada. El boton la vuelve a poner en el barco.
     */
    public static class Lane {
        public LocRef corner1, corner2; // cuboide del molde
        public LocRef landing;          // donde queda el centro de la lancha en la playa (misma altura que en el barco)
        public LocRef button;           // bloque que trae una lancha nueva
        public String team = "blue";    // equipo que la usa

        public boolean complete() {
            return corner1 != null && corner2 != null && landing != null && corner1.world().equals(corner2.world());
        }
    }

    public final String id;
    public String display;
    public String arena;
    public int minPlayers = 2;
    public int maxPlayers = 30;
    public int respawns = 5;
    public int respawnDelay = 5;
    public int protection = 3;
    public int timeLimit = 0;          // segundos, 0 = sin limite
    public double spawnRadius = 3.0;
    public String onTimeout = "draw";  // "blue", "red" o "draw": quien gana si se acaba el tiempo
    public boolean hunger = false;
    public boolean naturalRegen = true;

    public final Team blue = new Team("Equipo Azul");
    public final Team red = new Team("Equipo Rojo");
    public final List<Objective> objectives = new ArrayList<>();
    /** Presentacion antes de empezar, en el orden de los numeros (1, 2, 3...). */
    public final TreeMap<Integer, Scene> scenes = new TreeMap<>();
    /** Lineas del item "Informacion" que reciben los inscritos (vacio = resumen automatico). */
    public final List<String> info = new ArrayList<>();
    /** Carriles de lanchas por numero (1, 2, 3...). */
    public final TreeMap<Integer, Lane> lanes = new TreeMap<>();
    /** Bombardeo: puntos donde caen las bombas y sus reglas. */
    public final List<LocRef> bombPoints = new ArrayList<>();
    public int bombMinSeconds = 17;
    public int bombMaxSeconds = 30;
    public double bombHearts = 2.0;   // dano maximo (en corazones) en el centro de la explosion
    public int bombCount = 1;         // bombas por bombardeo
    public double bombSpread = 3.0;   // cada bomba cae al azar a esta distancia del punto
    public double bombRadius = 4.0;   // radio de dano

    public EventDef(String id) {
        this.id = id;
        this.display = id;
    }

    public Team team(String key) {
        if (key == null) return null;
        if (key.equalsIgnoreCase("blue")) return blue;
        if (key.equalsIgnoreCase("red")) return red;
        return null;
    }

    /** Escenas con posicion, en orden. */
    public List<Scene> playableScenes() {
        List<Scene> out = new ArrayList<>();
        for (Scene sc : scenes.values()) if (sc.camera != null) out.add(sc);
        return out;
    }

    public int respawnsFor(String teamKey) {
        Team t = team(teamKey);
        return t != null && t.respawns >= 0 ? t.respawns : respawns;
    }
}
