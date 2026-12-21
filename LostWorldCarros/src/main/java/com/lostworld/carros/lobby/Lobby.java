package com.lostworld.carros.lobby;

import com.lostworld.carros.LostWorldCarros;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * El lobby de la red: los puestos donde el jugador elige modalidad.
 * Cada puesto tiene un holograma y se abre con clic derecho; tambien esta la brujula del menu.
 */
public final class Lobby implements TabExecutor, Listener {

    public static final String TAG = "lwcarros_lobby";

    /** Marca los menus del lobby. */
    public static final class Caja implements InventoryHolder {
        final String puesto;    // "" = menu principal
        final List<String> acciones = new ArrayList<>();
        Inventory inv;

        Caja(String puesto) { this.puesto = puesto; }

        @Override
        public Inventory getInventory() { return inv; }
    }

    private final LostWorldCarros plugin;
    private final Map<String, Puesto> puestos = new LinkedHashMap<>();
    private String mundo = "";
    private double sx, sy, sz;
    private float syaw;
    private boolean darBrujula = true;
    private int ranuraBrujula = 8;

    public Lobby(LostWorldCarros plugin) {
        this.plugin = plugin;
        cargar();
    }

    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private static Component comp(String s) {
        return LegacyComponentSerializer.legacySection().deserialize(c(s)).decoration(TextDecoration.ITALIC, false);
    }

    // ------------------------------------------------------------------ config

    public void cargar() {
        puestos.clear();
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("lobby");
        if (s != null) {
            mundo = s.getString("mundo", "");
            sx = s.getDouble("x");
            sy = s.getDouble("y");
            sz = s.getDouble("z");
            syaw = (float) s.getDouble("yaw");
            darBrujula = s.getBoolean("brujula", true);
            ranuraBrujula = s.getInt("ranura-brujula", 8);
            ConfigurationSection ps = s.getConfigurationSection("puestos");
            if (ps != null) for (String k : ps.getKeys(false)) {
                ConfigurationSection one = ps.getConfigurationSection(k);
                if (one != null) puestos.put(k.toLowerCase(Locale.ROOT), Puesto.leer(k.toLowerCase(Locale.ROOT), one));
            }
        }
        if (puestos.isEmpty()) porDefecto();
        dibujar();
    }

    public void guardar() {
        plugin.getConfig().set("lobby.mundo", mundo);
        plugin.getConfig().set("lobby.x", sx);
        plugin.getConfig().set("lobby.y", sy);
        plugin.getConfig().set("lobby.z", sz);
        plugin.getConfig().set("lobby.yaw", syaw);
        plugin.getConfig().set("lobby.brujula", darBrujula);
        plugin.getConfig().set("lobby.ranura-brujula", ranuraBrujula);
        plugin.getConfig().set("lobby.puestos", null);
        for (Puesto p : puestos.values())
            p.guardar(plugin.getConfig().createSection("lobby.puestos." + p.id));
        plugin.saveConfig();
    }

