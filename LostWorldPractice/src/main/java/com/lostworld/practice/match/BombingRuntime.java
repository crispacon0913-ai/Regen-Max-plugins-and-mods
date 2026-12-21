package com.lostworld.practice.match;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.event.EventDef;
import com.lostworld.practice.util.LocRef;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Bombardeo de un evento: cada 17-30 s (configurable) caen bombas en los puntos marcados. No rompen bloques. */
public class BombingRuntime {

    private static final long WARNING_TICKS = 20L;

    private final PracticePlugin plugin;
    private final Match match;
    private final EventDef def;
    private final LandingRuntime landing;
    private final List<BukkitTask> tasks = new ArrayList<>();
    private BukkitTask next;
    private boolean stopped = false;

    BombingRuntime(PracticePlugin plugin, Match match, EventDef def, LandingRuntime landing) {
        this.plugin = plugin;
        this.match = match;
        this.def = def;
        this.landing = landing;
    }

    void start() {
        if (def.bombPoints.isEmpty()) return;
        schedule();
    }

    void stop() {
        stopped = true;
        if (next != null) next.cancel();
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
    }

    private void schedule() {
        if (stopped) return;
        int min = Math.max(1, def.bombMinSeconds);
        int max = Math.max(min, def.bombMaxSeconds);
        long delay = ThreadLocalRandom.current().nextLong(min, max + 1L) * 20L;
        next = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                if (!stopped && match.state() == Match.State.ACTIVE) wave();
            } catch (Throwable t) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "Error en el bombardeo del evento '" + def.id + "'", t);
            }
            schedule();
        }, delay);
    }

    private void wave() {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        tasks.removeIf(t -> t.isCancelled() || !Bukkit.getScheduler().isQueued(t.getTaskId()));
        for (int i = 0; i < Math.max(1, def.bombCount); i++) {
            LocRef ref = def.bombPoints.get(rnd.nextInt(def.bombPoints.size()));
            Location base = ref.toLocation();
            if (base == null) continue;
            double ang = rnd.nextDouble(Math.PI * 2);
            double dist = Math.sqrt(rnd.nextDouble()) * def.bombSpread;
            Location at = base.clone().add(Math.cos(ang) * dist, 0.2, Math.sin(ang) * dist);
            // aviso: humo y mecha un segundo antes
            at.getWorld().spawnParticle(Particle.LARGE_SMOKE, at, 25, 0.6, 0.2, 0.6, 0.02);
            at.getWorld().playSound(at, Sound.ENTITY_TNT_PRIMED, 1.2f, 1f);
            tasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> explode(at), WARNING_TICKS + rnd.nextInt(6)));
        }
    }

    private void explode(Location at) {
        if (stopped || match.state() != Match.State.ACTIVE) return;
        at.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, at, 1);
        at.getWorld().spawnParticle(Particle.LARGE_SMOKE, at, 30, 1.0, 0.5, 1.0, 0.05);
        at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 4f, 0.9f + ThreadLocalRandom.current().nextFloat() * 0.2f);
        double radius = Math.max(1.0, def.bombRadius);
        double maxDamage = Math.max(0.0, def.bombHearts) * 2.0;
        for (Player p : match.recipients()) {
            if (!match.isCombatant(p.getUniqueId()) || match.isProtected(p.getUniqueId())) continue;
            if (landing != null && landing.isSeated(p.getUniqueId())) continue;
            if (!p.getWorld().equals(at.getWorld())) continue;
            double d = p.getLocation().distance(at);
            if (d > radius) continue;
            double dmg = maxDamage * (1.0 - d / radius);
            Vector push = p.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (push.lengthSquared() > 0.0001) push.normalize().multiply(0.6 * (1.0 - d / radius));
            push.setY(0.35);
            p.setVelocity(p.getVelocity().add(push));
            if (dmg >= 0.5) p.damage(dmg);
        }
    }
}
