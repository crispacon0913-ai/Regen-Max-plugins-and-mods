package com.lostworld.carros;

import com.destroystokyo.paper.entity.ai.MobGoals;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Un carro en el mundo. Dos formas de manejar: SERVIDOR (fisica propia) y MONTURA (caballo invisible, lo mueve el cliente). */
public final class Carro {

    public enum Modo { SERVIDOR, MONTURA }

    public static final String TAG = "lwcarros";

    private final LostWorldCarros plugin;
    public final Modelo modelo;
    public final Modo modo;
    public final UUID id = UUID.randomUUID();
    private final Fisica fisica;
    private final World world;

    private Entity raiz;                 // ItemDisplay (servidor) o Horse (montura)
    private Interaction clic;            // solo servidor
    private final List<Display> piezas = new ArrayList<>();
    private final List<Transformation> ultimas = new ArrayList<>();
    private double giroRueda;
    private double vueltaRueda;
    private Location antes;              // montura: para medir la velocidad
    private double velMontura;
    private double turboMontura = 1.0;
    private boolean vivo = true;
    private int sinConductor;
    // carreras: los pone el minijuego
    public boolean congelado;            // cuenta regresiva: no se mueve
    public boolean sinTurbo;             // Ctrl no da turbo (se usa para los poderes)
    public boolean sinSalto;
    public int aturdido;                 // ticks dando vueltas sin control (le pegaron)
    public String hudExtra;              // se agrega a la barra de velocidad
    /** Teclas de un bot: si no hay conductor y esto no es null, el carro se maneja solo. */
    public Fisica.Teclas piloto;

    Carro(LostWorldCarros plugin, Modelo modelo, Modo modo, Location donde) {
        this.plugin = plugin;
        this.modelo = modelo;
        this.modo = modo;
        this.world = donde.getWorld();
        this.fisica = new Fisica(plugin.ajustes(), modelo.ancho, modelo.alto, modelo.largo);
        fisica.x = donde.getX();
        fisica.y = donde.getY();
        fisica.z = donde.getZ();
        fisica.yaw = donde.getYaw();
        if (modo == Modo.SERVIDOR) crearServidor(); else crearMontura(donde);
        actualizarPiezas(true);
    }

    // ------------------------------------------------------------------ crear