    /** Los puestos que trae de fabrica, sin ubicacion todavia. */
    private void porDefecto() {
        Puesto futbol = new Puesto("futbol", "&a&lFutbol");
        futbol.descripcion = "&7Partidos y campeonatos de clubes";
        futbol.icono = "SLIME_BALL";
        futbol.opciones.addAll(List.of(
                op("&a1 vs 1", "&7Uno contra uno", "SLIME_BALL", "jugar 1v1"),
                op("&a2 vs 2", "&7Dos contra dos", "SLIME_BALL", "jugar 2v2"),
                op("&a3 vs 3", "&7Tres contra tres", "SLIME_BALL", "jugar 3v3"),
                op("&a4 vs 4", "&7Cuatro contra cuatro", "SLIME_BALL", "jugar 4v4"),
                op("&a5 vs 5", "&7Cinco contra cinco", "SLIME_BALL", "jugar 5v5"),
                op("&6Ranked 3 vs 3", "&7Solo con tu club", "GOLD_INGOT", "jugar ranked 3v3"),
                op("&bVer un partido", "&7Entra de espectador", "SPYGLASS", "jugar ver")));
        puestos.put(futbol.id, futbol);

        Puesto rocket = new Puesto("rocket", "&b&lRocket League");
        rocket.descripcion = "&7Futbol con carros";
        rocket.icono = "MINECART";
        rocket.opciones.addAll(List.of(
                op("&e1 vs 1", "&7Uno contra uno", "IRON_SWORD", "rl jugar 1v1"),
                op("&e2 vs 2", "&7El clasico", "DIAMOND_SWORD", "rl jugar 2v2"),
                op("&e3 vs 3", "&7Tres contra tres", "NETHERITE_SWORD", "rl jugar 3v3"),
                op("&aTienda de carros", "&7Compra carros", "EMERALD", "rl tienda"),
                op("&dEfectos de gol", "&7Lo que explota al anotar", "FIREWORK_STAR", "rl efectos")));
        puestos.put(rocket.id, rocket);

        Puesto pvp = new Puesto("pvp", "&c&lArena PvP");
        pvp.descripcion = "&7Duelos y practica";
        pvp.icono = "IRON_SWORD";
        puestos.put(pvp.id, pvp);

        Puesto ww2 = new Puesto("ww2", "&2&lWW2");
        ww2.descripcion = "&7Guerra con vehiculos";
        ww2.icono = "IRON_HELMET";
        puestos.put(ww2.id, ww2);

        Puesto mini = new Puesto("minijuegos", "&e&lMinijuegos");
        mini.descripcion = "&7Para pasar el rato";
        mini.icono = "CHEST";
        puestos.put(mini.id, mini);
    }

    private static Puesto.Opcion op(String nombre, String desc, String icono, String comando) {
        Puesto.Opcion o = new Puesto.Opcion();
        o.nombre = nombre;
        o.descripcion = desc;
        o.icono = icono;
        o.comando = comando;
        return o;
    }

    /** Lo llama /construir lobby: deja el lobby y sus puestos ubicados solos. */
    public void registrarDesdeConstruccion(Location spawn, Map<String, Location> sitios) {
        mundo = spawn.getWorld().getName();
        sx = spawn.getX();
        sy = spawn.getY();
        sz = spawn.getZ();
        syaw = spawn.getYaw();
        if (puestos.isEmpty()) porDefecto();
        for (Map.Entry<String, Location> e : sitios.entrySet()) {
            Puesto p = puestos.get(e.getKey());
            if (p == null) continue;
            Location l = e.getValue().clone();
            // que el puesto mire hacia el centro del lobby
            l.setYaw((float) Math.toDegrees(Math.atan2(sx - l.getX(), l.getZ() - sz)));
            p.ponerEn(l);
        }
        guardar();
        dibujar();
    }

    public boolean enLobby(Player p) {
        return !mundo.isBlank() && p.getWorld().getName().equals(mundo);
    }

    public Location spawn() {
        World w = mundo.isBlank() ? null : Bukkit.getWorld(mundo);
        return w == null ? null : new Location(w, sx, sy, sz, syaw, 0f);
    }

    // -------------------------------------------------------------- hologramas

    public void borrarEntidades() {
        for (World w : Bukkit.getWorlds())
            for (Entity e : w.getEntities())
                if (e.getScoreboardTags().contains(TAG)) e.remove();
    }

