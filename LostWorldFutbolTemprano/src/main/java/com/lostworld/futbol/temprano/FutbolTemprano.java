package com.lostworld.futbol.temprano;

import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Version temprana del futbol: solo existe el balon (un ItemDisplay con fisica propia) y se lleva caminando.
 * Sin patadas, sin jugadas, sin canchas, sin partidos. El jugador lo "arrastra" corriendo con el.
 *
 * Comandos: /balon (lo pone donde estas), /balon quitar (lo borra).
 */
public final class FutbolTemprano extends JavaPlugin {

    private final Ajustes s = new Ajustes();
    private final List<Ball> balls = new ArrayList<>();
    /** Velocidad de cada jugador, calculada con cuanto se movio desde el tick anterior. */
    private final Map<UUID, double[]> prev = new ConcurrentHashMap<>();
    private long now;

    @Override
    public void onEnable() {
        getServer().getScheduler().runTaskTimer(this, this::tick, 1L, 1L);
        getLogger().info("Futbol temprano cargado: usa /balon");
    }

    @Override
    public void onDisable() {
        for (Ball b : balls) b.remove();
        balls.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Solo para jugadores.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("quitar")) {
            for (Ball b : balls) b.remove();
            balls.clear();
            p.sendMessage("Balones borrados.");
            return true;
        }
        Location at = p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(2));
        at.setY(p.getLocation().getY() + s.radius);
        spawn(at);
        p.sendMessage("Balon puesto. Corre con el para llevarlo.");
        return true;
    }

    private Ball spawn(Location center) {
        Ball b = new Ball(center.getWorld(), s.radius, center);
        b.look = BallLook.create(s);
        b.look.spawn(b.bottom());
        float size = (float) (2 * s.radius + 0.1);
        b.hitbox = center.getWorld().spawn(b.bottom(), Interaction.class, i -> {
            i.setPersistent(false);
            i.addScoreboardTag(BallLook.TAG);
            i.setInteractionWidth(size);
            i.setInteractionHeight(size);
            i.setResponsive(false);
        });
        b.look.root().addPassenger(b.hitbox);
        balls.add(b);
        return b;
    }

    private void tick() {
        now++;
        // velocidad de cada jugador
        Map<UUID, double[]> vel = new ConcurrentHashMap<>();
        for (Player p : getServer().getOnlinePlayers()) {
            Location l = p.getLocation();
            double[] old = prev.get(p.getUniqueId());
            double vx = 0, vz = 0;
            if (old != null) {
                double nvx = l.getX() - old[0], nvz = l.getZ() - old[1];
                if (nvx * nvx + nvz * nvz > 4) nvx = nvz = 0; // un teletransporte no es velocidad
                vx = old[2] * 0.3 + nvx * 0.7;
                vz = old[3] * 0.3 + nvz * 0.7;
            }
            vel.put(p.getUniqueId(), new double[]{l.getX(), l.getZ(), vx, vz});
        }
        prev.clear();
        prev.putAll(vel);

        balls.removeIf(b -> {
            if (!b.valid()) {
                b.remove();
                return true;
            }
            tickBall(b);
            return false;
        });
    }

    private void tickBall(Ball b) {
        // 1) quien lo controla: el jugador mas cercano a los pies, si el balon no va muy rapido contra el
        Player best = null;
        double bestScore = Double.MAX_VALUE;
        for (Player p : b.world.getPlayers()) {
            double[] v = prev.get(p.getUniqueId());
            if (v == null) continue;
            double low = (b.y - b.r) - p.getLocation().getY();
            if (low < -0.5 || low > 0.75) continue;
            double dx = b.x - v[0], dz = b.z - v[1];
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d > s.controlRange) continue;
            boolean holding = p.getUniqueId().equals(b.holder);
            double rvx = b.vx - v[2], rvz = b.vz - v[3];
            if (!holding && Math.sqrt(rvx * rvx + rvz * rvz) > s.controlSpeed) continue;
            double score = d - (holding ? 0.35 : 0);
            if (score < bestScore) {
                bestScore = score;
                best = p;
            }
        }
        UUID id = best == null ? null : best.getUniqueId();
        if (!java.util.Objects.equals(b.holder, id)) {
            if (id != null) b.world.playSound(b.center(), Sound.BLOCK_WOOL_HIT, 0.5f, 1.4f);
            b.holder = id;
        }

        // 2) regate: el balon va un poco por delante del pie, hacia donde corres
        if (best != null) {
            double[] v = prev.get(id);
            double hs = Math.sqrt(v[2] * v[2] + v[3] * v[3]);
            double dirx, dirz;
            if (hs > 0.04) {
                dirx = v[2] / hs;
                dirz = v[3] / hs;
            } else {
                double yr = Math.toRadians(best.getLocation().getYaw());
                dirx = -Math.sin(yr);
                dirz = Math.cos(yr);
            }
            double tx = v[0] + dirx * s.dribbleDist, tz = v[1] + dirz * s.dribbleDist;
            b.vx = v[2] + (tx - b.x) * s.dribbleSpring;
            b.vz = v[3] + (tz - b.z) * s.dribbleSpring;
        }

        // 3) fisica y dibujo
        b.physics(s);
        b.draw(now);
    }
}
