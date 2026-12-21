package com.lostworld.ww2armas;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Disparos instantaneos (con rayo), cohetes, granadas, lanzallamas y explosiones. Sin particulas en la boca del canon. */
public final class Combate {
    private final WW2ArmasPlugin plugin;
    private final Random rnd = new Random();
    /** true mientras nosotros mismos causamos dano, para que el listener no lo trate como un clic. */
    public boolean danando;

    public Combate(WW2ArmasPlugin plugin) { this.plugin = plugin; }

    private FileConfiguration cfg() { return plugin.getConfig(); }

    // ---------------------------------------------------------------- disparo con rayo

    private double multDano = 1;

    /** dispBase ya incluye apuntar y la mira; multDano es el extra de dano por apuntar. */
    public void disparar(Player p, Arma a, double dispBase, double multDano) {
        this.multDano = multDano;
        Location eye = p.getEyeLocation();
        double disp = dispBase;
        if (p.isSprinting()) disp *= cfg().getDouble("disparo.dispersion-correr", 2);
        if (!p.isOnGround()) disp *= cfg().getDouble("disparo.dispersion-saltar", 3);
        if (p.isSneaking()) disp *= cfg().getDouble("disparo.dispersion-agachado", 0.6);
        boolean primero = true;
        for (int i = 0; i < a.perdigones; i++) {
            Vector dir = desviar(eye.getDirection(), disp);
            rayo(p, a, eye, dir, primero);
            primero = false;
        }
    }

    private Vector desviar(Vector d, double grados) {
        if (grados <= 0.001) return d.clone();
        Vector n = d.clone().normalize();
        Vector ref = Math.abs(n.getY()) > 0.95 ? new Vector(1, 0, 0) : new Vector(0, 1, 0);
        Vector u = n.clone().crossProduct(ref).normalize();
        Vector v = n.clone().crossProduct(u).normalize();
        double ang = Math.toRadians(grados) * Math.sqrt(rnd.nextDouble());
        double rot = rnd.nextDouble() * Math.PI * 2;
        return n.multiply(Math.cos(ang)).add(u.multiply(Math.sin(ang) * Math.cos(rot))).add(v.multiply(Math.sin(ang) * Math.sin(rot))).normalize();
    }

    private void rayo(Player p, Arma a, Location eye, Vector dir, boolean traza) {
        World w = eye.getWorld();
        RayTraceResult r = w.rayTrace(eye, dir, a.alcance, FluidCollisionMode.NEVER, true, 0.1,
                e -> e != p && e instanceof LivingEntity le && !(e instanceof ArmorStand) && !le.isDead()
                        && !(e instanceof Player o && o.getGameMode() == GameMode.SPECTATOR));
        double largo = a.alcance;
        if (r != null) {
            Vector hp = r.getHitPosition();
            largo = hp.distance(eye.toVector());
            if (r.getHitEntity() instanceof LivingEntity le) golpear(p, a, le, hp, largo);
            else if (r.getHitBlock() != null && cfg().getBoolean("impacto.particula", true)) {
                Block b = r.getHitBlock();
                BlockFace f = r.getHitBlockFace();
                Location l = hp.toLocation(w);
                if (f != null) l.add(f.getDirection().multiply(0.05));
                w.spawnParticle(Particle.BLOCK, l, 4, 0.05, 0.05, 0.05, 0, b.getBlockData());
            }
        }
        if (traza && cfg().getBoolean("traza.activada", true)) trazar(eye, dir, largo);
    }

    private void golpear(Player p, Arma a, LivingEntity le, Vector hit, double dist) {
        double d = a.dano * multDano * (1 - cfg().getDouble("disparo.caida-dano", 0.3) * Math.min(1, dist / Math.max(1, a.alcance)));
        boolean cabeza = (le instanceof Player || le instanceof Zombie || le instanceof Skeleton)
                && hit.getY() >= le.getEyeLocation().getY() - 0.22;
        if (cabeza) d *= cfg().getDouble("disparo.multiplicador-cabeza", 1.5);
        danar(le, d, p);
        String s = cfg().getString("disparo.sonido-impacto", "");
        if (!s.isEmpty()) p.playSound(p.getLocation(), s, SoundCategory.PLAYERS, 0.5f, cabeza ? 1.6f : 1.2f);
    }

    public void danar(LivingEntity le, double d, Player fuente) {
        danando = true;
        try {
            le.setNoDamageTicks(0);
            le.damage(d, fuente);
        } finally { danando = false; }
    }

