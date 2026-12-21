package com.lostworld.practice.progress;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntConsumer;

/**
 * Dibuja los efectos de asesinato, de muerte y de flechas a partir de su forma, particula, color y sonido
 * (retos.yml). Solo lo ven los jugadores que se pasan como espectadores.
 */
public final class Effects {

    private final Plugin plugin;

    public Effects(Plugin plugin) { this.plugin = plugin; }

    private record Fx(Particle p, Object d) { }

    // =====================================================================
    //  Asesinatos y muertes
    // =====================================================================

    public void burst(Cosmetic c, Location base, Collection<Player> viewersIn) {
        List<Player> v = new ArrayList<>(viewersIn);
        if (v.isEmpty() || base.getWorld() == null) return;
        Fx a = fx(c.particle(), c.color(), c.color2());
        Fx b = c.particle2() == null ? null : fx(c.particle2(), c.color(), c.color2());
        Location at = base.clone().add(0, 1, 0);
        sound(v, at, c);
        if (b != null && !c.shape().equals("implosion")) cloud(v, b, at, 14, 0.35, 0.35, 0.35, 0.06);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        switch (c.shape()) {
            case "anillo" -> {
                ring(v, a, base.clone().add(0, 0.9, 0), 1.0, 24);
                anim(6, t -> { if (t == 5) ring(v, a, base.clone().add(0, 0.9, 0), 1.3, 28); });
            }
            case "doble-anillo" -> anim(10, t -> {
                double k = t / 9.0;
                ring(v, a, base.clone().add(0, 0.1 + k * 0.8, 0), 0.9 - k * 0.3, 18);
                ring(v, a, base.clone().add(0, 2.0 - k * 0.8, 0), 0.9 - k * 0.3, 18);
            });
            case "espiral" -> anim(22, t -> {
                double y = t * 0.11, ang = t * 0.6;
                for (int k = 0; k < 2; k++) {
                    double an = ang + k * Math.PI;
                    dot(v, a, base.clone().add(Math.cos(an) * 0.7, y, Math.sin(an) * 0.7));
                }
            });
            case "columna" -> {
                for (double y = 0; y <= 2.6; y += 0.15) cloud(v, a, base.clone().add(0, y, 0), 2, 0.1, 0.05, 0.1, 0.01);
            }
            case "esfera" -> sphere(v, a, at, 1.1, 60);
            case "lluvia" -> anim(24, t -> {
                for (int i = 0; i < 4; i++) {
                    Location l = base.clone().add(r.nextDouble(-1.2, 1.2), 2.6, r.nextDouble(-1.2, 1.2));
                    move(v, a, l, new Vector(0, -1, 0), 0.25);
                }
            });
            case "onda" -> anim(12, t -> ring(v, a, base.clone().add(0, 0.1, 0), 0.3 + t * 0.25, 14 + t * 3));
            case "estrella" -> {
                Location c0 = base.clone().add(0, 0.1, 0);
                double[][] pts = new double[5][2];
                for (int i = 0; i < 5; i++) {
                    double an = -Math.PI / 2 + i * 2 * Math.PI / 5;
                    pts[i][0] = Math.cos(an) * 1.5;
                    pts[i][1] = Math.sin(an) * 1.5;
                }
                for (int i = 0; i < 5; i++) {
                    double[] p0 = pts[i], p1 = pts[(i + 2) % 5];
                    for (int s = 0; s <= 10; s++) {
                        double k = s / 10.0;
                        dot(v, a, c0.clone().add(p0[0] + (p1[0] - p0[0]) * k, 0, p0[1] + (p1[1] - p0[1]) * k));
                    }
                }
            }
            case "corona" -> anim(15, t -> {
                if (t % 5 != 0) return;
                Location h = base.clone().add(0, 2.15, 0);
                ring(v, a, h, 0.45, 16);
                for (int i = 0; i < 6; i++) {
                    double an = i * Math.PI / 3;
                    for (double y = 0.1; y <= 0.31; y += 0.1) dot(v, a, h.clone().add(Math.cos(an) * 0.45, y, Math.sin(an) * 0.45));
                }
            });
            case "tornado" -> anim(26, t -> {
                double h = t * 0.1;
                double rad = 0.2 + h * 0.45;
                for (int k = 0; k < 3; k++) {
                    double an = t * 0.7 + k * 2.094;
                    dot(v, a, base.clone().add(Math.cos(an) * rad, h, Math.sin(an) * rad));
                }
            });
            case "cruz" -> {
                for (double y = 0; y <= 2.5; y += 0.12) dot(v, a, base.clone().add(0, y, 0));
                for (double x = -0.8; x <= 0.81; x += 0.12) dot(v, a, base.clone().add(x, 1.8, 0));
            }
            case "fuente" -> anim(10, t -> {
                for (int i = 0; i < 5; i++) move(v, a, at, new Vector(r.nextDouble(-0.35, 0.35), 1, r.nextDouble(-0.35, 0.35)), 0.35);
            });
            case "corazon" -> anim(11, t -> {
                if (t % 5 != 0) return;
                Location c0 = base.clone().add(0, 1.6, 0);
                for (int i = 0; i < 44; i++) {
                    double th = i * 2 * Math.PI / 44;
                    double x = 16 * Math.pow(Math.sin(th), 3);
                    double y = 13 * Math.cos(th) - 5 * Math.cos(2 * th) - 2 * Math.cos(3 * th) - Math.cos(4 * th);
                    dot(v, a, c0.clone().add(x * 0.05, y * 0.05, 0));
                }
            });
            case "vortice" -> anim(20, t -> {
                double rad = 1.7 * (1 - t / 20.0);
                for (int i = 0; i < 8; i++) {
                    double an = t * 0.5 + i * Math.PI / 4;
                    dot(v, a, at.clone().add(Math.cos(an) * rad, (t - 10) * 0.03, Math.sin(an) * rad));
                }
            });
            case "rayo" -> {
                Location p = base.clone().add(0, 9, 0);
                while (p.getY() > base.getY()) {
                    Location n = p.clone().add(r.nextDouble(-0.6, 0.6), -r.nextDouble(0.7, 1.3), r.nextDouble(-0.6, 0.6));
                    if (n.getY() < base.getY()) n.setY(base.getY());
                    Vector step = n.toVector().subtract(p.toVector());
                    for (int s = 0; s < 6; s++) dot(v, a, p.clone().add(step.clone().multiply(s / 6.0)));
                    p = n;
                }
                cloud(v, a, base.clone().add(0, 0.2, 0), 25, 0.5, 0.1, 0.5, 0.1);
            }
            case "implosion" -> anim(18, t -> {
                if (t < 16) sphere(v, a, at, 1.7 * (1 - t / 16.0), 26);
                else if (t == 16) {
                    cloud(v, b != null ? b : a, at, 70, 0.1, 0.1, 0.1, 0.4);
                    cloud(v, a, at, 30, 0.6, 0.6, 0.6, 0.05);
                }
            });
            case "pilar" -> anim(20, t -> {
                double top = t * 0.4;
                for (double y = Math.max(0, top - 1.2); y <= top; y += 0.2) dot(v, a, base.clone().add(0, y, 0));
                if (t % 5 == 0) ring(v, b != null ? b : a, base.clone().add(0, 0.1, 0), 0.8, 16);
            });
            case "explosion" -> cloud(v, a, at, 3, 0.4, 0.4, 0.4, 0);
            case "nube" -> anim(16, t -> {
                if (t % 4 != 0) return;
                cloud(v, a, base.clone().add(0, 2.4, 0), 18, 0.6, 0.15, 0.6, 0.01);
            });
            default -> cloud(v, a, at, 40, 0.3, 0.45, 0.3, 0.15);
        }
    }