    /** Vuelve a poner el holograma y la zona de clic de cada puesto. */
    public void dibujar() {
        borrarEntidades();
        for (Puesto p : puestos.values()) {
            Location l = p.donde();
            if (l == null) continue;
            Location alto = l.clone().add(0, 2.1, 0);
            alto.getWorld().spawn(alto, TextDisplay.class, d -> {
                d.setPersistent(false);
                d.text(comp(p.nombre + (p.descripcion.isBlank() ? "" : "\n" + p.descripcion)
                        + "\n&7(clic derecho)"));
                d.setBillboard(Display.Billboard.CENTER);
                d.setAlignment(TextDisplay.TextAlignment.CENTER);
                d.setSeeThrough(false);
                d.setViewRange(1.2f);
                d.setBackgroundColor(org.bukkit.Color.fromARGB(110, 0, 0, 0));
                d.setTransformation(new org.bukkit.util.Transformation(
                        new org.joml.Vector3f(), new org.joml.Quaternionf(),
                        new org.joml.Vector3f(1.25f, 1.25f, 1.25f), new org.joml.Quaternionf()));
                d.addScoreboardTag(TAG);
                d.addScoreboardTag(TAG + "_" + p.id);
            });
            Location base = l.clone();
            base.getWorld().spawn(base, Interaction.class, i -> {
                i.setPersistent(false);
                i.setInteractionWidth(2.2f);
                i.setInteractionHeight(2.4f);
                i.setResponsive(true);
                i.addScoreboardTag(TAG);
                i.addScoreboardTag(TAG + "_" + p.id);
            });
        }
    }

    // ------------------------------------------------------------------ menus

    public void menu(Player p) {
        Caja caja = new Caja("");
        Inventory inv = Bukkit.createInventory(caja, 27, comp("&8Elige modalidad"));
        caja.inv = inv;
        int[] slots = {10, 11, 12, 13, 14, 15, 16};
        int i = 0;
        for (Puesto pu : puestos.values()) {
            if (i >= slots.length) break;
            List<String> lore = new ArrayList<>();
            if (!pu.descripcion.isBlank()) lore.add(pu.descripcion);
            lore.add("");
            if (!pu.opciones.isEmpty()) lore.add("&aClic para ver las opciones");
            else if (!pu.comando.isBlank()) lore.add("&aClic para entrar");
            else lore.add("&8Todavia sin configurar");
            inv.setItem(slots[i], item(pu.icono, pu.nombre, lore));
            while (caja.acciones.size() <= slots[i]) caja.acciones.add("");
            caja.acciones.set(slots[i], "puesto:" + pu.id);
            i++;
        }
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
    }

    public void abrir(Player p, Puesto pu) {
        if (pu.opciones.isEmpty()) {
            if (pu.comando.isBlank()) {
                p.sendMessage(c("&e" + pu.nombre + " &7todavia no esta conectado."));
                if (p.hasPermission("lwcarros.admin"))
                    p.sendMessage(c("&7Conectalo con &f/lobby puesto " + pu.id + " comando <comando sin la barra>"));
                return;
            }
            ejecutar(p, pu.comando);
            return;
        }
        Caja caja = new Caja(pu.id);
        int filas = Math.min(6, 2 + (pu.opciones.size() - 1) / 9);
        Inventory inv = Bukkit.createInventory(caja, filas * 9, comp("&8" + ChatColor.stripColor(c(pu.nombre))));
        caja.inv = inv;
        for (int i = 0; i < pu.opciones.size() && i < filas * 9 - 9; i++) {
            Puesto.Opcion o = pu.opciones.get(i);
            List<String> lore = new ArrayList<>();
            if (!o.descripcion.isBlank()) lore.add(o.descripcion);
            lore.add("");
            lore.add("&aClic para entrar");
            inv.setItem(i, item(o.icono, o.nombre, lore));
            while (caja.acciones.size() <= i) caja.acciones.add("");
            caja.acciones.set(i, "cmd:" + o.comando);
        }
        int atras = filas * 9 - 5;
        inv.setItem(atras, item("ARROW", "&eVolver", List.of()));
        while (caja.acciones.size() <= atras) caja.acciones.add("");
        caja.acciones.set(atras, "menu");
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
    }

