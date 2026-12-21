package com.lostworld.ww2.game;

import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.model.ModelRender;
import com.lostworld.ww2.vehicle.VehicleDef;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * El barco esta quieto y lo que se mueve es el paisaje: islotes y rocas (vehiculos tipo decorado) pasan al costado
 * hacia atras y, al salir por detras, vuelven a aparecer adelante en otro lugar. Mas la estela de espuma a los lados.
 * Los modelos se mueven cada 5 ticks con interpolacion de 5 ticks: se ve suave y casi no gasta.
 */
final class Scenery {
    private static final int STEP = 5;

    private final class Item {
        VehicleDef def;
        ModelRender render;
        double along, side;
        float spin;

        void place(boolean fresh) {
            if (fresh) {
                def = pick();
                side = (rnd.nextBoolean() ? 1 : -1) * (dc.sideMin + rnd.nextDouble() * Math.max(0, dc.sideMax - dc.sideMin));
                spin = rnd.nextFloat() * 360f;
                if (render != null) render.remove();
                render = def == null ? null : new ModelRender(def.model("modelo"), STEP);
            }
            if (render == null) return;
            Location at = point(along, side);
            Matrix4f xf = new Matrix4f().rotateY((float) Math.toRadians(-spin));
            if (fresh || !render.valid()) {
                render.remove();
                if (world.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) render.spawn(at, xf, (float) plugin.rules().viewRange);
            } else {
                render.update(at, xf);
            }
        }
    }

    private final WW2Plugin plugin;
    private final GameDef.Decor dc;
    private final World world;
    private final double cx, cz;
    private final double fx, fz, rx, rz;
    private final BoundingBox ship;
    private final List<Item> items = new ArrayList<>();
    private final ThreadLocalRandom rnd = ThreadLocalRandom.current();
    private long tick;

    Scenery(WW2Plugin plugin, GameDef.Decor dc, World world, BoundingBox ship) {
        this.plugin = plugin;
        this.dc = dc;
        this.world = world;
        this.ship = ship;
        this.cx = ship.getCenterX();
        this.cz = ship.getCenterZ();
        double yr = Math.toRadians(dc.heading == null ? 0 : dc.heading);
        this.fx = -Math.sin(yr);
        this.fz = Math.cos(yr);
        this.rx = -fz;
        this.rz = fx;
    }

    private VehicleDef pick() {
        List<VehicleDef> ok = new ArrayList<>();
        for (String n : dc.models) {
            VehicleDef d = plugin.defs().get(n);
            if (d != null && d.has("modelo")) ok.add(d);
        }
        return ok.isEmpty() ? null : ok.get(rnd.nextInt(ok.size()));
    }

    private Location point(double along, double side) {
        return new Location(world, cx + fx * along + rx * side, dc.waterY, cz + fz * along + rz * side);
    }

    void start() {
        if (dc.heading == null) return;
        int n = dc.models.isEmpty() ? 0 : Math.max(0, dc.count);
        for (int k = 0; k < n; k++) {
            Item it = new Item();
            it.along = dc.length / 2 - k * (dc.length / Math.max(1, n)) - rnd.nextDouble() * 10;
            it.place(true);
            items.add(it);
        }
    }

    void tick() {
        if (dc.heading == null) return;
        tick++;
        if (dc.wake && tick % 2 == 0) wake();
        if (tick % STEP != 0) return;
        for (Item it : items) {
            it.along -= dc.speed * STEP;
            if (it.along < -dc.length / 2) {
                it.along += dc.length;
                it.place(true);
            } else {
                it.place(false);
            }
        }
    }

    /** Espuma a los costados y en la proa, corriendo hacia atras. */
    private void wake() {
        double halfLen = 0, halfWide = 0;
        double[][] corners = {{ship.getMinX(), ship.getMinZ()}, {ship.getMaxX(), ship.getMinZ()}, {ship.getMinX(), ship.getMaxZ()}, {ship.getMaxX(), ship.getMaxZ()}};
        for (double[] c : corners) {
            double dx = c[0] - cx, dz = c[1] - cz;
            halfLen = Math.max(halfLen, Math.abs(dx * fx + dz * fz));
            halfWide = Math.max(halfWide, Math.abs(dx * rx + dz * rz));
        }
        double y = dc.waterY + 0.1;
        Vector back = new Vector(-fx, 0, -fz);
        for (int k = 0; k < 4; k++) {
            double along = -halfLen + rnd.nextDouble() * halfLen * 2;
            double side = (rnd.nextBoolean() ? 1 : -1) * (halfWide + 0.8 + rnd.nextDouble());
            Location l = new Location(world, cx + fx * along + rx * side, y, cz + fz * along + rz * side);
            world.spawnParticle(Particle.CLOUD, l, 0, back.getX(), 0.02, back.getZ(), 0.25 + dc.speed);
        }
        Location bow = new Location(world, cx + fx * (halfLen + 0.8), y, cz + fz * (halfLen + 0.8));
        world.spawnParticle(Particle.SPLASH, bow, 10, halfWide * 0.4, 0.1, halfWide * 0.4, 0);
        Location stern = new Location(world, cx - fx * (halfLen + 1.5), y, cz - fz * (halfLen + 1.5));
        world.spawnParticle(Particle.BUBBLE_POP, stern, 6, halfWide * 0.5, 0.05, halfWide * 0.5, 0.02);
    }

    void remove() {
        for (Item it : items) if (it.render != null) it.render.remove();
        items.clear();
    }
}
