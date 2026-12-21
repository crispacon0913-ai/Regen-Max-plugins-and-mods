package com.lostworld.ww2.ai;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.util.Names;
import com.lostworld.ww2.vehicle.Vehicle;
import com.lostworld.ww2.vehicle.VehicleManager;
import com.lostworld.ww2.vehicle.kinds.HeliVehicle;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Piloto automatico de un enemigo. Cada tick elige a donde volar segun su patron y su objetivo,
 * y deja los "controles" en {@link Control}; el avion o helicoptero vuela con su fisica de siempre.
 * <p>
 * Patrones de avion: circulo, pasada, zigzag, bombardero, kamikaze. De helicoptero: flotar, kamikaze.
 */
public final class Pilot {
    public enum Pattern {
        CIRCULO, PASADA, ZIGZAG, BOMBARDERO, KAMIKAZE, FLOTAR;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Pattern of(String s) {
            if (s == null) return null;
            String n = Names.norm(s);
            for (Pattern p : values()) if (p.key().equals(n)) return p;
            return switch (n) {
                case "circulos", "orbita" -> CIRCULO;
                case "ataque", "pasadas", "ametrallar" -> PASADA;
                case "bombas", "bombardeo" -> BOMBARDERO;
                case "suicida" -> KAMIKAZE;
                case "flotando", "quieto" -> FLOTAR;
                default -> null;
            };
        }

        public static final List<Pattern> PLANE = List.of(CIRCULO, PASADA, ZIGZAG, BOMBARDERO, KAMIKAZE);
        public static final List<Pattern> HELI = List.of(FLOTAR, KAMIKAZE);
    }

    /** A quien ataca. */
    public enum Aim {
        BARCO, JUGADORES, MIXTO;

