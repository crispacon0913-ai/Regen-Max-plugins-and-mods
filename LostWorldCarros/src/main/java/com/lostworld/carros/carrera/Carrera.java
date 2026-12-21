package com.lostworld.carros.carrera;

import com.lostworld.carros.Carro;
import com.lostworld.carros.Fisica;
import com.lostworld.carros.LostWorldCarros;
import com.lostworld.carros.Modelo;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Una carrera en marcha: pilotos, vueltas, posiciones, cajas de poderes, disparos y trampas. */
public final class Carrera {

    public enum Estado { CUENTA, CORRIENDO, FIN }

    static final String TAG = "lwcarros_carrera";
    private static final Material[] COLORES_CAJA = {
            Material.RED_STAINED_GLASS, Material.ORANGE_STAINED_GLASS, Material.YELLOW_STAINED_GLASS,
            Material.LIME_STAINED_GLASS, Material.LIGHT_BLUE_STAINED_GLASS, Material.MAGENTA_STAINED_GLASS};

    /** Lo que tenia el jugador antes de la carrera. */
    private static final class Guardado {
        Location donde;
        GameMode modo;
        ItemStack[] inventario;
        ItemStack[] armadura;
        boolean vuela, puedeVolar, invulnerable;
        int ranura;
    }

    final class Piloto {
        final UUID id;
        final String nombre;
        Carro carro;
        Guardado guardado;
        BossBar barra;
        int idx;               // muestra de la pista donde va
        int total;             // recorrido acumulado (vueltas * largo + muestra)
        int maxTotal;
        int vueltasHechas;
        int cpVisto;
        int inicioVuelta;
        int mejorVuelta = -1;
        boolean termino;
        int tiempoFinal;
        int lugar = 1;
        Poder poder;
        int ruleta;
        int turbo, iman, lento, escudo, inmune;
        int alReves;
        boolean ctrlAntes;
        int usoTick = -100;
        int respawnTick = -100;
        int saltoTick = -100;
        boolean avisoZona;

        Piloto(Player p) {
            this.id = p.getUniqueId();
            this.nombre = p.getName();
        }

        Player jugador() {
            Player p = plugin.getServer().getPlayer(id);
            return p != null && p.isOnline() ? p : null;
        }

        boolean carroVivo() { return carro != null && carro.raiz() != null && carro.raiz().isValid(); }
    }

    private final class Caja {
        final Location donde;
        ItemDisplay cubo;
        TextDisplay signo;
        int espera;
        int giro;

        Caja(Location donde) { this.donde = donde; }

        boolean activa() { return espera <= 0; }

        void quitarVista() {
            if (cubo != null) cubo.remove();
            if (signo != null) signo.remove();
            cubo = null;
            signo = null;
        }

