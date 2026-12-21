package com.lostworld.skywars;

import com.lostworld.salas.api.ContextoSala;
import com.lostworld.salas.api.MotivoSalida;
import com.lostworld.salas.api.Partida;
import com.lostworld.salas.api.Resultado;
import com.lostworld.salas.api.Rol;
import com.lostworld.salas.api.TipoSala;
import com.lostworld.salas.lobby.Items;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.WorldBorder;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Una partida de SkyWars: cada jugador sale en su isla dentro de una jaula de vidrio, se abren las jaulas,
 * se saquean los cofres, se construye hacia las demas islas y gana el ultimo en pie. Los cofres se rellenan
 * y el borde se cierra hacia el centro para la pelea final. Todo lo que se rompe o se pone se restaura al terminar.
 */
public final class PartidaSky implements Partida {

    private enum Fase { ESPERA, JUEGO, FIN }

    private static final String[] TABLAS = {"cofre_isla", "cofre_medio", "cofre_centro"};

    private final LostWorldSkywars plugin;
    private final ContextoSala ctx;
    private final Random r = new Random();

    private Fase fase = Fase.ESPERA;
    private final Set<UUID> vivos = new LinkedHashSet<>();
    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Map<UUID, Object[]> ultimoDano = new HashMap<>();     // victima -> {atacante UUID, ms}
    private final Map<UUID, Integer> spawnDe = new HashMap<>();
    private final List<Location> spawns = new ArrayList<>();
    private final List<Location> cofres = new ArrayList<>();
    private final List<String> tablas = new ArrayList<>();
    /** Bloque -> como estaba al empezar (lo que rompen, ponen o abren las jaulas). */
    private final Map<Location, BlockData> restaurar = new LinkedHashMap<>();

    private BossBar barra;
    private int ticks;
    private int segundos;
    private int recargas;
    private WorldBorder borde;
    private double cx, cz, tamInicial, tamActual;
    private Location centro;

    public PartidaSky(LostWorldSkywars plugin, ContextoSala ctx) {
        this.plugin = plugin;
        this.ctx = ctx;
    }

    // ------------------------------------------------------------------ preparacion

    @Override
    public void alPreparar() {
        spawns.clear();
        for (Location l : ctx.marcadores("spawn")) spawns.add(l);
        cofres.clear();
        tablas.clear();
        for (String t : TABLAS) for (Location l : ctx.marcadores(t)) {
            cofres.add(l);
            tablas.add(t);
        }
        centro = ctx.marcador("centro");
        cx = centro != null ? centro.getX() + 0.5 : ctx.origen().getX();
        cz = centro != null ? centro.getZ() + 0.5 : ctx.origen().getZ();
        double lejos = 20;
        for (Location s : spawns) lejos = Math.max(lejos, Math.max(Math.abs(s.getX() - cx), Math.abs(s.getZ() - cz)));
        tamInicial = (lejos + 16) * 2;
        llenarCofres(false);
    }

    /** Llena (o rellena) todos los cofres repartido en varios ticks para no trabar el server. */
    private void llenarCofres(boolean aviso) {
        int[] i = {0};
        ctx.tarea(() -> {
            for (int k = 0; k < 40 && i[0] < cofres.size(); k++, i[0]++) {
                Block b = cofres.get(i[0]).getBlock();
                if (b.getType() != Material.CHEST) continue;
                BlockState st = b.getState();
                if (st instanceof Chest c) Loot.llenar(c.getBlockInventory(), tablas.get(i[0]), r);
            }
        }, 1L, 1L);
        if (aviso) {
            ctx.mensaje("&e&lLos cofres se rellenaron! &7Busca de nuevo en las islas y el centro.");
            ctx.sonido(Sound.BLOCK_CHEST_OPEN, 0.7f, 0.8f);
        }
    }

    // ------------------------------------------------------------------ jugadores

