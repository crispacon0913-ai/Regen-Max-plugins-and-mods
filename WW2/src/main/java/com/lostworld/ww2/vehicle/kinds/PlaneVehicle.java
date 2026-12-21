package com.lostworld.ww2.vehicle.kinds;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.vehicle.Vehicle;
import com.lostworld.ww2.vehicle.VehicleDef;
import com.lostworld.ww2.vehicle.VehicleManager;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Avion: el piloto apunta con la camara como con elitros, W acelera, S frena. */
public final class PlaneVehicle extends Vehicle {
    public int bombs;
    long nextBombAt;
    float propAngle;
    private final Vector3f propCenter;

    public PlaneVehicle(int id, VehicleDef def, Location at, String team, boolean test, String setName, int slot, Rules r) {
        super(id, def, at, team, test, setName, slot, 0);
        addSeat("piloto", Role.DRIVER, def.driverSeat(), null, 0);
        addSeat("artillero", Role.GUNNER, def.gunnerSeat(), null, 180);
        bombs = r.bombs ? r.bombCount : 0;
        propCenter = def.spinCenter("helice", "helice-eje");
    }

    @Override
    public double baseHealth(Rules r) {
        return r.health;
    }

    @Override
    public boolean airborne() {
        return !grounded;
    }

    @Override
    public String canBoard() {
        return !grounded || speed > 0.3 ? "Solo puedes subir con el avion quieto en tierra." : null;
    }

    @Override
    protected Matrix4f partLocal(String role) {
        if (!role.equals("helice")) return new Matrix4f();
        return new Matrix4f().translate(propCenter).rotateZ((float) Math.toRadians(propAngle)).translate(-propCenter.x, -propCenter.y, -propCenter.z);
    }

    // ------------------------------------------------------------------ vuelo (igual que la v0.2)