    /** Pocas particulas a lo largo del disparo y solo para jugadores cerca: casi no cuesta nada. */
    private void trazar(Location eye, Vector dir, double largo) {
        int n = Math.max(1, Math.min(8, cfg().getInt("traza.puntos", 3)));
        double inicio = cfg().getDouble("traza.inicio", 2.5);
        if (largo <= inicio + 1) return;
        double dist = cfg().getDouble("traza.distancia", 40);
        List<Player> ven = new ArrayList<>();
        for (Player o : eye.getWorld().getPlayers()) if (o.getLocation().distanceSquared(eye) <= dist * dist) ven.add(o);
        if (ven.isEmpty()) return;
        List<?> col = cfg().getList("traza.color");
        int r = 255, g = 226, b = 140;
        if (col != null && col.size() >= 3) { r = ((Number) col.get(0)).intValue(); g = ((Number) col.get(1)).intValue(); b = ((Number) col.get(2)).intValue(); }
        Particle.DustOptions op = new Particle.DustOptions(Color.fromRGB(r, g, b), (float) cfg().getDouble("traza.tamano", 0.6));
        double tramo = (largo - inicio) / n;
        Vector d = dir.clone().normalize();
        for (int i = 0; i < n; i++) {
            Vector pos = eye.toVector().add(d.clone().multiply(inicio + tramo * (i + 0.5)));
            eye.getWorld().spawnParticle(Particle.DUST, ven, null, pos.getX(), pos.getY(), pos.getZ(), 1, 0, 0, 0, 0, op, true);
        }
    }

    public void sonido(Player p, Arma a) {
        String s; float vol, pit;
        switch (a.clase) {
            case COHETE -> { s = "entity.generic.explode"; vol = 0.7f; pit = 1.6f; }
            case LLAMAS -> { s = "item.firecharge.use"; vol = 0.5f; pit = 0.8f; }
            default -> {
                switch (a.tipo) {
                    case "pistola" -> { s = "entity.firework_rocket.blast"; vol = 1.4f; pit = 1.5f; }
                    case "sub" -> { s = "entity.firework_rocket.blast"; vol = 1.5f; pit = 1.2f; }
                    case "escopeta" -> { s = "entity.generic.explode"; vol = 0.6f; pit = 1.9f; }
                    case "ametralladora" -> { s = "entity.firework_rocket.blast"; vol = 1.9f; pit = 0.85f; }
                    default -> { s = "entity.firework_rocket.blast"; vol = 1.8f; pit = 0.95f; }
                }
            }
        }
        p.getWorld().playSound(p.getLocation(), s, SoundCategory.PLAYERS, vol, pit + (rnd.nextFloat() - 0.5f) * 0.1f);
    }

    // ---------------------------------------------------------------- explosiones

    public void explotar(Location l, double radio, double dano, Player fuente) {
        World w = l.getWorld();
        w.spawnParticle(radio > 3 ? Particle.EXPLOSION_EMITTER : Particle.EXPLOSION, l, 1);
        w.playSound(l, "entity.generic.explode", SoundCategory.PLAYERS, 3f, 1f);
        for (LivingEntity le : l.getNearbyLivingEntities(radio)) {
            if (le instanceof ArmorStand) continue;
            double dist = le.getLocation().add(0, le.getHeight() / 2, 0).distance(l);
            double f = 1 - dist / radio;
            if (f <= 0) continue;
            danar(le, dano * f, fuente);
            Vector push = le.getLocation().toVector().subtract(l.toVector()).setY(0.4);
            if (push.lengthSquared() > 0) le.setVelocity(le.getVelocity().add(push.normalize().multiply(cfg().getDouble("explosion.empuje", 0.8) * f)));
        }
        if (cfg().getBoolean("explosion.romper-bloques", false)) w.createExplosion(l, (float) Math.min(6, radio * 0.6), false, true, fuente);
    }

    // ---------------------------------------------------------------- cohetes

