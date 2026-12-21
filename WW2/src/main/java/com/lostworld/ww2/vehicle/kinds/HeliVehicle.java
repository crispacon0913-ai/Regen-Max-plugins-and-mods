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
 * Helicoptero: gira hacia donde mira el piloto, W/S adelante y atras, A/D de costado,
 * espacio sube y control (correr) baja. Sin piloto el rotor se frena y cae despacio.
 */
public final class HeliVehicle extends Vehicle {
    /** 0 = rotor quieto, 1 = a toda potencia. */
    public double rotor;
    double hvx, hvz;
    float rotorAngle, tailAngle;
    private final Vector3f rotorCenter, tailCenter;

    public HeliVehicle(int id, VehicleDef def, Location at, String team, boolean test, String setName, int slot) {
        super(id, def, at, team, test, setName, slot, 0);
        addSeat("piloto", Role.DRIVER, def.driverSeat(), null, 0);
        int n = 1;
        for (Vector3f p : def.passengerSeats()) addSeat("pasajero " + n++, Role.PASSENGER, p, null, 0);
        rotorCenter = def.spinCenter("rotor", "rotor-eje");
        tailCenter = def.spinCenter("cola", "cola-eje");
    }

    @Override
    public double baseHealth(Rules r) {
        return r.heli.health();
    }

    @Override
    public boolean airborne() {
        return !grounded;
    }

    @Override
    public String canBoard() {
        return grounded ? null : "Solo puedes subir con el helicoptero en tierra.";
    }

    @Override
    public boolean shields(SeatSlot s) {
        return s.role == Role.DRIVER;
    }

    @Override
    public boolean exposesOccupants() {
        return true;
    }

    @Override
    public boolean resting() {
        return rotor <= 0 && super.resting();
    }

    @Override
    public void stopAfterCrash() {
        super.stopAfterCrash();
        hvx = hvz = 0;
    }

    @Override
    protected Matrix4f partLocal(String role) {
        return switch (role) {
            case "rotor" -> new Matrix4f().translate(rotorCenter).rotateY((float) Math.toRadians(rotorAngle))
                    .translate(-rotorCenter.x, -rotorCenter.y, -rotorCenter.z);
            case "cola" -> new Matrix4f().translate(tailCenter).rotateX((float) Math.toRadians(tailAngle))
                    .translate(-tailCenter.x, -tailCenter.y, -tailCenter.z);
            default -> new Matrix4f();
        };
    }

    @Override
    public Outcome tick(Rules r, Player pilot, long tick) {
        Rules.Heli h = r.heli;
        boolean flying = pilot != null || drone;
        rotor = flying ? Math.min(1, rotor + 1.0 / h.spool()) : Math.max(0, rotor - 0.5 / h.spool());
        rotorAngle = (float) ((rotorAngle + rotor * 38) % 360);
        tailAngle = (float) ((tailAngle + rotor * 52) % 360);

        float targetYaw = yaw;
        double fwd = 0, side = 0, up = 0;
        if (pilot != null) {
            targetYaw = pilot.getLocation().getYaw();
            var in = pilot.getCurrentInput();
            fwd = in.isForward() ? 1 : in.isBackward() ? -0.5 : 0;
            side = in.isLeft() ? 1 : in.isRight() ? -1 : 0;
            up = in.isJump() ? 1 : in.isSprint() ? -1 : 0;
        } else if (ai != null) {
            targetYaw = ai.yaw;
            fwd = ai.fwd;
            side = ai.side;
            up = ai.up;
        } else if (drone) {
            targetYaw = yaw + 1.5f;
            fwd = 0.6;
            double alt = altitudeOverGround();
            up = alt < 22 ? 1 : alt > 32 ? -0.6 : 0;
        }
        boolean powered = flying && rotor >= 0.8;

        if (powered && (!grounded || up > 0 || fwd != 0 || side != 0)) {
            yaw = (float) wrap(yaw + clamp(wrap(targetYaw - yaw), -h.turn(), h.turn()));
        }

        double yr = Math.toRadians(yaw);
        double fx = -Math.sin(yr), fz = Math.cos(yr);   // adelante
        double lx = Math.cos(yr), lz = Math.sin(yr);    // izquierda
        if (powered) {
            double tvx = (fx * fwd + lx * side * 0.6) * (h.maxSpeed() * def.speedFactor);
            double tvz = (fz * fwd + lz * side * 0.6) * (h.maxSpeed() * def.speedFactor);
            if (grounded && up <= 0) tvx = tvz = 0;
            hvx += clamp(tvx - hvx, -h.accel(), h.accel());
            hvz += clamp(tvz - hvz, -h.accel(), h.accel());
            vy += clamp(up * h.climb() - vy, -0.04, 0.04);
            if (y >= h.maxAltitude()) vy = Math.min(vy, 0);
        } else {
            hvx *= 0.97;
            hvz *= 0.97;
            double maxFall = h.fallSpeed() + (1 - rotor) * 0.6;
            vy = Math.max(vy - 0.04, -maxFall);
        }
        if (grounded && vy <= 0) {
            vy = 0;
            hvx *= 0.5;
            hvz *= 0.5;
        }
        speed = Math.sqrt(hvx * hvx + hvz * hvz);
        vx = hvx;
        vz = hvz;

        // inclinacion visual: nariz abajo al ir hacia adelante, de costado al ir de lado
        double fComp = (hvx * fx + hvz * fz) / (h.maxSpeed() * def.speedFactor);
        double sComp = (hvx * lx + hvz * lz) / (h.maxSpeed() * def.speedFactor);
        pitch += (float) ((clamp(fComp, -1, 1) * h.tilt() - pitch) * 0.15);
        roll += (float) ((clamp(-sComp, -1, 1) * h.tilt() - roll) * 0.15);
        if (grounded) {
            pitch *= 0.5f;
            roll *= 0.5f;
        }

        double nx = x + hvx, ny = y + vy, nz = z + hvz;
        if (!areaLoaded(nx, nz)) {
            hvx = hvz = 0;
            return Outcome.OK;
        }
        Vector3f c = def.center();
        float minY = def.bounds.lowY();
        double bottom = ny + minY;
        double nose = Math.max(0.5, def.bounds.maxZ - 0.3), tail = Math.min(-0.5, def.bounds.minZ + 0.3);
        double impact = Math.sqrt(hvx * hvx + hvz * hvz + vy * vy);
        Block bottomBlock = block(nx, bottom, nz);
        if (r.waterKills && isWater(bottomBlock) && !grounded) return Outcome.WATER;

        // choques: nariz, cola, centro y arriba del rotor
        double[][] probes = {
                {fx * nose, c.y, fz * nose}, {fx * tail, c.y, fz * tail}, {0, c.y, 0}, {0, def.bounds.topY() - 0.2, 0}};
        for (double[] pr : probes) {
            Block b = block(nx + pr[0], ny + pr[1], nz + pr[2]);
            if (inside(b, nx + pr[0], ny + pr[1], nz + pr[2])) {
                if (impact > h.crashSpeed()) return Outcome.CRASH;
                hvx = hvz = 0;
                vy = Math.min(vy, 0);
                nx = x;
                nz = z;
                ny = y + Math.min(vy, 0);
                bottom = ny + minY;
                bottomBlock = block(nx, bottom, nz);
                break;
            }
        }

        if (inside(bottomBlock, nx, bottom, nz)) {
            if (!grounded && (vy < -h.crashSpeed() || speed > h.crashSpeed() * 1.4)) return Outcome.CRASH;
            grounded = true;
            ny = bottomBlock.getBoundingBox().getMaxY() - minY;
            vy = 0;
        } else if (grounded) {
            Block under = block(nx, bottom - 0.05, nz);
            if (vy > 0.001 || !inside(under, nx, bottom - 0.05, nz)) grounded = false;
        }
        x = nx;
        y = ny;
        z = nz;
        return Outcome.OK;
    }

