package com.lostworld.carros.carrera;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Construye una pista grande sin trabar el servidor: va chunk por chunk (los carga en segundo plano),
 * pone bloques solo unos milisegundos por tick y guarda lo que habia para poder deshacer.
 */
final class Obra {

    /** Bloques de un chunk: posicion empaquetada + indice de paleta. */
    private static final class Trozo {
        final int cx, cz;
        int[] pos = new int[256];
        int[] pal = new int[256];
        int n;
        // para deshacer
        int[] viejoPos;
        BlockData[] viejo;
        int nv;

        Trozo(int cx, int cz) { this.cx = cx; this.cz = cz; }

        void add(int p, int k) {
            if (n == pos.length) {
                pos = Arrays.copyOf(pos, n * 2);
                pal = Arrays.copyOf(pal, n * 2);
            }
            pos[n] = p;
            pal[n] = k;
            n++;
        }

        void guardarViejo(int p, BlockData d) {
            if (viejo == null) {
                viejoPos = new int[64];
                viejo = new BlockData[64];
            }
            if (nv == viejo.length) {
                viejoPos = Arrays.copyOf(viejoPos, nv * 2);
                viejo = Arrays.copyOf(viejo, nv * 2);
            }
            viejoPos[nv] = p;
            viejo[nv] = d;
            nv++;
        }
    }

    private static final Deque<Obra> HISTORIAL = new ArrayDeque<>();
    private static Obra enCurso;

    private final Plugin plugin;
    private final World world;
    private final String nombre;
    private final List<Trozo> trozos = new ArrayList<>();
    private final List<BlockData> paleta = new ArrayList<>();
    private BukkitTask tarea;
    private long total;
    private long hechos;
    private long cambiados;

    private Obra(Plugin plugin, World world, String nombre) {
        this.plugin = plugin;
        this.world = world;
        this.nombre = nombre;
    }

    static boolean ocupado() { return enCurso != null; }

    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private static int empacar(int lx, int y, int lz) { return lx | (lz << 4) | ((y + 2048) << 8); }

