package com.lostworld.ww2.vehicle.kinds;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.vehicle.Vehicle;
import com.lostworld.ww2.vehicle.VehicleDef;
import com.lostworld.ww2.vehicle.VehicleManager;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Tanque: anda por el suelo (sube escalones de un bloque y cae si no hay piso).
 * W/S avanza y retrocede, A/D gira el casco, la camara apunta la torreta y el canon.
 */
public final class TankVehicle extends Vehicle {
    /** Giro de la torreta respecto al casco y elevacion del canon (grados, positivo = arriba). */
    public float turretYaw, gunElev;
    private final Vector3f axis, pivot;

    public TankVehicle(int id, VehicleDef def, Location at, String team, boolean test, String setName, int slot) {
        super(id, def, at, team, test, setName, slot, 0);
        addSeat("conductor", Role.DRIVER, def.driverSeat(), null, 0);
        int n = 1;
        for (Vector3f p : def.passengerSeats()) addSeat("pasajero " + n++, Role.PASSENGER, p, null, 0);
        axis = def.yawAxis();
        pivot = def.pitchPivot();
    }

    @Override
    public double baseHealth(Rules r) {
        return r.tank.health();
    }

    @Override
    public double bulletFactor(Rules r) {
        return r.tank.bulletFactor();
    }

    @Override
    public String canBoard() {
        return Math.abs(speed) > 0.2 ? "Espera a que el tanque frene." : null;
    }

    @Override
    protected Matrix4f partLocal(String role) {
        Matrix4f turret = new Matrix4f().translate(axis.x, 0, axis.z).rotateY((float) Math.toRadians(-turretYaw)).translate(-axis.x, 0, -axis.z);
        return switch (role) {
            case "torreta" -> turret;
            case "canon" -> turret.translate(pivot).rotateX((float) Math.toRadians(-gunElev)).translate(-pivot.x, -pivot.y, -pivot.z);
            default -> new Matrix4f();
        };
    }

    @Override
    protected float partYaw(String role) {
        return role.equals("torreta") || role.equals("canon") ? turretYaw : 0;
    }

    @Override
    public Outcome tick(Rules r, Player driver, long tick) {
        Rules.Tank t = r.tank;
        boolean fwd = false, back = false, left = false, right = false;
        if (driver != null) {
            var in = driver.getCurrentInput();
            fwd = in.isForward();
            back = in.isBackward();
            left = in.isLeft();
            right = in.isRight();
            // la camara apunta la torreta y el canon
            Location l = driver.getLocation();
            double rel = wrap(l.getYaw() - yaw);
            turretYaw = (float) wrap(turretYaw + clamp(wrap(rel - turretYaw), -t.turretTurn(), t.turretTurn()));
            double elev = clamp(-l.getPitch(), t.minElev(), t.maxElev());
            gunElev += (float) clamp(elev - gunElev, -t.turretTurn(), t.turretTurn());
        }
        if (fwd) speed = Math.min(t.maxSpeed(), speed + t.accel());
        else if (back) speed = Math.max(-t.reverse(), speed - t.accel());
        else speed = speed > 0 ? Math.max(0, speed - t.brake()) : Math.min(0, speed + t.brake());
        double turn = t.turn();
        if (left) yaw = (float) wrap(yaw - turn);
        if (right) yaw = (float) wrap(yaw + turn);

        double yr = Math.toRadians(yaw);
        double fx = -Math.sin(yr), fz = Math.cos(yr);
        float minY = def.bounds.lowY();
        double bottom = y + minY;
        double nx = x + fx * speed, nz = z + fz * speed;
        if (!areaLoaded(nx, nz)) {
            speed = 0;
            return Outcome.OK;
        }
        // obstaculo adelante (o atras si va en reversa): sube hasta "escalon" bloques
        if (Math.abs(speed) > 1e-3) {
            double reach = speed > 0 ? Math.max(0.6, def.bounds.maxZ) : Math.min(-0.6, def.bounds.minZ);
            double half = Math.max(0.3, (def.bounds.maxX - def.bounds.minX) / 2 - 0.2);
            double lx = Math.cos(yr), lz = Math.sin(yr);
            boolean blocked = false;
            for (double s : new double[]{-half, 0, half}) {
                double px = nx + fx * reach + lx * s, pz = nz + fz * reach + lz * s;
                Double top = ground(px, bottom + t.step() + 0.5, pz, 2.5);
                if (top != null && top > bottom + t.step() + 0.01) blocked = true;
                // algo solido a la altura del casco
                Block mid = block(px, bottom + t.step() + 1.2, pz);
                if (inside(mid, px, bottom + t.step() + 1.2, pz)) blocked = true;
            }
            if (blocked) {
                speed = 0;
                nx = x;
                nz = z;
            }
        }
        vx = nx - x;
        vz = nz - z;

        // piso bajo el centro: sube escalones suave, cae si no hay
        Double top = ground(nx, bottom + t.step() + 0.1, nz, 3);
        double ny;
        if (top != null && top > bottom + t.step() + 0.05) top = bottom; // metido en algo alto: no trepa
        if (top != null && top >= bottom - 0.05) {
            ny = y + Math.min(top - bottom, 0.35);
            vy = 0;
            grounded = true;
        } else {
            vy = Math.max(vy - 0.08, -1.5);
            double fall = vy;
            if (top != null) fall = Math.max(fall, top - bottom);
            ny = y + fall;
            grounded = top != null && ny + minY <= top + 1e-3;
            if (grounded) vy = 0;
        }
        if (ny + minY < world.getMinHeight() - 5) return Outcome.WATER;

        // inclinacion segun el terreno de adelante y de atras
        double len = Math.max(1, def.bounds.length() / 2);
        Double front = ground(nx + fx * len, ny + minY + t.step() + 0.1, nz + fz * len, 3);
        Double rear = ground(nx - fx * len, ny + minY + t.step() + 0.1, nz - fz * len, 3);
        double targetPitch = 0;
        if (front != null && rear != null) targetPitch = -Math.toDegrees(Math.atan2(front - rear, len * 2));
        pitch += (float) ((clamp(targetPitch, -30, 30) - pitch) * 0.2);

        // en el agua anda lento
        if (isWater(block(nx, ny + minY + 0.5, nz))) speed *= 0.85;
        x = nx;
        y = ny;
        z = nz;
        return Outcome.OK;
    }