    // =====================================================================
    //  Flechas
    // =====================================================================

    /** Un paso del rastro: l = posicion de la flecha, vel = su velocidad, t = ticks desde el disparo. */
    public void trailTick(Cosmetic c, Location l, Vector vel, int t, Collection<Player> v) {
        Fx a = fx(c.particle(), c.color(), c.color2());
        Fx b = c.particle2() == null ? null : fx(c.particle2(), c.color(), c.color2());
        Vector dir = vel.lengthSquared() < 1e-6 ? new Vector(0, 0, 1) : vel.clone().normalize();
        Vector u = dir.clone().crossProduct(Math.abs(dir.getY()) > 0.9 ? new Vector(1, 0, 0) : new Vector(0, 1, 0)).normalize();
        Vector w = dir.clone().crossProduct(u).normalize();
        boolean usedB = false;
        switch (c.shape()) {
            case "helice" -> dot(v, a, around(l, u, w, t * 0.9, 0.25));
            case "doble" -> {
                dot(v, a, around(l, u, w, t * 0.9, 0.28));
                dot(v, b != null ? b : a, around(l, u, w, t * 0.9 + Math.PI, 0.28));
                usedB = true;
            }
            case "anillo" -> {
                if (t % 3 == 0) for (int i = 0; i < 8; i++) dot(v, a, around(l, u, w, i * Math.PI / 4, 0.3));
                else dot(v, a, l);
            }
            case "chispas" -> cloud(v, a, l, 3, 0.12, 0.12, 0.12, 0.02);
            case "espiral" -> {
                dot(v, a, around(l, u, w, t * 0.6, 0.45));
                dot(v, a, around(l, u, w, t * 0.6 + Math.PI, 0.45));
                if (b != null) dot(v, b, l);
                usedB = true;
            }
            case "nube" -> cloud(v, a, l, 4, 0.2, 0.2, 0.2, 0);
            default -> cloud(v, a, l, 2, 0.02, 0.02, 0.02, 0);
        }
        if (b != null && !usedB && t % 2 == 0) dot(v, b, l);
    }

