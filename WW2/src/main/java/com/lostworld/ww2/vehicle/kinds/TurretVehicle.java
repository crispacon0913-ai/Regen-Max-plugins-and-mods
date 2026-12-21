package com.lostworld.ww2.vehicle.kinds;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.vehicle.Vehicle;
import com.lostworld.ww2.vehicle.VehicleDef;
import com.lostworld.ww2.vehicle.VehicleManager;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * Torreta fija. Quien la usa se sienta al costado y la mueve como con un timon:
 * A/D la gira (puede dar la vuelta entera), W/S sube y baja el canon. Nunca apunta hacia abajo.
 */
public final class TurretVehicle extends Vehicle {
    public final Rules.TurretKind kind;
    /** Giro respecto a su frente y elevacion del canon (grados, positivo = arriba). */
    public float gunYaw, gunElev;
    private final Vector3f axis, pivot;

    public TurretVehicle(int id, VehicleDef def, Location at, String team, boolean test, String setName, int slot, Rules r) {
        super(id, def, at, team, test, setName, slot, 0);
        kind = r.kind(def.turretClass);
        axis = def.yawAxis();
        pivot = def.pitchPivot();
        gunElev = (float) clamp(0, kind.minElev(), kind.maxElev());
        // el asiento gira con la torreta pero no sube ni baja con el canon
        addSeat("asiento", Role.DRIVER, def.driverSeat(), "cuerpo", 0);
    }

    @Override
    public double baseHealth(Rules r) {
        return kind.health();
    }

    @Override
    public boolean shields(SeatSlot s) {
        return false;
    }

    @Override
    public boolean exposesOccupants() {
        return true;
    }

    double arc() {
        return def.arc > 0 ? def.arc : kind.arc();
    }

    @Override
    protected Matrix4f partLocal(String role) {
        if (role.equals("base")) return new Matrix4f();
        Matrix4f body = new Matrix4f().translate(axis.x, 0, axis.z).rotateY((float) Math.toRadians(-gunYaw)).translate(-axis.x, 0, -axis.z);
        if (role.equals("cuerpo")) return body;
        return body.translate(pivot).rotateX((float) Math.toRadians(-gunElev)).translate(-pivot.x, -pivot.y, -pivot.z);
    }

    @Override
    protected float partYaw(String role) {
        return role.equals("base") ? 0 : gunYaw;
    }

    @Override
    public Outcome tick(Rules r, Player gunner, long tick) {
        if (gunner == null) return Outcome.OK;
        double turn = kind.turn();
        double arc = arc();
        if (r.turretKeys) {
            var in = gunner.getCurrentInput();
            double dy = in.isLeft() ? -turn : in.isRight() ? turn : 0;
            double de = in.isForward() ? turn * 0.6 : in.isBackward() ? -turn * 0.6 : 0;
            gunYaw = (float) (arc >= 180 ? wrap(gunYaw + dy) : clamp(gunYaw + dy, -arc, arc));
            gunElev = (float) clamp(gunElev + de, kind.minElev(), kind.maxElev());
        } else {
            Location l = gunner.getLocation();
            double rel = wrap(l.getYaw() - yaw);
            if (arc < 180) rel = clamp(rel, -arc, arc);
            gunYaw = (float) wrap(gunYaw + clamp(wrap(rel - gunYaw), -turn, turn));
            double elev = clamp(-l.getPitch(), kind.minElev(), kind.maxElev());
            gunElev += (float) clamp(elev - gunElev, -turn, turn);
        }
        return Outcome.OK;
    }

    public Location muzzleLocation() {
        return worldPoint(def.muzzle(), "canon");
    }

    public Vector aimDirection() {
        Vector3f d = partWorld("canon").transformDirection(new Vector3f(0, 0, 1));
        return new Vector(d.x, d.y, d.z).normalize();
    }

    @Override
    public List<Tool> tools(SeatSlot s, Rules r) {
        return List.of(new Tool("turret-fire", "aa".equals(def.turretClass) ? "FIRE_CHARGE" : "BLAZE_ROD", "<gold>Disparar</gold>", 1));
    }

    @Override
    public void fire(VehicleManager m, Player p, SeatSlot s, String tool, Rules r) {
        if (!tool.equals("turret-fire") || !m.ready(p, tool)) return;
        m.turretShot(p, this, kind, muzzleLocation(), aimDirection());
        m.cooldown(p, tool, kind.gun().cooldown());
    }

    @Override
    public Exit exit(SeatSlot s, Rules r) {
        return Exit.SIDE;
    }

    @Override
    public String help(SeatSlot s, Rules r) {
        String name = "aa".equals(def.turretClass) ? "antiaerea" : "ametralladora";
        if (r.turretKeys) {
            return "<gold>Torreta " + name + ".</gold> <gray><white>A/D</white> gira, <white>W/S</white> sube y baja el cañon. "
                    + "Manten clic derecho para disparar. <white>Shift</white> para bajar. Aqui no eres inmortal.</gray>";
        }
        return "<gold>Torreta " + name + ".</gold> <gray>Apunta con la camara y manten clic derecho para disparar. <white>Shift</white> para bajar.</gray>";
    }

    @Override
    public String hud(SeatSlot s, Rules r, long tick, long reload) {
        int dir = (int) Math.round(gunYaw);
        return "<red>❤ " + (int) Math.ceil(health) + "/" + (int) maxHealth + "</red> <dark_gray>|</dark_gray> <white>Giro " + dir + "°</white> "
                + "<dark_gray>|</dark_gray> <aqua>Elevacion " + Math.round(gunElev) + "°</aqua> <dark_gray>|</dark_gray> "
                + (reload > 4 ? "<gray>recargando</gray>" : "<green>lista</green>");
    }
}