    /**
     * Altura de lo primero solido bajando desde (px, desde, pz), buscando hasta "depth" bloques; null = no hay.
     * Si lo primero solido sobresale por encima de "desde", devuelve su tope igual (es una pared).
     */
    private Double ground(double px, double from, double pz, double depth) {
        int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
        for (int by = (int) Math.floor(from); by >= Math.floor(from - depth); by--) {
            Block b = world.getBlockAt(bx, by, bz);
            if (b.isPassable()) continue;
            return b.getBoundingBox().getMaxY();
        }
        return null;
    }

    // ------------------------------------------------------------------ armas

    public Location muzzleLocation() {
        return worldPoint(def.muzzle(), def.has("canon") ? "canon" : "torreta");
    }

    public Vector aimDirection() {
        Vector3f d = partWorld(def.has("canon") ? "canon" : "torreta").transformDirection(new Vector3f(0, 0, 1));
        return new Vector(d.x, d.y, d.z).normalize();
    }

    @Override
    public List<Tool> tools(SeatSlot s, Rules r) {
        List<Tool> out = new ArrayList<>();
        if (s.role != Role.DRIVER) return out;
        if (r.tank.shell().active()) out.add(new Tool("tank-shell", "FIRE_CHARGE", "<red>Cañon</red>", 1));
        if (r.tank.mg().active()) out.add(new Tool("tank-mg", r.gunItem, "<gold>Ametralladora</gold>", 1));
        return out;
    }

    @Override
    public void fire(VehicleManager m, Player p, SeatSlot s, String tool, Rules r) {
        if (s.role != Role.DRIVER || !m.ready(p, tool)) return;
        Rules.Tank t = r.tank;
        switch (tool) {
            case "tank-shell" -> {
                if (!t.shell().active()) return;
                m.shell(p, this, muzzleLocation(), aimDirection());
                m.cooldown(p, tool, t.shell().cooldown());
            }
            case "tank-mg" -> {
                if (!t.mg().active()) return;
                m.gun(p, this, t.mg(), muzzleLocation().toVector(), aimDirection(), false);
                m.cooldown(p, tool, t.mg().cooldown());
            }
            default -> {
            }
        }
    }

    @Override
    public Exit exit(SeatSlot s, Rules r) {
        return Math.abs(speed) < 0.15 ? Exit.SIDE : Exit.DENIED;
    }

    @Override
    public String exitDenied(SeatSlot s) {
        return "Frena para bajar.";
    }

    @Override
    public String help(SeatSlot s, Rules r) {
        if (s.role == Role.DRIVER) {
            return "<gold>Tanque.</gold> <gray><white>W/S</white> avanza y retrocede, <white>A/D</white> gira. La camara apunta la torreta. "
                    + "Clic derecho dispara (<white>1</white> cañon, <white>2</white> ametralladora). <white>Shift</white> baja con el tanque quieto.</gray>";
        }
        return "<gold>Pasajero del tanque.</gold> <gray><white>Shift</white> baja con el tanque quieto.</gray>";
    }

    @Override
    public String hud(SeatSlot s, Rules r, long tick, long reload) {
        String hp = "<red>❤ " + (int) Math.ceil(health) + "</red>";
        if (s.role != Role.DRIVER) return hp;
        String gun = reload > 0 ? "<gray>Cañon " + (reload / 20 + 1) + " s</gray>" : "<green>Cañon listo</green>";
        return "<white>" + Math.round(Math.abs(speed) * 72) + " km/h</white> <dark_gray>|</dark_gray> " + hp + " <dark_gray>|</dark_gray> " + gun;
    }
}
