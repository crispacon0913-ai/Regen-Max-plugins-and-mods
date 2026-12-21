package com.lostworld.ww2.vehicle.kinds;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.vehicle.Vehicle;
import com.lostworld.ww2.vehicle.VehicleDef;
import com.lostworld.ww2.vehicle.VehicleManager;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.joml.Vector3f;

import java.util.List;

/**
 * Lancha de abordaje: flota en el agua, W/S adelante y atras, A/D gira. No sube a tierra: al tocar la playa
 * o el casco de un barco queda encallada, y quien se baja con shift sube arriba (a la arena o a la cubierta)
 * si hay donde pararse cerca. Todos van al descubierto: les pegan las balas y usan sus propias cosas.
 */
public final class BoatVehicle extends Vehicle {
    /** Encallada: algo solido adelante (playa, casco de un barco). */
    public boolean aground;
    private boolean floating;
    /** Hasta cuantos bloques arriba se puede subir al bajarse (lancha.abordaje-altura). */
    private int climb = 12;

    public BoatVehicle(int id, VehicleDef def, Location at, String team, boolean test, String setName, int slot) {
        super(id, def, at, team, test, setName, slot, 0);
        addSeat("conductor", Role.DRIVER, def.driverSeat(), null, 0);
        int n = 1;
        for (Vector3f p : def.passengerSeats()) addSeat("pasajero " + n++, Role.PASSENGER, p, null, 0);
    }

    @Override
    public double baseHealth(Rules r) {
        return r.boat.health();
    }

    @Override
    public String canBoard() {
        return Math.abs(speed) > 0.25 ? "Espera a que la lancha frene." : null;
    }

    @Override
    public boolean shields(SeatSlot s) {
        return false;
    }

    @Override
    public boolean exposesOccupants() {
        return true;
    }

    @Override
    public boolean takesInventory(SeatSlot s) {
        return false;
    }

    @Override
    public boolean killsOccupants() {
        return false;
    }

    /** Superficie del agua en esa columna cerca de la altura dada, o NaN si no hay agua. */
    private double surface(double px, double pz, double nearY) {
        int bx = (int) Math.floor(px), bz = (int) Math.floor(pz), top = (int) Math.floor(nearY) + 2;
        for (int yy = top; yy >= top - 5; yy--) {
            Block b = world.getBlockAt(bx, yy, bz);
            if (isWater(b) && !isWater(world.getBlockAt(bx, yy + 1, bz))) return yy + 0.9;
        }
        return Double.NaN;
    }

    @Override
    public Outcome tick(Rules r, Player driver, long tick) {
        Rules.Boat b = r.boat;
        climb = (int) Math.round(b.boardHeight());
        boolean fwd = false, back = false, left = false, right = false;
        if (driver != null) {
            var in = driver.getCurrentInput();
            fwd = in.isForward();
            back = in.isBackward();
            left = in.isLeft();
            right = in.isRight();
        }
        if (fwd) speed = Math.min(b.maxSpeed(), speed + b.accel());
        else if (back) speed = Math.max(-b.reverse(), speed - b.accel());
        else speed = speed > 0 ? Math.max(0, speed - b.brake() * 0.5) : Math.min(0, speed + b.brake() * 0.5);
        if (!floating && !back) speed = Math.min(speed, 0); // en tierra solo puede volver hacia atras

        // gira mas cuanto mas rapido va (quieta casi no gira), como un bote de verdad
        double grip = Math.max(0.25, Math.min(1, Math.abs(speed) / Math.max(0.01, b.maxSpeed() * 0.3)));
        double dir = speed < -1e-3 ? -1 : 1;
        float dy = 0;
        if (left) dy -= (float) (b.turn() * grip * dir);
        if (right) dy += (float) (b.turn() * grip * dir);
        yaw = (float) wrap(yaw + dy);

        double yr = Math.toRadians(yaw);
        double fx = -Math.sin(yr), fz = Math.cos(yr);
        float minY = def.bounds.lowY();
        double bottom = y + minY;
        double nx = x + fx * speed, nz = z + fz * speed;
        if (!areaLoaded(nx, nz)) {
            speed = 0;
            return Outcome.OK;
        }

        // adelante (o atras en reversa): agua libre o algo solido
        aground = false;
        if (Math.abs(speed) > 1e-3) {
            double reach = speed > 0 ? Math.max(0.6, def.bounds.maxZ) : Math.min(-0.6, def.bounds.minZ);
            double half = Math.max(0.3, (def.bounds.maxX - def.bounds.minX) / 2 - 0.2);
            double lx = Math.cos(yr), lz = Math.sin(yr);
            for (double s : new double[]{-half, 0, half}) {
                double px = nx + fx * reach + lx * s, pz = nz + fz * reach + lz * s;
                double hull = bottom + 0.7;
                Block at = block(px, hull, pz);
                boolean solid = inside(at, px, hull, pz) || (!isWater(at) && !at.isPassable());
                boolean shore = Double.isNaN(surface(px, pz, bottom + 0.5)) && !block(px, bottom + 0.2, pz).isPassable();
                if (solid || (floating && shore)) aground = true;
            }
            if (aground) {
                speed = 0;
                nx = x;
                nz = z;
            }
        }
        vx = nx - x;
        vz = nz - z;

        double water = surface(nx, nz, bottom + 0.5);
        double ny;
        if (!Double.isNaN(water)) {
            floating = true;
            grounded = true;
            double target = water - b.draft() - minY;
            ny = y + clamp(target - y, -0.15, 0.15);
            vy = 0;
        } else {
            floating = false;
            // en tierra o en el aire: cae hasta apoyarse
            Block under = block(nx, bottom - 0.05, nz);
            if (inside(under, nx, bottom - 0.05, nz) || !under.isPassable()) {
                grounded = true;
                vy = 0;
                ny = y;
            } else {
                grounded = false;
                vy = Math.max(vy - 0.08, -1.5);
                ny = y + vy;
                Block land = block(nx, ny + minY, nz);
                if (!land.isPassable()) {
                    ny = land.getBoundingBox().getMaxY() - minY;
                    vy = 0;
                    grounded = true;
                }
            }
        }
        if (ny + minY < world.getMinHeight() - 5) return Outcome.WATER;

        // se mece en el agua y levanta la proa al andar (solo se ve, no cambia la fisica)
        if (floating && (!empty() || Math.abs(speed) > 1e-3)) {
            pitch = (float) (Math.sin(life * 0.09) * 1.6 - Math.max(0, speed) * 9);
            roll = (float) (Math.sin(life * 0.06) * 2.2 + dy * 2.5);
        } else if (!floating) {
            pitch *= 0.8f;
            roll *= 0.8f;
        }
        if (floating && Math.abs(speed) > 0.05 && life % 2 == 0) {
            double sternZ = def.bounds.minZ;
            Location stern = new Location(world, nx + fx * sternZ, water, nz + fz * sternZ);
            world.spawnParticle(Particle.SPLASH, stern, 8, 0.4, 0.05, 0.4, 0);
            world.spawnParticle(Particle.BUBBLE_POP, stern, 3, 0.3, 0.05, 0.3, 0.02);
        }

        x = nx;
        y = ny;
        z = nz;
        return Outcome.OK;
    }

