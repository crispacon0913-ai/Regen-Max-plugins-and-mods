package com.lostworld.ww2.ballistics;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Motor de proyectiles simulados (balas, bombas; despues morteros y torretas).
 * Cada tick avanza cada proyectil con su velocidad y gravedad y busca el primer choque
 * contra un objetivo (vehiculo), un bloque o una entidad viva.
 */
public final class Ballistics {
    /** Algo grande que se puede golpear (aviones, helicopteros, tanques, torretas). */
    public interface Target {
        BoundingBox hitbox();

        boolean alive();

        /** true si quien lo maneja va al descubierto (torretas): una bala que pasa cerca le pega a el. */
        default boolean exposesOccupants() {
            return false;
        }

        /** Distancia hasta donde lo toca una bala que sale de pos hacia dir (normalizada), o -1 si no lo toca antes de max. */
        default double trace(Vector pos, Vector dir, double max) {
            RayTraceResult r = hitbox().rayTrace(pos, dir, max);
            return r == null ? -1 : r.getHitPosition().distance(pos);
        }

        /** false = este disparo lo atraviesa (por ejemplo, un motor no recibe balas de su propio equipo). */
        default boolean accepts(Shot s) {
            return true;
        }
    }

    public interface Hooks {
        Iterable<? extends Target> targets(World w);

        /** true si la entidad no debe recibir balas directas (por ejemplo va sentada en un vehiculo). */
        boolean shielded(Entity e);

        /** Quien recibe la bala que toca esa entidad (el cuerpo de la cubierta se la pasa a su jugador). */
        default Entity standIn(Entity e) {
            return e;
        }

        boolean friendly(UUID shooter, String team, Player victim);

        void hitTarget(Target t, Shot shot, Location at);

        void explode(Shot shot, Location at);

        /** Estallido antiaereo (espoleta de proximidad o fin de recorrido): sin explosion de vanilla. */
        void burst(Shot shot, Location at);

        /** Bala comun contra un jugador o mob (con /ww2 debug le cuenta al que disparo que paso). */
        default void hitLiving(Shot shot, LivingEntity victim, Player shooter) {
            if (shooter != null) victim.damage(shot.playerDamage, shooter);
            else victim.damage(shot.playerDamage);
        }

        /** Una bala (no explosiva) choco con un bloque. */
        default void hitBlock(Shot shot, Location at) {
        }

        /** Mensaje de /ww2 debug para el que disparo. */
        default void debug(Shot shot, String msg) {
        }

        /** true = el que disparo tiene /ww2 debug prendido. */
        default boolean debugging(Shot shot) {
            return false;
        }
    }

    public static final class Shot {
        public World world;
        public Vector pos, vel;
        public double gravity, drag = 1.0;
        public int life;
        public double playerDamage, targetDamage;
        public boolean explosive;
        /** Explosivos: poder de la explosion (no rompe bloques), radio y dano a vehiculos cercanos. */
        public double power = 3, blastRadius, blastDamage;
        public UUID shooter;
        public String team;
        public Target source;
        public Particle trail = Particle.CRIT;
        /** Datos de la particula del rastro (por ejemplo el color de un laser) y cada cuantos bloques se pone (0 = lo de config). */
        public Object trailData;
        public double trailStep;
        /** Antiaereo: estalla si pasa a esta distancia de un objetivo (0 = no). */
        public double proximity;
        /** Antiaereo: ticks antes de armarse la espoleta (para no estallar en la boca del canon). */
        public int armTicks;
        /** Antiaereo: estalla tambien al terminar su recorrido. */
        public boolean burstAtEnd;
        public double burstRadius, burstTargetDamage, burstPlayerDamage;
        /** Explosivos: el objetivo que recibio el golpe directo (la explosion no le vuelve a hacer dano). */
        public Target directHit;
        int age;
        BlockDisplay visual;
        /** /ww2 debug: el jugador al que mas cerca paso y a que distancia. */
        String nearName;
        Vector origin;
        double nearDist = Double.MAX_VALUE;
    }

    private final Hooks hooks;
    private final List<Shot> shots = new ArrayList<>();
    private boolean ignoreInvuln = true;

    public Ballistics(Hooks hooks) {
        this.hooks = hooks;
    }

    private double trailRange = 128, trailSpacing = 2;

    /** El rastro de las balas solo se manda a los jugadores a menos de range bloques, una particula cada spacing bloques. */
    public void trail(double range, double spacing) {
        trailRange = range;
        trailSpacing = spacing;
    }

    public void ignoreInvulnerability(boolean b) {
        ignoreInvuln = b;
    }

    public void fire(Shot s) {
        shots.add(s);
    }