    /** Arma la lista de bloques de la pista (rapido, en el hilo principal) y empieza a ponerlos. */
    static void construir(Plugin plugin, World world, int ox, int oy, int oz, Pista p, String nombre,
                          CommandSender aviso, Runnable alTerminar) {
        Obra o = new Obra(plugin, world, nombre);
        enCurso = o;
        int minY = world.getMinHeight(), maxY = world.getMaxHeight() - 1;
        aviso.sendMessage(c("&7Preparando los bloques de la pista &f" + nombre + "&7..."));
        // armar la lista es puro calculo: se hace fuera del hilo principal
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Map<String, Integer> idx = new HashMap<>();
            List<String> nombres = new ArrayList<>();
            Map<Long, Trozo> porChunk = new LinkedHashMap<>();
            p.construir((x, y, z, material) -> {
                int wx = ox + x, wy = oy + y, wz = oz + z;
                if (wy < minY || wy > maxY) return;
                Integer k = idx.get(material);
                if (k == null) {
                    k = nombres.size();
                    nombres.add(material);
                    idx.put(material, k);
                }
                int cx = wx >> 4, cz = wz >> 4;
                long llave = ((long) cx << 32) ^ (cz & 0xffffffffL);
                Trozo t = porChunk.get(llave);
                if (t == null) {
                    t = new Trozo(cx, cz);
                    porChunk.put(llave, t);
                }
                t.add(empacar(wx & 15, wy, wz & 15), k);
            });
            Bukkit.getScheduler().runTask(plugin, () -> {
                for (String m : nombres) o.paleta.add(datos(plugin, m));
                o.trozos.addAll(porChunk.values());
                for (Trozo t : o.trozos) o.total += t.n;
                aviso.sendMessage(c("&aConstruyendo la pista &f" + nombre + "&a: &f" + o.total + "&a bloques en &f" + o.trozos.size()
                        + "&a chunks. &7Se carga de a poco para no dar lag."));
                o.correr(false, aviso, alTerminar);
            });
        });
    }

    private static BlockData datos(Plugin plugin, String material) {
        if (material.equals("AIR")) return Material.AIR.createBlockData();
        try {
            return Bukkit.createBlockData(material.toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Bloque desconocido en la pista: " + material);
            return Material.STONE.createBlockData();
        }
    }

    /** Deshace la ultima pista construida. */
    static boolean deshacer(CommandSender aviso) {
        if (enCurso != null) {
            aviso.sendMessage(c("&cEspera a que termine la construccion en curso."));
            return true;
        }
        Obra o = HISTORIAL.poll();
        if (o == null) return false;
        o.total = 0;
        o.hechos = 0;
        for (Trozo t : o.trozos) o.total += t.nv;
        aviso.sendMessage(c("&eDeshaciendo la pista &f" + o.nombre + "&e (&f" + o.total + "&e bloques)..."));
        o.correr(true, aviso, null);
        return true;
    }

    private void correr(boolean deshacer, CommandSender aviso, Runnable alTerminar) {
        enCurso = this;
        long presupuesto = Math.max(5, plugin.getConfig().getLong("carrera.construir-ms-por-tick", 25)) * 1_000_000L;
        int enVuelo = Math.max(1, plugin.getConfig().getInt("carrera.construir-chunks-a-la-vez", 8));
        ArrayDeque<Trozo> pendientes = new ArrayDeque<>(trozos);
        if (deshacer) {
            List<Trozo> rev = new ArrayList<>(trozos);
            java.util.Collections.reverse(rev);
            pendientes = new ArrayDeque<>(rev);
        }
        final ArrayDeque<Trozo> cola = pendientes;
        final ArrayDeque<Trozo> listos = new ArrayDeque<>();
        final int[] cargando = {0};
        final long[] ultimoAviso = {System.currentTimeMillis()};
        tarea = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            while (cargando[0] < enVuelo && !cola.isEmpty()) {
                Trozo t = cola.poll();
                cargando[0]++;
                world.getChunkAtAsync(t.cx, t.cz, true).whenComplete((ch, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    cargando[0]--;
                    if (ch != null) {
                        ch.addPluginChunkTicket(plugin);
                        listos.add(t);
                    } else {
                        plugin.getLogger().warning("No pude cargar el chunk " + t.cx + "," + t.cz + " de la pista");
                    }
                }));
            }
            long inicio = System.nanoTime();
            while (!listos.isEmpty() && System.nanoTime() - inicio < presupuesto) {
                Trozo t = listos.poll();
                Chunk ch = world.getChunkAt(t.cx, t.cz);
                if (deshacer) {
                    for (int i = t.nv - 1; i >= 0; i--) {
                        int p = t.viejoPos[i];
                        ch.getBlock(p & 15, (p >> 8) - 2048, (p >> 4) & 15).setBlockData(t.viejo[i], false);
                    }
                    hechos += t.nv;
                    t.viejo = null;
                    t.viejoPos = null;
                    t.nv = 0;
                } else {
                    for (int i = 0; i < t.n; i++) {
                        int p = t.pos[i];
                        Block b = ch.getBlock(p & 15, (p >> 8) - 2048, (p >> 4) & 15);
                        BlockData nueva = paleta.get(t.pal[i]);
                        BlockData vieja = b.getBlockData();
                        if (vieja.matches(nueva)) continue;
                        t.guardarViejo(p, vieja);
                        b.setBlockData(nueva, false);
                        cambiados++;
                    }
                    hechos += t.n;
                }
                ch.removePluginChunkTicket(plugin);
            }
            if (System.currentTimeMillis() - ultimoAviso[0] > 5000 && total > 0) {
                ultimoAviso[0] = System.currentTimeMillis();
                aviso.sendMessage(c("&7Pista &f" + nombre + "&7: &f" + (hechos * 100 / total) + "%"));
            }
            if (cola.isEmpty() && listos.isEmpty() && cargando[0] == 0) {
                tarea.cancel();
                enCurso = null;
                if (deshacer) {
                    aviso.sendMessage(c("&aListo, el terreno de la pista &f" + nombre + "&a quedo como estaba."));
                } else {
                    // solo guardamos para deshacer lo que cambio (la lista de bloques nuevos ya no hace falta)
                    for (Trozo t : trozos) {
                        t.pos = null;
                        t.pal = null;
                    }
                    paleta.clear();
                    HISTORIAL.push(this);
                    while (HISTORIAL.size() > 2) HISTORIAL.removeLast();
                    aviso.sendMessage(c("&a¡Pista &f" + nombre + "&a construida! &7(" + cambiados + " bloques cambiados; &f/carrera pista deshacer&7 la quita)"));
                    if (alTerminar != null) alTerminar.run();
                }
            }
        }, 1L, 1L);
    }

    static void cancelarTodo() {
        if (enCurso != null && enCurso.tarea != null) enCurso.tarea.cancel();
        enCurso = null;
    }
}