    @Override
    public Outcome tick(Rules r, Player pilotPlayer, long tick) {
        reloadBombs(r, tick);
        propAngle = (float) ((propAngle + (pilotPlayer != null || drone ? 20 : 0) + speed * 40) % 360);
        float targetYaw = yaw, targetPitch = 0;
        boolean fwd = false, back = false;
        if (pilotPlayer == null && ai != null) {
            targetYaw = ai.yaw;
            targetPitch = ai.pitch;
            fwd = ai.fast;
            back = ai.slow;
        } else if (pilotPlayer == null && drone) {
            targetYaw = yaw + 1; // gira despacio siempre: vuela en circulos grandes
        }
        if (pilotPlayer != null) {
            Location l = pilotPlayer.getLocation();
            targetYaw = l.getYaw();
            targetPitch = l.getPitch();
            var in = pilotPlayer.getCurrentInput();
            fwd = in.isForward();
            back = in.isBackward();
        }

        // velocidad
        if (grounded) {
            if (fwd) speed = Math.min(r.maxSpeed * def.speedFactor, speed + r.accel);
            else if (back) speed = Math.max(0, speed - r.brake);
            else speed = Math.max(0, speed - 0.004);
        } else {
            double target = fwd ? r.maxSpeed * def.speedFactor : back ? 0 : r.cruise * def.speedFactor;
            if (speed < target) speed = Math.min(target, speed + r.accel);
            else speed = Math.max(target, speed - (back ? r.brake : r.accel));
            speed += Math.sin(Math.toRadians(pitch)) * r.diveGain;
            speed = Math.max(0, Math.min(r.maxSpeed * def.speedFactor * 1.3, speed));
        }

        // rumbo (giro suave hacia donde mira el piloto)
        double turn = grounded ? r.groundTurn : r.turnYaw;
        if (grounded && speed < 0.01 && pilotPlayer == null) turn = 0;
        float dy = (float) clamp(wrap(targetYaw - yaw), -turn, turn);
        yaw = (float) wrap(yaw + dy);
        float rollTarget = grounded ? 0 : (float) (dy / Math.max(0.1, r.turnYaw) * r.maxRoll);
        roll += (rollTarget - roll) * 0.15f;

        // cabeceo
        boolean stalled = !grounded && speed < r.stall;
        if (grounded) {
            if (speed >= r.takeoff && targetPitch < -3) pitch = (float) Math.max(pitch - r.turnPitch, Math.max(targetPitch, -r.maxClimb));
            else pitch = 0;
        } else {
            double tp = clamp(targetPitch, -r.maxClimb, r.maxDive);
            if (y >= r.maxAltitude) tp = Math.max(tp, 0);
            if (stalled) tp = Math.max(tp, 35);
            pitch += (float) clamp(tp - pitch, -r.turnPitch, r.turnPitch);
        }

        Vector dir = forward();
        vx = dir.getX() * speed;
        vy = dir.getY() * speed;
        vz = dir.getZ() * speed;
        if (stalled) vy -= (r.stall - speed) / r.stall * 0.5;

        double nx = x + vx, ny = y + vy, nz = z + vz;
        if (!areaLoaded(nx, nz)) {
            speed = 0;
            return Outcome.OK;
        }
        Quaternionf q = rotation();
        Vector3f c = def.center();
        float minY = def.bounds.lowY();
        Vector3f noseV = q.transform(new Vector3f(0, c.y, def.noseLength()));
        double bottom = ny + minY;
        Block bottomBlock = block(nx, bottom, nz);
        Block noseBlock = block(nx + noseV.x, ny + noseV.y, nz + noseV.z);
        Block midBlock = block(nx, ny + c.y, nz);

        if (r.waterKills && (isWater(bottomBlock) || isWater(noseBlock)) && !grounded) return Outcome.WATER;

        if (inside(noseBlock, nx + noseV.x, ny + noseV.y, nz + noseV.z) || inside(midBlock, nx, ny + c.y, nz)) {
            if (grounded && speed < 0.3) {
                speed = 0;
                vx = vy = vz = 0;
                return Outcome.OK;
            }
            return Outcome.CRASH;
        }

        if (inside(bottomBlock, nx, bottom, nz)) {
            double top = bottomBlock.getBoundingBox().getMaxY();
            if (!grounded) {
                if (speed <= r.landSpeed && pitch <= r.landAngle && Math.abs(roll) < 35) {
                    grounded = true;
                    pitch = 0;
                    roll = 0;
                    ny = top - minY;
                    vy = 0;
                } else {
                    return Outcome.CRASH;
                }
            } else if (top - bottom <= 0.6) {
                ny = top - minY; // escalon chico en la pista
            } else {
                if (speed < 0.3) {
                    speed = 0;
                    return Outcome.OK;
                }
                return Outcome.CRASH;
            }
        } else if (grounded) {
            Block under = block(nx, bottom - 0.05, nz);
            if (vy > 0.001 || !inside(under, nx, bottom - 0.05, nz)) grounded = false;
        }

        x = nx;
        y = ny;
        z = nz;
        return Outcome.OK;
    }

    private void reloadBombs(Rules r, long tick) {
        if (!r.bombs || bombs >= r.bombCount) {
            nextBombAt = 0;
            return;
        }
        if (nextBombAt == 0) nextBombAt = tick + r.bombReloadSeconds * 20L;
        else if (tick >= nextBombAt) {
            bombs++;
            nextBombAt = 0;
            toolsDirty = true;
        }
    }

    // ------------------------------------------------------------------ armas

    @Override
    public List<Tool> tools(SeatSlot s, Rules r) {
        List<Tool> out = new ArrayList<>();
        if (s.role == Role.DRIVER) {
            out.add(r.pilotGun.active() ? new Tool("pilot-gun", r.gunItem, "<gold>Ametralladora</gold>", 1) : null);
            if (r.bombs) {
                out.add(bombs <= 0 ? new Tool("bomb", "GRAY_DYE", "<gray>Sin bombas (recargando)</gray>", 1)
                        : new Tool("bomb", r.bombItem, "<red>Bomba</red> <gray>(" + bombs + ")</gray>", bombs));
            }
        } else if (r.gunnerGun.active()) {
            out.add(new Tool("gunner-gun", r.gunItem, "<gold>Ametralladora trasera</gold>", 1));
        }
        return out;
    }