    /** Vista previa de un rastro: una flecha imaginaria que cruza de from en direccion step (bloques por tick). */
    public void previewTrail(Cosmetic c, Location from, Vector step, Collection<Player> v) {
        List<Player> list = new ArrayList<>(v);
        for (Player p : list) p.playSound(from, "entity.arrow.shoot", 0.6f, 1f);
        anim(20, t -> trailTick(c, from.clone().add(step.clone().multiply(t)), step, t, list));
    }

    // =====================================================================
    //  Ayudas
    // =====================================================================

    private static Location around(Location l, Vector u, Vector w, double ang, double rad) {
        return l.clone().add(u.clone().multiply(Math.cos(ang) * rad)).add(w.clone().multiply(Math.sin(ang) * rad));
    }

    private void anim(int ticks, IntConsumer step) {
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                try {
                    step.accept(t);
                } catch (RuntimeException e) {
                    cancel();
                    return;
                }
                if (++t >= ticks) cancel();
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private static void ring(List<Player> v, Fx f, Location c, double rad, int n) {
        for (int i = 0; i < n; i++) {
            double an = i * 2 * Math.PI / n;
            dot(v, f, c.clone().add(Math.cos(an) * rad, 0, Math.sin(an) * rad));
        }
    }

    private static void sphere(List<Player> v, Fx f, Location c, double rad, int n) {
        double g = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < n; i++) {
            double y = 1 - (i / (double) (n - 1)) * 2;
            double rr = Math.sqrt(1 - y * y);
            double th = g * i;
            dot(v, f, c.clone().add(Math.cos(th) * rr * rad, y * rad, Math.sin(th) * rr * rad));
        }
    }

    private static void dot(Collection<? extends Player> v, Fx f, Location l) { cloud(v, f, l, 1, 0, 0, 0, 0); }

    /** Particula que sale en una direccion (las que tienen movimiento: flame, end_rod, soul...). */
    private static void move(List<Player> v, Fx f, Location l, Vector d, double speed) {
        for (Player p : v) {
            try {
                p.spawnParticle(f.p(), l, 0, d.getX(), d.getY(), d.getZ(), speed, f.d());
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static void cloud(Collection<? extends Player> v, Fx f, Location l, int n, double ox, double oy, double oz, double speed) {
        for (Player p : v) {
            if (!p.isOnline() || p.getWorld() != l.getWorld()) continue;
            try {
                p.spawnParticle(f.p(), l, n, ox, oy, oz, f.p() == Particle.NOTE ? 1 : speed, f.d());
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static void sound(List<Player> v, Location at, Cosmetic c) {
        if (c.sound() == null || c.sound().isBlank()) return;
        String key = c.sound().toLowerCase(Locale.ROOT);
        for (Player p : v) {
            try {
                p.playSound(at, key, c.volume(), c.pitch());
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static Fx fx(String name, String c1, String c2) {
        Particle p;
        try {
            p = Particle.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            p = Particle.FLAME;
        }
        Class<?> t = p.getDataType();
        Object d = null;
        if (t == Void.class) d = null;
        else if (t == Particle.DustOptions.class) d = new Particle.DustOptions(color(c1, 0x3aa0ff), 1.3f);
        else if (t == Particle.DustTransition.class) d = new Particle.DustTransition(color(c1, 0x3aa0ff), color(c2 != null ? c2 : c1, 0xffffff), 1.3f);
        else if (t == Color.class) d = color(c1, 0xffffff);
        else if (t == BlockData.class) d = material(c1, Material.REDSTONE_BLOCK, true).createBlockData();
        else if (t == ItemStack.class) d = new ItemStack(material(c1, Material.BONE, false));
        else if (t == Float.class) d = 0f;
        else if (t == Integer.class) d = 0;
        else p = Particle.FLAME;
        return new Fx(p, d);
    }

    private static Color color(String s, int def) {
        if (s != null && s.startsWith("#")) {
            try {
                return Color.fromRGB(Integer.parseInt(s.substring(1), 16) & 0xffffff);
            } catch (NumberFormatException ignored) {
            }
        }
        return Color.fromRGB(def);
    }

    private static Material material(String s, Material def, boolean block) {
        Material m = s == null ? null : Material.matchMaterial(s);
        if (m == null || (block ? !m.isBlock() : !m.isItem())) return def;
        return m;
    }
}
