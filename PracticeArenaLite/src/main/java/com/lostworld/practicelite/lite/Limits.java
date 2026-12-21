package com.lostworld.practicelite.lite;

import com.lostworld.practicelite.PracticePlugin;

/**
 * Limites FIJOS de la version Lite. No se pueden cambiar con la config ni con permisos (ni siquiera un OP).
 * La version Pro no tiene ninguno.
 */
public final class Limits {

    private Limits() {}

    /** Arenas en total, sumando duelo + FFA + SkyWars. */
    public static final int MAX_ARENAS_TOTAL = 6;
    /** De esas 6, como mucho 1 puede ser FFA y 1 mapa de SkyWars. */
    public static final int MAX_FFA_ARENAS = 1;
    public static final int MAX_SKYWARS_MAPS = 1;

    /** Modalidades (kits): el servidor elige cuales, hasta 7. */
    public static final int MAX_MODES = 7;

    /** Jugadores por party, igual para todos (sin rangos ni permisos que lo suban). */
    public static final int MAX_PARTY_SIZE = 6;

    /** Patrones de trim y tintes (minerales) que se pueden usar: el servidor elige cuales en config.yml > trims. */
    public static final int MAX_TRIM_PATTERNS = 3;
    public static final int MAX_TRIM_MATERIALS = 3;

    /** Piezas de armadura forjadas que puede tener cada jugador a la vez. */
    public static final int MAX_FORGED_PIECES = 3;

    /** Arenas que hay ahora (duelo + SkyWars + FFA). */
    public static int arenasUsed(PracticePlugin plugin) {
        int n = plugin.arenas() == null ? 0 : plugin.arenas().all().size();
        if (plugin.ffa() != null) n += plugin.ffa().all().size();
        return n;
    }

    public static boolean arenasFull(PracticePlugin plugin) { return arenasUsed(plugin) >= MAX_ARENAS_TOTAL; }
}