    /** Proyectil visible (por ejemplo una bomba). */
    public void fireVisible(Shot s, Material block, float size) {
        Location at = new Location(s.world, s.pos.getX(), s.pos.getY(), s.pos.getZ());
        s.visual = s.world.spawn(at, BlockDisplay.class, d -> {
            d.setPersistent(false);
            d.setBlock(block.createBlockData());
            d.setTeleportDuration(1);
            d.setBrightness(new org.bukkit.entity.Display.Brightness(0, 15));
            d.setTransformation(new Transformation(new Vector3f(-size / 2, -size / 2, -size / 2), new AxisAngle4f(),
                    new Vector3f(size, size, size), new AxisAngle4f()));
        });
        shots.add(s);
    }

    public void clear() {
        for (Shot s : shots) if (s.visual != null) s.visual.remove();
        shots.clear();
    }

    /** /ww2 debug: anota el jugador al que mas cerca pasa la bala (y por que no le pegaria). */
    private void track(Shot s, Location start, Vector dir, double len) {
        for (Player p : s.world.getPlayers()) {
            if (p.getUniqueId().equals(s.shooter)) continue;
            Vector c = p.getLocation().toVector().add(new Vector(0, 0.9, 0));
            if (c.distanceSquared(start.toVector()) > (len + 4) * (len + 4)) continue;
            Vector rel = c.clone().subtract(start.toVector());
            double t = Math.max(0, Math.min(len, rel.dot(dir)));
            double d = rel.subtract(dir.clone().multiply(t)).length();
            if (d < s.nearDist) {
                s.nearDist = d;
                String why = p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR ? ", esta en " + p.getGameMode().name().toLowerCase()
                        : hooks.shielded(p) ? ", va protegido adentro de un vehiculo" : p.isDead() ? ", estaba muerto" : "";
                s.nearName = p.getName() + why;
            }
        }
    }

    private static String near(Shot s) {
        if (s.nearName == null) return " (no paso cerca de ningun jugador)";
        return " (paso a " + Math.round(s.nearDist * 10) / 10.0 + " bloques de " + s.nearName + ")";
    }

    public void tick() {
        Iterator<Shot> it = shots.iterator();
        while (it.hasNext()) {
            Shot s = it.next();
            if (step(s)) {
                if (s.visual != null) s.visual.remove();
                it.remove();
            }
        }
    }

    /** true = el proyectil termino. */
    private boolean step(Shot s) {
        if (s.life-- <= 0) {
            if (hooks.debugging(s)) hooks.debug(s, "La bala se perdio sin pegarle a nada" + near(s) + ".");
            if (s.burstAtEnd) hooks.burst(s, new Location(s.world, s.pos.getX(), s.pos.getY(), s.pos.getZ()));
            return true;
        }
        s.age++;
        if (s.origin == null) s.origin = s.pos.clone();
        double len = s.vel.length();
        if (len < 1e-6) return true;
        Vector dir = s.vel.clone().multiply(1 / len);
        Location start = new Location(s.world, s.pos.getX(), s.pos.getY(), s.pos.getZ());
        if (!s.world.isChunkLoaded(start.getBlockX() >> 4, start.getBlockZ() >> 4)) return true;

        double best = len;
        Target hitTarget = null;
        Entity hitEntity = null;
        boolean hitBlock = false;

        boolean fuse = s.proximity > 0 && s.age > s.armTicks;
        Target exposed = null;
        double exposedAt = 0;
        for (Target t : hooks.targets(s.world)) {
            if (t == s.source || !t.alive() || !t.accepts(s)) continue;
            double d;
            if (fuse) {
                RayTraceResult r = t.hitbox().clone().expand(s.proximity).rayTrace(s.pos, dir, best);
                if (r == null) continue;
                d = r.getHitPosition().distance(s.pos);
            } else {
                d = t.trace(s.pos, dir, best);
                if (d < 0) continue;
            }
            if (d < best) {
                best = d;
                hitTarget = t;
            }
        }
        if (hitTarget != null && hitTarget.exposesOccupants() && !fuse) {
            exposed = hitTarget;
            exposedAt = best;
        }
        RayTraceResult rb = s.world.rayTraceBlocks(start, dir, best,
                s.explosive ? FluidCollisionMode.ALWAYS : FluidCollisionMode.NEVER, true);
        if (rb != null) {
            double d = rb.getHitPosition().distance(s.pos);
            if (d < best) {
                best = d;
                hitTarget = null;
                hitBlock = true;
            }
        }
        double entityRange = !hitBlock && exposed != null ? Math.min(len, exposedAt + 1.2) : best;
        if (hooks.debugging(s)) track(s, start, dir, best);
        RayTraceResult re = living(s, start, dir, entityRange);
        if (re != null && re.getHitEntity() != null) {
            double d = re.getHitPosition().distance(s.pos);
            if (d < best || (exposed != null && hitTarget == exposed && d <= exposedAt + 1.2)) {
                best = d;
                hitTarget = null;
                hitBlock = false;
                hitEntity = hooks.standIn(re.getHitEntity());
            }
        }

        trail(s, dir, best);
        Location at = start.clone().add(dir.clone().multiply(best));

        if (hitTarget != null) {
            if (fuse) {
                hooks.burst(s, at);
                return true;
            }
            hooks.hitTarget(hitTarget, s, at);
            if (s.explosive) hooks.explode(s, at);
            return true;
        }
        if (hitEntity != null) {
            if (s.explosive) {
                hooks.explode(s, at);
                return true;
            }
            if (hitEntity instanceof Player victim && hooks.friendly(s.shooter, s.team, victim)) {
                hooks.debug(s, "<yellow>" + victim.getName() + "</yellow> es de tu equipo (" + s.team + "): no le hace dano.");
                return true;
            }
            LivingEntity le = (LivingEntity) hitEntity;
            if (ignoreInvuln) le.setNoDamageTicks(0);
            Player shooter = s.shooter == null ? null : Bukkit.getPlayer(s.shooter);
            hooks.hitLiving(s, le, shooter);
            s.world.spawnParticle(Particle.DAMAGE_INDICATOR, at, 2, 0.1, 0.1, 0.1, 0.1);
            return true;
        }
        if (hitBlock) {
            if (hooks.debugging(s)) hooks.debug(s, "La bala choco con un bloque (" + rb.getHitBlock().getType().name().toLowerCase() + ") a "
                    + Math.round(start.toVector().distance(s.origin)) + " bloques de la boca" + near(s) + ".");
            if (s.explosive) hooks.explode(s, at);
            else if (s.proximity > 0) hooks.burst(s, at);
            else {
                s.world.spawnParticle(Particle.SMOKE, at, 3, 0.05, 0.05, 0.05, 0.01);
                hooks.hitBlock(s, at);
            }
            return true;
        }

        s.pos.add(s.vel);
        s.vel.multiply(s.drag);
        s.vel.setY(s.vel.getY() - s.gravity);
        if (s.visual != null && s.visual.isValid()) {
            s.visual.teleport(new Location(s.world, s.pos.getX(), s.pos.getY(), s.pos.getZ()));
        }
        if (s.pos.getY() < s.world.getMinHeight() - 10) return true;
        return false;
    }

