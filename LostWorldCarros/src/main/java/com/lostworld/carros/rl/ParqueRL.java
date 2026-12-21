package com.lostworld.carros.rl;

import com.lostworld.carros.Balon;
import com.lostworld.carros.Carro;
import com.lostworld.carros.LostWorldCarros;
import com.lostworld.carros.Modelo;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Parque libre: un estadio grande siempre abierto. Entras y sales cuando quieras, sin cola ni reloj;
 * los equipos se reparten solos y el balon vuelve al centro despues de cada gol.
 */
public final class ParqueRL {

    private final LostWorldCarros plugin;
    private final RocketLeague rl;
    private final Map<UUID, Equipo> equipos = new LinkedHashMap<>();
    private final Map<UUID, Carro> carros = new LinkedHashMap<>();
    private final Map<UUID, Guardado> guardados = new LinkedHashMap<>();
    private final EnumMap<Equipo, Integer> marcador = new EnumMap<>(Equipo.class);
    private Balon balon;
    private int pausaGol;     // ticks hasta sacar de nuevo despues de un gol
    private int ticks;

    private static final class Guardado {
        Location donde;
        GameMode modo;
        ItemStack[] inventario;
        ItemStack[] armadura;
        boolean vuela, puedeVolar;
    }

    ParqueRL(LostWorldCarros plugin, RocketLeague rl) {
        this.plugin = plugin;
        this.rl = rl;
        marcador.put(Equipo.AZUL, 0);
        marcador.put(Equipo.NARANJA, 0);
    }

    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private static Component comp(String s) { return LegacyComponentSerializer.legacySection().deserialize(c(s)); }

    private ArenaRL arena() { return rl.arenas().get("parque"); }

    public boolean disponible() {
        ArenaRL a = arena();
        return a != null && a.lista();
    }

    public int jugadores() { return equipos.size(); }

    public boolean tiene(Player p) { return equipos.containsKey(p.getUniqueId()); }

    private List<Player> lista() {
        List<Player> out = new ArrayList<>();
        for (UUID id : equipos.keySet()) {
            Player p = plugin.getServer().getPlayer(id);
            if (p != null && p.isOnline()) out.add(p);
        }
        return out;
    }

    public void entrar(Player p) {
        ArenaRL a = arena();
        if (a == null || !a.lista()) { p.sendMessage(c("&cEl parque libre todavia se esta construyendo, intenta en un momento.")); return; }
        if (tiene(p)) { p.sendMessage(c("&eYa estas en el parque libre. &7Salir: &f/rl salir")); return; }
        Guardado g = new Guardado();
        g.donde = p.getLocation();
        g.modo = p.getGameMode();
        g.inventario = p.getInventory().getContents();
        g.armadura = p.getInventory().getArmorContents();
        g.vuela = p.isFlying();
        g.puedeVolar = p.getAllowFlight();
        guardados.put(p.getUniqueId(), g);
        int az = 0, na = 0;
        for (Equipo e : equipos.values()) if (e == Equipo.AZUL) az++; else na++;
        Equipo eq = az <= na ? Equipo.AZUL : Equipo.NARANJA;
        int indice = eq == Equipo.AZUL ? az : na;
        equipos.put(p.getUniqueId(), eq);
        p.getInventory().clear();
        p.setGameMode(GameMode.ADVENTURE);
        p.setAllowFlight(false);
        p.setFoodLevel(20);
        if (balon == null) balon = plugin.crearBalon(a.saque(plugin.balonAjuste().radio));
        Location donde = a.salida(eq, indice);
        p.teleport(donde);
        Carro car = crearCarro(p, donde);
        carros.put(p.getUniqueId(), car);
        if (car != null) car.subir(p);
        p.sendMessage(c("&6&lParque libre &7| &fEstas en el equipo " + eq.color + eq.nombre + " &7(sin reloj, salir: &f/rl salir&7)"));
        for (Player o : lista()) if (o != p) o.sendMessage(c("&7" + p.getName() + " entro al parque (" + eq.color + eq.nombre + "&7)."));
    }

    private Carro crearCarro(Player p, Location donde) {
        Datos.Perfil pf = rl.datos().de(p);
        Modelo m = plugin.modelos().get(pf.carro);
        if (m == null) m = plugin.modelos().values().stream().findFirst().orElse(null);
        if (m == null) return null;
        return plugin.crear(m, Carro.Modo.SERVIDOR, donde);
    }

