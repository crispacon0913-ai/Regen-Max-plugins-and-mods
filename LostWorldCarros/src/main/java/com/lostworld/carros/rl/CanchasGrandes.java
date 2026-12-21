package com.lostworld.carros.rl;

import com.lostworld.carros.Planos;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameRule;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Canchas grandes de Rocket League hechas solas (/rl arena generar): un mundo vacio propio
 * con N arenas en fila (por defecto 5 de 120 de largo, 120 de ancho y 90 de alto), cada una
 * registrada como arena "grandeN". Se construyen de a poco para no trabar el server.
 */
final class CanchasGrandes {

    static final String MUNDO = "lwrl_estadios8";
    private static final int Y = 64, SEPARACION = 420;
    private static BukkitTask tarea;

    private CanchasGrandes() {}

    /** Generador vacio: el mundo no tiene nada fuera de lo construido. */
    static final class Vacio extends ChunkGenerator { }

    static World mundo() {
        World w = Bukkit.getWorld(MUNDO);
        if (w != null) return w;
        w = new WorldCreator(MUNDO).generator(new Vacio()).generateStructures(false).createWorld();
        if (w != null) {
            w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
            w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
            w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
            w.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
            w.setTime(6000);
            w.setSpawnLocation(0, Y + 1, 0);
        }
        return w;
    }

    /** Al arrancar: si ya se generaron, carga su mundo. */
    static void cargarSiExiste() {
        if (Bukkit.getWorld(MUNDO) == null && new File(Bukkit.getWorldContainer(), MUNDO + "/level.dat").exists()) mundo();
    }

    static boolean trabajando() { return tarea != null; }

    /**
     * Construye N estadios nuevos en fila (cada uno es una arena "estadioN") y, si parque es true, uno mas
     * llamado "parque". Se construye de a poco (varias tandas por tick) para no trabar el server.
     */
    static void generar(Plugin plugin, CommandSender quien, int cuantas, int largo, int ancho, int alto, boolean parque, int[] medidasParque,
                        Consumer<ArenaRL> registrar, Runnable alTerminar) {
        if (tarea != null) { quien.sendMessage(c("&eYa estoy construyendo canchas, espera.")); return; }
        World w = mundo();
        if (w == null) { quien.sendMessage(c("&cNo pude crear el mundo " + MUNDO + ".")); return; }
        int total = cuantas + (parque ? 1 : 0);
        int porTick = Math.max(500, plugin.getConfig().getInt("construir.bloques-por-tick", 4000));
        quien.sendMessage(c("&eConstruyendo &f" + total + " &eestadios de &f" + largo + "x" + ancho + "x" + alto + "&e en &f" + MUNDO + "&e..."));
        int[] n = {0};
        List<String> paleta = new ArrayList<>();
        Map<String, Integer> indice = new HashMap<>();
        List<BlockData> datosPaleta = new ArrayList<>();
        Map<Long, Integer> plano = new LinkedHashMap<>();
        long[][] cola = new long[1][];
        int[] i = {0};
        Runnable[] preparar = new Runnable[1];
        preparar[0] = () -> {
            int cx = n[0] * SEPARACION;
            boolean esPq = parque && n[0] == cuantas;
            int lg = esPq ? medidasParque[0] : largo, an = esPq ? medidasParque[1] : ancho, al = esPq ? medidasParque[2] : alto;
            int tema = esPq ? 8 : n[0] % 8;
            plano.clear();
            Estadio.construir((x, y, z, mat) -> {
                int idx = indice.computeIfAbsent(mat, k -> {
                    Material m = mat.equals(Planos.AIRE) ? Material.AIR : Material.matchMaterial(mat);
                    paleta.add(mat);
                    datosPaleta.add((m == null ? Material.AIR : m).createBlockData());
                    return paleta.size() - 1;
                });
                long k = ((long) (x + cx + (1 << 20)) << 42) | ((long) (z + (1 << 20)) << 21) | (y + Y + 64);
                if (mat.equals(Planos.AIRE)) plano.remove(k); else plano.put(k, idx);   // el ultimo bloque en cada posicion gana
            }, lg, an, al, tema);
            cola[0] = new long[plano.size() * 2];
            int j = 0;
            for (Map.Entry<Long, Integer> e : plano.entrySet()) { cola[0][j++] = e.getKey(); cola[0][j++] = e.getValue(); }
            i[0] = 0;
        };
        preparar[0].run();
        tarea = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long[] q = cola[0];
            int fin = Math.min(q.length / 2, i[0] + porTick);
            for (; i[0] < fin; i[0]++) {
                long k = q[i[0] * 2];
                int x = (int) (k >> 42) - (1 << 20), z = (int) ((k >> 21) & ((1 << 21) - 1)) - (1 << 20), y = (int) (k & ((1 << 21) - 1)) - 64;
                BlockData d = datosPaleta.get((int) q[i[0] * 2 + 1]);
                w.getBlockAt(x, y, z).setBlockData(d, false);
            }
            if (i[0] < q.length / 2) return;
            boolean esParque = parque && n[0] == cuantas;
            ArenaRL a = new ArenaRL(esParque ? "parque" : "estadio" + (n[0] + 1));
            a.mundo = MUNDO;
            a.cx = n[0] * SEPARACION + 0.5;
            a.cy = Y;
            a.cz = 0.5;
            a.largo = esParque ? medidasParque[0] : largo;
            a.ancho = esParque ? medidasParque[1] : ancho;
            a.alto = esParque ? medidasParque[2] : alto;
            a.eje = 'X';
            registrar.accept(a);
            quien.sendMessage(c("&aEstadio &f" + a.nombre + " &a(" + Estadio.NOMBRES[esParque ? 8 : n[0] % 8] + ") listo."));
            n[0]++;
            if (n[0] >= total) {
                tarea.cancel();
                tarea = null;
                w.save();
                quien.sendMessage(c("&a&l¡Estadios listos! &7Ya se juega 1v1 a 5v5 con /rl y hay parque libre con /rl parque."));
                if (alTerminar != null) alTerminar.run();
                return;
            }
            preparar[0].run();
        }, 1L, 1L);
    }

    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }
}
