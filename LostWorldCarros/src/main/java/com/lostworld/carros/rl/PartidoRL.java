package com.lostworld.carros.rl;

import com.lostworld.carros.Balon;
import com.lostworld.carros.Carro;
import com.lostworld.carros.LostWorldCarros;
import com.lostworld.carros.Modelo;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Un partido de Rocket League: equipos, balon, marcador y reloj. */
public final class PartidoRL {

    public enum Estado { CUENTA, JUGANDO, GOL, FIN }

    private final LostWorldCarros plugin;
    private final RocketLeague rl;
    public final ArenaRL arena;
    public final String modo;          // "1v1", "2v2"...
    public final int porEquipo;

    private final Map<UUID, Equipo> equipos = new LinkedHashMap<>();
    private final Map<UUID, Carro> carros = new LinkedHashMap<>();
    private final Map<UUID, Guardado> guardados = new LinkedHashMap<>();
    private final EnumMap<Equipo, Integer> marcador = new EnumMap<>(Equipo.class);

    private Balon balon;
    private BossBar barra;
    public Estado estado = Estado.CUENTA;
    private int ticks;               // del estado actual
    private int restante;            // ticks de juego que quedan
    private boolean terminado;

    /** Lo que tenia el jugador antes del partido. */
    private static final class Guardado {
        Location donde;
        GameMode modo;
        ItemStack[] inventario;
        ItemStack[] armadura;
        boolean vuela, puedeVolar;
    }

    PartidoRL(LostWorldCarros plugin, RocketLeague rl, ArenaRL arena, String modo, int porEquipo,
              List<Player> azul, List<Player> naranja) {
        this.plugin = plugin;
        this.rl = rl;
        this.arena = arena;
        this.modo = modo;
        this.porEquipo = porEquipo;
        marcador.put(Equipo.AZUL, 0);
        marcador.put(Equipo.NARANJA, 0);
        this.restante = rl.minutos() * 60 * 20;
        for (Player p : azul) entrar(p, Equipo.AZUL);
        for (Player p : naranja) entrar(p, Equipo.NARANJA);
        barra = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
        for (Player p : jugadores()) p.showBossBar(barra);
        balon = plugin.crearBalon(arena.saque(plugin.balonAjuste().radio));
        saque(null);
    }

    /** Si el balon no existe o se perdio (chunk descargado, entidad borrada), crea uno nuevo en el centro. */
    private void asegurarBalon() {
        if (balon == null || !balon.valido()) {
            if (balon != null) plugin.quitarBalon(balon);
            balon = plugin.crearBalon(arena.saque(plugin.balonAjuste().radio));
        }
    }

    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private static Component comp(String s) {
        return LegacyComponentSerializer.legacySection().deserialize(c(s));
    }

    public boolean activo() { return !terminado; }

    public boolean tiene(Player p) { return equipos.containsKey(p.getUniqueId()); }

    public Equipo equipoDe(Player p) { return equipos.get(p.getUniqueId()); }

    public List<Player> jugadores() {
        List<Player> out = new ArrayList<>();
        for (UUID id : equipos.keySet()) {
            Player p = plugin.getServer().getPlayer(id);
            if (p != null && p.isOnline()) out.add(p);
        }
        return out;
    }

    private List<Player> deEquipo(Equipo e) {
        List<Player> out = new ArrayList<>();
        for (Player p : jugadores()) if (equipos.get(p.getUniqueId()) == e) out.add(p);
        return out;
    }

    // ------------------------------------------------------------- entrar/salir

    private void entrar(Player p, Equipo e) {
        Guardado g = new Guardado();
        g.donde = p.getLocation();
        g.modo = p.getGameMode();
        g.inventario = p.getInventory().getContents();
        g.armadura = p.getInventory().getArmorContents();
        g.vuela = p.isFlying();
        g.puedeVolar = p.getAllowFlight();
        guardados.put(p.getUniqueId(), g);
        equipos.put(p.getUniqueId(), e);
        p.getInventory().clear();
        p.setGameMode(GameMode.ADVENTURE);
        p.setAllowFlight(false);
        p.setHealth(Math.min(p.getHealth() + 20, p.getMaxHealth()));
        p.setFoodLevel(20);
        p.sendMessage(c("&6&lRocket League &7| &fEstas en el equipo " + e.color + e.nombre));
    }

    private void devolver(Player p) {
        Guardado g = guardados.remove(p.getUniqueId());
        p.hideBossBar(barra);
        Carro car = carros.remove(p.getUniqueId());
        if (car != null) car.quitar();
        if (g == null) return;
        p.getInventory().clear();
        p.getInventory().setContents(g.inventario);
        p.getInventory().setArmorContents(g.armadura);
        p.setGameMode(g.modo);
        p.setAllowFlight(g.puedeVolar);
        p.setFlying(g.vuela);
        Location lobby = rl.lobby();
        p.teleport(lobby != null ? lobby : g.donde);
    }

