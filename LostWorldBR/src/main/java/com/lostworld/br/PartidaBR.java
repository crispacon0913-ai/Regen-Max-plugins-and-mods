package com.lostworld.br;

import com.lostworld.salas.api.ContextoSala;
import com.lostworld.salas.api.MotivoSalida;
import com.lostworld.salas.api.Partida;
import com.lostworld.salas.api.Resultado;
import com.lostworld.salas.api.Rol;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Una partida de Battle Royale: espera en la plataforma, avion que cruza la ciudad, salto con paracaidas,
 * cofres por rareza, zona que cierra (centro final al azar), bengala con suministro y ultimo en pie.
 * Solo individual por ahora. Sin probar en vivo.
 */
public final class PartidaBR implements Partida {

    private enum Fase { ESPERA, AVION, JUEGO, FIN }

    private enum Aire { PLANEANDO, PARACAIDAS }

    private static final String[] TABLAS = {"cofre_comun", "cofre_raro", "cofre_epico", "cofre_medico", "cofre_militar"};
    private static final String EQUIPO_OCULTO = "lwbr_oculto";

    private final LostWorldBR plugin;
    private final ContextoSala ctx;
    private final Random r = new Random();

    private Fase fase = Fase.ESPERA;
    private final Set<UUID> vivos = new LinkedHashSet<>();
    private final Set<UUID> enAvion = new LinkedHashSet<>();
    private final Map<UUID, Aire> aire = new HashMap<>();
    private final Map<UUID, Integer> saltoTick = new HashMap<>();
    /** Hasta cuando (ms) no le hace dano la caida a cada jugador (salto + aterrizaje). */
    private final Map<UUID, Long> sinCaida = new HashMap<>();
    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Map<UUID, Object[]> ultimoDano = new HashMap<>();   // victima -> {atacante UUID, ms}
    private final Map<UUID, Long> ultimoSneak = new HashMap<>();
    private final Set<UUID> acostados = new LinkedHashSet<>();
    private final Set<UUID> nombresOcultos = new LinkedHashSet<>();
    private final Map<Location, Material> restaurar = new HashMap<>();

    private BossBar barra;
    private int ticks;
    private int vida = 1;

    // avion
    private final List<BlockDisplay> avion = new ArrayList<>();
    private Location avionPos;
    private Vector avionDir;
    private int avionTicks, avionTotal;

    // zona
    private WorldBorder borde;
    private double cx, cz, tam, fx, fz;
    private int zonaFase;
    private boolean cerrando;
    private int zonaSeg;
    private double dCx, dCz, dTam;     // destino de la fase actual
    private double oCx, oCz, oTam;     // origen de la fase actual
    private int cierreTotal;
    private final List<double[]> destinos = new ArrayList<>();   // por fase: cx, cz, tam
    private boolean zonaLista;

    // suministros
    private static final class Suministro {
        final List<BlockDisplay> partes = new ArrayList<>();
        Location pos;
        int sube;
        boolean cayendo;
    }
    private final List<Suministro> suministros = new ArrayList<>();

    public PartidaBR(LostWorldBR plugin, ContextoSala ctx) {
        this.plugin = plugin;
        this.ctx = ctx;
    }

    // ------------------------------------------------------------------ preparacion

    @Override
    public void alPreparar() {
        List<Location> cofres = new ArrayList<>();
        List<String> tablas = new ArrayList<>();
        for (String t : TABLAS) {
            for (Location l : ctx.marcadores(t)) {
                cofres.add(l);
                tablas.add(t);
            }
        }
        int[] i = {0};
        int[] llenos = {0};
        ctx.tarea(() -> {
            for (int k = 0; k < 60 && i[0] < cofres.size(); k++, i[0]++) {
                Location l = cofres.get(i[0]);
                Block b = l.getBlock();
                if (b.getType() != Material.CHEST) continue;
                BlockState st = b.getState();
                if (!(st instanceof Chest c)) continue;
                c.getBlockInventory().clear();
                plugin.loot().llenar(c.getBlockInventory(), tablas.get(i[0]), r);
                llenos[0]++;
            }
        }, 1L, 1L);
        vida = Math.max(1, ctx.ajuste("vida", plugin.getConfig().getInt("vida-por-defecto", 2)));
    }

    // ------------------------------------------------------------------ jugadores