    // ------------------------------------------------------------------ armas, bajarse y textos

    @Override
    public List<Tool> tools(SeatSlot s, Rules r) {
        List<Tool> out = new ArrayList<>();
        if (s.role == Role.DRIVER && r.heli.gun().active()) out.add(new Tool("heli-gun", r.gunItem, "<gold>Ametralladora</gold>", 1));
        return out;
    }

    @Override
    public void fire(VehicleManager m, Player p, SeatSlot s, String tool, Rules r) {
        Rules.Gun g = r.heli.gun();
        if (!tool.equals("heli-gun") || s.role != Role.DRIVER || !g.active() || !m.ready(p, tool)) return;
        if (rotor < 0.8) return;
        Location muzzle = worldPoint(def.muzzle());
        // el rumbo es el del helicoptero, pero sube y baja con la camara (si no, al inclinarse para avanzar dispara al suelo)
        double yr = Math.toRadians(yaw), pr = Math.toRadians(clamp(p.getLocation().getPitch(), -35, 60));
        Vector dir = new Vector(-Math.sin(yr) * Math.cos(pr), -Math.sin(pr), Math.cos(yr) * Math.cos(pr));
        m.gun(p, this, g, muzzle.toVector(), dir, true);
        m.cooldown(p, tool, (int) Math.max(1, Math.round(g.cooldown() * def.fireFactor)));
    }

    @Override
    public Exit exit(SeatSlot s, Rules r) {
        if (grounded) return Exit.SIDE;
        boolean canJump = s.role == Role.DRIVER ? r.pilotCanJump : r.parachute;
        if (canJump && altitudeOverGround() > 3) return Exit.PARACHUTE;
        return Exit.DENIED;
    }

    @Override
    public String exitDenied(SeatSlot s) {
        return s.role == Role.DRIVER ? "Aterriza para bajar." : "Espera a estar mas alto o en tierra.";
    }

    @Override
    public String help(SeatSlot s, Rules r) {
        if (s.role == Role.DRIVER) {
            return "<gold>Piloto de helicoptero.</gold> <gray>Gira con la camara. <white>W/S</white> adelante y atras, <white>A/D</white> de costado, "
                    + "<white>Espacio</white> sube, <white>Control</white> baja. Clic derecho dispara. <white>Shift</white> baja en tierra.</gray>";
        }
        return "<gold>Pasajero.</gold> <gray>Puedes usar tus cosas. " + (r.parachute ? "<white>Shift</white> en el aire = paracaidas." : "<white>Shift</white> baja en tierra.") + "</gray>";
    }

    @Override
    public String hud(SeatSlot s, Rules r, long tick, long reload) {
        String hp = "<red>❤ " + (int) Math.ceil(health) + "</red>";
        if (s.role != Role.DRIVER) return hp;
        String motor = rotor < 0.8 ? " <dark_gray>|</dark_gray> <yellow>Arrancando " + (int) (rotor * 100) + "%</yellow>" : "";
        return "<white>" + Math.round(speed * 72) + " km/h</white> <dark_gray>|</dark_gray> <aqua>Alt " + Math.round(altitudeOverGround())
                + "</aqua> <dark_gray>|</dark_gray> " + hp + motor;
    }
}