    /**
     * Al bajarse con la lancha encallada (o pegada a algo): busca donde pararse adelante o a los costados,
     * hasta abordaje-altura bloques mas arriba (la cubierta de un barco, la arena de la playa).
     */
    @Override
    public Location exitPoint(SeatSlot s) {
        double yr = Math.toRadians(yaw);
        double fx = -Math.sin(yr), fz = Math.cos(yr), lx = Math.cos(yr), lz = Math.sin(yr);
        double bottom = y + def.bounds.lowY();
        double half = Math.max(0.5, (def.bounds.maxX - def.bounds.minX) / 2);
        double nose = Math.max(0.6, def.bounds.maxZ);
        double[][] dirs = {{fx, fz, nose}, {lx, lz, half}, {-lx, -lz, half}};
        for (double[] d : dirs) {
            for (int k = 1; k <= 3; k++) {
                double px = x + d[0] * (d[2] + k), pz = z + d[1] * (d[2] + k);
                Location spot = standable(px, pz, (int) Math.floor(bottom), climb);
                if (spot != null) {
                    spot.setYaw((float) Math.toDegrees(Math.atan2(-d[0], d[1])));
                    return spot;
                }
            }
        }
        return null;
    }

    /** El primer lugar de esa columna (de abajo hacia arriba) con piso solido y dos bloques libres, fuera del agua. */
    private Location standable(double px, double pz, int from, int climb) {
        int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
        for (int yy = from; yy <= from + climb; yy++) {
            Block floor = world.getBlockAt(bx, yy, bz);
            Block feet = world.getBlockAt(bx, yy + 1, bz), head = world.getBlockAt(bx, yy + 2, bz);
            if (floor.isPassable() || isWater(floor)) continue;
            if (!feet.isPassable() || !head.isPassable() || isWater(feet)) continue;
            return new Location(world, bx + 0.5, yy + 1, bz + 0.5);
        }
        return null;
    }

    // ------------------------------------------------------------------ armas, bajarse y textos

    @Override
    public List<Tool> tools(SeatSlot s, Rules r) {
        return List.of();
    }

    @Override
    public void fire(VehicleManager m, Player p, SeatSlot s, String tool, Rules r) {
    }

    @Override
    public Exit exit(SeatSlot s, Rules r) {
        return Exit.SIDE;
    }

    @Override
    public String help(SeatSlot s, Rules r) {
        if (s.role == Role.DRIVER) {
            return "<gold>Conductor de la lancha.</gold> <gray><white>W/S</white> adelante y atras, <white>A/D</white> gira. "
                    + "Llega hasta la playa o pegate al casco de un barco: con <white>Shift</white> todos suben arriba si hay donde pararse.</gray>";
        }
        return "<gold>Pasajero.</gold> <gray>Puedes usar tus cosas. <white>Shift</white> para bajarte (con la lancha encallada subes a la cubierta o a la playa).</gray>";
    }

    @Override
    public String hud(SeatSlot s, Rules r, long tick, long reload) {
        String hp = "<red>❤ " + (int) Math.ceil(health) + "</red>";
        String state = aground ? " <dark_gray>|</dark_gray> <yellow>Encallada: Shift para abordar</yellow>"
                : !floating ? " <dark_gray>|</dark_gray> <gray>En tierra</gray>" : "";
        if (s.role != Role.DRIVER) return hp + state;
        return "<white>" + Math.round(Math.abs(speed) * 72) + " km/h</white> <dark_gray>|</dark_gray> " + hp + state;
    }
}