    @Override
    public void alEntrar(Player p, Rol rol) {
        if (barra == null) barra = BossBar.bossBar(Component.text("Battle Royale"), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        p.showBossBar(barra);
        if (rol == Rol.ESPECTADOR) {
            p.setGameMode(GameMode.SPECTATOR);
            Location l = ctx.marcador("centro");
            if (l != null) p.teleport(l.clone().add(0, 80, 0));
            return;
        }
        p.setGameMode(GameMode.ADVENTURE);
        p.setAllowFlight(false);
        plugin.armas().municionInventario(p, true);
        vida = Math.max(1, ctx.ajuste("vida", plugin.getConfig().getInt("vida-por-defecto", 2)));
        ocultarNombres();
    }

    @Override
    public void alSalir(Player p, MotivoSalida motivo) {
        UUID id = p.getUniqueId();
        boolean estabaVivo = vivos.remove(id);
        enAvion.remove(id);
        aire.remove(id);
        saltoTick.remove(id);
        sinCaida.remove(id);
        acostados.remove(id);
        ultimoSneak.remove(id);
        nombresOcultos.remove(id);
        limpiarJugador(p);
        if (barra != null) p.hideBossBar(barra);
        if (estabaVivo && fase != Fase.ESPERA && fase != Fase.FIN) {
            ctx.mensaje("&c" + p.getName() + " &7abandono la partida. Quedan &f" + vivos.size() + "&7.");
            comprobarFin();
        }
        // quitar el equipo de nombres a todos los demas se hace al limpiar la sala
        mostrarNombresDe(p);
    }

    /** Deja al jugador como estaba (vida, efectos, borde, municion). */
    private void limpiarJugador(Player p) {
        p.setInvulnerable(false);
        p.setAllowFlight(false);
        p.setGliding(false);
        p.removePotionEffect(PotionEffectType.SLOW_FALLING);
        p.removePotionEffect(PotionEffectType.SLOWNESS);
        p.setWorldBorder(null);
        var max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max != null) {
            max.setBaseValue(20.0);
            p.setHealth(Math.min(20.0, p.getHealth()));
        }
        p.setAbsorptionAmount(0);
        plugin.armas().municionInventario(p, false);
        quitarPose(p);
    }

    // ------------------------------------------------------------------ empezar

    @Override
    public void alEmpezar() {
        fase = Fase.AVION;
        ticks = 0;
        vida = Math.max(1, ctx.ajuste("vida", plugin.getConfig().getInt("vida-por-defecto", 2)));
        vivos.clear();
        for (Player p : ctx.jugadores()) vivos.add(p.getUniqueId());
        if (vivos.size() < 2 && ctx.tipo() != com.lostworld.salas.api.TipoSala.PRACTICA) {
            // con un solo jugador igual arranca (pruebas), pero avisa
            ctx.mensaje("&7(Partida de prueba: &f" + vivos.size() + " &7jugador)");
        }
        iniciarBorde();
        crearAvion();
        for (Player p : ctx.jugadores()) {
            var max = p.getAttribute(Attribute.MAX_HEALTH);
            if (max != null) max.setBaseValue(20.0 * vida);
            p.setHealth(20.0 * vida);
            p.setFoodLevel(20);
            p.setSaturation(20f);
            p.setGameMode(GameMode.ADVENTURE);
            p.setInvulnerable(true);
            p.setAllowFlight(true);
            p.setFlying(true);
            p.getInventory().setItem(4, plugin.items().saltar());
            p.teleport(avionPos.clone().add(0, -1, 0));
            enAvion.add(p.getUniqueId());
        }
        ocultarNombres();
        ctx.titulo("&c&lBATTLE ROYALE", "&7Shift o la pluma para saltar");
        ctx.mensaje("&7El avion sale. &fAgachate &7o usa la &aPluma &7para saltar. Vida: &c" + (10 * vida) + " &7corazones.");
        ctx.sonido(Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1.2f);
    }

    private void iniciarBorde() {
        Location c = ctx.marcador("centro");
        cx = c != null ? c.getX() : ctx.origen().getX() + 250;
        cz = c != null ? c.getZ() : ctx.origen().getZ() + 250;
        tam = plugin.getConfig().getDouble("zona.inicial", 500);
        borde = Bukkit.createWorldBorder();
        borde.setCenter(cx, cz);
        borde.setSize(tam);
        borde.setWarningDistance(6);
        borde.setWarningTime(5);
        for (Player p : ctx.todos()) p.setWorldBorder(borde);
        planificarZona();
    }

    /** Elige el centro final al azar y reparte los centros de cada fase sin salirse de la anterior. */
    private void planificarZona() {
        List<Location> pts = ctx.marcadores("zona_centro");
        double max = plugin.getConfig().getDouble("zona.radio-final-max-distancia", 200);
        List<Location> ok = new ArrayList<>();
        for (Location l : pts) if (Math.hypot(l.getX() - cx, l.getZ() - cz) <= max) ok.add(l);
        if (ok.isEmpty()) ok = pts;
        Location f = ok.isEmpty() ? null : ok.get(r.nextInt(ok.size()));
        fx = f != null ? f.getX() : cx;
        fz = f != null ? f.getZ() : cz;
        destinos.clear();
        double pcx = cx, pcz = cz, prad = tam / 2;
        for (Map<?, ?> fa : plugin.getConfig().getMapList("zona.fases")) {
            double t = fa.get("tam") instanceof Number n ? n.doubleValue() : 100;
            double rad = t / 2;
            double dx = fx - pcx, dz = fz - pcz, d = Math.hypot(dx, dz);
            double desp = Math.min(d, Math.max(0, (prad - rad) * 0.85) * (0.75 + r.nextDouble() * 0.25));
            double ncx = d < 0.01 ? pcx : pcx + dx / d * desp, ncz = d < 0.01 ? pcz : pcz + dz / d * desp;
            destinos.add(new double[]{ncx, ncz, t});
            pcx = ncx; pcz = ncz; prad = rad;
        }
        zonaFase = 0;
        cerrando = false;
        zonaLista = false;
    }