    @Override
    public void alEntrar(Player p, Rol rol) {
        if (barra == null) barra = BossBar.bossBar(Component.text("SkyWars"), 1f, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
        p.showBossBar(barra);
        if (rol == Rol.ESPECTADOR) {
            p.setGameMode(GameMode.SPECTATOR);
            return;
        }
        p.setGameMode(GameMode.ADVENTURE);
        UUID id = p.getUniqueId();
        Integer idx = spawnDe.get(id);
        if (idx == null) {
            idx = libre();
            spawnDe.put(id, idx);
        }
        if (!spawns.isEmpty()) {
            Location s = spawns.get(idx % spawns.size());
            Location a = s.clone().add(0.5, 1, 0.5);
            a.setYaw(s.getYaw());
            a.setPitch(10f);
            p.teleport(a);
        }
        if (fase == Fase.JUEGO) p.setGameMode(GameMode.SPECTATOR);
        p.setWorldBorder(null);
    }

    private int libre() {
        Set<Integer> usados = new LinkedHashSet<>(spawnDe.values());
        List<Integer> libres = new ArrayList<>();
        for (int i = 0; i < spawns.size(); i++) if (!usados.contains(i)) libres.add(i);
        if (libres.isEmpty()) return r.nextInt(Math.max(1, spawns.size()));
        // reparte: el primero libre mas lejos de los ya usados
        int mejor = libres.get(0);
        double md = -1;
        for (int i : libres) {
            double d = 1e9;
            for (int u : usados) d = Math.min(d, spawns.get(i).distance(spawns.get(u)));
            if (usados.isEmpty()) d = r.nextInt(1000);
            if (d > md) { md = d; mejor = i; }
        }
        return mejor;
    }

    @Override
    public void alSalir(Player p, MotivoSalida motivo) {
        UUID id = p.getUniqueId();
        boolean estabaVivo = vivos.remove(id);
        spawnDe.remove(id);
        ultimoDano.remove(id);
        limpiarJugador(p);
        if (barra != null) p.hideBossBar(barra);
        if (estabaVivo && fase == Fase.JUEGO) {
            ctx.mensaje("&c" + p.getName() + " &7abandono la partida. Quedan &f" + vivos.size() + "&7.");
            comprobarFin();
        }
    }

    /**
     * Eliminado: mira la partida volando e invisible. No se usa SPECTATOR porque en ese modo el eliminado pueda
     * moverse libre; se va con /sala salir.
     */
    private void fantasma(Player p) {
        p.setGameMode(GameMode.ADVENTURE);
        p.setAllowFlight(true);
        p.setFlying(true);
        p.setInvulnerable(true);
        p.setCollidable(false);
        p.setCanPickupItems(false);
        p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false, false));
        Items.hotbarJuego(p, false);          // sin cama: se sale con /sala salir
    }

    private void limpiarJugador(Player p) {
        p.removePotionEffect(PotionEffectType.INVISIBILITY);
        p.setCollidable(true);
        p.setCanPickupItems(true);
        p.setInvulnerable(false);
        p.setAllowFlight(false);
        p.setFlying(false);
        p.setWorldBorder(null);
        var max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max != null) max.setBaseValue(20.0);
    }

    // ------------------------------------------------------------------ empezar

    @Override
    public void alEmpezar() {
        fase = Fase.JUEGO;
        ticks = 0;
        segundos = 0;
        recargas = 0;
        vivos.clear();
        for (Player p : ctx.jugadores()) vivos.add(p.getUniqueId());
        abrirJaulas();
        borde = Bukkit.createWorldBorder();
        borde.setCenter(cx, cz);
        borde.setSize(tamInicial);
        borde.setWarningDistance(4);
        tamActual = tamInicial;
        for (Player p : ctx.todos()) p.setWorldBorder(borde);
        for (Player p : ctx.jugadores()) {
            p.setGameMode(GameMode.SURVIVAL);
            p.setHealth(20.0);
            p.setFoodLevel(20);
            p.setSaturation(20f);
            p.setFallDistance(0);
        }
        ctx.titulo("&b&lSKYWARS", "&7Saquea, construye y sobrevive");
        ctx.mensaje("&7Las jaulas se abrieron. &fSaquea los cofres &7de tu isla y del centro. &cUltimo en pie gana.");
        ctx.sonido(Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.3f);
    }

    /** Quita el vidrio de todas las jaulas (guarda cada bloque para ponerlo de vuelta al terminar). */
    private void abrirJaulas() {
        for (Location s : spawns) {
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int y = 1; y <= 3; y++) {
                Block b = s.clone().add(x, y, z).getBlock();
                if (b.getType() != Material.GLASS) continue;
                guardar(b.getLocation(), b.getBlockData());
                b.setType(Material.AIR, false);
            }
        }
    }

    private void guardar(Location l, BlockData original) {
        restaurar.putIfAbsent(l.toBlockLocation(), original.clone());
    }

    // ------------------------------------------------------------------ tick

    @Override
    public void alTick() {
        if (fase != Fase.JUEGO) return;
        ticks++;
        if (ticks % 4 == 0) vacio();
        if (ticks % 20 == 0) {
            segundos++;
            tickSegundo();
        }
    }

    private void vacio() {
        double limite = ctx.origen().getY() + plugin.getConfig().getInt("vacio", -8);
        for (UUID id : new ArrayList<>(vivos)) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.getLocation().getY() < limite) eliminar(p, true);
        }
    }

    private void tickSegundo() {
        // rellenar cofres
        List<Integer> rec = plugin.getConfig().getIntegerList("recarga");
        if (recargas < rec.size() && segundos >= rec.get(recargas)) {
            recargas++;
            llenarCofres(true);
        }
        // borde
        boolean bordeOn = plugin.getConfig().getBoolean("borde.activo", true);
        int inicio = plugin.getConfig().getInt("borde.inicio", 360);
        int cierre = Math.max(10, plugin.getConfig().getInt("borde.cierre", 150));
        double fin = plugin.getConfig().getDouble("borde.final", 26);
        if (bordeOn && segundos == inicio) {
            ctx.mensaje("&c&lEl borde se cierra! &7Todos al centro para la pelea final.");
            ctx.sonido(Sound.ENTITY_WITHER_SPAWN, 0.5f, 1.4f);
        }
        if (bordeOn && segundos >= inicio) {
            double f = Math.min(1.0, (segundos - inicio) / (double) cierre);
            tamActual = tamInicial + (fin - tamInicial) * f;
            borde.setSize(tamActual, TimeUnit.SECONDS, 1);
        }
        double dano = plugin.getConfig().getDouble("borde.dano", 2);
        for (UUID id : new ArrayList<>(vivos)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            double d = Math.max(Math.abs(p.getX() - cx), Math.abs(p.getZ() - cz));
            if (d > tamActual / 2 + 1 && dano > 0 && bordeOn) {
                p.damage(dano);
                p.sendActionBar(Component.text("Estas fuera del borde!", NamedTextColor.RED));
            }
        }
        // limite de tiempo
        int max = ctx.ajuste("duracion", 900);
        if (segundos >= max && fase == Fase.JUEGO) {
            fase = Fase.FIN;
            Resultado res = new Resultado();
            res.resumen = "Se acabo el tiempo";
            for (UUID id : vivos) res.puntos.put(id, kills.getOrDefault(id, 0));
            ctx.titulo("&e&lSE ACABO EL TIEMPO", "&7Nadie gano");
            ctx.terminar(res);
            return;
        }
        // bossbar
        String texto;
        if (bordeOn && segundos >= inicio) texto = "Borde cerrando · Vivos: " + vivos.size();
        else {
            int sigue = recargas < rec.size() ? rec.get(recargas) - segundos : -1;
            texto = (sigue > 0 ? "Cofres se rellenan en " + fmt(sigue) + " · " : "") + "Vivos: " + vivos.size();
        }
        barra.name(Component.text(texto, NamedTextColor.AQUA));
        barra.progress(Math.max(0f, Math.min(1f, 1f - segundos / (float) Math.max(1, max))));
    }

    @Override
    public List<String> marcador(Player p) {
        List<String> l = new ArrayList<>();
        UUID id = p.getUniqueId();
        boolean vivo = vivos.contains(id);
        l.add("&fVivos: &a" + vivos.size() + "&7/&f" + ctx.jugadores().size());
        l.add("&fTus kills: &e" + kills.getOrDefault(id, 0));
        if (!vivo && fase == Fase.JUEGO) l.add("&c&lELIMINADO &7(espectando)");
        if (fase == Fase.JUEGO) {
            boolean bordeOn = plugin.getConfig().getBoolean("borde.activo", true);
            int inicio = plugin.getConfig().getInt("borde.inicio", 360);
            List<Integer> rec = plugin.getConfig().getIntegerList("recarga");
            l.add("");
            if (bordeOn) l.add("&fBorde: " + (segundos >= inicio ? "&c" + Math.round(tamActual) + " &7(cerrando)" : "&7cierra en &f" + fmt(inicio - segundos)));
            l.add("&fCofres: " + (recargas < rec.size() ? "&6se rellenan en &f" + fmt(Math.max(0, rec.get(recargas) - segundos)) : "&7sin mas recargas"));
            l.add("&fQueda: &b" + fmt(Math.max(0, ctx.ajuste("duracion", 900) - segundos)));
        }
        return l;
    }

    private static String fmt(int s) { return (s / 60) + ":" + String.format("%02d", s % 60); }

    // ------------------------------------------------------------------ eventos

    @Override
    public void alEvento(Event e) {
        if (e instanceof EntityDamageEvent d) danio(d);
        else if (e instanceof BlockBreakEvent b) romper(b);
        else if (e instanceof BlockPlaceEvent b) poner(b);
        else if (e instanceof FoodLevelChangeEvent f) hambre(f);
        else if (e instanceof PlayerInteractEvent i) tocar(i);
        else if (e instanceof PlayerInteractEntityEvent i) {
            if (!juega(i.getPlayer())) i.setCancelled(true);
        }
    }

    /** Los eliminados (y todos antes de empezar) no abren cofres ni tocan nada del mapa. */
    private void tocar(PlayerInteractEvent e) {
        if (!juega(e.getPlayer())) e.setCancelled(true);
    }

    private boolean juega(Player p) { return fase == Fase.JUEGO && vivos.contains(p.getUniqueId()); }

    private void romper(BlockBreakEvent e) {
        Player p = e.getPlayer();
        Block b = e.getBlock();
        if (!juega(p) || !ctx.dentro(b.getLocation())) return;
        if (b.getType() == Material.CHEST || b.getType() == Material.BARRIER) return;
        guardar(b.getLocation(), b.getBlockData());
        e.setCancelled(false);
    }

    private void poner(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        Block b = e.getBlock();
        if (!juega(p) || !ctx.dentro(b.getLocation())) return;
        // altura maxima: no se construye por encima del techo del mapa
        if (b.getY() > ctx.origen().getY() + 90) return;
        guardar(b.getLocation(), e.getBlockReplacedState().getBlockData());
        e.setCancelled(false);
    }

    private void hambre(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && juega(p)) e.setCancelled(false);
    }

    private void danio(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        UUID id = p.getUniqueId();
        if (fase != Fase.JUEGO || !vivos.contains(id)) {
            e.setCancelled(true);
            return;
        }
        if (e instanceof EntityDamageByEntityEvent d) {
            Player atacante = d.getDamager() instanceof Player a ? a
                    : d.getDamager() instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof Player a2 ? a2 : null;
            if (atacante != null && !atacante.getUniqueId().equals(id)) {
                if (!vivos.contains(atacante.getUniqueId())) {
                    e.setCancelled(true);
                    return;
                }
                ultimoDano.put(id, new Object[]{atacante.getUniqueId(), System.currentTimeMillis()});
            }
        }
        if (e.isCancelled()) return;
        double resta = p.getHealth() + p.getAbsorptionAmount() - e.getFinalDamage();
        if (resta <= 0) {
            e.setCancelled(true);
            eliminar(p, false);
        }
    }

    // ------------------------------------------------------------------ eliminar y ganar

    private void eliminar(Player p, boolean alVacio) {
        UUID id = p.getUniqueId();
        if (!vivos.remove(id)) return;
        Player asesino = null;
        Object[] u = ultimoDano.remove(id);
        if (u != null && System.currentTimeMillis() - (long) u[1] < 15000) asesino = Bukkit.getPlayer((UUID) u[0]);
        if (asesino != null && asesino.getUniqueId().equals(id)) asesino = null;

        Location donde = p.getLocation();
        if (!alVacio) soltarCosas(p, donde);
        else p.getInventory().clear();
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setHealth(20.0);
        fantasma(p);
        Location esp = ctx.marcador("espectadores");
        p.teleport(esp != null ? esp.clone().add(0.5, 0, 0.5) : (centro != null ? centro.clone().add(0, 25, 0) : donde.clone().add(0, 20, 0)));
        // sonido para todos cuando cae un jugador
        for (Player o : ctx.todos()) o.playSound(o.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.6f, 1.4f);
        p.playSound(p.getLocation(), Sound.ENTITY_WITHER_DEATH, 0.5f, 1.4f);
        String causa = alVacio ? " cayo al vacio" : " fue eliminado";
        if (asesino != null) {
            kills.merge(asesino.getUniqueId(), 1, Integer::sum);
            ctx.mensaje("&c" + p.getName() + " &7" + (alVacio ? "cayo al vacio por culpa de" : "fue eliminado por") + " &f" + asesino.getName() + "&7. Quedan &f" + vivos.size() + "&7.");
            asesino.sendActionBar(Component.text("Kills: " + kills.get(asesino.getUniqueId()), NamedTextColor.RED));
        } else {
            ctx.mensaje("&c" + p.getName() + " &7" + causa.trim() + ". Quedan &f" + vivos.size() + "&7.");
        }
        p.sendMessage(Component.text("Quedaste eliminado. Mira la partida volando o sal con /sala salir.", NamedTextColor.GRAY));
        comprobarFin();
    }

    /** Sus cosas caen donde murio (menos los items de la sala). */
    private void soltarCosas(Player p, Location l) {
        PlayerInventory inv = p.getInventory();
        for (ItemStack i : inv.getContents()) {
            if (i == null || i.getType().isAir() || Items.esNuestro(i)) continue;
            ctx.etiquetar(l.getWorld().dropItemNaturally(l, i));
        }
        for (ItemStack i : inv.getArmorContents()) {
            if (i == null || i.getType().isAir()) continue;
            ctx.etiquetar(l.getWorld().dropItemNaturally(l, i));
        }
        inv.clear();
    }

    private void comprobarFin() {
        if (fase != Fase.JUEGO) return;
        if (vivos.size() > 1) return;
        if (vivos.size() == 1 && ctx.jugadores().size() <= 1 && ctx.tipo() == TipoSala.PRACTICA) return;
        fase = Fase.FIN;
        Resultado res = new Resultado();
        Player gan = vivos.isEmpty() ? null : Bukkit.getPlayer(vivos.iterator().next());
        if (gan != null) {
            res.ganadores.add(gan.getUniqueId());
            res.resumen = gan.getName() + " gana con " + kills.getOrDefault(gan.getUniqueId(), 0) + " kills";
            ctx.titulo("&6&lVICTORIA", "&f" + gan.getName());
            gan.setAllowFlight(true);
            gan.setInvulnerable(true);
            fuegos(gan.getLocation());
        } else {
            res.resumen = "Sin ganador";
        }
        int mejor = -1;
        for (Map.Entry<UUID, Integer> k : kills.entrySet()) {
            res.puntos.put(k.getKey(), k.getValue());
            if (k.getValue() > mejor) { mejor = k.getValue(); res.mvp = k.getKey(); }
        }
        ctx.terminar(res);
    }

    private void fuegos(Location l) {
        for (int i = 0; i < 3; i++) {
            Firework f = (Firework) l.getWorld().spawnEntity(l.clone().add(r.nextInt(5) - 2, 1, r.nextInt(5) - 2), EntityType.FIREWORK_ROCKET);
            FireworkMeta m = f.getFireworkMeta();
            m.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE).withColor(Color.AQUA, Color.WHITE).withFade(Color.YELLOW).build());
            m.setPower(1);
            f.setFireworkMeta(m);
            ctx.etiquetar(f);
        }
    }

    // ------------------------------------------------------------------ cortar y limpiar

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
        // todo lo roto, puesto o abierto vuelve a como estaba (las jaulas tambien)
        for (Map.Entry<Location, BlockData> e : restaurar.entrySet()) {
            Block b = e.getKey().getBlock();
            b.setBlockData(e.getValue(), false);
        }
        restaurar.clear();
        for (Player p : ctx.todos()) {
            limpiarJugador(p);
            if (barra != null) p.hideBossBar(barra);
        }
        vivos.clear();
        spawnDe.clear();
    }
}