    private void ejecutar(Player p, String comando) {
        p.closeInventory();
        if (comando.isBlank()) return;
        if (comando.startsWith("consola:")) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    comando.substring(8).trim().replace("%jugador%", p.getName()));
        } else {
            p.performCommand(comando.startsWith("/") ? comando.substring(1) : comando);
        }
    }

    private static ItemStack item(String material, String nombre, List<String> lore) {
        Material m = Material.matchMaterial(material == null ? "" : material.toUpperCase(Locale.ROOT));
        ItemStack it = new ItemStack(m == null ? Material.PAPER : m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.displayName(comp(nombre));
            List<Component> l = new ArrayList<>();
            for (String s : lore) l.add(comp(s));
            if (!l.isEmpty()) meta.lore(l);
            it.setItemMeta(meta);
        }
        return it;
    }

    private ItemStack brujula() {
        return item("COMPASS", "&6&lElegir modalidad", List.of("&7Clic derecho para abrir el menu"));
    }

    // ----------------------------------------------------------------- eventos

    @EventHandler
    public void alEntrar(PlayerJoinEvent e) {
        if (darBrujula && enLobby(e.getPlayer())) dar(e.getPlayer());
    }

    @EventHandler
    public void alCambiarMundo(PlayerChangedWorldEvent e) {
        if (darBrujula && enLobby(e.getPlayer())) dar(e.getPlayer());
    }

    private void dar(Player p) {
        int r = Math.max(0, Math.min(8, ranuraBrujula));
        ItemStack hay = p.getInventory().getItem(r);
        if (hay == null || hay.getType() != Material.COMPASS) p.getInventory().setItem(r, brujula());
    }

    @EventHandler
    public void alUsar(PlayerInteractEvent e) {
        ItemStack it = e.getItem();
        if (it == null || it.getType() != Material.COMPASS) return;
        if (!e.getAction().name().startsWith("RIGHT")) return;
        if (!enLobby(e.getPlayer())) return;
        e.setCancelled(true);
        menu(e.getPlayer());
    }

    @EventHandler
    public void alClicEntidad(PlayerInteractEntityEvent e) {
        Entity en = e.getRightClicked();
        if (!en.getScoreboardTags().contains(TAG)) return;
        e.setCancelled(true);
        for (String t : en.getScoreboardTags()) {
            if (!t.startsWith(TAG + "_")) continue;
            Puesto pu = puestos.get(t.substring(TAG.length() + 1));
            if (pu != null) abrir(e.getPlayer(), pu);
            return;
        }
    }

    @EventHandler
    public void alClicMenu(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Caja caja)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= caja.acciones.size()) return;
        String accion = caja.acciones.get(slot);
        if (accion == null || accion.isBlank()) return;
        if (accion.equals("menu")) menu(p);
        else if (accion.startsWith("puesto:")) {
            Puesto pu = puestos.get(accion.substring(7));
            if (pu != null) abrir(p, pu);
        } else if (accion.startsWith("cmd:")) ejecutar(p, accion.substring(4));
    }

    // ---------------------------------------------------------------- comandos

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "menu" -> {
                if (sender instanceof Player p) menu(p);
                else sender.sendMessage("Solo en el juego.");
            }
            case "ir" -> {
                if (!(sender instanceof Player p)) return true;
                Location l = spawn();
                if (l == null) p.sendMessage(c("&cTodavia no hay lobby. Un admin lo pone con &f/lobby aqui&c."));
                else p.teleport(l);
            }
            case "aqui" -> {
                if (!admin(sender)) return true;
                if (!(sender instanceof Player p)) return true;
                Location l = p.getLocation();
                mundo = l.getWorld().getName();
                sx = l.getX();
                sy = l.getY();
                sz = l.getZ();
                syaw = l.getYaw();
                guardar();
                sender.sendMessage(c("&aEste es el spawn del lobby."));
            }
            case "puesto" -> puesto(sender, args);
            case "recargar" -> {
                if (!admin(sender)) return true;
                cargar();
                sender.sendMessage(c("&aLobby recargado. &7Puestos: " + puestos.size()));
            }
            default -> {
                sender.sendMessage(c("&6&lLobby"));
                sender.sendMessage(c("&e/lobby &7- abre el menu de modalidades"));
                sender.sendMessage(c("&e/lobby ir &7- te lleva al lobby"));
                if (sender.hasPermission("lwcarros.admin")) {
                    sender.sendMessage(c("&e/lobby aqui &7- pone el spawn del lobby donde estas"));
                    sender.sendMessage(c("&e/lobby puesto &7- lista los puestos"));
                    sender.sendMessage(c("&e/lobby puesto <id> aqui|comando <cmd>|nombre <texto>|borrar"));
                    sender.sendMessage(c("&e/lobby puesto crear <id> <nombre>"));
                    sender.sendMessage(c("&e/lobby recargar"));
                }
            }
        }
        return true;
    }

    private boolean admin(CommandSender sender) {
        if (sender.hasPermission("lwcarros.admin")) return true;
        sender.sendMessage(c("&cNo tienes permiso."));
        return false;
    }

    private void puesto(CommandSender sender, String[] args) {
        if (!admin(sender)) return;
        if (args.length < 2) {
            sender.sendMessage(c("&6Puestos del lobby:"));
            for (Puesto p : puestos.values())
                sender.sendMessage(c(" &e" + p.id + " &7- " + p.nombre + " &7"
                        + (p.ubicado() ? "(" + (int) p.x + " " + (int) p.y + " " + (int) p.z + ")" : "&csin ubicar")
                        + (p.opciones.isEmpty() ? (p.comando.isBlank() ? " &8sin comando" : " &8/" + p.comando)
                        : " &8" + p.opciones.size() + " opciones")));
            sender.sendMessage(c("&7/lobby puesto <id> aqui|comando <cmd>|nombre <texto>|borrar &8| &7crear <id> <nombre>"));
            return;
        }
        if (args[1].equalsIgnoreCase("crear")) {
            if (args.length < 4) { sender.sendMessage(c("&e/lobby puesto crear <id> <nombre>")); return; }
            String id = args[2].toLowerCase(Locale.ROOT);
            Puesto p = new Puesto(id, String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length)));
            if (sender instanceof Player pl) p.ponerEn(pl.getLocation());
            puestos.put(id, p);
            guardar();
            dibujar();
            sender.sendMessage(c("&aPuesto &f" + id + " &acreado aqui. Ponle comando con &f/lobby puesto " + id + " comando <cmd>"));
            return;
        }
        Puesto p = puestos.get(args[1].toLowerCase(Locale.ROOT));
        if (p == null) { sender.sendMessage(c("&cNo existe ese puesto.")); return; }
        String que = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "info";
        switch (que) {
            case "aqui" -> {
                if (!(sender instanceof Player pl)) return;
                p.ponerEn(pl.getLocation());
                guardar();
                dibujar();
                sender.sendMessage(c("&aPuesto &f" + p.id + " &amovido aqui."));
            }
            case "comando" -> {
                p.comando = args.length > 3 ? String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length)) : "";
                p.opciones.clear();
                guardar();
                sender.sendMessage(c("&aAhora &f" + p.id + " &amanda &f/" + p.comando));
                sender.sendMessage(c("&7(si tenia submenu, se borro; los submenus se editan en config.yml)"));
            }
            case "nombre" -> {
                p.nombre = String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length));
                guardar();
                dibujar();
                sender.sendMessage(c("&aNombre cambiado."));
            }
            case "borrar" -> {
                puestos.remove(p.id);
                guardar();
                dibujar();
                sender.sendMessage(c("&aPuesto borrado."));
            }
            default -> sender.sendMessage(c("&e" + p.id + " &7- " + p.nombre + " &7| opciones: " + p.opciones.size()
                    + " | comando: " + (p.comando.isBlank() ? "-" : p.comando)));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) out.addAll(List.of("ir", "aqui", "puesto", "recargar"));
        else if (args.length == 2 && args[0].equalsIgnoreCase("puesto")) {
            out.add("crear");
            out.addAll(puestos.keySet());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("puesto"))
            out.addAll(List.of("aqui", "comando", "nombre", "borrar"));
        return out;
    }
}