    /** El jugador se va (comando, desconexion o se salio del mundo). */
    public void salir(Player p, boolean aviso) {
        if (!equipos.containsKey(p.getUniqueId())) return;
        Equipo e = equipos.remove(p.getUniqueId());
        devolver(p);
        if (aviso) for (Player o : jugadores()) o.sendMessage(c("&7" + p.getName() + " abandono el partido."));
        if (deEquipo(e).isEmpty() && !terminado) terminar(e.otro(), true);
    }

    // ------------------------------------------------------------------ saques

    /** Pone todo para el saque. Si golAnterior no es null, sacan los que recibieron. */
    private void saque(Equipo golAnterior) {
        asegurarBalon();
        balon.poner(arena.saque(plugin.balonAjuste().radio));
        EnumMap<Equipo, Integer> n = new EnumMap<>(Equipo.class);
        n.put(Equipo.AZUL, 0);
        n.put(Equipo.NARANJA, 0);
        for (Player p : jugadores()) {
            Equipo e = equipos.get(p.getUniqueId());
            int i = n.get(e);
            n.put(e, i + 1);
            Location donde = arena.salida(e, i);
            Carro car = carros.get(p.getUniqueId());
            if (car == null || car.raiz() == null || !car.raiz().isValid()) {
                if (car != null) car.quitar();
                car = crearCarro(p, donde);
                carros.put(p.getUniqueId(), car);
            } else {
                car.poner(donde);
            }
            if (car != null) {
                if (p.getWorld() != donde.getWorld() || p.getLocation().distanceSquared(donde) > 16) p.teleport(donde);
                car.subir(p);
            }
        }
        estado = Estado.CUENTA;
        ticks = 0;
    }

    private Carro crearCarro(Player p, Location donde) {
        Datos.Perfil pf = rl.datos().de(p);
        Modelo m = rl.modeloDe(pf);
        if (m == null) m = plugin.modelos().values().stream().findFirst().orElse(null);
        if (m == null) return null;
        return plugin.crear(m, Carro.Modo.SERVIDOR, donde);
    }

    // -------------------------------------------------------------------- tick

