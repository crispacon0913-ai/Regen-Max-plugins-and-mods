package com.lostworld.carros;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * El balon grande estilo Rocket League. Fisica propia (la misma base que el balon de futbol de LostWorldFutbol)
 * mas el golpe de los carros: el rebote sale en la linea que va del centro del carro al punto de contacto,
 * con mas potencia en las esquinas y durante una voltereta.
 */
public final class Balon {

    /** Numeros del balon (config.yml > balon). */
    public static final class Ajuste {
        public double radio = 1.25;
        public double gravedad = 0.03;
        public double roceAire = 0.996;
        public double roceSuelo = 0.985;
        public double reboteSuelo = 0.72;
        public double rebotePared = 0.78;
        public double velocidadMax = 2.4;
        // golpe del carro
        public double potenciaBase = 0.22;     // golpe minimo al tocar
        public double potenciaVelocidad = 1.15; // cuanto de la velocidad de acercamiento pasa al balon
        public double arrastre = 0.35;          // cuanto de la velocidad del carro se suma siempre
        public double esquina = 1.5;            // multiplicador maximo al pegar con una esquina
        public double voltereta = 1.45;         // multiplicador durante la voltereta
        public double subir = 0.18;             // empuje extra hacia arriba en cada golpe
        public String textura = "";

        public static Ajuste leer(ConfigurationSection s) {
            Ajuste a = new Ajuste();
            if (s == null) return a;
            a.radio = s.getDouble("radio", a.radio);
            a.gravedad = s.getDouble("gravedad", a.gravedad);
            a.roceAire = s.getDouble("roce-aire", a.roceAire);
            a.roceSuelo = s.getDouble("roce-suelo", a.roceSuelo);
            a.reboteSuelo = s.getDouble("rebote-suelo", a.reboteSuelo);
            a.rebotePared = s.getDouble("rebote-pared", a.rebotePared);
            a.velocidadMax = s.getDouble("velocidad-max", a.velocidadMax);
            a.potenciaBase = s.getDouble("golpe.base", a.potenciaBase);
            a.potenciaVelocidad = s.getDouble("golpe.velocidad", a.potenciaVelocidad);
            a.arrastre = s.getDouble("golpe.arrastre", a.arrastre);
            a.esquina = s.getDouble("golpe.esquina", a.esquina);
            a.voltereta = s.getDouble("golpe.voltereta", a.voltereta);
            a.subir = s.getDouble("golpe.subir", a.subir);
            a.textura = s.getString("textura", "");
            return a;
        }
    }

    static final String TEXTURA_DEFECTO = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzhlNGE3MGI3YmJjZDdhOGMzMjJkNTIyNTIwNDkxYTI3ZWE2YjgzZDYwZWNmOTYxZDJiNGVmYmJmOWY2MDVkIn19fQ==";
    private static final UUID PROFILE_ID = UUID.fromString("6f1b3c1e-6a43-4b8e-9a51-f0fb01a11a01");

    private final LostWorldCarros plugin;
    private final World world;
    private final Ajuste a;
    final double r;
    double x, y, z;
    double vx, vy, vz;
    double ox, oy, oz; // giro visible
    private final Quaternionf rot = new Quaternionf();
    boolean onGround;
    private ItemDisplay root;
    private final Map<UUID, Integer> enfriar = new HashMap<>(); // carro -> ticks sin volver a golpear

    Balon(LostWorldCarros plugin, Location centro) {
        this.plugin = plugin;
        this.world = centro.getWorld();
        this.a = plugin.balonAjuste();
        this.r = a.radio;
        this.x = centro.getX();
        this.y = centro.getY();
        this.z = centro.getZ();
        spawn();
    }

