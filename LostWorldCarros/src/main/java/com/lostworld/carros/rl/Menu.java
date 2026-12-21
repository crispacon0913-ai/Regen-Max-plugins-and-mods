package com.lostworld.carros.rl;

import com.lostworld.carros.LostWorldCarros;
import com.lostworld.carros.Modelo;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Los menus de chest: jugar, tienda de carros, mis carros y efectos. */
public final class Menu implements Listener {

    /** Marca un inventario como menu nuestro. */
    public static final class Caja implements InventoryHolder {
        final String tipo;
        final int pagina;
        final List<String> ids = new ArrayList<>();
        Inventory inv;

        Caja(String tipo, int pagina) { this.tipo = tipo; this.pagina = pagina; }

        @Override
        public Inventory getInventory() { return inv; }
    }

    private final LostWorldCarros plugin;
    private final RocketLeague rl;

    Menu(LostWorldCarros plugin, RocketLeague rl) {
        this.plugin = plugin;
        this.rl = rl;
    }

    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private static Component comp(String s) { return LegacyComponentSerializer.legacySection().deserialize(c(s)); }

    private static ItemStack item(Material m, String nombre, String... lore) {
        ItemStack it = new ItemStack(m == null ? Material.STONE : m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.displayName(comp(nombre).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            List<Component> l = new ArrayList<>();
            for (String s : lore) l.add(comp(s).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            if (!l.isEmpty()) meta.lore(l);
            it.setItemMeta(meta);
        }
        return it;
    }

    private static Material material(String nombre, Material def) {
        Material m = Material.matchMaterial(nombre == null ? "" : nombre.toUpperCase(Locale.ROOT));
        return m == null ? def : m;
    }

    /** Icono de un carro: el primer bloque de su modelo. */
    private static Material icono(Modelo m) {
        for (Modelo.Pieza pz : m.piezas) if (!pz.esItem && pz.bloque != null) return pz.bloque;
        return Material.MINECART;
    }

    private Inventory abrir(Player p, Caja caja, int filas, String titulo) {
        Inventory inv = Bukkit.createInventory(caja, filas * 9, comp(titulo));
        caja.inv = inv;
        p.openInventory(inv);
        return inv;
    }

    // ------------------------------------------------------------------ menus

    public void principal(Player p) {
        Datos.Perfil pf = rl.datos().de(p);
        Caja caja = new Caja("principal", 0);
        Inventory inv = abrir(p, caja, 5, "&8Rocket League");
        boolean enPartido = rl.partidoDe(p) != null;
        Material[] iconos = {Material.WOODEN_SWORD, Material.IRON_SWORD, Material.DIAMOND_SWORD, Material.NETHERITE_SWORD, Material.TRIDENT};
        for (int i = 0; i < RocketLeague.MODOS.size(); i++) {
            String modo = RocketLeague.MODOS.get(i);
            int n = RocketLeague.tamano(modo);
            inv.setItem(11 + i, item(iconos[i], "&e&l" + n + " vs " + n, "&7Partido en un estadio grande.",
                    "&7En cola: &f" + rl.enCola(modo) + "/" + (n * 2), "", "&aClic para entrar"));
        }
        ParqueRL pq = rl.parque();
        inv.setItem(22, item(Material.FIREWORK_ROCKET, "&6&lParque libre", "&7Estadio grande siempre abierto:",
                "&7entra y sal cuando quieras, sin cola ni reloj.", "&7Jugando ahora: &f" + pq.jugadores(), "",
                pq.disponible() ? "&aClic para entrar" : "&cSe esta construyendo..."));
        inv.setItem(4, item(Material.CLOCK, "&7Partidos en juego: &f" + rl.partidosActivos(),
                "&7Estadios: &f" + rl.estadiosTotales()));
        inv.setItem(29, item(Material.EMERALD, "&a&lTienda de carros", "&7Compra carros con monedas."));
        inv.setItem(31, item(Material.MINECART, "&b&lMis carros", "&7Elige con cual juegas.",
                "&7Ahora: &f" + nombreCarro(pf.carro)));
        inv.setItem(33, item(Material.FIREWORK_STAR, "&d&lEfectos de gol", "&7Lo que explota cuando anotas.",
                "&7Ahora: &f" + nombreEfecto(pf.efecto)));
        inv.setItem(35, item(Material.LIGHT_BLUE_DYE, "&9&lPinturas", "&7Colores para tu carro.",
                "&7Carro: &f" + nombreCarro(pf.carro), "&7Pintura: &f" + nombrePintura(pf)));
        inv.setItem(40, item(Material.GOLD_INGOT, "&6&lTus monedas: &f" + pf.monedas,
                "&7Partidos: &f" + pf.partidos, "&7Victorias: &f" + pf.victorias, "&7Goles: &f" + pf.goles));
        if (enPartido || rl.estaEnCola(p) || rl.parque().tiene(p))
            inv.setItem(44, item(Material.BARRIER, "&c&lSalir", "&7Sales de la cola o del partido."));
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
    }

    public void tiendaCarros(Player p, int pagina) {
        Datos.Perfil pf = rl.datos().de(p);
        List<String> ids = new ArrayList<>(plugin.modelos().keySet());
        Caja caja = new Caja("tienda", pagina);
        Inventory inv = abrir(p, caja, 6, "&8Tienda de carros &7(" + pf.monedas + " monedas)");
        llenarCarros(inv, caja, ids, pagina, pf, true);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
    }

    public void misCarros(Player p) {
        Datos.Perfil pf = rl.datos().de(p);
        List<String> ids = new ArrayList<>();
        for (String id : plugin.modelos().keySet()) if (pf.carros.contains(id)) ids.add(id);
        Caja caja = new Caja("mis", 0);
        Inventory inv = abrir(p, caja, 6, "&8Mis carros");
        llenarCarros(inv, caja, ids, 0, pf, false);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
    }

    private void llenarCarros(Inventory inv, Caja caja, List<String> ids, int pagina, Datos.Perfil pf, boolean tienda) {
        int porPagina = 45;
        int desde = pagina * porPagina;
        for (int i = 0; i < porPagina && desde + i < ids.size(); i++) {
            String id = ids.get(desde + i);
            Modelo m = plugin.modelos().get(id);
            if (m == null) continue;
            int precio = rl.precio(id);
            boolean tiene = pf.carros.contains(id);
            boolean puesto = id.equals(pf.carro);
            List<String> lore = new ArrayList<>();
            lore.add("&7Tamano: &f" + (int) m.largo + " x " + (int) m.ancho + " x " + (int) m.alto);
            lore.add("");
            if (tiene) {
                Pintura pt = rl.pinturas().get(pf.pintado.getOrDefault(id, ""));
                lore.add("&7Pintura: &f" + (pt == null ? "Original" : pt.nombre));
            }
            if (puesto) lore.add("&a&lEQUIPADO");
            else if (tiene) lore.add("&aClic para equiparlo");
            else if (precio == 0) lore.add("&aGratis: clic para quedartelo");
            else lore.add((pf.monedas >= precio ? "&a" : "&c") + "Precio: " + precio + " monedas");
            ItemStack it = item(tiene ? icono(m) : Material.GRAY_DYE,
                    (puesto ? "&a" : tiene ? "&e" : "&f") + m.nombreBonito, lore.toArray(new String[0]));
            inv.setItem(i, it);
            while (caja.ids.size() <= i) caja.ids.add("");
            caja.ids.set(i, id);
        }
        inv.setItem(49, item(Material.ARROW, "&eVolver"));
        if (tienda && ids.size() > (pagina + 1) * porPagina) inv.setItem(53, item(Material.SPECTRAL_ARROW, "&eSiguiente pagina"));
        if (tienda && pagina > 0) inv.setItem(45, item(Material.SPECTRAL_ARROW, "&ePagina anterior"));
    }

    public void tiendaEfectos(Player p) {
        Datos.Perfil pf = rl.datos().de(p);
        Caja caja = new Caja("efectos", 0);
        Inventory inv = abrir(p, caja, 6, "&8Efectos de gol &7(" + pf.monedas + " monedas)");
        int i = 0;
        for (Efecto e : rl.efectos().values()) {
            boolean tiene = pf.efectos.contains(e.id);
            boolean puesto = e.id.equals(pf.efecto);
            List<String> lore = new ArrayList<>();
            lore.add("&7Explota en el balon cuando anotas.");
            lore.add("");
            if (puesto) lore.add("&a&lEQUIPADO");
            else if (tiene) lore.add("&aClic para equiparlo");
            else lore.add((pf.monedas >= e.precio ? "&a" : "&c") + "Precio: " + e.precio + " monedas");
            inv.setItem(i, item(tiene ? material(e.icono, Material.FIREWORK_STAR) : Material.GRAY_DYE,
                    (puesto ? "&a" : tiene ? "&e" : "&f") + e.nombre, lore.toArray(new String[0])));
            while (caja.ids.size() <= i) caja.ids.add("");
            caja.ids.set(i, e.id);
            i++;
            if (i >= 45) break;
        }
        inv.setItem(49, item(Material.ARROW, "&eVolver"));
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
    }

    /** Pinturas del carro equipado: la original (gratis) y las que se compran con monedas. */
    public void tiendaPinturas(Player p) {
        Datos.Perfil pf = rl.datos().de(p);
        Modelo m = plugin.modelos().get(pf.carro);
        if (m == null) { p.sendMessage(c("&cPrimero equipa un carro.")); return; }
        Caja caja = new Caja("pinturas", 0);
        Inventory inv = abrir(p, caja, 6, "&8Pinturas: " + m.nombreBonito + " &7(" + pf.monedas + ")");
        String puesta = pf.pintado.getOrDefault(m.nombre, "");
        inv.setItem(0, item(icono(m), (puesta.isEmpty() ? "&a" : "&e") + "Original",
                "&7El diseno de siempre (gratis).", "", puesta.isEmpty() ? "&a&lEQUIPADA" : "&aClic para ponerla"));
        caja.ids.add("");
        int i = 1;
        for (Pintura pt : rl.pinturas().values()) {
            if (i >= 45) break;
            boolean tiene = pf.pinturas.contains(Pintura.clave(m.nombre, pt.id));
            boolean puestaAhora = pt.id.equals(puesta);
            List<String> lore = new ArrayList<>();
            lore.add("&7Pintura para el " + m.nombreBonito + ".");
            lore.add("");
            if (puestaAhora) lore.add("&a&lEQUIPADA");
            else if (tiene) lore.add("&aClic para ponerla");
            else lore.add((pf.monedas >= pt.precio ? "&a" : "&c") + "Precio: " + pt.precio + " monedas");
            inv.setItem(i, item(tiene ? pt.icono : Material.GRAY_DYE,
                    (puestaAhora ? "&a" : tiene ? "&e" : "&f") + pt.nombre, lore.toArray(new String[0])));
            caja.ids.add(pt.id);
            i++;
        }
        inv.setItem(49, item(Material.ARROW, "&eVolver"));
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
    }

    private String nombrePintura(Datos.Perfil pf) {
        Pintura pt = rl.pinturas().get(pf.pintado.getOrDefault(pf.carro, ""));
        return pt == null ? "Original" : pt.nombre;
    }

    private String nombreCarro(String id) {
        Modelo m = plugin.modelos().get(id);
        return m == null ? "ninguno" : m.nombreBonito;
    }

    private String nombreEfecto(String id) {
        Efecto e = rl.efecto(id);
        return e == null ? "ninguno" : e.nombre;
    }

    // ------------------------------------------------------------------ clics

    @EventHandler
    public void alHacerClic(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Caja caja)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= e.getInventory().getSize()) return;
        Datos.Perfil pf = rl.datos().de(p);
        switch (caja.tipo) {
            case "principal" -> {
                switch (slot) {
                    case 11, 12, 13, 14, 15 -> { p.closeInventory(); rl.entrarCola(p, RocketLeague.MODOS.get(slot - 11)); }
                    case 22 -> { p.closeInventory(); rl.parque().entrar(p); }
                    case 29 -> tiendaCarros(p, 0);
                    case 31 -> misCarros(p);
                    case 33 -> tiendaEfectos(p);
                    case 35 -> tiendaPinturas(p);
                    case 44 -> {
                        p.closeInventory();
                        PartidoRL m = rl.partidoDe(p);
                        if (m != null) m.salir(p, true);
                        else if (rl.parque().tiene(p)) rl.parque().salir(p, true);
                        else rl.salirCola(p, true);
                    }
                    default -> { }
                }
            }
            case "tienda", "mis" -> {
                if (slot == 49) { principal(p); return; }
                if (slot == 53) { tiendaCarros(p, caja.pagina + 1); return; }
                if (slot == 45) { tiendaCarros(p, Math.max(0, caja.pagina - 1)); return; }
                if (slot >= caja.ids.size()) return;
                String id = caja.ids.get(slot);
                if (id == null || id.isEmpty()) return;
                if (pf.carros.contains(id)) {
                    pf.carro = id;
                    rl.datos().guardarTodo();
                    p.sendMessage(c("&aAhora juegas con &f" + nombreCarro(id) + "&a."));
                    p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.6f);
                } else {
                    int precio = rl.precio(id);
                    if (pf.monedas < precio) {
                        p.sendMessage(c("&cTe faltan &f" + (precio - pf.monedas) + " &cmonedas."));
                        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                        return;
                    }
                    pf.monedas -= precio;
                    pf.carros.add(id);
                    pf.carro = id;
                    rl.datos().guardarTodo();
                    p.sendMessage(c("&aCompraste &f" + nombreCarro(id) + " &apor &f" + precio + " &amonedas."));
                    p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                }
                if (caja.tipo.equals("tienda")) tiendaCarros(p, caja.pagina);
                else misCarros(p);
            }
            case "pinturas" -> {
                if (slot == 49) { principal(p); return; }
                if (slot >= caja.ids.size()) return;
                Modelo m = plugin.modelos().get(pf.carro);
                if (m == null) return;
                String id = caja.ids.get(slot);
                if (id.isEmpty()) {
                    pf.pintado.remove(m.nombre);
                    p.sendMessage(c("&aTu &f" + m.nombreBonito + " &avuelve a su diseno original."));
                } else {
                    Pintura pt = rl.pinturas().get(id);
                    if (pt == null) return;
                    String clave = Pintura.clave(m.nombre, id);
                    if (!pf.pinturas.contains(clave)) {
                        if (pf.monedas < pt.precio) {
                            p.sendMessage(c("&cTe faltan &f" + (pt.precio - pf.monedas) + " &cmonedas."));
                            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                            return;
                        }
                        pf.monedas -= pt.precio;
                        pf.pinturas.add(clave);
                        p.sendMessage(c("&aCompraste la pintura &f" + pt.nombre + " &apara el &f" + m.nombreBonito + "&a."));
                    } else {
                        p.sendMessage(c("&aPintura puesta: &f" + pt.nombre));
                    }
                    pf.pintado.put(m.nombre, id);
                }
                rl.datos().guardarTodo();
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
                tiendaPinturas(p);
            }
            case "efectos" -> {
                if (slot == 49) { principal(p); return; }
                if (slot >= caja.ids.size()) return;
                String id = caja.ids.get(slot);
                if (id == null || id.isEmpty()) return;
                Efecto ef = rl.efecto(id);
                if (ef == null) return;
                if (pf.efectos.contains(id)) {
                    pf.efecto = id;
                    rl.datos().guardarTodo();
                    p.sendMessage(c("&aEfecto de gol: &f" + ef.nombre));
                    ef.sonar(p.getWorld(), p.getLocation().add(0, 1, 0));
                } else if (pf.monedas >= ef.precio) {
                    pf.monedas -= ef.precio;
                    pf.efectos.add(id);
                    pf.efecto = id;
                    rl.datos().guardarTodo();
                    p.sendMessage(c("&aCompraste el efecto &f" + ef.nombre + "&a."));
                    ef.sonar(p.getWorld(), p.getLocation().add(0, 1, 0));
                } else {
                    p.sendMessage(c("&cTe faltan &f" + (ef.precio - pf.monedas) + " &cmonedas."));
                    p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                    return;
                }
                tiendaEfectos(p);
            }
            default -> { }
        }
    }
}