    // ------------------------------------------------------------------ avion

    private void crearAvion() {
        Location c = ctx.marcador("centro");
        World w = ctx.mundo();
        double alto = (c != null ? c.getY() : ctx.origen().getY()) + plugin.getConfig().getDouble("bus.altura", 110);
        double ang = r.nextDouble() * Math.PI * 2;
        avionDir = new Vector(Math.cos(ang), 0, Math.sin(ang));
        double mitad = tam / 2 + 20;
        avionPos = new Location(w, cx - avionDir.getX() * mitad, alto, cz - avionDir.getZ() * mitad);
        float yaw = (float) Math.toDegrees(Math.atan2(-avionDir.getX(), avionDir.getZ()));
        avionPos.setYaw(yaw);
        double v = plugin.getConfig().getDouble("bus.velocidad", 0.75);
        avionTotal = (int) Math.ceil(mitad * 2 / v);
        avionTicks = 0;
        // partes: fuselaje, alas, cola, nariz (BlockDisplay con la transformacion en el sistema del avion: x derecha, y arriba, z adelante)
        parte(Material.WHITE_CONCRETE, 3, 3, 14, -1.5f, -1.5f, -7f);
        parte(Material.RED_CONCRETE, 17, 0.7f, 4, -8.5f, -0.4f, -3f);
        parte(Material.RED_CONCRETE, 0.7f, 3.5f, 3, -0.35f, 0.5f, 5f);
        parte(Material.ORANGE_CONCRETE, 2, 2, 2, -1f, -1f, 7f);
        parte(Material.LIGHT_BLUE_STAINED_GLASS, 2, 1, 3, -1f, 0.8f, 3f);
        for (BlockDisplay d : avion) d.teleport(avionPos);
    }

    private void parte(Material m, float sx, float sy, float sz, float tx, float ty, float tz) {
        BlockDisplay d = (BlockDisplay) ctx.mundo().spawnEntity(avionPos, EntityType.BLOCK_DISPLAY);
        d.setBlock(m.createBlockData());
        d.setTransformation(new Transformation(new Vector3f(tx, ty, tz), new AxisAngle4f(), new Vector3f(sx, sy, sz), new AxisAngle4f()));
        d.setTeleportDuration(1);
        d.setPersistent(false);
        d.setViewRange(4f);
        ctx.etiquetar(d);
        avion.add(d);
    }