    /** Sale del parque. Si llevar es false no lo teletransporta (ya se fue de mundo por su cuenta). */
    public void salir(Player p, boolean llevar) {
        if (equipos.remove(p.getUniqueId()) == null) return;
        Carro car = carros.remove(p.getUniqueId());
        if (car != null) car.quitar();
        Guardado g = guardados.remove(p.getUniqueId());
        if (g != null) {
            p.getInventory().clear();
            p.getInventory().setContents(g.inventario);
            p.getInventory().setArmorContents(g.armadura);
            p.setGameMode(g.modo);
            p.setAllowFlight(g.puedeVolar);
            p.setFlying(g.vuela);
            if (llevar) {
                Location lobby = rl.lobby();
                p.teleport(lobby != null ? lobby : g.donde);
            }
        }
        if (equipos.isEmpty()) vaciar();
    }

    private void vaciar() {
        if (balon != null) plugin.quitarBalon(balon);
        balon = null;
        marcador.put(Equipo.AZUL, 0);
        marcador.put(Equipo.NARANJA, 0);
        pausaGol = 0;
    }

    void cerrar() {
        for (Player p : lista()) salir(p, true);
        equipos.clear();
        vaciar();
    }

    void tick() {
        if (equipos.isEmpty()) return;
        ArenaRL a = arena();
        if (a == null) { cerrar(); return; }
        ticks++;
        for (Player p : lista()) {
            if (p.getWorld() != a.world()) { salir(p, false); continue; }   // se fue por su cuenta
            Carro car = carros.get(p.getUniqueId());
            Equipo e = equipos.get(p.getUniqueId());
            if (car == null || car.raiz() == null || !car.raiz().isValid()) {
                Carro nuevo = crearCarro(p, a.salida(e, 0));
                carros.put(p.getUniqueId(), nuevo);
                if (nuevo != null) nuevo.subir(p);
                continue;
            }
            if (p.getVehicle() == null && ticks % 20 == 0) car.subir(p);
            if (a.fuera(car.posicion())) car.poner(a.salida(e, 0));
            if (a.fuera(p.getLocation())) p.teleport(a.centro());
        }
        if (equipos.isEmpty() || balon == null) return;
        if (pausaGol > 0) {
            if (--pausaGol == 0) balon.poner(a.saque(plugin.balonAjuste().radio));
        } else {
            Equipo quien = a.gol(balon.centro());
            if (quien != null) gol(quien);
            else if (a.fuera(balon.centro())) balon.poner(a.saque(plugin.balonAjuste().radio));
        }
        if (ticks % 20 == 0) {
            String txt = "&6Parque libre &8| &9&l" + marcador.get(Equipo.AZUL) + " &7- &6&l" + marcador.get(Equipo.NARANJA)
                    + " &8| &f" + equipos.size() + " jugando";
            for (Player p : lista()) p.sendActionBar(comp(txt));
        }
    }

    private void gol(Equipo quien) {
        marcador.put(quien, marcador.get(quien) + 1);
        pausaGol = 80;
        Player autor = null;
        double mejor = Double.MAX_VALUE;
        for (Player p : lista()) {
            if (equipos.get(p.getUniqueId()) != quien) continue;
            Carro car = carros.get(p.getUniqueId());
            if (car == null) continue;
            double d = car.posicion().distanceSquared(balon.centro());
            if (d < mejor) { mejor = d; autor = p; }
        }
        int monedas = rl.monedasParque();
        if (autor != null) {
            Datos.Perfil pf = rl.datos().de(autor);
            pf.goles++;
            pf.monedas += monedas;
            Efecto ef = rl.efecto(pf.efecto);
            if (ef != null) ef.sonar(balon.centro().getWorld(), balon.centro());
        }
        String texto = quien.color + "&lGOL del " + quien.nombre + (autor != null ? " &7- &f" + autor.getName() : "");
        for (Player p : lista()) {
            p.sendMessage(c(texto + " &7| &9" + marcador.get(Equipo.AZUL) + " &7- &6" + marcador.get(Equipo.NARANJA)));
            p.playSound(p.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1.2f, 1f);
        }
    }
}