    @Override
    public void fire(VehicleManager m, Player p, SeatSlot s, String tool, Rules r) {
        switch (tool) {
            case "pilot-gun" -> {
                if (s.role != Role.DRIVER || !r.pilotGun.active() || !m.ready(p, tool)) return;
                Location muzzle = worldPoint(def.muzzle());
                m.gun(p, this, r.pilotGun, muzzle.toVector(), forward(), true);
                m.cooldown(p, tool, (int) Math.max(1, Math.round(r.pilotGun.cooldown() * def.fireFactor)));
            }
            case "gunner-gun" -> {
                if (s.role != Role.GUNNER || !r.gunnerGun.active() || !m.ready(p, tool)) return;
                Vector dir = p.getLocation().getDirection();
                Vector from = p.getEyeLocation().toVector().add(dir.clone().multiply(0.8));
                m.gun(p, this, r.gunnerGun, from, dir, true);
                m.cooldown(p, tool, (int) Math.max(1, Math.round(r.gunnerGun.cooldown() * def.fireFactor)));
            }
            case "bomb" -> {
                if (s.role != Role.DRIVER || !r.bombs || !m.ready(p, tool)) return;
                m.cooldown(p, tool, 15);
                if (bombs <= 0) {
                    m.actionBar(p, "<red>Sin bombas, se recargan solas.</red>");
                    return;
                }
                bombs--;
                toolsDirty = true;
                Vector3f c = def.center();
                Location drop = worldPoint(new Vector3f(c.x, def.bounds.lowY() - 0.7f, c.z));
                m.bomb(p, this, drop, velocity(), Material.TNT);
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------ bajarse y textos

    @Override
    public Exit exit(SeatSlot s, Rules r) {
        if (grounded && speed < 0.3) return Exit.SIDE;
        boolean canJump = s.role == Role.GUNNER ? r.parachute : r.pilotCanJump;
        if (canJump && altitudeOverGround() > 3) return Exit.PARACHUTE;
        return Exit.DENIED;
    }

    @Override
    public String exitDenied(SeatSlot s) {
        return s.role == Role.DRIVER ? "Aterriza y frena para bajar." : "No puedes saltar ahora.";
    }

    @Override
    public String help(SeatSlot s, Rules r) {
        if (s.role == Role.DRIVER) {
            return "<gold>Piloto.</gold> <gray>Apunta con la camara, <white>W</white> acelera, <white>S</white> frena. "
                    + "Clic derecho dispara (<white>1</white> ametralladora, <white>2</white> bombas). <white>Shift</white> baja en tierra.</gray>";
        }
        return "<gold>Artillero.</gold> <gray>Clic derecho dispara hacia donde mires. "
                + (r.parachute ? "<white>Shift</white> en el aire = saltar en paracaidas." : "<white>Shift</white> baja en tierra.") + "</gray>";
    }

    @Override
    public String hud(SeatSlot s, Rules r, long tick, long reload) {
        String hp = "<red>❤ " + (int) Math.ceil(health) + "</red>";
        if (s.role == Role.DRIVER) {
            int kmh = (int) Math.round(speed * 72);
            int alt = (int) Math.round(altitudeOverGround());
            String extra;
            if (!grounded && speed < r.stall) extra = " <dark_gray>|</dark_gray> <red><bold>¡PERDIDA! baja la nariz</bold></red>";
            else if (grounded && speed < r.takeoff) extra = " <dark_gray>|</dark_gray> <gray>W para despegar</gray>";
            else extra = "";
            String b = r.bombs ? " <dark_gray>|</dark_gray> <gold>Bombas " + bombs + "</gold>" : "";
            return "<white>" + kmh + " km/h</white> <dark_gray>|</dark_gray> <aqua>Alt " + alt + "</aqua> <dark_gray>|</dark_gray> " + hp + b + extra;
        }
        return hp + (!grounded && r.parachute ? " <dark_gray>|</dark_gray> <gray>Shift = paracaidas</gray>" : "");
    }
}