        void tick() {
            if (espera > 0) {
                espera--;
                return;
            }
            boolean cargado = world.isChunkLoaded(donde.getBlockX() >> 4, donde.getBlockZ() >> 4);
            if (!cargado) {
                cubo = null;
                signo = null;
                return;
            }
            if (cubo == null || !cubo.isValid()) {
                cubo = world.spawn(donde, ItemDisplay.class, d -> {
                    d.setPersistent(false);
                    d.addScoreboardTag(TAG);
                    d.setItemStack(new ItemStack(COLORES_CAJA[rnd.nextInt(COLORES_CAJA.length)]));
                    d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(1.1f), new Quaternionf()));
                    d.setViewRange(1.5f);
                });
                signo = world.spawn(donde.clone().add(0, -0.25, 0), TextDisplay.class, t -> {
                    t.setPersistent(false);
                    t.addScoreboardTag(TAG);
                    t.text(comp("&e&l?"));
                    t.setBillboard(Display.Billboard.CENTER);
                    t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                    t.setShadowed(true);
                    t.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(2.2f), new Quaternionf()));
                    t.setViewRange(1.5f);
                });
            }
            giro++;
            if (giro % 10 == 0 && cubo != null) {
                float ang = (float) Math.toRadians((giro / 10) * 90.0);
                cubo.setInterpolationDelay(0);
                cubo.setInterpolationDuration(10);
                cubo.setTransformation(new Transformation(new Vector3f(0, (float) Math.sin(giro / 10.0) * 0.12f, 0),
                        new Quaternionf().rotationY(ang).rotateX(0.35f), new Vector3f(1.1f), new Quaternionf()));
                if (giro % 20 == 0) cubo.setItemStack(new ItemStack(COLORES_CAJA[(giro / 20) % COLORES_CAJA.length]));
            }
        }
    }

    private final class Proyectil {
        Piloto duenio;
        Poder tipo;
        Piloto objetivo;
        double x, y, z, dx, dz, vel;
        int vida, idx, rebotes, edad;
        ItemDisplay ent;
    }

    private final class Trampa {
        Piloto duenio;
        double x, y, z;
        int vida, edad;
        BlockDisplay ent;
    }

    private final LostWorldCarros plugin;
    private final Carreras gestor;
    public final Circuito circuito;
    private final Pista pista;
    private final World world;
    private final Map<UUID, Piloto> pilotos = new LinkedHashMap<>();
    private final List<Caja> cajas = new ArrayList<>();
    private final List<Proyectil> proyectiles = new ArrayList<>();
    private final List<Roca> rocas = new ArrayList<>();

    /** Roca de lava que rueda por la ladera del volcan y cruza la pista (aturde al que toca). */
    private final class Roca {
        ItemDisplay ent;
        int idx;
        double lat, latFin, vel, recorrido;
        int lado;
        float giro;
        int edad;
    }
    private final List<Trampa> trampas = new ArrayList<>();
    private final List<Piloto> llegada = new ArrayList<>();
    private final Random rnd = new Random();
    private TextDisplay cartel;
    public Estado estado = Estado.CUENTA;
    private int ticks;
    private int reloj;
    private int finCuenta = -1;
    private boolean cerrada;

    Carrera(LostWorldCarros plugin, Carreras gestor, Circuito circuito, List<Player> jugadores) {
        this.plugin = plugin;
        this.gestor = gestor;
        this.circuito = circuito;
        this.pista = circuito.pista();
        this.world = circuito.world();
        int k = 0;
        for (Player p : jugadores) {
            Piloto pi = new Piloto(p);
            pilotos.put(p.getUniqueId(), pi);
            entrar(pi, p, k++);
        }
        for (int fila : pista.cajas)
            for (double lat : pista.lateralesCajas()) cajas.add(new Caja(circuito.punto(fila, lat, 1.3)));
        Location meta = circuito.punto(Pista.PORTICO, 0, 11.2);
        meta.setYaw(0);
        cartel = world.spawn(meta, TextDisplay.class, t -> {
            t.setPersistent(false);
            t.addScoreboardTag(TAG);
            t.text(comp("&f&lMETA\n&7" + circuito.nombre + " &8| &e" + circuito.vueltas + " vueltas"));
            t.setBillboard(Display.Billboard.CENTER);
            t.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(3f), new Quaternionf()));
        });
    }

    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private static Component comp(String s) { return LegacyComponentSerializer.legacySection().deserialize(c(s)); }

    public boolean activa() { return !cerrada; }

    public boolean tiene(Player p) { return pilotos.containsKey(p.getUniqueId()); }

    public int cuantos() { return pilotos.size(); }

    private Location largada(int k) {
        double[] g = pista.largada(k);
        return new Location(world, circuito.ox + 0.5 + g[0], circuito.oy + g[1] + 0.1, circuito.oz + 0.5 + g[2],
                pista.yawEn((int) g[3]), 0f);
    }

    // ------------------------------------------------------------ entrar/salir

    private void entrar(Piloto pi, Player p, int puesto) {
        Guardado g = new Guardado();
        g.donde = p.getLocation();
        g.modo = p.getGameMode();
        g.inventario = p.getInventory().getContents();
        g.armadura = p.getInventory().getArmorContents();
        g.vuela = p.isFlying();
        g.puedeVolar = p.getAllowFlight();
        g.invulnerable = p.isInvulnerable();
        g.ranura = p.getInventory().getHeldItemSlot();
        pi.guardado = g;
        if (p.isInsideVehicle()) p.leaveVehicle();
        p.getInventory().clear();
        p.setGameMode(GameMode.ADVENTURE);
        p.setAllowFlight(false);
        p.setInvulnerable(true);
        p.setFoodLevel(20);
        p.getInventory().setItem(8, item(Material.RECOVERY_COMPASS, "&a&lVolver a la pista", "&7Clic derecho si te quedaste trabado"));
        p.getInventory().setHeldItemSlot(0);
        Location l = largada(puesto);
        p.teleport(l);
        pi.carro = crearCarro(p, l);
        pi.idx = pista.mod((int) pista.largada(puesto)[3]);
        pi.total = pi.idx - pista.n;
        pi.maxTotal = pi.total;
        pi.vueltasHechas = Math.floorDiv(pi.total, pista.n);
        pi.barra = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        p.showBossBar(pi.barra);
        p.sendMessage(c("&6&lCarrera &7| &f" + circuito.nombre + " &7- " + circuito.vueltas + " vueltas. Pasa por las &ecajas &7para ganar poderes."));
        p.sendMessage(c("&7Usar poder: &fCtrl&7, &fF &7o &fclic&7. Con &fS &7apretada el disparo sale hacia atras."));
    }

    private Carro crearCarro(Player p, Location l) {
        Modelo m = gestor.modeloPara(p);
        if (m == null) return null;
        Carro car = plugin.crear(m, Carro.Modo.SERVIDOR, l);
        car.congelado = estado == Estado.CUENTA;
        car.sinTurbo = !gestor.turboPropio();
        car.sinSalto = !gestor.salto();
        car.fisica().carrera = gestor.saltoMejorado();
        car.subir(p);
        return car;
    }

    private ItemStack item(Material m, String nombre, String... lore) {
        ItemStack s = new ItemStack(m);
        ItemMeta meta = s.getItemMeta();
        meta.displayName(comp(nombre).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String x : lore) l.add(comp(x).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        meta.lore(l);
        s.setItemMeta(meta);
        return s;
    }

    private void devolver(Piloto pi, Player p) {
        if (pi.carro != null) pi.carro.quitar();
        pi.carro = null;
        if (p == null) p = plugin.getServer().getPlayer(pi.id);
        if (p == null) return;
        if (pi.barra != null) p.hideBossBar(pi.barra);
        Guardado g = pi.guardado;
        if (g == null) return;
        pi.guardado = null;
        if (p.isInsideVehicle()) p.leaveVehicle();
        p.getInventory().clear();
        p.getInventory().setContents(g.inventario);
        p.getInventory().setArmorContents(g.armadura);
        p.getInventory().setHeldItemSlot(g.ranura);
        p.setGameMode(g.modo);
        p.setAllowFlight(g.puedeVolar);
        p.setFlying(g.vuela);
        p.setInvulnerable(g.invulnerable);
        Location v = gestor.volver();
        p.teleport(v != null ? v : g.donde);
    }

    /** El jugador se va (comando, desconexion o cambio de mundo). */
    public void salir(Player p, boolean aviso) {
        Piloto pi = pilotos.remove(p.getUniqueId());
        if (pi == null) return;
        llegada.remove(pi);
        devolver(pi, p);
        if (aviso) for (Piloto o : pilotos.values()) {
            Player op = o.jugador();
            if (op != null) op.sendMessage(c("&7" + p.getName() + " abandono la carrera."));
        }
        if (pilotos.isEmpty()) cerrar();
    }

    // -------------------------------------------------------------------- tick

    void tick() {
        if (cerrada) return;
        ticks++;
        pilotos.values().removeIf(pi -> {
            if (pi.jugador() != null) return false;
            if (pi.carro != null) pi.carro.quitar();
            return true;
        });
        if (pilotos.isEmpty()) { cerrar(); return; }
        for (Caja cj : cajas) cj.tick();
        switch (estado) {
            case CUENTA -> cuenta();
            case CORRIENDO -> {
                reloj++;
                for (Piloto pi : new ArrayList<>(pilotos.values())) {
                    try {
                        correr(pi);
                    } catch (Throwable t) {
                        plugin.getLogger().warning("[Carrera] error con " + pi.nombre + ": " + t);
                    }
                }
                posiciones();
                moverProyectiles();
                moverTrampas();
                generarRocas();
                moverRocas();
                if (finCuenta > 0) {
                    finCuenta--;
                    if (finCuenta % 200 == 0 && finCuenta > 0) avisarTodos("&eQuedan &f" + finCuenta / 20 + "s &epara terminar.");
                    if (finCuenta == 0) terminar();
                }
                boolean todos = true;
                for (Piloto pi : pilotos.values()) if (!pi.termino) todos = false;
                if (todos && estado == Estado.CORRIENDO) terminar();
            }
            case FIN -> {
                if (ticks >= 100) cerrar();
            }
        }
        for (Piloto pi : pilotos.values()) hud(pi);
    }

    private void cuenta() {
        // que nadie se baje durante la cuenta
        for (Piloto pi : pilotos.values()) {
            Player p = pi.jugador();
            if (p == null) continue;
            if (!pi.carroVivo()) pi.carro = crearCarro(p, largada(0));
            else if (p.getVehicle() == null && ticks % 10 == 0) pi.carro.subir(p);
        }
        int[] marcas = {1, 21, 41};
        for (int k = 0; k < 3; k++) if (ticks == marcas[k]) {
            int n = 3 - k;
            String col = n == 3 ? "&c" : n == 2 ? "&6" : "&e";
            for (Piloto pi : pilotos.values()) {
                Player p = pi.jugador();
                if (p == null) continue;
                p.showTitle(Title.title(comp(col + "&l" + n), comp("&7Pasa por las cajas para tener poderes"),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(800), Duration.ofMillis(150))));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 0.9f);
            }
        }
        if (ticks >= 61) {
            estado = Estado.CORRIENDO;
            reloj = 0;
            for (Piloto pi : pilotos.values()) {
                Player p = pi.jugador();
                pi.inicioVuelta = 0;
                if (pi.carro != null) pi.carro.congelado = false;
                if (p == null) continue;
                p.showTitle(Title.title(comp("&a&l¡YA!"), Component.empty(),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(700), Duration.ofMillis(200))));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 2f);
                // arranque turbo: tener W apretada justo en el "YA"
                if (pi.carro != null && p.getCurrentInput().isForward()) {
                    pi.carro.acelerar(gestor.velocidadArranque());
                    p.sendActionBar(comp("&b&l¡Arranque turbo!"));
                }
            }
        }
    }

    private void correr(Piloto pi) {
        Player p = pi.jugador();
        if (p == null) return;
        if (!pi.carroVivo()) { reaparecer(pi, true); return; }
        Carro car = pi.carro;
        if (p.getVehicle() == null && ticks % 10 == 0) {
            if (p.getWorld() != world || p.getLocation().distanceSquared(car.posicion()) > 36) p.teleport(car.posicion());
            car.subir(p);
        }
        Location pos = car.posicion();
        double lx = circuito.localX(pos.getX()), lz = circuito.localZ(pos.getZ());
        int i = pista.cercano(lx, lz, pi.idx, 45);
        int d = i - pi.idx;
        if (d > pista.n / 2) d -= pista.n;
        else if (d < -pista.n / 2) d += pista.n;
        pi.idx = i;
        pi.total += d;
        if (pi.total > pi.maxTotal) pi.maxTotal = pi.total;

        if (!pi.termino) {
            // checkpoints y vueltas
            int enVuelta = Math.floorMod(pi.total, pista.n);
            int cp = 0;
            for (int k = 1; k < pista.checkpoints.length; k++) if (enVuelta >= pista.checkpoints[k]) cp = k;
            if (pi.total >= 0 && cp > pi.cpVisto && cp == pi.cpVisto + 1) {
                pi.cpVisto = cp;
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.6f, 1.6f);
            }
            int hechas = Math.floorDiv(pi.total, pista.n);
            if (hechas > pi.vueltasHechas) {
                pi.vueltasHechas = hechas;
                pi.cpVisto = 0;
                if (hechas >= 1) vuelta(pi, p, hechas);
            }
        }

        // fuera de la pista o caido
        double lat = pista.lateral(i, lx, lz);
        if ((Math.abs(lat) > pista.semi(i) + 4 || pos.getY() < circuito.oy + pista.h[i] - 6)) {
            reaparecer(pi, false);
            return;
        }
        // al reves
        double[] v = car.velocidad3();
        double avance = v[0] * pista.tx[i] + v[2] * pista.tz[i];
        if (avance < -0.2) pi.alReves++;
        else pi.alReves = Math.max(0, pi.alReves - 3);

        // placas de turbo
        if (car.fisica().enSuelo)
            for (Pista.Turbo t : pista.turbos)
                if (i >= t.desde() - 1 && i <= t.hasta() + 1 && Math.abs(lat - t.lateral()) <= 1.9) {
                    if (pi.turbo < 5) p.playSound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 0.7f, 1.6f);
                    pi.turbo = Math.max(pi.turbo, gestor.ticksPlaca());
                }

        // placas de salto (sobre los fosos de lava)
        if (car.fisica().enSuelo && reloj - pi.saltoTick > 20)
            for (Pista.Salto sa : pista.saltos)
                if (i >= sa.desde() && i < sa.hueco0() && Math.abs(lat) <= pista.ancho / 2.0) {
                    pi.saltoTick = reloj;
                    car.fisica().impulsoPlaca();
                    p.playSound(p.getLocation(), Sound.ENTITY_SLIME_JUMP, 1f, 0.7f);
                    p.playSound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 0.6f, 0.5f);
                    break;
                }

        efectos(pi, car);

        // cajas
        if (!pi.termino) for (Caja cj : cajas) {
            if (!cj.activa()) continue;
            double dx = cj.donde.getX() - pos.getX(), dz = cj.donde.getZ() - pos.getZ(), dy = cj.donde.getY() - pos.getY();
            if (dx * dx + dz * dz > 2.4 * 2.4 || Math.abs(dy) > 3) continue;
            cj.quitarVista();
            cj.espera = gestor.ticksCaja();
            world.spawnParticle(Particle.BLOCK, cj.donde, 25, 0.4, 0.4, 0.4, Material.GLASS.createBlockData());
            world.playSound(cj.donde, Sound.BLOCK_GLASS_BREAK, 0.8f, 1.2f);
            if (pi.poder == null && pi.ruleta == 0) pi.ruleta = 30;
        }
        if (pi.ruleta > 0) {
            pi.ruleta--;
            if (pi.ruleta % 3 == 0 && pi.ruleta > 0) {
                Poder r = Poder.values()[rnd.nextInt(Poder.values().length)];
                p.getInventory().setItem(0, item(r.icono, "&7..."));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, 1.8f);
            }
            if (pi.ruleta == 0) {
                pi.poder = sortear(pi);
                if (pi.poder != null) {
                    p.getInventory().setItem(0, item(pi.poder.icono, pi.poder.nombre, "&7" + pi.poder.descripcion, "&eCtrl, F o clic para usarlo"));
                    p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
                } else {
                    p.getInventory().setItem(0, null);
                }
            }
        }
        // Ctrl = usar poder (si el turbo propio del carro esta apagado)
        if (!gestor.turboPropio()) {
            boolean ctrl = p.getCurrentInput().isSprint();
            if (ctrl && !pi.ctrlAntes) usar(p);
            pi.ctrlAntes = ctrl;
        }
    }

    private void vuelta(Piloto pi, Player p, int hechas) {
        int t = reloj - pi.inicioVuelta;
        pi.inicioVuelta = reloj;
        boolean record = pi.mejorVuelta < 0 || t < pi.mejorVuelta;
        if (record) pi.mejorVuelta = t;
        if (hechas >= circuito.vueltas) {
            llegar(pi, p);
            return;
        }
        p.sendMessage(c("&6Vuelta " + hechas + "/" + circuito.vueltas + " &7en &f" + tiempo(t) + (record ? " &a(mejor vuelta)" : "")));
        if (hechas == circuito.vueltas - 1) {
            p.showTitle(Title.title(comp("&e&l¡Ultima vuelta!"), comp("&7" + tiempo(t)),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1500), Duration.ofMillis(300))));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.4f);
        } else {
            p.showTitle(Title.title(Component.empty(), comp("&6Vuelta " + (hechas + 1) + "/" + circuito.vueltas),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(300))));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.4f);
        }
    }

    private void llegar(Piloto pi, Player p) {
        pi.termino = true;
        pi.tiempoFinal = reloj;
        llegada.add(pi);
        pi.lugar = llegada.size();
        pi.poder = null;
        pi.ruleta = 0;
        p.getInventory().setItem(0, null);
        String lugar = pi.lugar + "º";
        p.showTitle(Title.title(comp((pi.lugar == 1 ? "&6&l" : "&f&l") + lugar), comp("&7Tiempo &f" + tiempo(reloj)),
                Title.Times.times(Duration.ofMillis(100), Duration.ofSeconds(3), Duration.ofMillis(400))));
        p.playSound(p.getLocation(), pi.lugar == 1 ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        world.spawnParticle(Particle.FIREWORK, pi.carro != null ? pi.carro.posicion().add(0, 1.5, 0) : p.getLocation(), 60, 1, 1, 1, 0.15);
        avisarTodos("&f" + pi.nombre + " &7llego &e" + lugar + " &7(" + tiempo(reloj) + ")");
        if (llegada.size() == 1 && finCuenta < 0) {
            finCuenta = gestor.tiempoExtra() * 20;
            if (finCuenta > 0 && pilotos.size() > 1) avisarTodos("&eLos demas tienen &f" + gestor.tiempoExtra() + "s &epara terminar.");
        }
    }

    private void reaparecer(Piloto pi, boolean forzado) {
        Player p = pi.jugador();
        if (p == null) return;
        if (!forzado && reloj - pi.respawnTick < 30) return;
        pi.respawnTick = reloj;
        int r = pi.total - 3;
        // si cayo al foso de un salto, vuelve unos bloques antes de la placa (no dentro del hueco)
        int m = pista.mod(r);
        for (Pista.Salto sa : pista.saltos)
            if (m >= sa.desde() - 3 && m <= sa.fin() + 2) r -= m - (sa.desde() - 16);
        Location l = circuito.punto(r, 0, 0.2);
        if (pi.carroVivo()) {
            pi.carro.poner(l);
        } else {
            if (pi.carro != null) pi.carro.quitar();
            p.teleport(l);
            pi.carro = crearCarro(p, l);
        }
        if (pi.carro != null) {
            pi.carro.aturdido = 0;
            if (p.getVehicle() == null) pi.carro.subir(p);
        }
        pi.idx = pista.mod(r);
        pi.total = r;
        pi.inmune = 40;
        pi.alReves = 0;
        p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.3f);
    }

    /** Respawn pedido por el jugador (item o comando). */
    void pedirReaparecer(Player p) {
        Piloto pi = pilotos.get(p.getUniqueId());
        if (pi == null || estado != Estado.CORRIENDO) return;
        if (reloj - pi.respawnTick < 60) {
            p.sendActionBar(comp("&cEspera un momento para volver a la pista"));
            return;
        }
        reaparecer(pi, true);
    }

    private void efectos(Piloto pi, Carro car) {
        Fisica f = car.fisica();
        double factor = gestor.factorVelocidad();
        if (pi.turbo > 0) {
            pi.turbo--;
            factor *= 1.55;
            car.acelerar(gestor.velocidadTurbo());
            Location l = car.posicion();
            world.spawnParticle(Particle.FLAME, l.getX() - f.adelanteX() * 2, l.getY() + 0.4, l.getZ() - f.adelanteZ() * 2, 4, 0.2, 0.1, 0.2, 0.01);
        }
        if (pi.iman > 0) {
            pi.iman--;
            Piloto obj = delante(pi);
            if (obj != null && obj.carroVivo()) {
                Location a = car.posicion(), b = obj.carro.posicion();
                if (a.distanceSquared(b) < 80 * 80) {
                    factor *= 1.3;
                    car.acelerar(gestor.velocidadTurbo() * 0.85);
                    if (pi.iman % 3 == 0) {
                        double dx = b.getX() - a.getX(), dy = b.getY() - a.getY(), dz = b.getZ() - a.getZ();
                        for (int k = 1; k < 8; k++)
                            world.spawnParticle(Particle.DUST, a.getX() + dx * k / 8, a.getY() + 1 + dy * k / 8, a.getZ() + dz * k / 8, 1,
                                    new Particle.DustOptions(Color.fromRGB(230, 60, 230), 1.4f));
                    }
                }
            }
        }
        if (pi.lento > 0) {
            pi.lento--;
            factor *= 0.55;
        }
        f.factorVel = factor;
        if (pi.escudo > 0) {
            pi.escudo--;
            if (pi.escudo == 0) car.brillo(null);
            else if (pi.escudo % 5 == 0) {
                Location l = car.posicion();
                for (int k = 0; k < 12; k++) {
                    double a = Math.PI * 2 * k / 12 + ticks * 0.1;
                    world.spawnParticle(Particle.DUST, l.getX() + Math.cos(a) * 2.2, l.getY() + 0.8, l.getZ() + Math.sin(a) * 2.2, 1,
                            new Particle.DustOptions(Color.fromRGB(80, 220, 255), 1.3f));
                }
            }
        }
        if (pi.inmune > 0) pi.inmune--;
    }

    private Poder sortear(Piloto pi) {
        int n = pilotos.size();
        double f = n <= 1 ? 0.5 : (pi.lugar - 1) / (double) (n - 1);
        double total = 0;
        List<Poder> ok = new ArrayList<>();
        List<Double> pesos = new ArrayList<>();
        for (Poder p : Poder.values()) {
            if (!gestor.poderActivo(p)) continue;
            double w = p.peso(f, n);
            if (w <= 0) continue;
            ok.add(p);
            pesos.add(w);
            total += w;
        }
        if (ok.isEmpty()) return null;
        double r = rnd.nextDouble() * total;
        for (int k = 0; k < ok.size(); k++) {
            r -= pesos.get(k);
            if (r <= 0) return ok.get(k);
        }
        return ok.get(ok.size() - 1);
    }

    // ------------------------------------------------------------------ poderes

    /** El jugador aprieta Ctrl, F o hace clic. */
    void usar(Player p) {
        Piloto pi = pilotos.get(p.getUniqueId());
        if (pi == null || estado != Estado.CORRIENDO || pi.termino || pi.poder == null || !pi.carroVivo()) return;
        if (pi.carro.aturdido > 0) return;
        if (reloj - pi.usoTick < 6) return;
        pi.usoTick = reloj;
        Poder poder = pi.poder;
        pi.poder = null;
        p.getInventory().setItem(0, null);
        Carro car = pi.carro;
        Fisica f = car.fisica();
        Location l = car.posicion();
        boolean atras = p.getCurrentInput().isBackward();
        switch (poder) {
            case TURBO -> {
                pi.turbo = Math.max(pi.turbo, gestor.ticksTurbo());
                car.acelerar(gestor.velocidadTurbo());
                world.playSound(l, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f, 0.8f);
            }
            case DISPARO -> disparar(pi, Poder.DISPARO, atras ? -1 : 1, null);
            case MISIL -> {
                Piloto obj = delante(pi);
                disparar(pi, Poder.MISIL, 1, obj);
                if (obj != null && obj.jugador() != null) {
                    obj.jugador().sendActionBar(comp("&4&l¡Misil detras tuyo!"));
                    obj.jugador().playSound(obj.jugador().getLocation(), Sound.BLOCK_NOTE_BLOCK_BIT, 1f, 0.5f);
                }
            }
            case ESCUDO -> {
                pi.escudo = gestor.ticksEscudo();
                car.brillo(Color.fromRGB(80, 220, 255));
                world.playSound(l, Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.6f);
            }
            case ACEITE -> {
                double d = car.modelo.largo / 2 + 1.6;
                Trampa t = new Trampa();
                t.duenio = pi;
                t.x = l.getX() - f.adelanteX() * d;
                t.z = l.getZ() - f.adelanteZ() * d;
                t.y = suelo(t.x, l.getY() + 0.5, t.z);
                t.vida = 20 * 90;
                t.ent = world.spawn(new Location(world, t.x, t.y + 0.02, t.z), BlockDisplay.class, b -> {
                    b.setPersistent(false);
                    b.addScoreboardTag(TAG);
                    b.setBlock(Material.BLACK_CONCRETE.createBlockData());
                    b.setTransformation(new Transformation(new Vector3f(-1.3f, 0, -1.3f), new Quaternionf(),
                            new Vector3f(2.6f, 0.06f, 2.6f), new Quaternionf()));
                });
                trampas.add(t);
                world.playSound(l, Sound.BLOCK_HONEY_BLOCK_PLACE, 1f, 0.7f);
            }
            case IMAN -> {
                pi.iman = gestor.ticksIman();
                world.playSound(l, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1f, 1.4f);
            }
            case RAYO -> {
                int afectados = 0;
                for (Piloto o : pilotos.values()) {
                    if (o == pi || o.termino || o.lugar >= pi.lugar || !o.carroVivo()) continue;
                    afectados++;
                    world.strikeLightningEffect(o.carro.posicion());
                    if (o.escudo > 0) {
                        o.escudo = 0;
                        o.carro.brillo(null);
                        continue;
                    }
                    o.carro.aturdido = Math.max(o.carro.aturdido, 15);
                    o.lento = Math.max(o.lento, 80);
                    Player op = o.jugador();
                    if (op != null) op.sendActionBar(comp("&e&l¡Rayo de " + pi.nombre + "!"));
                }
                if (afectados == 0) p.sendActionBar(comp("&7No habia nadie delante..."));
            }
        }
    }

    private void disparar(Piloto pi, Poder tipo, int sentido, Piloto objetivo) {
        Carro car = pi.carro;
        Fisica f = car.fisica();
        Location l = car.posicion();
        double d = car.modelo.largo / 2 + 1.4;
        Proyectil pr = new Proyectil();
        pr.duenio = pi;
        pr.tipo = tipo;
        pr.objetivo = objetivo;
        pr.dx = f.adelanteX() * sentido;
        pr.dz = f.adelanteZ() * sentido;
        pr.x = l.getX() + pr.dx * d;
        pr.z = l.getZ() + pr.dz * d;
        pr.y = suelo(pr.x, l.getY() + 0.6, pr.z);
        pr.vel = tipo == Poder.MISIL ? gestor.velocidadMisil() : gestor.velocidadDisparo();
        pr.vida = tipo == Poder.MISIL ? 20 * 25 : 20 * 7;
        pr.idx = pi.idx;
        Material icono = tipo == Poder.MISIL ? Material.FIREWORK_ROCKET : Material.FIRE_CHARGE;
        pr.ent = world.spawn(new Location(world, pr.x, pr.y + 0.6, pr.z), ItemDisplay.class, it -> {
            it.setPersistent(false);
            it.addScoreboardTag(TAG);
            it.setItemStack(new ItemStack(icono));
            it.setTeleportDuration(1);
            it.setBillboard(tipo == Poder.MISIL ? Display.Billboard.FIXED : Display.Billboard.CENTER);
            it.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(1.3f), new Quaternionf()));
        });
        proyectiles.add(pr);
        world.playSound(l, tipo == Poder.MISIL ? Sound.ENTITY_FIREWORK_ROCKET_LAUNCH : Sound.ITEM_FIRECHARGE_USE, 1f, 1f);
    }

    /** Altura del piso bajo un punto (busca desde un poco arriba hacia abajo). */
    private double suelo(double x, double y, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (int by = (int) Math.floor(y + 1.2); by >= (int) Math.floor(y - 3); by--) {
            Block b = world.getBlockAt(bx, by, bz);
            if (!b.isPassable()) return b.getBoundingBox().getMaxY();
        }
        return y - 0.6;
    }

    /** true si en ese punto hay una pared (algo solido mas alto que un escalon). */
    private boolean pared(double x, double y, double z) {
        Block b = world.getBlockAt((int) Math.floor(x), (int) Math.floor(y + 0.6), (int) Math.floor(z));
        if (b.isPassable()) return false;
        return b.getBoundingBox().getMaxY() > y + 1.05;
    }

    private void moverProyectiles() {
        Iterator<Proyectil> it = proyectiles.iterator();
        while (it.hasNext()) {
            Proyectil pr = it.next();
            pr.edad++;
            pr.vida--;
            boolean fuera = pr.vida <= 0 || !world.isChunkLoaded((int) Math.floor(pr.x) >> 4, (int) Math.floor(pr.z) >> 4);
            if (!fuera && pr.tipo == Poder.MISIL) guiar(pr);
            int pasos = 4;
            double paso = pr.vel / pasos;
            for (int s = 0; s < pasos && !fuera; s++) {
                double nx = pr.x + pr.dx * paso, nz = pr.z + pr.dz * paso;
                boolean px = pared(nx, pr.y, pr.z), pz = pared(pr.x, pr.y, nz);
                if (px || pz) {
                    if (pr.tipo == Poder.MISIL || pr.rebotes >= 4) { fuera = true; break; }
                    if (px) { pr.dx = -pr.dx; nx = pr.x; }
                    if (pz) { pr.dz = -pr.dz; nz = pr.z; }
                    pr.rebotes++;
                    world.playSound(new Location(world, pr.x, pr.y, pr.z), Sound.BLOCK_STONE_HIT, 0.6f, 1.5f);
                }
                pr.x = nx;
                pr.z = nz;
                double piso = suelo(pr.x, pr.y, pr.z);
                pr.y = piso < pr.y - 0.6 ? pr.y - 0.6 : piso;
                Piloto golpe = tocado(pr.x, pr.y, pr.z, 2.3, pr.duenio, pr.tipo != Poder.MISIL && pr.edad > 20);
                if (golpe != null) {
                    golpear(golpe, pr.tipo, pr.duenio);
                    fuera = true;
                }
            }
            if (fuera) {
                world.spawnParticle(Particle.EXPLOSION, pr.x, pr.y + 0.6, pr.z, 1);
                if (pr.ent != null) pr.ent.remove();
                it.remove();
                continue;
            }
            if (pr.ent != null && pr.ent.isValid()) {
                Location to = new Location(world, pr.x, pr.y + 0.6, pr.z, (float) Math.toDegrees(Math.atan2(-pr.dx, pr.dz)), 0);
                pr.ent.teleport(to);
            }
            world.spawnParticle(pr.tipo == Poder.MISIL ? Particle.SMOKE : Particle.FLAME, pr.x, pr.y + 0.6, pr.z, 2, 0.05, 0.05, 0.05, 0.01);
        }
    }

    /** Misil: sigue la pista y al final va directo al objetivo. */
    private void guiar(Proyectil pr) {
        double tx, tz;
        Piloto obj = pr.objetivo;
        if (obj != null && (!obj.carroVivo() || obj.termino || !pilotos.containsKey(obj.id))) obj = pr.objetivo = null;
        Location op = obj != null ? obj.carro.posicion() : null;
        if (op != null && op.distanceSquared(new Location(world, pr.x, pr.y, pr.z)) < 14 * 14) {
            tx = op.getX() - pr.x;
            tz = op.getZ() - pr.z;
        } else {
            pr.idx = pista.cercano(circuito.localX(pr.x), circuito.localZ(pr.z), pr.idx, 12);
            Location meta = circuito.punto(pr.idx + 7, 0, 0);
            tx = meta.getX() - pr.x;
            tz = meta.getZ() - pr.z;
        }
        double l = Math.hypot(tx, tz);
        if (l < 1e-6) return;
        double ndx = pr.dx * 0.4 + tx / l * 0.6, ndz = pr.dz * 0.4 + tz / l * 0.6;
        double nl = Math.hypot(ndx, ndz);
        pr.dx = ndx / nl;
        pr.dz = ndz / nl;
    }

    private Piloto tocado(double x, double y, double z, double radio, Piloto duenio, boolean duenioTambien) {
        for (Piloto o : pilotos.values()) {
            if (o.termino || !o.carroVivo() || o.inmune > 0) continue;
            if (o == duenio && !duenioTambien) continue;
            Location c = o.carro.posicion();
            double dx = c.getX() - x, dz = c.getZ() - z;
            if (dx * dx + dz * dz < radio * radio && Math.abs(c.getY() - y) < 2.2) return o;
        }
        return null;
    }

    private void moverTrampas() {
        Iterator<Trampa> it = trampas.iterator();
        while (it.hasNext()) {
            Trampa t = it.next();
            t.edad++;
            t.vida--;
            Piloto o = t.vida > 0 ? tocado(t.x, t.y, t.z, 1.8, t.duenio, t.edad > 30) : null;
            if (o != null) golpear(o, Poder.ACEITE, t.duenio);
            if (o != null || t.vida <= 0) {
                if (t.ent != null) t.ent.remove();
                it.remove();
            }
        }
    }

    // -------------------------------------------------------------------- rocas de lava (pista volcan)

    private static final int MAX_ROCAS = 12;

    /** Cada segundo suelta rocas delante de los carros que estan en la zona, y alguna al azar. */
    private void generarRocas() {
        if (pista.zonaDesde < 0 || reloj % 20 != 0 || rocas.size() >= MAX_ROCAS) return;
        for (Piloto pi : pilotos.values()) {
            if (pi.termino || !pi.carroVivo()) continue;
            Player p = pi.jugador();
            double v = Math.max(0.6, Math.hypot(pi.carro.fisica().vx, pi.carro.fisica().vz));
            int delante = pista.mod(pi.idx + (int) (v * 38));
            if (!pi.avisoZona && pista.enZona(pista.mod(pi.idx + 60))) {
                pi.avisoZona = true;
                if (p != null) p.sendActionBar(comp("&6&l\u00a1Zona de rocas de lava! &7Esquivalas"));
                if (p != null) p.playSound(p.getLocation(), Sound.BLOCK_LAVA_POP, 1f, 0.6f);
            }
            if (!pista.enZona(delante) || rnd.nextDouble() > 0.7 || rocas.size() >= MAX_ROCAS) continue;
            soltarRoca(delante + rnd.nextInt(13) - 6);
        }
        if (rnd.nextDouble() < 0.5 && rocas.size() < MAX_ROCAS && !pilotos.isEmpty())
            soltarRoca(pista.zonaDesde + 20 + rnd.nextInt(Math.max(1, pista.zonaHasta - pista.zonaDesde - 40)));
    }

    private void soltarRoca(int idx) {
        idx = pista.mod(idx);
        if (!pista.enZona(idx)) return;
        Location a = circuito.punto(idx, 0, 0);
        if (!world.isChunkLoaded(a.getBlockX() >> 4, a.getBlockZ() >> 4)) return;
        Roca ro = new Roca();
        ro.idx = idx;
        ro.lado = pista.ladoCentro(idx);
        double semi = pista.semi(idx);
        ro.lat = ro.lado * (semi + 4.5);
        ro.latFin = -ro.lado * (semi + 2.0);
        ro.vel = 0.5 + rnd.nextDouble() * 0.25;
        Location l = posRoca(ro);
        ro.ent = world.spawn(l, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.addScoreboardTag(TAG);
            d.setItemStack(new ItemStack(Material.MAGMA_BLOCK));
            d.setTeleportDuration(1);
            d.setInterpolationDuration(1);
            d.setViewRange(2.5f);
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(3.4f), new Quaternionf()));
        });
        rocas.add(ro);
        world.playSound(l, Sound.BLOCK_LAVA_POP, 2f, 0.5f);
    }

    private Location posRoca(Roca ro) {
        Location l = circuito.punto(ro.idx, ro.lat, 0);
        double bajada = Math.max(0, 7.5 * (1 - ro.recorrido / 9.0));   // baja rodando por la ladera
        l.setY(l.getY() + 1.7 + bajada);
        return l;
    }

    private void moverRocas() {
        Iterator<Roca> it = rocas.iterator();
        while (it.hasNext()) {
            Roca ro = it.next();
            ro.edad++;
            ro.lat += Math.signum(ro.latFin - ro.lat) * ro.vel;
            ro.recorrido += ro.vel;
            boolean fin = Math.abs(ro.latFin - ro.lat) <= ro.vel || ro.edad > 20 * 12;
            Location l = posRoca(ro);
            if (ro.ent == null || !ro.ent.isValid()) fin = true;
            if (!fin) {
                ro.ent.teleport(l);
                ro.giro += (float) (ro.vel * 0.55) * ro.lado;
                ro.ent.setInterpolationDelay(0);
                ro.ent.setInterpolationDuration(1);
                ro.ent.setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotateXYZ(ro.giro, 0.3f, ro.giro * 0.6f),
                        new Vector3f(3.4f), new Quaternionf()));
                world.spawnParticle(Particle.FLAME, l, 2, 0.8, 0.8, 0.8, 0.01);
                world.spawnParticle(Particle.LAVA, l, 1, 1.0, 0.6, 1.0, 0);
                if (ro.edad % 3 == 0) world.spawnParticle(Particle.LARGE_SMOKE, l, 1, 0.7, 0.5, 0.7, 0.01);
                if (ro.edad % 9 == 0) world.playSound(l, Sound.BLOCK_BASALT_BREAK, 2f, 0.5f);
                for (Piloto o : pilotos.values()) {
                    if (o.termino || !o.carroVivo() || o.inmune > 0) continue;
                    Location c = o.carro.posicion();
                    double dx = c.getX() - l.getX(), dz = c.getZ() - l.getZ();
                    if (dx * dx + dz * dz < 2.7 * 2.7 && Math.abs(c.getY() + 0.6 - l.getY()) < 2.8) {
                        golpearRoca(o, l);
                        fin = true;
                        break;
                    }
                }
            }
            if (fin) {
                if (ro.ent != null) ro.ent.remove();
                world.spawnParticle(Particle.EXPLOSION, l, 1, 0.3, 0.3, 0.3, 0);
                world.spawnParticle(Particle.LAVA, l, 8, 1, 0.5, 1, 0);
                it.remove();
            }
        }
    }

    private void golpearRoca(Piloto o, Location donde) {
        Player op = o.jugador();
        Location l = o.carro.posicion();
        if (o.escudo > 0) {
            o.escudo = 0;
            o.carro.brillo(null);
            o.inmune = 20;
            world.playSound(l, Sound.ITEM_SHIELD_BREAK, 1f, 1f);
            if (op != null) op.sendActionBar(comp("&b\u00a1El escudo te salvo de la roca!"));
            return;
        }
        o.carro.aturdido = 40;
        o.lento = Math.max(o.lento, 50);
        o.turbo = 0;
        o.inmune = 50;
        world.playSound(l, Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.8f);
        world.playSound(l, Sound.BLOCK_ANVIL_LAND, 0.8f, 0.6f);
        world.spawnParticle(Particle.EXPLOSION, l.clone().add(0, 1, 0), 3, 0.7, 0.4, 0.7, 0.02);
        if (op != null) op.sendActionBar(comp("&6&l\u00a1Roca de lava! &7Quedas aturdido"));
    }

    private void golpear(Piloto o, Poder con, Piloto autor) {
        Player op = o.jugador();
        Location l = o.carro.posicion();
        if (o.escudo > 0) {
            o.escudo = 0;
            o.carro.brillo(null);
            world.playSound(l, Sound.ITEM_SHIELD_BREAK, 1f, 1f);
            if (op != null) op.sendActionBar(comp("&b¡El escudo te salvo!"));
            return;
        }
        o.carro.aturdido = con == Poder.ACEITE ? 24 : 32;
        o.lento = Math.max(o.lento, 30);
        o.turbo = 0;
        o.inmune = 40;
        world.playSound(l, con == Poder.ACEITE ? Sound.BLOCK_SLIME_BLOCK_FALL : Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.3f);
        world.spawnParticle(con == Poder.ACEITE ? Particle.SQUID_INK : Particle.EXPLOSION, l.clone().add(0, 1, 0), con == Poder.ACEITE ? 20 : 2, 0.6, 0.3, 0.6, 0.02);
        if (op != null) {
            String quien = autor != null && autor != o ? " &7(" + autor.nombre + ")" : "";
            op.sendActionBar(comp((con == Poder.ACEITE ? "&8&l¡Aceite!" : "&c&l¡Te dieron!") + quien));
        }
        Player ap = autor != null ? autor.jugador() : null;
        if (ap != null && autor != o) ap.playSound(ap.getLocation(), Sound.ENTITY_ARROW_HIT_PLAYER, 0.8f, 1f);
    }

    // --------------------------------------------------------------- posiciones

    private List<Piloto> orden() {
        List<Piloto> l = new ArrayList<>(pilotos.values());
        l.sort(Comparator.<Piloto>comparingInt(pi -> pi.termino ? 0 : 1)
                .thenComparingInt(pi -> pi.termino ? pi.tiempoFinal : -pi.total));
        return l;
    }

    private void posiciones() {
        int k = 1;
        for (Piloto pi : orden()) pi.lugar = k++;
    }

    private Piloto delante(Piloto pi) {
        Piloto mejor = null;
        for (Piloto o : pilotos.values())
            if (o != pi && !o.termino && o.lugar == pi.lugar - 1) mejor = o;
        return mejor;
    }

    /** Lineas del scoreboard lateral de un piloto (colores con &). */
    public List<String> lineas(Player p) {
        Piloto pi = pilotos.get(p.getUniqueId());
        List<String> l = new ArrayList<>();
        if (pi == null) return l;
        l.add("&fLobby: &aCarreras");
        l.add("&fModo: &eCarrera &7(" + circuito.nombre + ")");
        l.add("&fEstado: " + switch (estado) {
            case CUENTA -> "&eCuenta atras";
            case CORRIENDO -> "&cEn carrera";
            case FIN -> "&dTerminada";
        });
        l.add("&fPilotos: &a" + pilotos.size());
        l.add("");
        l.add("&fPuesto: " + (pi.lugar == 1 ? "&6&l" : "&e") + pi.lugar + "º&7/" + pilotos.size());
        int vuelta = Math.max(1, Math.min(circuito.vueltas, pi.vueltasHechas + 1));
        l.add("&fVuelta: &e" + (pi.termino ? circuito.vueltas : vuelta) + "&7/" + circuito.vueltas);
        l.add("&fTiempo: &e" + (pi.termino ? tiempo(pi.tiempoFinal) : tiempo(estado == Estado.CORRIENDO ? reloj : 0)));
        if (pi.mejorVuelta > 0) l.add("&fMejor vuelta: &b" + tiempo(pi.mejorVuelta));
        if (pi.termino) l.add("&a¡Terminaste!");
        else l.add("&fPoder: " + (pi.ruleta > 0 ? "&7???" : pi.poder != null ? pi.poder.nombre : "&8sin poder"));
        return l;
    }

    private void hud(Piloto pi) {
        Player p = pi.jugador();
        if (p == null || pi.carro == null) return;
        int n = pilotos.size();
        String lugar = (pi.lugar == 1 ? "&6&l" : "&e&l") + pi.lugar + "º&7/" + n;
        String extra;
        if (pi.termino) {
            extra = "&a¡Terminaste! " + lugar + " &7" + tiempo(pi.tiempoFinal);
        } else if (estado == Estado.CUENTA) {
            extra = "&7Preparados... &fCtrl/F &7= poder";
        } else {
            int vuelta = Math.max(1, Math.min(circuito.vueltas, pi.vueltasHechas + 1));
            String poder = pi.ruleta > 0 ? "&7???" : pi.poder != null ? pi.poder.nombre : "&8sin poder";
            extra = lugar + " &8| &fVuelta &e" + vuelta + "&7/" + circuito.vueltas + " &8| " + poder;
            if (pi.alReves > 30) extra = "&c&l¡VAS AL REVES! &r" + extra;
            if (pi.escudo > 0) extra += " &b[escudo]";
        }
        pi.carro.hudExtra = c(extra);
        if (pi.barra != null && (ticks % 5 == 0)) {
            int enVuelta = Math.max(0, Math.floorMod(pi.total, pista.n));
            float prog = pi.termino ? 1f : (pi.total < 0 ? 0f : enVuelta / (float) pista.n);
            String reloj = tiempo(estado == Estado.CORRIENDO ? this.reloj : 0);
            pi.barra.name(comp("&e" + circuito.nombre + " &8| &f" + reloj + " &8| &7CP " + pi.cpVisto + "/" + (pista.checkpoints.length - 1)
                    + (pi.mejorVuelta > 0 ? " &8| &7mejor " + tiempo(pi.mejorVuelta) : "")));
            pi.barra.progress(Math.max(0f, Math.min(1f, prog)));
        }
    }

    static String tiempo(int ticks) {
        int ds = ticks / 2; // decimas
        return String.format("%d:%02d.%d", ds / 600, (ds / 10) % 60, ds % 10);
    }

    private void avisarTodos(String s) {
        for (Piloto pi : pilotos.values()) {
            Player p = pi.jugador();
            if (p != null) p.sendMessage(c("&6&lCarrera &7| " + s));
        }
    }

    // ------------------------------------------------------------------- fin

    private void terminar() {
        if (estado == Estado.FIN) return;
        estado = Estado.FIN;
        ticks = 0;
        List<Piloto> o = orden();
        avisarTodos("&e&lResultados de " + circuito.nombre);
        int k = 1;
        for (Piloto pi : o) {
            String t = pi.termino ? tiempo(pi.tiempoFinal) : "&cno termino";
            int premio = pi.termino ? gestor.premio(k) : 0;
            avisarTodos("&f" + k + "º &7" + pi.nombre + " &8- &f" + t + (premio > 0 ? " &7(+" + premio + " monedas)" : ""));
            if (premio > 0) gestor.darMonedas(pi.id, premio);
            Player p = pi.jugador();
            if (p != null && !pi.termino) p.showTitle(Title.title(comp("&c&lFin de la carrera"), comp("&7No alcanzaste a terminar"),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofSeconds(2), Duration.ofMillis(400))));
            if (pi.carro != null) pi.carro.congelado = true;
            k++;
        }
        gestor.guardarMonedas();
    }

    void cerrar() {
        if (cerrada) return;
        cerrada = true;
        estado = Estado.FIN;
        for (Piloto pi : new ArrayList<>(pilotos.values())) devolver(pi, null);
        pilotos.clear();
        for (Caja cj : cajas) cj.quitarVista();
        cajas.clear();
        for (Proyectil pr : proyectiles) if (pr.ent != null) pr.ent.remove();
        proyectiles.clear();
        for (Roca ro : rocas) if (ro.ent != null) ro.ent.remove();
        rocas.clear();
        for (Trampa t : trampas) if (t.ent != null) t.ent.remove();
        trampas.clear();
        if (cartel != null) cartel.remove();
        gestor.terminada(this);
    }
}
