package com.lostworld.futbol.temprano;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Interaction;
import org.bukkit.util.BoundingBox;
import org.joml.Quaternionf;

/**
 * El balon: posicion y velocidad propias (no usa la fisica de vanilla).
 * Cada tick: gravedad, roce, movimiento por sub-pasos con choque contra bloques (eje por eje),
 * rebote, y el giro que se ve (rueda segun la velocidad). Version temprana: sin comba, sin patada.
 */
final class Ball {

    final World world;
    final double r;
    /** Centro del balon. */
    double x, y, z;
    double vx, vy, vz;
    /** Giro que se ve: eje * angulo por tick. */
    double ox, oy, oz;
    final Quaternionf rot = new Quaternionf();
    boolean onGround;

    /** Quien lo lleva ahora (null = suelto). */
    java.util.UUID holder;

    BallLook look;
    /** false solo en las simulaciones fuera del servidor (sin sonidos ni particulas). */
    static boolean effects = true;
    Interaction hitbox;

    Ball(World world, double radius, Location center) {
        this.world = world;
        this.r = radius;
        this.x = center.getX();
        this.y = center.getY();
        this.z = center.getZ();
    }

    Location center() { return new Location(world, x, y, z); }

    Location bottom() { return new Location(world, x, y - r, z); }

    double hSpeed() { return Math.sqrt(vx * vx + vz * vz); }

    double speed() { return Math.sqrt(vx * vx + vy * vy + vz * vz); }

    void stop() {
        vx = vy = vz = 0;
        ox = oy = oz = 0;
    }

    void teleport(Location center) {
        x = center.getX();
        y = center.getY();
        z = center.getZ();
        stop();
        holder = null;
    }

    private BoundingBox box(double cx, double cy, double cz) {
        return new BoundingBox(cx - r, cy - r, cz - r, cx + r, cy + r, cz + r);
    }

    private boolean blocked(double cx, double cy, double cz) {
        return world.hasCollisionsIn(box(cx, cy, cz));
    }

    /** Un tick de fisica. */
    void physics(Ajustes s) {
        // si quedo metido en un bloque (lo pusieron adentro), sale hacia arriba
        if (blocked(x, y, z)) {
            y += 0.25;
            vy = Math.max(vy, 0);
            return;
        }
        vy -= s.gravity;

        double drag = s.airDrag;
        vx *= drag;
        vy *= drag;
        vz *= drag;
        if (onGround) {
            vx *= s.groundFriction;
            vz *= s.groundFriction;
        }

        // movimiento en sub-pasos (un tiro de 2 bloques/tick no atraviesa paredes finas)
        double sp = speed();
        int n = Math.max(1, Math.min(24, (int) Math.ceil(sp / (r * 0.6))));
        boolean hitX = false, hitY = false, hitZ = false;
        double dx = vx / n, dy = vy / n, dz = vz / n;
        double impactY = vy, impactX = vx, impactZ = vz;
        for (int i = 0; i < n; i++) {
            if (!hitY && dy != 0) {
                if (blocked(x, y + dy, z)) hitY = true;
                else y += dy;
            }
            if (!hitX && dx != 0) {
                if (blocked(x + dx, y, z)) hitX = true;
                else x += dx;
            }
            if (!hitZ && dz != 0) {
                if (blocked(x, y, z + dz)) hitZ = true;
                else z += dz;
            }
        }
        boolean wasGround = onGround;
        if (hitY) {
            if (vy < 0) {
                vy = -vy * s.bounceGround;
                if (vy < 0.09) vy = 0;
            } else {
                vy = -vy * s.bounceWall;
            }
        }
        if (hitX) vx = -vx * s.bounceWall;
        if (hitZ) vz = -vz * s.bounceWall;
        onGround = vy <= 0.0001 && blocked(x, y - 0.04, z);
        if (onGround && vy < 0) vy = 0;

        // sonidos de bote / pared
        double hit = 0;
        if (hitY && impactY < -0.15) hit = -impactY;
        if (hitX) hit = Math.max(hit, Math.abs(impactX));
        if (hitZ) hit = Math.max(hit, Math.abs(impactZ));
        if (effects && (hit > 0.15 || (onGround && !wasGround && impactY < -0.2))) {
            float vol = (float) Math.min(1.0, 0.25 + hit);
            world.playSound(center(), Sound.BLOCK_WOOL_STEP, vol, 1.3f);
            if (hit > 0.6) world.playSound(center(), Sound.ENTITY_SLIME_JUMP_SMALL, vol * 0.6f, 1.6f);
        }

        // casi quieto en el piso: se para del todo (no se queda temblando)
        if (onGround && hSpeed() < 0.004) {
            vx = vz = 0;
        }
        spin(s);
        if (effects) trail();
    }

    /**
     * El giro que se ve. Rodar "de verdad" (distancia / radio) a 20 actualizaciones por segundo se ve como un
     * remolino (efecto rueda de carreta), asi que se escala (giro-visual), se limita (giro-max) y se suaviza:
     * el eje no salta de golpe cuando el balon cambia de direccion (regate).
     */
    private void spin(Ajustes s) {
        double tx = 0, ty = 0, tz = 0;
        if (onGround) {
            double hs = hSpeed();
            if (hs > 0.01) {
                double ang = hs / r * s.spinScale;
                tx = vz / hs * ang;
                tz = -vx / hs * ang;
            }
        } else {
            // en el aire conserva el giro que traia; la comba le da un poco de giro de lado
            tx = ox * 0.99;
            tz = oz * 0.99;
        }
        double k = onGround ? 0.35 : 0.15;
        ox += (tx - ox) * k;
        oy += (ty - oy) * k;
        oz += (tz - oz) * k;
        double ang = Math.sqrt(ox * ox + oy * oy + oz * oz);
        double max = Math.toRadians(s.spinMaxDeg);
        if (ang > max) {
            ox *= max / ang;
            oy *= max / ang;
            oz *= max / ang;
            ang = max;
        }
        if (ang > 1e-4) {
            Quaternionf q = new Quaternionf().fromAxisAngleRad((float) (ox / ang), (float) (oy / ang), (float) (oz / ang), (float) ang);
            q.mul(rot, rot);
            rot.normalize();
        }
    }

    private void trail() {
        double sp = speed();
        if (sp > 1.25) {
            world.spawnParticle(Particle.CLOUD, x, y, z, 1, 0.05, 0.05, 0.05, 0.0);
            if (sp > 1.8) world.spawnParticle(Particle.CRIT, x, y, z, 2, 0.1, 0.1, 0.1, 0.05);
        }
    }

    /** Pone el dibujo y la hitbox donde esta el balon. */
    void draw(long tick) {
        if (look == null || look.root() == null) return;
        Location b = bottom();
        Mover.move(look.root(), b);
        look.rotate(rot, tick);
    }

    void remove() {
        if (look != null) look.remove();
        if (hitbox != null) hitbox.remove();
        look = null;
        hitbox = null;
    }

    boolean valid() {
        return look != null && look.root() != null && look.root().isValid();
    }
}