    private void moverAvion() {
        double v = plugin.getConfig().getDouble("bus.velocidad", 0.75);
        avionPos.add(avionDir.getX() * v, 0, avionDir.getZ() * v);
        avionTicks++;
        for (BlockDisplay d : avion) d.teleport(avionPos);
        for (UUID id : enAvion) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            Location l = avionPos.clone().add(0, -1.2, 0);
            l.setYaw(p.getLocation().getYaw());
            l.setPitch(p.getLocation().getPitch());
            p.teleport(l);
            p.setFallDistance(0);
        }
        if (avionTicks % 20 == 0) {
            int resto = (avionTotal - avionTicks) / 20;
            barra.name(Component.text("Avion: salta! (" + resto + "s)  Vivos: " + vivos.size(), NamedTextColor.GREEN));
            barra.progress(Math.max(0f, Math.min(1f, 1f - (float) avionTicks / avionTotal)));
        }
        if (avionTicks >= avionTotal || enAvion.isEmpty()) terminarAvion();
    }

    private void terminarAvion() {
        if (plugin.getConfig().getBoolean("bus.salto-auto", true)) {
            for (UUID id : new ArrayList<>(enAvion)) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) saltar(p);
            }
        }
        enAvion.clear();
        for (BlockDisplay d : avion) d.remove();
        avion.clear();
        fase = Fase.JUEGO;
        zonaSeg = faseInt(0, "espera", 150);
        ctx.mensaje("&7Todos saltaron. La zona se empieza a cerrar en &f" + zonaSeg + "s&7.");
    }

    // ------------------------------------------------------------------ salto y paracaidas

    private void saltar(Player p) {
        UUID id = p.getUniqueId();
        if (!enAvion.remove(id)) return;
        p.getInventory().remove(Material.FEATHER);
        p.setAllowFlight(false);
        p.setFlying(false);
        Location l = avionPos.clone().add((r.nextDouble() - 0.5) * 3, -3, (r.nextDouble() - 0.5) * 3);
        l.setYaw(p.getLocation().getYaw());
        l.setPitch(30f);
        p.teleport(l);
        p.setFallDistance(0);
        p.getInventory().setChestplate(plugin.items().paracaidas());
        p.setGliding(true);
        p.setVelocity(avionDir.clone().multiply(0.4).setY(-0.1));
        aire.put(id, Aire.PLANEANDO);
        saltoTick.put(id, ticks);
        sinCaida.put(id, Long.MAX_VALUE);
        p.sendActionBar(Component.text("Agachate para abrir el paracaidas (se abre solo cerca del suelo)", NamedTextColor.YELLOW));
    }

    private void abrirParacaidas(Player p) {
        p.setGliding(false);
        p.getInventory().setChestplate(null);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 20 * 120, 0, false, false, false));
        aire.put(p.getUniqueId(), Aire.PARACAIDAS);
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_ELYTRA, 1f, 0.8f);
        p.sendActionBar(Component.text("Paracaidas abierto", NamedTextColor.GREEN));
    }

    private void aterrizar(Player p) {
        UUID id = p.getUniqueId();
        aire.remove(id);
        saltoTick.remove(id);
        sinCaida.put(id, System.currentTimeMillis() + 8000);
        p.removePotionEffect(PotionEffectType.SLOW_FALLING);
        p.setGliding(false);
        p.getInventory().setChestplate(null);
        p.setFallDistance(0);
        int seg = plugin.getConfig().getInt("paracaidas.proteccion", 3);
        p.setInvulnerable(true);
        ctx.tarea(() -> p.setInvulnerable(false), seg * 20L, 1000000L);
        List<String> armas = plugin.getConfig().getStringList("inicio.armas");
        for (String a : armas) {
            ItemStack it = plugin.armas().arma(a);
            if (it != null) p.getInventory().addItem(it);
        }
        int v = plugin.getConfig().getInt("inicio.venda", 0);
        if (v > 0) p.getInventory().addItem(plugin.items().venda(v));
        p.sendActionBar(Component.text("Busca armas en cofres. Doble Shift para acostarte.", NamedTextColor.YELLOW));
    }


    /** Y del primer bloque solido hacia abajo desde la posicion (sin contar la plataforma de espera, que esta mas arriba). */
    private double sueloBajo(Location l) {
        var hit = l.getWorld().rayTraceBlocks(l, new Vector(0, -1, 0), 400, org.bukkit.FluidCollisionMode.NEVER, true);
        return hit == null || hit.getHitPosition() == null ? l.getWorld().getMinHeight() : hit.getHitPosition().getY();
    }

    /** Y de la superficie de la ciudad en x,z buscando desde la altura del avion hacia abajo. */
    private int superficie(int x, int z) {
        Location c = ctx.marcador("centro");
        int top = (int) ((c != null ? c.getY() : ctx.origen().getY()) + plugin.getConfig().getDouble("bus.altura", 110));
        World w = ctx.mundo();
        for (int y = top; y > w.getMinHeight(); y--) {
            if (!w.getBlockAt(x, y, z).isPassable()) return y;
        }
        return w.getMinHeight();
    }

    private void tickAire() {
        double abrir = plugin.getConfig().getDouble("paracaidas.abrir-altura", 28);
        for (Map.Entry<UUID, Aire> e : new ArrayList<>(aire.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) { aire.remove(e.getKey()); continue; }
            p.setFallDistance(0f);
            // no se da por aterrizado hasta pasar un rato del salto (el flag "en el suelo" del cliente llega desfasado)
            int desde = ticks - saltoTick.getOrDefault(e.getKey(), ticks);
            if (desde > 40 && p.isOnGround()) {
                aterrizar(p);
                continue;
            }
            if (e.getValue() == Aire.PLANEANDO) {
                double alt = p.getY() - sueloBajo(p.getLocation());
                double vy = p.getVelocity().getY();
                double margen = Math.max(0, -vy) * 8;   // si cae rapido, se abre antes
                if (desde > 10 && alt <= abrir + margen) abrirParacaidas(p);
                else if (ticks % 20 == 0 && p.getInventory().getChestplate() == null) p.getInventory().setChestplate(plugin.items().paracaidas());
                if (desde > 10 && !p.isGliding() && ticks % 5 == 0 && alt > abrir + margen && desde < 400) p.setGliding(true);
            } else if (ticks % 4 == 0) {
                p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation().add(0, 3, 0), 3, 0.7, 0.1, 0.7, 0.0);
            }
        }
    }

    // ------------------------------------------------------------------ nombres ocultos

    private void ocultarNombres() {
        for (Player v : ctx.todos()) {
            Scoreboard sb = v.getScoreboard();
            Team t = sb.getTeam(EQUIPO_OCULTO);
            if (t == null) {
                t = sb.registerNewTeam(EQUIPO_OCULTO);
                t.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
                t.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
            }
            for (Player o : ctx.todos()) {
                if (!t.hasEntry(o.getName())) t.addEntry(o.getName());
                nombresOcultos.add(o.getUniqueId());
            }
        }
    }

    private void mostrarNombresDe(Player p) {
        for (Player v : ctx.todos()) {
            Team t = v.getScoreboard().getTeam(EQUIPO_OCULTO);
            if (t != null && t.hasEntry(p.getName())) t.removeEntry(p.getName());
        }
        Team propio = p.getScoreboard().getTeam(EQUIPO_OCULTO);
        if (propio != null) {
            try { propio.unregister(); } catch (IllegalStateException ignored) { }
        }
    }

    // ------------------------------------------------------------------ tick

    @Override
    public void alTick() {
        if (fase == Fase.ESPERA || fase == Fase.FIN) return;
        ticks++;
        if (fase == Fase.AVION) moverAvion();
        if (!aire.isEmpty()) tickAire();
        if (ticks % 2 == 0) tickSuministros();
        if (fase == Fase.JUEGO && ticks % 20 == 0) tickZona();
    }

    private int faseInt(int idx, String clave, int def) {
        List<Map<?, ?>> l = plugin.getConfig().getMapList("zona.fases");
        if (idx < 0 || idx >= l.size()) return def;
        return l.get(idx).get(clave) instanceof Number n ? n.intValue() : def;
    }

    private void tickZona() {
        int total = plugin.getConfig().getMapList("zona.fases").size();
        // avance del cierre
        if (zonaFase < total) {
            zonaSeg--;
            if (!cerrando && zonaSeg <= 0) {
                cerrando = true;
                cierreTotal = faseInt(zonaFase, "cierre", 60);
                zonaSeg = cierreTotal;
                double[] d = destinos.get(zonaFase);
                oCx = cx; oCz = cz; oTam = tam;
                dCx = d[0]; dCz = d[1]; dTam = d[2];
                ctx.mensaje("&c&lLa zona se cierra! &7Fase " + (zonaFase + 1) + "/" + total + ". Corre al circulo.");
                ctx.sonido(Sound.ENTITY_WITHER_SPAWN, 0.5f, 1.5f);
            }
            if (cerrando) {
                double f = 1.0 - Math.max(0, zonaSeg) / (double) Math.max(1, cierreTotal);
                cx = oCx + (dCx - oCx) * f;
                cz = oCz + (dCz - oCz) * f;
                tam = oTam + (dTam - oTam) * f;
                borde.setCenter(cx, cz);
                borde.setSize(tam, TimeUnit.SECONDS, 1);
                if (zonaSeg <= 0) {
                    cerrando = false;
                    zonaFase++;
                    if (zonaFase < total) {
                        zonaSeg = faseInt(zonaFase, "espera", 90);
                        ctx.mensaje("&eZona fijada. Proximo cierre en &f" + zonaSeg + "s&e.");
                    } else {
                        ctx.mensaje("&c&lZona final! &7Solo queda el circulo.");
                    }
                }
            }
        }
        int fidx = Math.min(zonaFase, Math.max(0, total - 1));
        double dano = (cerrando || zonaFase > 0 || zonaFase >= total) ? faseInt(cerrando ? zonaFase : Math.max(0, zonaFase - 1), "dano", 1) : 0;
        if (zonaFase == 0 && !cerrando) dano = 0;
        if (zonaFase >= total) dano = faseInt(total - 1, "dano", 8);
        for (UUID id : new ArrayList<>(vivos)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || enAvion.contains(id)) continue;
            double dist = Math.hypot(p.getX() - cx, p.getZ() - cz);
            boolean fuera = dist > tam / 2;
            if (fuera && dano > 0 && !p.isInvulnerable()) {
                p.damage(dano);
                p.sendActionBar(Component.text("Estas fuera de la zona!", NamedTextColor.RED));
            } else {
                p.sendActionBar(Component.text("Zona: " + (int) Math.max(0, dist - tam / 2) + " m " + flecha(p), fuera ? NamedTextColor.RED : NamedTextColor.GREEN));
            }
        }
        String texto = zonaFase >= total ? "Zona final" : cerrando ? "Cerrando: " + fmt(zonaSeg) : "Cierre en " + fmt(zonaSeg) + " (fase " + (zonaFase + 1) + ")";
        barra.name(Component.text(texto + "  ·  Vivos: " + vivos.size(), cerrando || zonaFase >= total ? NamedTextColor.RED : NamedTextColor.YELLOW));
        barra.progress(cerrando ? Math.max(0f, Math.min(1f, zonaSeg / (float) Math.max(1, cierreTotal))) : 1f);
    }

    @Override
    public List<String> marcador(Player p) {
        List<String> l = new ArrayList<>();
        UUID id = p.getUniqueId();
        int total = plugin.getConfig().getMapList("zona.fases").size();
        l.add("&fFase: " + switch (fase) {
            case ESPERA -> "&7preparando";
            case AVION -> "&aEn el avion";
            case JUEGO -> zonaFase >= total ? "&cZona final" : cerrando ? "&cZona cerrando" : "&eZona " + (zonaFase + 1) + "/" + total;
            case FIN -> "&dTerminada";
        });
        l.add("&fVivos: &a" + vivos.size());
        l.add("&fTus kills: &e" + kills.getOrDefault(id, 0));
        if (fase == Fase.JUEGO) {
            if (zonaFase < total) l.add(cerrando ? "&fCierra: &c" + fmt(zonaSeg) : "&fCierre en: &e" + fmt(zonaSeg));
            if (vivos.contains(id)) {
                double dist = Math.hypot(p.getX() - cx, p.getZ() - cz) - tam / 2;
                l.add(dist > 0 ? "&fZona: &c" + (int) dist + " m (fuera!)" : "&fZona: &adentro");
            }
        }
        if (fase != Fase.ESPERA && !vivos.contains(id) && fase != Fase.FIN) l.add("&7Espectando");
        return l;
    }

    private static String fmt(int s) { return (s / 60) + ":" + String.format("%02d", s % 60); }

    private String flecha(Player p) {
        double ang = Math.toDegrees(Math.atan2(-(cx - p.getX()), cz - p.getZ())) - p.getLocation().getYaw();
        ang = ((ang % 360) + 540) % 360 - 180;
        if (ang > -22.5 && ang <= 22.5) return "↑";
        if (ang > 22.5 && ang <= 67.5) return "↗";
        if (ang > 67.5 && ang <= 112.5) return "→";
        if (ang > 112.5 && ang <= 157.5) return "↘";
        if (ang > -67.5 && ang <= -22.5) return "↖";
        if (ang > -112.5 && ang <= -67.5) return "←";
        if (ang > -157.5 && ang <= -112.5) return "↙";
        return "↓";
    }

    // ------------------------------------------------------------------ eventos

    @Override
    public void alEvento(Event e) {
        if (e instanceof EntityDamageEvent d) danio(d);
        else if (e instanceof PlayerInteractEvent i) interactuar(i);
        else if (e instanceof PlayerToggleSneakEvent s) agachar(s);
    }

    private void danio(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        UUID id = p.getUniqueId();
        if (fase == Fase.ESPERA || fase == Fase.FIN || enAvion.contains(id) || aire.containsKey(id) || !vivos.contains(id)) {
            e.setCancelled(true);
            return;
        }
        if ((e.getCause() == EntityDamageEvent.DamageCause.FALL || e.getCause() == EntityDamageEvent.DamageCause.FLY_INTO_WALL)
                && sinCaida.getOrDefault(id, 0L) > System.currentTimeMillis()) {
            e.setCancelled(true);
            return;
        }
        if (e instanceof EntityDamageByEntityEvent d) {
            Player atacante = d.getDamager() instanceof Player a ? a
                    : d.getDamager() instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof Player a2 ? a2 : null;
            if (atacante != null) {
                if (!vivos.contains(atacante.getUniqueId()) || atacante.getUniqueId().equals(id)) {
                    if (!atacante.getUniqueId().equals(id)) e.setCancelled(true);
                } else ultimoDano.put(id, new Object[]{atacante.getUniqueId(), System.currentTimeMillis()});
            }
        }
        if (e.isCancelled()) return;
        double resta = p.getHealth() + p.getAbsorptionAmount() - e.getFinalDamage();
        if (resta <= 0) {
            e.setCancelled(true);
            Player k = null;
            Object[] u = ultimoDano.get(id);
            if (u != null && System.currentTimeMillis() - (long) u[1] < 15000) k = Bukkit.getPlayer((UUID) u[0]);
            eliminar(p, k);
        }
    }

    private void interactuar(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        ItemStack it = e.getItem();
        String id = plugin.items().id(it);
        if (id == null) return;
        UUID u = p.getUniqueId();
        switch (id) {
            case Items.SALTAR -> {
                e.setCancelled(true);
                if (enAvion.contains(u)) saltar(p);
            }
            case Items.VENDA -> {
                e.setCancelled(true);
                if (fase != Fase.JUEGO || p.getHealth() >= max(p)) return;
                p.setHealth(Math.min(max(p), p.getHealth() + 6));
                gastar(p, it);
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.8f);
            }
            case Items.BOTIQUIN -> {
                e.setCancelled(true);
                if (fase != Fase.JUEGO || p.getHealth() >= max(p)) return;
                p.setHealth(max(p));
                gastar(p, it);
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
            }
            case Items.CHALECO -> {
                e.setCancelled(true);
                if (fase != Fase.JUEGO) return;
                p.setAbsorptionAmount(Math.min(16, p.getAbsorptionAmount() + 8));
                gastar(p, it);
                p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 1f);
            }
            case Items.BARRICADA -> {
                e.setCancelled(true);
                if (fase != Fase.JUEGO) return;
                if (poner(p)) gastar(p, it);
            }
            case Items.BENGALA -> {
                e.setCancelled(true);
                if (fase != Fase.JUEGO) return;
                bengala(p);
                gastar(p, it);
            }
            default -> { }
        }
    }

    private double max(Player p) {
        var a = p.getAttribute(Attribute.MAX_HEALTH);
        return a == null ? 20 : a.getValue();
    }

    private void gastar(Player p, ItemStack it) {
        if (it.getAmount() <= 1) p.getInventory().setItemInMainHand(null);
        else it.setAmount(it.getAmount() - 1);
    }

    /** Pared de 3 x 2 de sacos de arena delante del jugador; se quita sola. */
    private boolean poner(Player p) {
        Vector f = p.getLocation().getDirection().setY(0);
        if (f.lengthSquared() < 0.01) return false;
        f.normalize();
        Location base = p.getLocation().getBlock().getLocation().add(f.getX() * 2.5, 0, f.getZ() * 2.5);
        boolean ejeX = Math.abs(f.getZ()) > Math.abs(f.getX());
        List<Block> bloques = new ArrayList<>();
        for (int k = -1; k <= 1; k++) {
            for (int y = 0; y < 2; y++) {
                Block b = base.clone().add(ejeX ? k : 0, y, ejeX ? 0 : k).getBlock();
                if (b.getType().isAir()) bloques.add(b);
            }
        }
        if (bloques.size() < 3) {
            p.sendActionBar(Component.text("No hay espacio", NamedTextColor.RED));
            return false;
        }
        for (Block b : bloques) {
            restaurar.put(b.getLocation(), Material.AIR);
            b.setType(Material.SANDSTONE, false);
        }
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_SAND_PLACE, 1f, 0.8f);
        long t = plugin.getConfig().getInt("cobertura.barricada-segundos", 30) * 20L;
        ctx.tarea(() -> {
            for (Block b : bloques) {
                if (restaurar.remove(b.getLocation()) != null) b.setType(Material.AIR, false);
            }
        }, t, 1000000000L);
        return true;
    }

    private void agachar(PlayerToggleSneakEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        if (!e.isSneaking()) return;
        if (enAvion.contains(id)) {
            saltar(p);
            return;
        }
        if (aire.get(id) == Aire.PLANEANDO) {
            abrirParacaidas(p);
            return;
        }
        if (fase != Fase.JUEGO || !vivos.contains(id)) return;
        long ahora = System.currentTimeMillis();
        long ant = ultimoSneak.getOrDefault(id, 0L);
        ultimoSneak.put(id, ahora);
        if (ahora - ant > plugin.getConfig().getInt("cobertura.acostarse-ms", 350)) return;
        if (acostados.remove(id)) {
            quitarPose(p);
            p.sendActionBar(Component.text("De pie", NamedTextColor.GRAY));
        } else {
            acostados.add(id);
            try {
                p.setPose(Pose.SWIMMING, true);
            } catch (Throwable t) {
                acostados.remove(id);
                return;
            }
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20 * 600, 1, false, false, false));
            p.sendActionBar(Component.text("Acostado (doble Shift para levantarte)", NamedTextColor.GRAY));
        }
    }

    private void quitarPose(Player p) {
        try {
            p.setPose(Pose.STANDING, false);
        } catch (Throwable ignored) { }
        p.removePotionEffect(PotionEffectType.SLOWNESS);
    }

    // ------------------------------------------------------------------ bengala y suministros

    private void bengala(Player p) {
        Location t = p.getLocation().clone();
        t.add(p.getLocation().getDirection().setY(0).normalize().multiply(8));
        int y = superficie(t.getBlockX(), t.getBlockZ()) + 1;
        Location objetivo = new Location(p.getWorld(), t.getBlockX() + 0.5, y, t.getBlockZ() + 0.5);
        Firework fw = (Firework) p.getWorld().spawnEntity(p.getLocation().add(0, 1.5, 0), EntityType.FIREWORK_ROCKET);
        FireworkMeta m = fw.getFireworkMeta();
        m.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BURST).withColor(Color.RED).withFlicker().build());
        m.setPower(3);
        fw.setFireworkMeta(m);
        ctx.etiquetar(fw);
        ctx.mensaje("&c&lBENGALA! &7Cae un suministro cerca de &fX " + objetivo.getBlockX() + " Z " + objetivo.getBlockZ() + "&7. Corre por el!");
        ctx.sonido(Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f, 0.7f);
        int seg = plugin.getConfig().getInt("bengala.espera", 6);
        int altura = plugin.getConfig().getInt("bengala.altura", 70);
        ctx.tarea(() -> soltarSuministro(objetivo, altura), seg * 20L, 1000000000L);
    }

    private void soltarSuministro(Location suelo, int altura) {
        if (fase != Fase.JUEGO) return;
        Suministro s = new Suministro();
        s.pos = suelo.clone().add(0, altura, 0);
        s.partes.add(parteSuministro(s.pos, Material.CHEST, 1.2f, 1.2f, 1.2f, -0.6f, -1.2f, -0.6f));
        s.partes.add(parteSuministro(s.pos, Material.RED_WOOL, 4f, 0.5f, 4f, -2f, 1.6f, -2f));
        s.partes.add(parteSuministro(s.pos, Material.WHITE_WOOL, 2.4f, 0.5f, 2.4f, -1.2f, 2.1f, -1.2f));
        s.cayendo = true;
        suministros.add(s);
    }

    private BlockDisplay parteSuministro(Location l, Material m, float sx, float sy, float sz, float tx, float ty, float tz) {
        BlockDisplay d = (BlockDisplay) ctx.mundo().spawnEntity(l, EntityType.BLOCK_DISPLAY);
        d.setBlock(m.createBlockData());
        d.setTransformation(new Transformation(new Vector3f(tx, ty, tz), new AxisAngle4f(), new Vector3f(sx, sy, sz), new AxisAngle4f()));
        d.setTeleportDuration(2);
        d.setPersistent(false);
        d.setViewRange(8f);
        ctx.etiquetar(d);
        return d;
    }

    private void tickSuministros() {
        for (Suministro s : new ArrayList<>(suministros)) {
            Location l = s.pos;
            Block debajo = l.clone().add(0, -1.6, 0).getBlock();
            int suelo = superficie(l.getBlockX(), l.getBlockZ());
            if (l.getY() - 1.2 <= suelo + 1 || !debajo.getType().isAir()) {
                aterrizaSuministro(s, suelo + 1);
                suministros.remove(s);
                continue;
            }
            l.add(0, -0.9, 0);
            for (BlockDisplay d : s.partes) d.teleport(l);
            l.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, l.clone().add(0, 3, 0), 1, 0.1, 0.1, 0.1, 0.0);
        }
    }

    private void aterrizaSuministro(Suministro s, int suelo) {
        for (BlockDisplay d : s.partes) d.remove();
        Location l = new Location(s.pos.getWorld(), s.pos.getBlockX(), suelo, s.pos.getBlockZ());
        Block b = l.getBlock();
        restaurar.put(b.getLocation(), b.getType());
        b.setType(Material.CHEST, false);
        if (b.getState() instanceof Chest c) plugin.loot().llenar(c.getBlockInventory(), "suministro", r);
        l.getWorld().playSound(l, Sound.BLOCK_ANVIL_LAND, 1f, 0.6f);
        l.getWorld().spawnParticle(Particle.EXPLOSION, l.clone().add(0.5, 1, 0.5), 1);
        ctx.mensaje("&6El suministro aterrizo en &fX " + l.getBlockX() + " Z " + l.getBlockZ() + "&6!");
        Firework fw = (Firework) l.getWorld().spawnEntity(l.clone().add(0.5, 1, 0.5), EntityType.FIREWORK_ROCKET);
        FireworkMeta m = fw.getFireworkMeta();
        m.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE).withColor(Color.ORANGE).withFade(Color.YELLOW).build());
        fw.setFireworkMeta(m);
        fw.detonate();
    }

    // ------------------------------------------------------------------ eliminar y fin

    private void eliminar(Player p, Player asesino) {
        UUID id = p.getUniqueId();
        if (!vivos.remove(id)) return;
        World w = p.getWorld();
        Location l = p.getLocation();
        for (ItemStack it : p.getInventory().getContents()) {
            if (it == null || it.getType().isAir() || plugin.items().es(it, Items.PARACAIDAS) || plugin.items().es(it, Items.SALTAR)) continue;
            w.dropItemNaturally(l, it);
        }
        p.getInventory().clear();
        p.setAbsorptionAmount(0);
        quitarPose(p);
        acostados.remove(id);
        p.setHealth(max(p));
        p.setGameMode(GameMode.SPECTATOR);
        p.teleport(l.clone().add(0, 4, 0));
        p.playSound(l, Sound.ENTITY_WITHER_DEATH, 0.5f, 1.4f);
        if (asesino != null && !asesino.getUniqueId().equals(id)) {
            kills.merge(asesino.getUniqueId(), 1, Integer::sum);
            ctx.mensaje("&c" + p.getName() + " &7fue eliminado por &f" + asesino.getName() + "&7. Quedan &f" + vivos.size() + "&7.");
            asesino.sendActionBar(Component.text("Kills: " + kills.get(asesino.getUniqueId()), NamedTextColor.RED));
        } else {
            ctx.mensaje("&c" + p.getName() + " &7fue eliminado. Quedan &f" + vivos.size() + "&7.");
        }
        p.sendMessage(Component.text("Quedaste eliminado. Puedes mirar la partida.", NamedTextColor.GRAY));
        comprobarFin();
    }

    private void comprobarFin() {
        if (fase == Fase.FIN || fase == Fase.ESPERA) return;
        if (vivos.size() > 1) return;
        if (vivos.size() == 1 && ctx.jugadores().size() <= 1 && ctx.tipo() == com.lostworld.salas.api.TipoSala.PRACTICA) return;
        fase = Fase.FIN;
        Resultado res = new Resultado();
        Player gan = null;
        if (vivos.size() == 1) gan = Bukkit.getPlayer(vivos.iterator().next());
        if (gan != null) {
            res.ganadores.add(gan.getUniqueId());
            res.resumen = gan.getName() + " gana con " + kills.getOrDefault(gan.getUniqueId(), 0) + " kills";
            ctx.titulo("&6&lVICTORIA", "&f" + gan.getName());
        } else {
            res.resumen = "Sin ganador";
        }
        int mejor = -1;
        for (Map.Entry<UUID, Integer> e : kills.entrySet()) {
            res.puntos.put(e.getKey(), e.getValue());
            if (e.getValue() > mejor) { mejor = e.getValue(); res.mvp = e.getKey(); }
        }
        ctx.terminar(res);
    }

    @Override
    public Resultado alCortar(String motivo) {
        fase = Fase.FIN;
        Resultado res = new Resultado();
        res.resumen = "Partida cortada";
        for (UUID id : vivos) res.puntos.put(id, kills.getOrDefault(id, 0));
        return res;
    }

    @Override
    public void alLimpiar() {
        fase = Fase.FIN;
        for (BlockDisplay d : avion) d.remove();
        avion.clear();
        for (Suministro s : suministros) for (BlockDisplay d : s.partes) d.remove();
        suministros.clear();
        for (Map.Entry<Location, Material> e : restaurar.entrySet()) {
            e.getKey().getBlock().setType(e.getValue(), false);
        }
        restaurar.clear();
        for (Player p : ctx.todos()) {
            limpiarJugador(p);
            mostrarNombresDe(p);
            if (barra != null) p.hideBossBar(barra);
        }
        vivos.clear();
        enAvion.clear();
        aire.clear();
    }
}