        public static Aim of(String s) {
            if (s == null) return null;
            return switch (Names.norm(s)) {
                case "barco", "objetivo", "motor", "motores" -> BARCO;
                case "jugadores", "jugador", "players" -> JUGADORES;
                case "mixto", "ambos", "todo" -> MIXTO;
                default -> null;
            };
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Lo que el modo de juego le da al piloto para elegir blanco. */
    public interface Targets {
        /** Un punto del objetivo (el barco) para atacar. */
        Location objective(Pilot p);

        /** El jugador vivo mas cercano a ese punto (o null). */
        Player player(Location from, double range);
    }

    private enum Phase { APPROACH, ATTACK, BREAK, EXTEND, ORBIT }

    public final Vehicle v;
    public final Pattern pattern;
    public final Aim aim;
    private final Targets targets;
    private final VehicleManager vm;
    private final Control c = new Control();
    private Phase phase;
    private int phaseTicks;
    private Location objective;
    private Player prey;
    private boolean huntingPlayer;
    private Vector lastPreyPos, preyVel = new Vector();
    private long nextRetarget, nextShot, nextBomb, nextPreyPick;
    private double breakX, breakZ;
    private final double orbitSide;
    /** Dificultad del modo: multiplica el error de punteria y la espera entre disparos (1 = lo de config). */
    public double aimMul = 1, rateMul = 1;
    private final ThreadLocalRandom rnd = ThreadLocalRandom.current();

    public Pilot(Vehicle v, Pattern pattern, Aim aim, Targets targets, VehicleManager vm) {
        this.v = v;
        this.pattern = pattern;
        this.aim = aim;
        this.targets = targets;
        this.vm = vm;
        this.phase = pattern == Pattern.CIRCULO ? Phase.ORBIT : Phase.APPROACH;
        this.orbitSide = rnd.nextBoolean() ? 1 : -1;
        v.ai = c;
        c.yaw = v.yaw;
        c.fast = true;
        huntingPlayer = aim == Aim.JUGADORES || (aim == Aim.MIXTO && rnd.nextBoolean());
    }

    /** Un tick del piloto: elige blanco, decide a donde ir y dispara si puede. */
    public void think(Rules r, long tick) {
        if (v.dead) return;
        phaseTicks++;
        if (tick >= nextRetarget) retarget(tick);
        Location target = aimPoint(r);
        if (target == null) {
            // sin blanco: da vueltas donde esta
            c.yaw = v.yaw + 2;
            c.pitch = 0;
            c.fwd = 0.5;
            c.up = 0;
            return;
        }
        if (v instanceof HeliVehicle) heli(r, target, tick);
        else plane(r, target, tick);
    }

    // ------------------------------------------------------------------ blanco

    private void retarget(long tick) {
        nextRetarget = tick + 60 + rnd.nextInt(40);
        if (aim == Aim.MIXTO && tick >= nextPreyPick) {
            huntingPlayer = rnd.nextInt(3) == 0 ? !huntingPlayer : huntingPlayer;
            nextPreyPick = tick + 400;
        }
        if (objective == null || rnd.nextInt(4) == 0) objective = targets.objective(this);
        if (huntingPlayer) {
            Player p = targets.player(v.location(), 160);
            if (p != prey) {
                prey = p;
                lastPreyPos = null;
                preyVel = new Vector();
            }
        } else {
            prey = null;
        }
    }

    /** El punto al que apunta: el jugador (adelantado segun como se mueve) o el objetivo. */
    private Location aimPoint(Rules r) {
        if (prey != null && (!prey.isOnline() || prey.isDead() || prey.getWorld() != v.world)) prey = null;
        if (prey != null) {
            Vector now = prey.getLocation().toVector().add(new Vector(0, 1, 0));
            if (lastPreyPos != null) preyVel.multiply(0.7).add(now.clone().subtract(lastPreyPos).multiply(0.3));
            lastPreyPos = now;
            double dist = now.distance(v.location().toVector());
            double lead = dist / Math.max(1, r.ai.gun().speed() + v.speed);
            return now.add(preyVel.clone().multiply(lead)).toLocation(v.world);
        }
        if (objective == null || objective.getWorld() != v.world) objective = targets.objective(this);
        return objective;
    }

    // ------------------------------------------------------------------ avion

    private void plane(Rules r, Location t, long tick) {
        Rules.Ai ai = r.ai;
        Location me = v.location();
        double dx = t.getX() - me.getX(), dz = t.getZ() - me.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        double dist = t.distance(me);
        double attackAlt = t.getY() + ai.attackAltitude();
        Location dest;
        boolean fire = false, safety = true;
        c.fast = false;
        c.slow = false;

        switch (pattern) {
            case CIRCULO -> {
                if (phase == Phase.ORBIT) {
                    dest = orbit(t, 42, attackAlt);
                    fire = true;
                    if (phaseTicks > 240) setPhase(Phase.APPROACH);
                } else {
                    dest = strafe(t, me, dist, flat, attackAlt);
                    fire = phase == Phase.ATTACK;
                    if (phase == Phase.EXTEND && phaseTicks > 40) setPhase(Phase.ORBIT);
                }
            }
            case BOMBARDERO -> dest = bomber(r, t, me, flat, attackAlt + 6, tick);
            case KAMIKAZE -> {
                if (phase == Phase.APPROACH) {
                    dest = new Location(v.world, t.getX(), attackAlt + 5, t.getZ());
                    if (flat < 50) setPhase(Phase.ATTACK);
                } else if (phase == Phase.ATTACK) {
                    dest = t;
                    safety = dist > 30;
                    c.fast = true;
                    // se paso de largo: vuelve a intentarlo
                    if (flat > 60) setPhase(Phase.APPROACH);
                } else {
                    dest = strafe(t, me, dist, flat, attackAlt);
                }
            }
            default -> {
                dest = strafe(t, me, dist, flat, attackAlt);
                fire = phase == Phase.ATTACK;
                if (pattern == Pattern.ZIGZAG && phase == Phase.APPROACH) dest = zigzag(me, dest, tick);
            }
        }

        c.yaw = yawTo(me, dest);
        c.pitch = (float) Vehicle.clamp(pitchTo(me, dest), -r.maxClimb * 0.8, r.maxDive * 0.8);
        if (v.speed < r.cruise * 0.75) {
            c.fast = true;
            c.pitch = Math.max(c.pitch, -10);
        }
        if (safety) avoidGround(r, ai);
        if (fire) shoot(r, t, dist, tick);
    }

    /** Pasada de ataque: se acerca, baja disparando, se aparta subiendo y vuelve. */
    private Location strafe(Location t, Location me, double dist, double flat, double attackAlt) {
        switch (phase) {
            case APPROACH -> {
                if (flat < 75) setPhase(Phase.ATTACK);
                return new Location(v.world, t.getX(), attackAlt, t.getZ());
            }
            case ATTACK -> {
                c.fast = true;
                if (dist < 16 || v.altitudeOverGround() < 6 || phaseTicks > 200) {
                    Vector f = v.forward().setY(0);
                    if (f.lengthSquared() < 1e-4) f = new Vector(0, 0, 1);
                    f.normalize();
                    breakX = f.getX();
                    breakZ = f.getZ();
                    setPhase(Phase.BREAK);
                }
                return t;
            }
            case BREAK -> {
                // sigue derecho subiendo, con un giro hacia su lado
                if (phaseTicks > 45) setPhase(Phase.EXTEND);
                double sx = breakX * 40 - breakZ * 12 * orbitSide, sz = breakZ * 40 + breakX * 12 * orbitSide;
                return new Location(v.world, me.getX() + sx, Math.max(me.getY() + 8, attackAlt), me.getZ() + sz);
            }
            default -> {
                // se aleja un poco y da la vuelta para la proxima pasada
                if (phaseTicks > 35 || flat > 110) setPhase(Phase.APPROACH);
                return new Location(v.world, me.getX() + breakX * 40, attackAlt, me.getZ() + breakZ * 40);
            }
        }
    }

    /** Vuela en circulo alrededor del blanco. */
    private Location orbit(Location t, double radius, double alt) {
        Location me = v.location();
        double a = Math.atan2(me.getZ() - t.getZ(), me.getX() - t.getX()) + 0.35 * orbitSide;
        return new Location(v.world, t.getX() + Math.cos(a) * radius, alt, t.getZ() + Math.sin(a) * radius);
    }

    private Location zigzag(Location me, Location dest, long tick) {
        double ang = Math.toRadians(Math.sin(tick * 0.06 + v.id) * 35);
        double dx = dest.getX() - me.getX(), dz = dest.getZ() - me.getZ();
        double rx = dx * Math.cos(ang) - dz * Math.sin(ang), rz = dx * Math.sin(ang) + dz * Math.cos(ang);
        return new Location(v.world, me.getX() + rx, dest.getY(), me.getZ() + rz);
    }

    /** Bombardero: pasa por encima a altura de bombardeo y suelta la bomba donde va a caer sobre el blanco. */
    private Location bomber(Rules r, Location t, Location me, double flat, double alt, long tick) {
        if (phase == Phase.BREAK || phase == Phase.EXTEND) {
            if (phaseTicks > 70) setPhase(Phase.APPROACH);
            return new Location(v.world, me.getX() + breakX * 40, alt, me.getZ() + breakZ * 40);
        }
        double drop = me.getY() + v.def.bounds.lowY() - t.getY();
        if (drop > 4 && tick >= nextBomb) {
            double g = r.bombGravity, vy = v.vy;
            double time = (vy + Math.sqrt(vy * vy + 2 * g * drop)) / g;
            double eff = (1 - Math.pow(0.99, time)) / 0.01;
            double lx = me.getX() + v.vx * eff, lz = me.getZ() + v.vz * eff;
            double miss = Math.hypot(lx - t.getX(), lz - t.getZ());
            if (miss < 3.5) {
                nextBomb = tick + r.ai.bombEvery();
                Vector f = v.forward().setY(0);
                if (f.lengthSquared() > 1e-4) {
                    f.normalize();
                    breakX = f.getX();
                    breakZ = f.getZ();
                }
                setPhase(Phase.BREAK);
                Location at = v.worldPoint(new org.joml.Vector3f(v.def.center().x, v.def.bounds.lowY() - 0.7f, v.def.center().z));
                vm.bomb(null, v, at, v.velocity(), Material.TNT);
            }
        }
        // si esta muy cerca para alinearse, se aleja y vuelve
        if (flat < 12 && phase == Phase.APPROACH) {
            Vector f = v.forward().setY(0);
            if (f.lengthSquared() > 1e-4) {
                f.normalize();
                breakX = f.getX();
                breakZ = f.getZ();
            }
            setPhase(Phase.EXTEND);
        }
        return new Location(v.world, t.getX(), alt, t.getZ());
    }

    /** No chocar: sube si esta muy bajo o si hay algo solido adelante. */
    private void avoidGround(Rules r, Rules.Ai ai) {
        double alt = v.altitudeOverGround();
        if (alt < ai.minAltitude()) c.pitch = Math.min(c.pitch, (float) -Math.min(r.maxClimb * 0.8, 25 + (ai.minAltitude() - alt) * 4));
        Vector f = v.forward();
        Location nose = v.center();
        for (int d = 6; d <= 24; d += 6) {
            Block b = nose.clone().add(f.clone().multiply(d)).getBlock();
            if (!b.isPassable() || b.getType() == Material.WATER) {
                c.pitch = (float) -r.maxClimb * 0.9f;
                c.fast = true;
                break;
            }
        }
        if (v.y > r.maxAltitude - 10) c.pitch = Math.max(c.pitch, 5);
    }

    // ------------------------------------------------------------------ helicoptero

    private void heli(Rules r, Location t, long tick) {
        Location me = v.location();
        double dist = t.distance(me);
        Location dest;
        boolean fire = false;
        if (pattern == Pattern.KAMIKAZE) {
            dest = t;
        } else {
            // flota a unos bloques del blanco, dando vueltas despacio, y dispara en rafagas
            double a = Math.atan2(me.getZ() - t.getZ(), me.getX() - t.getX()) + 0.15 * orbitSide;
            double radius = 22 + Math.sin(tick * 0.01 + v.id) * 5;
            dest = new Location(v.world, t.getX() + Math.cos(a) * radius, t.getY() + 12, t.getZ() + Math.sin(a) * radius);
            fire = (tick + v.id * 7) % 70 < 40;
        }
        double yr = Math.toRadians(v.yaw);
        double fx = -Math.sin(yr), fz = Math.cos(yr), lx = Math.cos(yr), lz = Math.sin(yr);
        double ex = dest.getX() - me.getX(), ez = dest.getZ() - me.getZ();
        double ef = ex * fx + ez * fz, el = ex * lx + ez * lz;
        c.fwd = Vehicle.clamp(ef / 8, -0.5, 1);
        c.side = Vehicle.clamp(el / 8, -1, 1);
        c.up = Vehicle.clamp((dest.getY() - me.getY()) / 4, -1, 1);
        if (v.altitudeOverGround() < 4 && pattern != Pattern.KAMIKAZE) c.up = 1;
        c.yaw = yawTo(me, t);
        if (fire) shoot(r, t, dist, tick);
    }

    // ------------------------------------------------------------------ disparar

    private void shoot(Rules r, Location t, double dist, long tick) {
        Rules.Ai ai = r.ai;
        if (tick < nextShot || dist > ai.fireRange() || !ai.gun().active()) return;
        Location muzzle = v.worldPoint(v.def.muzzle());
        Vector to = t.toVector().subtract(muzzle.toVector());
        if (to.lengthSquared() < 1e-4) return;
        to.normalize();
        Vector aimDir = v instanceof HeliVehicle ? new Vector(-Math.sin(Math.toRadians(v.yaw)), 0, Math.cos(Math.toRadians(v.yaw))) : v.forward();
        Vector flatTo = v instanceof HeliVehicle ? to.clone().setY(0) : to;
        if (flatTo.lengthSquared() < 1e-4) return;
        double angle = Math.toDegrees(aimDir.angle(flatTo.normalize()));
        if (angle > ai.fireCone()) return;
        double err = Math.tan(Math.toRadians(Math.min(60, ai.aimError() * aimMul)));
        Vector dir = to.clone().add(new Vector(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).multiply(err)).normalize();
        vm.gun(null, v, ai.gun(), muzzle.toVector(), dir, true);
        nextShot = tick + Math.max(1, Math.round(ai.gun().cooldown() * rateMul));
    }

    // ------------------------------------------------------------------ utiles

    private void setPhase(Phase p) {
        phase = p;
        phaseTicks = 0;
    }

    private static float yawTo(Location from, Location to) {
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private static double pitchTo(Location from, Location to) {
        double dx = to.getX() - from.getX(), dy = to.getY() - from.getY(), dz = to.getZ() - from.getZ();
        return -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
    }
}