    public void cohete(Player p, Arma a) {
        Location eye = p.getEyeLocation();
        final Vector v = eye.getDirection().normalize().multiply(a.velocidad);
        final Location pos = eye.clone().add(eye.getDirection().multiply(1.2));
        World w = pos.getWorld();
        new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                if (!p.isOnline() || t++ > 100) { cancel(); return; }
                Vector paso = v.clone();
                RayTraceResult r = w.rayTrace(pos, paso.clone().normalize(), paso.length(), FluidCollisionMode.NEVER, true, 0.3,
                        e -> e != p && e instanceof LivingEntity && !(e instanceof ArmorStand));
                if (r != null) {
                    explotar(r.getHitPosition().toLocation(w), a.radio, a.dano, p);
                    cancel();
                    return;
                }
                pos.add(paso);
                w.spawnParticle(Particle.SMOKE, pos, 1, 0, 0, 0, 0);
            }
        }.runTaskTimer(plugin, 1, 1);
    }

    // ---------------------------------------------------------------- lanzallamas

    public void llamas(Player p, Arma a) {
        Location eye = p.getEyeLocation();
        Vector d = eye.getDirection().normalize();
        World w = eye.getWorld();
        for (int i = 0; i < 5; i++) {
            Vector dd = desviar(d, 7);
            Location l = eye.clone().add(dd.multiply(1.5 + rnd.nextDouble() * (a.alcance - 2)));
            w.spawnParticle(Particle.FLAME, l, 1, 0.1, 0.1, 0.1, 0.01);
        }
        for (Entity e : w.getNearbyEntities(eye.clone().add(d.clone().multiply(a.alcance / 2)), a.alcance / 2, a.alcance / 2, a.alcance / 2)) {
            if (e == p || !(e instanceof LivingEntity le) || e instanceof ArmorStand) continue;
            Vector to = le.getEyeLocation().subtract(eye).toVector();
            double dist = to.length();
            if (dist > a.alcance || dist < 0.5) continue;
            if (to.normalize().dot(d) < 0.93) continue;
            RayTraceResult blk = w.rayTraceBlocks(eye, to, dist, FluidCollisionMode.NEVER, true);
            if (blk != null) continue;
            le.setFireTicks(80);
            danar(le, a.dano, p);
        }
    }

    // ---------------------------------------------------------------- granadas

    public void lanzar(Player p, Arma a, double fuerza) {
        Location eye = p.getEyeLocation();
        World w = eye.getWorld();
        final Vector v = eye.getDirection().normalize().multiply(fuerza);
        final Location pos = eye.clone().add(eye.getDirection().multiply(0.6)).subtract(0, 0.2, 0);
        ItemStack skin = plugin.items().crear(a);
        ItemDisplay vis = w.spawn(pos, ItemDisplay.class, d -> {
            d.setItemStack(skin);
            d.setPersistent(false);
            d.setTeleportDuration(1);
            d.setBrightness(new Display.Brightness(15, 15));
        });
        w.playSound(pos, "entity.snowball.throw", SoundCategory.PLAYERS, 1f, 0.7f);
        new BukkitRunnable() {
            int t = 0; boolean quieta = false; int giro = 0;
            @Override public void run() {
                t++;
                if (!quieta) {
                    v.setY(v.getY() - 0.04).multiply(0.99);
                    double len = v.length();
                    RayTraceResult r = len > 0 ? w.rayTraceBlocks(pos, v.clone().normalize(), len + 0.15, FluidCollisionMode.NEVER, true) : null;
                    if (r != null) {
                        if (a.efecto.equals("fuego") || (a.mecha == 0)) { terminar(pos.clone()); return; }
                        BlockFace f = r.getHitBlockFace();
                        if (f != null) {
                            Vector n = f.getDirection();
                            v.subtract(n.clone().multiply(2 * v.dot(n))).multiply(0.4);
                            pos.setX(r.getHitPosition().getX() + n.getX() * 0.15);
                            pos.setY(r.getHitPosition().getY() + n.getY() * 0.15);
                            pos.setZ(r.getHitPosition().getZ() + n.getZ() * 0.15);
                            w.playSound(pos, "block.stone.hit", SoundCategory.PLAYERS, 0.6f, 1.4f);
                        }
                        if (v.length() < 0.06) quieta = true;
                    } else pos.add(v);
                    giro += 25;
                    pos.setYaw(giro); pos.setPitch(giro / 2f);
                    vis.teleport(pos);
                }
                if (a.mecha > 0 && t >= a.mecha) terminar(pos.clone());
                else if (a.mecha == 0 && t > 200) terminar(pos.clone());
            }
            void terminar(Location l) {
                cancel();
                vis.remove();
                efecto(p, a, l);
            }
        }.runTaskTimer(plugin, 1, 1);
    }

    private void efecto(Player p, Arma a, Location l) {
        World w = l.getWorld();
        switch (a.efecto) {
            case "humo" -> new BukkitRunnable() {
                int t = 0;
                @Override public void run() {
                    if (t++ >= a.duracion) { cancel(); return; }
                    if (t % 2 == 0) w.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, l.clone().add(0, 0.6, 0), 2, 0.9, 0.5, 0.9, 0.01);
                }
            }.runTaskTimer(plugin, 0, 1);
            case "fuego" -> {
                w.playSound(l, "block.glass.break", SoundCategory.PLAYERS, 1.2f, 0.8f);
                new BukkitRunnable() {
                    int t = 0;
                    @Override public void run() {
                        if (t++ >= a.duracion) { cancel(); return; }
                        w.spawnParticle(Particle.FLAME, l, 5, a.radio / 2, 0.2, a.radio / 2, 0.01);
                        if (t % 10 == 0) for (LivingEntity le : l.getNearbyLivingEntities(a.radio, 1.5)) {
                            if (le instanceof ArmorStand) continue;
                            le.setFireTicks(60);
                            danar(le, a.dano, p);
                        }
                    }
                }.runTaskTimer(plugin, 0, 1);
            }
            default -> explotar(l, a.radio, a.dano, p);
        }
    }
}
