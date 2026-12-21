package com.lostworld.constructor;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Pone bloques de a poco (bloques-por-tick) para no congelar el servidor, y guarda lo que habia
 * para poder deshacer.
 */
public final class Paster {

    /** Lista de cambios: posiciones + estado nuevo. */
    public static final class Ops {
        public int[] x = new int[256], y = new int[256], z = new int[256];
        public BlockData[] d = new BlockData[256];
        public int n;

        public void add(int px, int py, int pz, BlockData data) {
            if (n == x.length) {
                int l = n * 2;
                x = Arrays.copyOf(x, l);
                y = Arrays.copyOf(y, l);
                z = Arrays.copyOf(z, l);
                d = Arrays.copyOf(d, l);
            }
            x[n] = px;
            y[n] = py;
            z[n] = pz;
            d[n] = data;
            n++;
        }
    }

    private static final class Job {
        final World world;
        final Ops ops;
        final UUID owner;
        final String label;
        final Runnable done;
        final Ops undo; // null = no guardar (cuando se deshace)
        int i, changed;

        Job(World world, Ops ops, UUID owner, String label, boolean record, Runnable done) {
            this.world = world;
            this.ops = ops;
            this.owner = owner;
            this.label = label;
            this.done = done;
            this.undo = record ? new Ops() : null;
        }
    }

    private record Undo(World world, Ops ops, String label) {}

    private final ConstructorPlugin plugin;
    private final Deque<Job> queue = new ArrayDeque<>();
    private final Map<UUID, Deque<Undo>> undo = new HashMap<>();
    private BukkitTask task;
    private long ticks;

    public Paster(ConstructorPlugin plugin) {
        this.plugin = plugin;
    }

    public int pending() {
        int n = 0;
        for (Job j : queue) n += j.ops.n - j.i;
        return n;
    }

    public void submit(World w, Ops ops, Player owner, String label, Runnable done) {
        queue.add(new Job(w, ops, owner == null ? null : owner.getUniqueId(), label, true, done));
        if (owner != null && queue.size() > 1) Text.info(owner, "En cola: hay otra construccion poniendose.");
        start();
    }

    /** Sin deshacer ni mensajes en el chat (solo la barra de acciones): para construcciones enormes como la ciudad. */
    public void submitQuiet(World w, Ops ops, Player owner, String label, Runnable done) {
        queue.add(new Job(w, ops, owner == null ? null : owner.getUniqueId(), label, false, done));
        start();
    }

    private void start() {
        if (task != null) return;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    private void tick() {
        ticks++;
        int budget = Math.max(100, plugin.getConfig().getInt("bloques-por-tick", 4000));
        long deadline = System.nanoTime() + Math.max(2, plugin.getConfig().getInt("milisegundos-por-tick", 15)) * 1_000_000L;
        while (budget > 0 && !queue.isEmpty() && System.nanoTime() < deadline) {
            Job j = queue.peek();
            while (budget > 0 && j.i < j.ops.n) {
                if ((budget & 63) == 0 && System.nanoTime() >= deadline) break;
                int k = j.i++;
                budget--;
                Block b = j.world.getBlockAt(j.ops.x[k], j.ops.y[k], j.ops.z[k]);
                BlockData now = b.getBlockData();
                BlockData nd = j.ops.d[k];
                if (now.equals(nd)) continue;
                if (j.undo != null) j.undo.add(j.ops.x[k], j.ops.y[k], j.ops.z[k], now);
                b.setBlockData(nd, false);
                j.changed++;
            }
            Player p = j.owner == null ? null : Bukkit.getPlayer(j.owner);
            if (j.i >= j.ops.n) {
                queue.poll();
                if (j.undo != null && j.owner != null && j.undo.n > 0) {
                    Deque<Undo> d = undo.computeIfAbsent(j.owner, k -> new ArrayDeque<>());
                    d.push(new Undo(j.world, j.undo, j.label));
                    int max = Math.max(1, plugin.getConfig().getInt("deshacer-maximo", 5));
                    while (d.size() > max) d.removeLast();
                }
                if (p != null) {
                    p.sendActionBar(Text.mm("<green>" + j.label + ": listo (" + j.changed + " bloques)"));
                    if (j.undo != null) Text.ok(p, j.label + " lista: " + j.changed + " bloques cambiados. <gray>(/forma deshacer)");
                }
                if (j.done != null) {
                    try {
                        j.done.run();
                    } catch (RuntimeException e) {
                        plugin.getLogger().warning("Error al terminar " + j.label + ": " + e);
                    }
                }
            } else if (p != null && ticks % 10 == 0) {
                p.sendActionBar(Text.mm("<yellow>" + j.label + ": " + (j.i * 100L / Math.max(1, j.ops.n)) + "%"));
            }
        }
        if (queue.isEmpty()) {
            task.cancel();
            task = null;
        }
    }

    /** Deshace lo ultimo que puso este jugador. */
    public boolean undo(Player p) {
        Deque<Undo> d = undo.get(p.getUniqueId());
        if (d == null || d.isEmpty()) return false;
        Undo u = d.pop();
        // al reves, para que si un bloque cambio dos veces quede el original
        Ops rev = new Ops();
        for (int k = u.ops.n - 1; k >= 0; k--) rev.add(u.ops.x[k], u.ops.y[k], u.ops.z[k], u.ops.d[k]);
        queue.add(new Job(u.world, rev, p.getUniqueId(), "Deshacer " + u.label, false, null));
        start();
        return true;
    }

    public void stop() {
        // termina lo pendiente de una vez al apagar
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (Job j : queue) {
            while (j.i < j.ops.n) {
                int k = j.i++;
                j.world.getBlockAt(j.ops.x[k], j.ops.y[k], j.ops.z[k]).setBlockData(j.ops.d[k], false);
            }
        }
        queue.clear();
    }
}