    private void spawn() {
        float scale = (float) (4 * r); // la cabeza mide 0.5 bloques
        world.getChunkAt(new Location(world, x, y, z)).load(true);   // si el chunk esta descargado el balon no aparece
        root = world.spawn(new Location(world, x, y - r, z), ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(cabeza(a.textura));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setTeleportDuration(2);
            d.setInterpolationDuration(2);
            d.setViewRange(2.5f);
            d.setShadowRadius((float) r);
            d.setShadowStrength(0.8f);
            d.setTransformation(transform(new Quaternionf(), scale));
            d.addScoreboardTag(Carro.TAG);
            d.addScoreboardTag("lwcarros_balon");
        });
    }

    private Transformation transform(Quaternionf q, float scale) {
        Vector3f c = new Vector3f(0, (float) r, 0);
        return new Transformation(c, new Quaternionf(q), new Vector3f(scale, scale, scale), new Quaternionf());
    }

    static ItemStack cabeza(String textura) {
        ItemStack it = new ItemStack(Material.PLAYER_HEAD);
        if (it.getItemMeta() instanceof SkullMeta meta) {
            String t = textura == null || textura.isBlank() ? TEXTURA_DEFECTO : textura.trim();
            if (t.startsWith("http")) {
                if (t.startsWith("http://")) t = "https://" + t.substring(7);
                t = b64("{\"textures\":{\"SKIN\":{\"url\":\"" + t + "\"}}}");
            } else if (t.matches("[0-9a-fA-F]{40,}")) {
                t = b64("{\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net/texture/" + t + "\"}}}");
            }
            PlayerProfile prof = Bukkit.createProfile(PROFILE_ID, "balonrl");
            prof.setProperty(new ProfileProperty("textures", t));
            meta.setPlayerProfile(prof);
            it.setItemMeta(meta);
        }
        return it;
    }

    private static String b64(String s) { return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8)); }

    public Location centro() { return new Location(world, x, y, z); }

    public boolean valido() { return root != null && root.isValid(); }

    /** Pone el balon quieto en ese punto (saque). */
    public void poner(Location l) {
        this.x = l.getX();
        this.y = l.getY();
        this.z = l.getZ();
        this.vx = 0;
        this.vy = 0;
        this.vz = 0;
        this.onGround = false;
        if (root != null) root.teleport(new Location(world, x, y - r, z));
    }

    public void quitar() {
        if (root != null) root.remove();
        root = null;
    }

    private boolean tapado(double cx, double cy, double cz) {
        return world.hasCollisionsIn(new BoundingBox(cx - r, cy - r, cz - r, cx + r, cy + r, cz + r));
    }

    // ------------------------------------------------------------------ tick

    void tick(List<Carro> carros) {
        if (!valido()) return;
        golpes(carros);
        fisica();
        dibujar();
    }

    private void fisica() {
        if (tapado(x, y, z)) {
            y += 0.25;
            vy = Math.max(vy, 0);
            return;
        }
        vy -= a.gravedad;
        vx *= a.roceAire;
        vy *= a.roceAire;
        vz *= a.roceAire;
        if (onGround) {
            vx *= a.roceSuelo;
            vz *= a.roceSuelo;
        }
        double sp = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (sp > a.velocidadMax) {
            double k = a.velocidadMax / sp;
            vx *= k; vy *= k; vz *= k;
        }
        int n = Math.max(1, Math.min(24, (int) Math.ceil(sp / (r * 0.6))));
        boolean hitX = false, hitY = false, hitZ = false;
        double dx = vx / n, dy = vy / n, dz = vz / n;
        double iY = vy, iX = vx, iZ = vz;
        for (int i = 0; i < n; i++) {
            if (!hitY && dy != 0) { if (tapado(x, y + dy, z)) hitY = true; else y += dy; }
            if (!hitX && dx != 0) { if (tapado(x + dx, y, z)) hitX = true; else x += dx; }
            if (!hitZ && dz != 0) { if (tapado(x, y, z + dz)) hitZ = true; else z += dz; }
        }
        boolean era = onGround;
        if (hitY) {
            if (vy < 0) {
                vy = -vy * a.reboteSuelo;
                if (vy < 0.07) vy = 0;
            } else vy = -vy * a.rebotePared;
        }
        if (hitX) vx = -vx * a.rebotePared;
        if (hitZ) vz = -vz * a.rebotePared;
        onGround = vy <= 0.0001 && tapado(x, y - 0.04, z);
        if (onGround && vy < 0) vy = 0;
        double hit = 0;
        if (hitY && iY < -0.15) hit = -iY;
        if (hitX) hit = Math.max(hit, Math.abs(iX));
        if (hitZ) hit = Math.max(hit, Math.abs(iZ));
        if (hit > 0.15 || (onGround && !era && iY < -0.2)) {
            float vol = (float) Math.min(1.0, 0.3 + hit * 0.6);
            world.playSound(centro(), Sound.BLOCK_WOOL_STEP, vol, 0.9f);
        }
        if (onGround && Math.hypot(vx, vz) < 0.004) { vx = 0; vz = 0; }
        girar();
        if (sp > 1.2) world.spawnParticle(Particle.CLOUD, x, y, z, 1, 0.05, 0.05, 0.05, 0.0);
    }

    private void girar() {
        double tx = 0, ty = 0, tz = 0;
        if (onGround) {
            double hs = Math.hypot(vx, vz);
            if (hs > 0.01) {
                double ang = hs / r * 0.5;
                tx = vz / hs * ang;
                tz = -vx / hs * ang;
            }
        } else {
            tx = ox * 0.99;
            tz = oz * 0.99;
        }
        double k = onGround ? 0.35 : 0.15;
        ox += (tx - ox) * k;
        oy += (ty - oy) * k;
        oz += (tz - oz) * k;
        double ang = Math.sqrt(ox * ox + oy * oy + oz * oz);
        double max = Math.toRadians(35);
        if (ang > max) { ox *= max / ang; oy *= max / ang; oz *= max / ang; ang = max; }
        if (ang > 1e-4) {
            Quaternionf q = new Quaternionf().fromAxisAngleRad((float) (ox / ang), (float) (oy / ang), (float) (oz / ang), (float) ang);
            q.mul(rot, rot);
            rot.normalize();
        }
    }

    private void dibujar() {
        Mover.move(root, new Location(world, x, y - r, z));
        root.setInterpolationDelay(0);
        root.setInterpolationDuration(2);
        root.setTransformation(transform(rot, (float) (4 * r)));
    }

    // ------------------------------------------------------------------ golpe de carros

    private void golpes(List<Carro> carros) {
        enfriar.replaceAll((k, v) -> v - 1);
        enfriar.values().removeIf(v -> v <= 0);
        for (Carro c : carros) {
            if (c.posicion().getWorld() != world) continue;
            if (enfriar.containsKey(c.id)) continue;
            Location p = c.posicion();
            double[][] base = c.base3();
            double[] u = base[1];
            double hh = c.modelo.alto / 2;
            double[] res = impulsoOBB(p.getX() + u[0] * hh, p.getY() + u[1] * hh, p.getZ() + u[2] * hh,
                    base[0], base[1], base[2],
                    c.modelo.ancho / 2, hh, c.modelo.largo / 2, c.velocidad3(),
                    x, y, z, r, new double[]{vx, vy, vz}, a, c.enVoltereta());
            if (res == null) continue;
            vx = res[0]; vy = res[1]; vz = res[2];
            x = res[3]; y = res[4]; z = res[5];
            enfriar.put(c.id, 3);
            double fuerza = res[6];
            float vol = (float) Math.min(1.0, 0.4 + fuerza);
            world.playSound(centro(), Sound.ENTITY_GENERIC_EXPLODE, vol * 0.25f, 1.7f);
            world.playSound(centro(), Sound.BLOCK_WOOL_STEP, vol, 0.7f);
            world.spawnParticle(Particle.CRIT, x, y, z, (int) (4 + fuerza * 10), 0.2, 0.2, 0.2, 0.1);
            if (fuerza > 0.9) world.spawnParticle(Particle.EXPLOSION, x, y, z, 1);
        }
    }

    /**
     * Matematica pura del golpe (se prueba fuera del servidor).
     * El carro es una caja orientada (hitbox simple, como en Rocket League). Si el balon la toca:
     * direccion = del centro del carro al punto de contacto; potencia = base + velocidad de acercamiento,
     * multiplicada por esquina (contacto lejos del centro en X y Z a la vez) y por voltereta.
     * Devuelve {vx,vy,vz, x,y,z, fuerza} del balon, o null si no hay contacto.
     */
    public static double[] impulso(double cx, double cy, double cz, float yawDeg,
                            double ancho, double alto, double largo, double[] velCarro,
                            double bx, double by, double bz, double r, double[] velBalon,
                            Ajuste a, boolean voltereta) {
        double yaw = Math.toRadians(yawDeg);
        double[] l = {Math.cos(yaw), 0, Math.sin(yaw)};
        double[] u = {0, 1, 0};
        double[] f = {-Math.sin(yaw), 0, Math.cos(yaw)};
        return impulsoOBB(cx, cy + alto / 2, cz, l, u, f, ancho / 2, alto / 2, largo / 2,
                velCarro, bx, by, bz, r, velBalon, a, voltereta);
    }

    /**
     * Matematica pura del golpe (se prueba fuera del servidor). El carro es una caja orientada
     * (centro cx,cy,cz; ejes izquierda/arriba/adelante; medios anchos hw,hh,hl), tambien si esta
     * en una pared o dando una voltereta. Si el balon la toca: direccion = del centro del carro al
     * punto de contacto, potencia = base + acercamiento, por esquina y por voltereta.
     * Devuelve {vx,vy,vz, x,y,z, fuerza} del balon, o null si no hay contacto.
     */
    public static double[] impulsoOBB(double cx, double cy, double cz,
                            double[] l, double[] u, double[] f,
                            double hw, double hh, double hl, double[] velCarro,
                            double bx, double by, double bz, double r, double[] velBalon,
                            Ajuste a, boolean voltereta) {
        double dx = bx - cx, dy = by - cy, dz = bz - cz;
        double li = dx * l[0] + dy * l[1] + dz * l[2];
        double ui = dx * u[0] + dy * u[1] + dz * u[2];
        double fi = dx * f[0] + dy * f[1] + dz * f[2];
        double qi = Math.max(-hw, Math.min(hw, li));
        double qu = Math.max(-hh, Math.min(hh, ui));
        double qf = Math.max(-hl, Math.min(hl, fi));
        double wx = cx + l[0] * qi + u[0] * qu + f[0] * qf;
        double wy = cy + l[1] * qi + u[1] * qu + f[1] * qf;
        double wz = cz + l[2] * qi + u[2] * qu + f[2] * qf;
        double ddx = bx - wx, ddy = by - wy, ddz = bz - wz;
        double dist2 = ddx * ddx + ddy * ddy + ddz * ddz;
        if (dist2 > r * r) return null;
        // direccion: del centro del carro al punto de contacto (la "linea imaginaria" de Rocket League)
        double nx = wx - cx, ny = wy - cy, nz = wz - cz;
        double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl < 1e-6) {
            nx = f[0];
            ny = f[1] + 0.3;
            nz = f[2];
            nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        }
        nx /= nl; ny /= nl; nz /= nl;
        // sesgo hacia arriba para que el balon se levante en vez de clavarse al piso
        ny = Math.max(ny, -0.25) + a.subir;
        nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        nx /= nl; ny /= nl; nz /= nl;
        double acerc = (velCarro[0] - velBalon[0]) * nx + (velCarro[1] - velBalon[1]) * ny + (velCarro[2] - velBalon[2]) * nz;
        if (acerc < 0) acerc = 0;
        double esq = Math.min(1, Math.abs(qi) / hw) * Math.min(1, Math.abs(qf) / hl);
        double mult = (1 + (a.esquina - 1) * esq) * (voltereta ? a.voltereta : 1);
        double fuerza = (a.potenciaBase + acerc * a.potenciaVelocidad) * mult;
        double nvx = velBalon[0] + nx * fuerza + velCarro[0] * a.arrastre;
        double nvy = velBalon[1] + ny * fuerza + Math.max(0, velCarro[1]) * a.arrastre;
        double nvz = velBalon[2] + nz * fuerza + velCarro[2] * a.arrastre;
        double sp = Math.sqrt(nvx * nvx + nvy * nvy + nvz * nvz);
        if (sp > a.velocidadMax) {
            nvx *= a.velocidadMax / sp;
            nvy *= a.velocidadMax / sp;
            nvz *= a.velocidadMax / sp;
        }
        double d = Math.sqrt(dist2);
        double nbx, nby, nbz;
        if (d < 1e-6) {
            nbx = wx + nx * (r + 0.05);
            nby = wy + ny * (r + 0.05);
            nbz = wz + nz * (r + 0.05);
        } else {
            nbx = wx + ddx / d * (r + 0.05);
            nby = wy + ddy / d * (r + 0.05);
            nbz = wz + ddz / d * (r + 0.05);
        }
        return new double[]{nvx, nvy, nvz, nbx, nby, nbz, fuerza};
    }
}