    void tick() {
        if (terminado) return;
        ticks++;
        if (jugadores().isEmpty()) { terminar(null, true); return; }

        switch (estado) {
            case CUENTA -> {
                int falta = 3 - (ticks / 20);
                if (ticks % 20 == 1 && falta > 0) {
                    for (Player p : jugadores()) {
                        p.showTitle(Title.title(comp("&e&l" + falta), Component.empty(),
                                Title.Times.times(Duration.ZERO, Duration.ofMillis(600), Duration.ofMillis(200))));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.2f);
                    }
                }
                if (ticks >= 60) {
                    estado = Estado.JUGANDO;
                    ticks = 0;
                    for (Player p : jugadores()) {
                        p.showTitle(Title.title(comp("&a&l¡YA!"), Component.empty(),
                                Title.Times.times(Duration.ZERO, Duration.ofMillis(500), Duration.ofMillis(200))));
                        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
                    }
                }
            }
            case JUGANDO -> {
                asegurarBalon();
                restante--;
                Equipo quien = balon != null ? arena.gol(balon.centro()) : null;
                if (quien != null) gol(quien);
                else if (restante <= 0) finDelTiempo();
                else vigilar();
            }
            case GOL -> {
                if (ticks >= 60) saque(null);
            }
            default -> { }
        }
        if (ticks % 10 == 0 || estado == Estado.JUGANDO) barra();
    }

    /** Devuelve al que se salio de la arena y vuelve a subir al que se bajo del carro. */
    private void vigilar() {
        for (Player p : jugadores()) {
            Carro car = carros.get(p.getUniqueId());
            if (car == null) continue;
            if (car.raiz() == null || !car.raiz().isValid()) {
                Equipo e = equipos.get(p.getUniqueId());
                Carro nuevo = crearCarro(p, arena.salida(e, 0));
                carros.put(p.getUniqueId(), nuevo);
                if (nuevo != null) nuevo.subir(p);
                continue;
            }
            if (p.getVehicle() == null && ticks % 20 == 0) car.subir(p);
            if (arena.fuera(car.posicion())) car.poner(arena.salida(equipos.get(p.getUniqueId()), 0));
            if (arena.fuera(p.getLocation())) p.teleport(arena.centro());
        }
        if (balon != null && arena.fuera(balon.centro())) balon.poner(arena.saque(plugin.balonAjuste().radio));
    }

    private void gol(Equipo quien) {
        marcador.put(quien, marcador.get(quien) + 1);
        estado = Estado.GOL;
        ticks = 0;
        Player autor = null;
        double mejor = Double.MAX_VALUE;
        for (Player p : deEquipo(quien)) {
            Carro car = carros.get(p.getUniqueId());
            if (car == null) continue;
            double d = car.posicion().distanceSquared(balon.centro());
            if (d < mejor) { mejor = d; autor = p; }
        }
        if (autor != null) {
            Datos.Perfil pf = rl.datos().de(autor);
            pf.goles++;
            pf.monedas += rl.monedasGol();
            Efecto ef = rl.efecto(pf.efecto);
            if (ef != null && balon != null) ef.sonar(balon.centro().getWorld(), balon.centro());
        }
        String texto = quien.color + "&lGOL del " + quien.nombre;
        String sub = autor != null ? "&f" + autor.getName() + " &7(+" + rl.monedasGol() + " monedas)" : "&7";
        for (Player p : jugadores()) {
            p.showTitle(Title.title(comp(texto), comp(sub),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofSeconds(2), Duration.ofMillis(400))));
            p.playSound(p.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1.3f, 1f);
            p.sendMessage(c(texto + " &7| &9" + marcador.get(Equipo.AZUL) + " &7- &6" + marcador.get(Equipo.NARANJA)));
        }
        if (rl.golesParaGanar() > 0 && marcador.get(quien) >= rl.golesParaGanar()) terminar(quien, false);
    }

    private void finDelTiempo() {
        int a = marcador.get(Equipo.AZUL), n = marcador.get(Equipo.NARANJA);
        terminar(a == n ? null : (a > n ? Equipo.AZUL : Equipo.NARANJA), false);
    }

    void terminar(Equipo ganador, boolean cortado) {
        if (terminado) return;
        terminado = true;
        estado = Estado.FIN;
        for (Player p : jugadores()) {
            Datos.Perfil pf = rl.datos().de(p);
            pf.partidos++;
            Equipo e = equipos.get(p.getUniqueId());
            int premio = rl.monedasPartido();
            if (ganador != null && e == ganador) {
                pf.victorias++;
                premio += rl.monedasVictoria();
            }
            pf.monedas += premio;
            String txt = ganador == null ? "&7Empate" : (e == ganador ? "&a&l¡GANARON!" : "&c&lPerdieron");
            p.showTitle(Title.title(comp(txt),
                    comp("&9" + marcador.get(Equipo.AZUL) + " &7- &6" + marcador.get(Equipo.NARANJA) + " &7| +" + premio + " monedas"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(500))));
            p.sendMessage(c("&6&lRocket League &7| " + txt + " &7(+" + premio + " monedas)"));
        }
        rl.datos().guardarTodo();
        for (Player p : new ArrayList<>(jugadores())) devolver(p);
        equipos.clear();
        for (Carro car : carros.values()) if (car != null) car.quitar();
        carros.clear();
        if (balon != null) plugin.quitarBalon(balon);
        balon = null;
        rl.terminado(this);
    }

    /** Lineas del scoreboard lateral (colores con &). */
    public List<String> lineas(Player p) {
        List<String> l = new ArrayList<>();
        int seg = Math.max(0, restante / 20);
        Equipo mio = equipos.get(p.getUniqueId());
        l.add("&fLobby: &aRocket League");
        l.add("&fModo: &eRocket League &7(" + modo + ")");
        l.add("&fEstado: " + switch (estado) {
            case CUENTA -> "&eCuenta atras";
            case JUGANDO -> "&cEn juego";
            case GOL -> "&6¡GOL!";
            case FIN -> "&dTerminado";
        });
        l.add("&fJugadores: &a" + equipos.size());
        l.add("");
        l.add("&9Azul &f" + marcador.get(Equipo.AZUL) + " &7- &f" + marcador.get(Equipo.NARANJA) + " &6Naranja");
        l.add("&fTiempo: &e" + String.format("%d:%02d", seg / 60, seg % 60));
        if (rl.golesParaGanar() > 0) l.add("&7Gana el primero a &f" + rl.golesParaGanar());
        l.add("&fTu equipo: " + (mio == null ? "&7mirando" : (mio == Equipo.AZUL ? "&9Azul" : "&6Naranja")));
        return l;
    }

    private void barra() {
        int seg = Math.max(0, restante / 20);
        String reloj = String.format("%d:%02d", seg / 60, seg % 60);
        String texto = "&9&l" + marcador.get(Equipo.AZUL) + " &7- &6&l" + marcador.get(Equipo.NARANJA)
                + " &8| &f" + reloj + " &8| &7" + modo;
        barra.name(comp(texto));
        float total = Math.max(1, rl.minutos() * 60f * 20f);
        barra.progress(Math.max(0f, Math.min(1f, restante / total)));
    }
}