    private void crearServidor() {
        Location l = raizServidor();
        int suav = plugin.ajustes().suavizado;
        raiz = world.spawn(l, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setTeleportDuration(suav);
            d.addScoreboardTag(TAG);
            d.addScoreboardTag(TAG + "_" + id);
        });
        for (Modelo.Pieza p : modelo.piezas) {
            Display d = crearPieza(p, l);
            raiz.addPassenger(d);
            piezas.add(d);
            ultimas.add(null);
        }
        clic = world.spawn(new Location(world, fisica.x, fisica.y, fisica.z), Interaction.class, i -> {
            i.setPersistent(false);
            i.setInteractionWidth((float) Math.max(modelo.ancho, Math.min(modelo.largo, modelo.ancho + 1.0)));
            i.setInteractionHeight((float) modelo.alto);
            i.setResponsive(true);
            i.addScoreboardTag(TAG);
            i.addScoreboardTag(TAG + "_" + id);
        });
    }

    private void crearMontura(Location donde) {
        LostWorldCarros.Montura cfg = plugin.montura();
        Location l = donde.clone();
        l.setPitch(0);
        raiz = world.spawn(l, Horse.class, h -> {
            h.setPersistent(false);
            h.setRemoveWhenFarAway(false);
            h.setAdult();
            h.setTamed(true);
            h.getInventory().setSaddle(new ItemStack(Material.SADDLE));
            h.setInvisible(true);
            h.setSilent(true);
            h.setInvulnerable(true);
            h.setCollidable(false);
            h.setAgeLock(true);
            atributo(h, Attribute.MOVEMENT_SPEED, cfg.velocidad);
            atributo(h, Attribute.STEP_HEIGHT, cfg.escalon);
            atributo(h, Attribute.JUMP_STRENGTH, cfg.salto);
            atributo(h, Attribute.SCALE, cfg.escala);
            h.addScoreboardTag(TAG);
            h.addScoreboardTag(TAG + "_" + id);
        });
        try {
            MobGoals goals = Bukkit.getMobGoals();
            goals.removeAllGoals((Horse) raiz);
        } catch (Throwable ignored) {
            // sin Paper MobGoals: el caballo puede pasear un poco sin conductor
        }
        for (Modelo.Pieza p : modelo.piezas) {
            Display d = crearPieza(p, l);
            raiz.addPassenger(d);
            piezas.add(d);
            ultimas.add(null);
        }
        antes = l.clone();
    }

    private static void atributo(LivingEntity e, Attribute a, double v) {
        AttributeInstance i = e.getAttribute(a);
        if (i != null) i.setBaseValue(v);
    }

    private Display crearPieza(Modelo.Pieza p, Location l) {
        // yaw 0: el giro del carro va solo en la transformacion; si la entidad naciera girada, se sumarian los dos
        Location l0 = l.clone();
        l0.setYaw(0);
        l0.setPitch(0);
        Display d;
        if (p.esItem) {
            d = world.spawn(l0, ItemDisplay.class, it -> {
                ItemStack s = new ItemStack(Material.PAPER);
                ItemMeta meta = s.getItemMeta();
                meta.setItemModel(p.itemModel);
                s.setItemMeta(meta);
                it.setItemStack(s);
                it.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            });
        } else {
            d = world.spawn(l0, BlockDisplay.class, b -> b.setBlock(p.bloque.createBlockData()));
        }
        d.setPersistent(false);
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(plugin.ajustes().suavizado);
        d.setViewRange(plugin.getConfig().getInt("distancia-vista", 96) / 64f);
        d.addScoreboardTag(TAG);
        d.addScoreboardTag(TAG + "_" + id);
        return d;
    }

    // ------------------------------------------------------------------ tick

    boolean vivo() { return vivo; }

    public Entity raiz() { return raiz; }

    public Entity clic() { return clic; }

    public Player conductor() {
        if (raiz == null) return null;
        for (Entity e : raiz.getPassengers()) if (e instanceof Player p) return p;
        return null;
    }

    public boolean subir(Player p) {
        if (!vivo || conductor() != null) return false;
        if (p.isInsideVehicle()) p.leaveVehicle();
        if (modo == Modo.MONTURA) {
            // el que controla es el primer pasajero: sacamos las piezas, subimos al jugador y las volvemos a poner
            for (Display d : piezas) raiz.removePassenger(d);
            boolean ok = raiz.addPassenger(p);
            for (Display d : piezas) raiz.addPassenger(d);
            return ok;
        }
        return raiz.addPassenger(p);
    }

    /** Donde dejar al jugador al bajarse: al lado izquierdo del carro. */
    public Location salida() {
        double yaw = Math.toRadians(fisica.yaw);
        double lx = Math.cos(yaw), lz = Math.sin(yaw);
        double d = modelo.ancho / 2 + 0.7;
        Location base = posicion();
        Location l = new Location(world, base.getX() + lx * d, base.getY() + 0.1, base.getZ() + lz * d, fisica.yaw, 0);
        if (!l.getBlock().isPassable() || !l.clone().add(0, 1, 0).getBlock().isPassable()) l = base.clone().add(0, modelo.alto + 0.2, 0);
        return l;
    }

    /** Velocidad del carro en bloques por tick (para el golpe al balon). */
    public double[] velocidad3() {
        if (modo == Modo.SERVIDOR) return fisica.velocidad3();
        double yaw = Math.toRadians(fisica.yaw);
        return new double[]{-Math.sin(yaw) * velMontura, 0, Math.cos(yaw) * velMontura};
    }

    /** Ejes del carro en el mundo: izquierda, arriba, adelante (para el golpe al balon). */
    public double[][] base3() {
        if (modo == Modo.SERVIDOR) return new double[][]{fisica.izquierda3(), fisica.arriba3(), fisica.adelante3()};
        double yaw = Math.toRadians(fisica.yaw);
        return new double[][]{{Math.cos(yaw), 0, Math.sin(yaw)}, {0, 1, 0}, {-Math.sin(yaw), 0, Math.cos(yaw)}};
    }

    public boolean enVoltereta() { return modo == Modo.SERVIDOR && fisica.volteretaTicks > 0; }

    /** Golpe de otro carro (choque): cambia la velocidad. */
    void empujon(double dvx, double dvz) {
        if (modo != Modo.SERVIDOR || fisica.enPared()) return;
        fisica.vx += dvx;
        fisica.vz += dvz;
    }

    public Location posicion() {
        if (modo == Modo.MONTURA && raiz != null) return raiz.getLocation();
        return new Location(world, fisica.x, fisica.y, fisica.z, fisica.yaw, 0);
    }

    void tick() {
        if (!vivo) return;
        if (raiz == null || !raiz.isValid()) { quitar(); return; }
        for (Display d : piezas) if (!d.isValid()) { quitar(); return; }
        if (modo == Modo.SERVIDOR) tickServidor(); else tickMontura();
    }

    private void tickServidor() {
        Player p = conductor();
        Fisica.Teclas t = new Fisica.Teclas();
        if (p != null) {
            org.bukkit.Input in = p.getCurrentInput();
            t.adelante = in.isForward();
            t.atras = in.isBackward();
            t.izquierda = in.isLeft();
            t.derecha = in.isRight();
            t.salto = in.isJump();
            t.turbo = in.isSprint();
            Ajustes a = plugin.ajustes();
            if (a.invertirGiro) { boolean x = t.izquierda; t.izquierda = t.derecha; t.derecha = x; }
            if (a.invertirMarcha) { boolean x = t.adelante; t.adelante = t.atras; t.atras = x; }
            sinConductor = 0;
        } else if (piloto != null) {
            t.adelante = piloto.adelante;
            t.atras = piloto.atras;
            t.izquierda = piloto.izquierda;
            t.derecha = piloto.derecha;
            t.salto = piloto.salto;
            t.turbo = piloto.turbo;
            sinConductor = 0;
        } else {
            sinConductor++;
        }
        if (sinTurbo) t.turbo = false;
        if (sinSalto) t.salto = false;
        if (congelado) {
            t = new Fisica.Teclas();
            fisica.vx = 0;
            fisica.vz = 0;
        }
        if (aturdido > 0) {
            aturdido--;
            t = new Fisica.Teclas();
            float nuevo = fisica.yaw + 30;
            if (!fisica.choca((a, b, c, d, e, f) -> world.hasCollisionsIn(new BoundingBox(a, b, c, d, e, f)),
                    fisica.x, fisica.y + 0.01, fisica.z, nuevo)) fisica.yaw = nuevo;
            fisica.vx *= 0.93;
            fisica.vz *= 0.93;
            sinConductor = 0;
        }
        // no avanzar hacia chunks sin cargar
        int cx = (int) Math.floor(fisica.x + fisica.vx * 3) >> 4, cz = (int) Math.floor(fisica.z + fisica.vz * 3) >> 4;
        if (!world.isChunkLoaded(cx, cz)) { fisica.vx = 0; fisica.vz = 0; }
        if (p == null && sinConductor > 2 && Math.abs(fisica.velocidad()) < 0.002 && fisica.enSuelo && Math.abs(fisica.vy) < 0.01) {
            return; // estacionado: no gastar nada
        }
        fisica.tick(t, (a, b, c, d, e, f) -> world.hasCollisionsIn(new BoundingBox(a, b, c, d, e, f)));
        if (fisica.y < world.getMinHeight() - 16) { quitar(); return; }

        Mover.move(raiz, raizServidor());
        if (clic != null && clic.isValid()) Mover.move(clic, new Location(world, fisica.x, fisica.y, fisica.z));
        double v = fisica.velocidad();
        vueltaRueda += clampSpin(v);
        giroRueda = fisica.giro;
        actualizarPiezas(false);
        empujar(v);
        if (fisica.choqueFuerte) world.playSound(raizServidor(), Sound.ENTITY_IRON_GOLEM_HURT, 0.6f, 0.6f);
        if (p != null) hud(p, fisica.rapidez(), fisica.turbo, fisica.usandoTurbo);
    }

    private void tickMontura() {
        Location l = raiz.getLocation();
        Player p = conductor();
        double dx = l.getX() - antes.getX(), dz = l.getZ() - antes.getZ();
        velMontura = velMontura * 0.5 + Math.hypot(dx, dz) * 0.5;
        double yawRad = Math.toRadians(l.getYaw());
        double avance = dx * -Math.sin(yawRad) + dz * Math.cos(yawRad);
        LostWorldCarros.Montura cfg = plugin.montura();
        boolean turbo = false;
        if (p != null) {
            org.bukkit.Input in = p.getCurrentInput();
            turbo = in.isSprint() && turboMontura > 0.0001;
        }
        if (turbo) turboMontura = Math.max(0, turboMontura - plugin.ajustes().turboGasto);
        else turboMontura = Math.min(1, turboMontura + plugin.ajustes().turboRecarga);
        AttributeInstance spd = ((Horse) raiz).getAttribute(Attribute.MOVEMENT_SPEED);
        if (spd != null) {
            double quiero = cfg.velocidad * (turbo ? cfg.turbo : 1.0);
            if (Math.abs(spd.getBaseValue() - quiero) > 1e-6) spd.setBaseValue(quiero);
        }
        fisica.x = l.getX();
        fisica.y = l.getY();
        fisica.z = l.getZ();
        fisica.yaw = l.getYaw();
        // en montura se gira con el raton: las ruedas siguen al cambio de direccion
        float dYaw = l.getYaw() - antes.getYaw();
        while (dYaw > 180) dYaw -= 360;
        while (dYaw < -180) dYaw += 360;
        double objetivoGiro = Math.max(-1, Math.min(1, -dYaw / 8.0));
        giroRueda += (objetivoGiro - giroRueda) * 0.35;
        vueltaRueda += clampSpin(avance);
        actualizarPiezas(false);
        empujar(velMontura);
        antes = l.clone();
        if (p != null) hud(p, velMontura, turboMontura, turbo);
    }

    private double clampSpin(double v) {
        if (!modelo.ruedasGiran) return 0;
        double r = 0.35;
        for (Modelo.Pieza pz : modelo.piezas) if (pz.rueda != Modelo.Rueda.NO) { r = Math.max(0.1, pz.radio); break; }
        double a = v / r;
        return Math.max(-0.9, Math.min(0.9, a)); // mas rapido se ve raro con la interpolacion
    }

    private Location raizServidor() {
        double[] l = fisica.izquierda3(), u = fisica.arriba3(), f = fisica.adelante3();
        double[] s = modelo.asiento;
        return new Location(world,
                fisica.x + l[0] * s[0] + u[0] * s[1] + f[0] * s[2],
                fisica.y + l[1] * s[0] + u[1] * s[1] + f[1] * s[2],
                fisica.z + l[2] * s[0] + u[2] * s[1] + f[2] * s[2], fisica.yaw, 0);
    }

    private void actualizarPiezas(boolean forzar) {
        float yaw = modo == Modo.MONTURA ? raiz.getLocation().getYaw() : fisica.yaw;
        Quaternionf qCar;
        if (modo == Modo.SERVIDOR) {
            double[] l = fisica.izquierda3(), u = fisica.arriba3(), f = fisica.adelante3();
            qCar = new Quaternionf().setFromNormalized(new org.joml.Matrix3f(
                    (float) l[0], (float) l[1], (float) l[2],
                    (float) u[0], (float) u[1], (float) u[2],
                    (float) f[0], (float) f[1], (float) f[2]));
        } else {
            qCar = new Quaternionf().rotationY((float) Math.toRadians(-yaw));
        }
        double[] ref = modo == Modo.MONTURA ? new double[]{0, plugin.montura().altura, 0} : modelo.asiento;
        int suav = plugin.ajustes().suavizado;
        // voltereta: todo el carro gira alrededor de su centro
        Quaternionf qVuelta = null;
        float cMx = 0, cMy = (float) (modelo.alto / 2), cMz = 0;
        if (modo == Modo.SERVIDOR && fisica.volteretaTicks > 0) {
            float prog = 1f - fisica.volteretaTicks / (float) Fisica.VOLTERETA_TICKS;
            Vector3f eje = new Vector3f((float) -fisica.volteretaZ, 0, (float) fisica.volteretaX);
            if (eje.lengthSquared() < 1e-6f) eje.set(-1, 0, 0);
            eje.normalize();
            qVuelta = new Quaternionf().rotationAxis((float) (2 * Math.PI * prog), eje);
        }
        for (int i = 0; i < piezas.size(); i++) {
            Modelo.Pieza p = modelo.piezas.get(i);
            Display d = piezas.get(i);
            Quaternionf q = new Quaternionf(qCar);
            if (qVuelta != null) q.mul(qVuelta);
            if (p.rueda == Modelo.Rueda.DELANTERA) q.rotateY((float) Math.toRadians(giroRueda * modelo.giroRuedas));
            if (p.rueda != Modelo.Rueda.NO && modelo.ruedasGiran) q.rotateX((float) vueltaRueda);
            if (p.esItem && p.girarY != 0) q.rotateY((float) Math.toRadians(p.girarY));
            Transformation tr;
            if (p.esItem) {
                Vector3f c = pos(p.centro[0], p.centro[1], p.centro[2], ref, qVuelta, cMx, cMy, cMz, qCar);
                float s = (float) p.escala;
                tr = new Transformation(c, q, new Vector3f(s, s, s), new Quaternionf());
            } else {
                Vector3f c = pos(p.desde[0] + p.tam[0] / 2, p.desde[1] + p.tam[1] / 2, p.desde[2] + p.tam[2] / 2, ref, qVuelta, cMx, cMy, cMz, qCar);
                Vector3f half = new Vector3f((float) (p.tam[0] / 2), (float) (p.tam[1] / 2), (float) (p.tam[2] / 2));
                q.transform(half);
                c.sub(half);
                tr = new Transformation(c, q, new Vector3f((float) p.tam[0], (float) p.tam[1], (float) p.tam[2]), new Quaternionf());
            }
            Transformation vieja = ultimas.get(i);
            if (forzar || vieja == null || !vieja.equals(tr)) {
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(forzar ? 0 : suav);
                d.setTransformation(tr);
                ultimas.set(i, tr);
            }
        }
    }

    /** Posicion de una pieza: giro de voltereta alrededor del centro del carro, y luego el giro normal. */
    private static Vector3f pos(double px, double py, double pz, double[] ref, Quaternionf qVuelta,
                                float cMx, float cMy, float cMz, Quaternionf qCar) {
        Vector3f c = new Vector3f((float) (px - cMx), (float) (py - cMy), (float) (pz - cMz));
        if (qVuelta != null) qVuelta.transform(c);
        c.add((float) (cMx - ref[0]), (float) (cMy - ref[1]), (float) (cMz - ref[2]));
        qCar.transform(c);
        return c;
    }

    /** Empuja a mobs y jugadores de a pie que el carro toca. */
    private void empujar(double v) {
        double fuerza = plugin.ajustes().empujar;
        if (fuerza <= 0 || Math.abs(v) < 0.15) return;
        Location c = posicion();
        BoundingBox caja = BoundingBox.of(c, modelo.largo / 2, modelo.alto / 2 + 0.5, modelo.largo / 2).shift(0, modelo.alto / 2, 0);
        Player cond = conductor();
        Vector dir = modo == Modo.SERVIDOR ? new Vector(fisica.vx, 0, fisica.vz) : c.getDirection().setY(0).multiply(v);
        if (dir.lengthSquared() < 1e-6) return;
        for (Entity e : world.getNearbyEntities(caja)) {
            if (!(e instanceof LivingEntity le) || e == cond || e == raiz || e.getScoreboardTags().contains(TAG)) continue;
            if (le.isInsideVehicle() && plugin.carroDe(le.getVehicle()) != null) continue;
            Vector empuje = dir.clone().normalize().multiply(Math.abs(v) * fuerza).setY(0.25 + Math.abs(v) * 0.2);
            le.setVelocity(empuje);
        }
    }

    private void hud(Player p, double velBloquesTick, double turbo, boolean usando) {
        int kmh = (int) Math.round(velBloquesTick * 20 * 3.6);
        int llenos = (int) Math.round(turbo * 10);
        StringBuilder b = new StringBuilder();
        b.append(usando ? "§b" : "§3");
        for (int i = 0; i < 10; i++) b.append(i < llenos ? "▮" : "§8▮");
        if (hudExtra != null) {
            p.sendActionBar(Component.text(hudExtra + "   §f§l" + kmh + " §7km/h"));
            return;
        }
        p.sendActionBar(Component.text("§f§l" + kmh + " §7km/h   §7Turbo " + b));
    }

    /** Pone el carro quieto mirando como dice la ubicacion (saques de Rocket League). */
    public void poner(Location l) {
        if (modo == Modo.MONTURA) {
            if (raiz != null) raiz.teleport(l);
            return;
        }
        fisica.x = l.getX();
        fisica.y = l.getY();
        fisica.z = l.getZ();
        fisica.yaw = l.getYaw();
        fisica.vx = 0;
        fisica.vy = 0;
        fisica.vz = 0;
        fisica.vU = 0;
        fisica.vT = 0;
        fisica.nX = 0;
        fisica.nZ = 0;
        fisica.anguloPared = 0;
        fisica.volteretaTicks = 0;
        fisica.dobleSalto = false;
        fisica.turbo = 1.0;
        if (raiz != null) raiz.teleport(l);
    }

    public Fisica fisica() { return fisica; }

    /** Sube la velocidad hacia adelante hasta al menos este valor (bloques por tick). */
    public void acelerar(double minimo) {
        if (modo != Modo.SERVIDOR || fisica.enPared()) return;
        double v = fisica.velocidad();
        if (v >= minimo) return;
        double add = minimo - v;
        fisica.vx += fisica.adelanteX() * add;
        fisica.vz += fisica.adelanteZ() * add;
    }

    /** Hace brillar el carro de un color (null = apagar). */
    public void brillo(org.bukkit.Color color) {
        for (Display d : piezas) {
            if (!d.isValid()) continue;
            if (color == null) d.setGlowing(false);
            else {
                d.setGlowColorOverride(color);
                d.setGlowing(true);
            }
        }
    }

    public void quitar() {
        if (!vivo) return;
        vivo = false;
        Player p = conductor();
        Location sal = p != null ? salida() : null;
        for (Display d : piezas) d.remove();
        piezas.clear();
        if (clic != null) clic.remove();
        if (raiz != null) {
            raiz.eject();
            raiz.remove();
        }
        if (p != null && sal != null) p.teleport(sal);
        plugin.olvidar(this);
    }

    public boolean esParte(Entity e) {
        return e == raiz || e == clic || piezas.contains(e);
    }

}