    /**
     * El ser vivo mas cercano en el camino de la bala. Busca solo entre seres vivos: rayTraceEntities revisaba tambien
     * todas las piezas (displays) de los vehiculos cercanos, cientos por bala y por tick.
     */
    private RayTraceResult living(Shot s, Location start, Vector dir, double range) {
        if (range <= 1e-6) return null;
        Vector a = start.toVector(), b = a.clone().add(dir.clone().multiply(range));
        Location mid = start.clone().add(dir.clone().multiply(range / 2));
        double pad = 1.5;
        RayTraceResult best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity le : s.world.getNearbyEntitiesByType(LivingEntity.class, mid,
                Math.abs(b.getX() - a.getX()) / 2 + pad, Math.abs(b.getY() - a.getY()) / 2 + pad + 1, Math.abs(b.getZ() - a.getZ()) / 2 + pad)) {
            if (le.isDead() || le.getUniqueId().equals(s.shooter) || hooks.shielded(le)) continue;
            Entity who = hooks.standIn(le);
            if (who == null || who.getUniqueId().equals(s.shooter)) continue;
            if (le instanceof Player p && (p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE)) continue;
            RayTraceResult r = le.getBoundingBox().expand(0.2).rayTrace(a, dir, range);
            if (r == null) continue;
            double d = r.getHitPosition().distanceSquared(a);
            if (d < bestD) {
                bestD = d;
                best = new RayTraceResult(r.getHitPosition(), le, r.getHitBlockFace());
            }
        }
        return best;
    }

    private void trail(Shot s, Vector dir, double len) {
        if (s.trail == null) return;
        // a cada jugador cerca, en vez de forzado a todos los del mundo a 512 bloques
        List<Player> near = new ArrayList<>();
        double r2 = (trailRange + len) * (trailRange + len);
        for (Player p : s.world.getPlayers()) {
            Location l = p.getLocation();
            double dx = l.getX() - s.pos.getX(), dy = l.getY() - s.pos.getY(), dz = l.getZ() - s.pos.getZ();
            if (dx * dx + dy * dy + dz * dz <= r2) near.add(p);
        }
        if (near.isEmpty()) return;
        double step = s.trailStep > 0 ? s.trailStep : trailSpacing;
        for (double d = 0.5; d < len; d += step) {
            double x = s.pos.getX() + dir.getX() * d, y = s.pos.getY() + dir.getY() * d, z = s.pos.getZ() + dir.getZ() * d;
            for (Player p : near) p.spawnParticle(s.trail, x, y, z, 1, 0, 0, 0, 0, s.trailData, true);
        }
    }
}
