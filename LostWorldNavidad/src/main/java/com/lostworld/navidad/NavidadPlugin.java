package com.lostworld.navidad;

import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.event.block.Action;
import org.bukkit.util.Vector;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.HashMap;
import java.util.Map;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Decoraciones de Navidad colocables (item_display con modelos del resource pack) + envio del pack. */
public final class NavidadPlugin extends JavaPlugin implements TabExecutor, Listener {
    static final String TAG = "lwnav";
    static final String NS = "lwnavidad";
    static final UUID PACK_ID = UUID.nameUUIDFromBytes("lwnavidad-pack".getBytes(StandardCharsets.UTF_8));
    static final List<String> OBJETOS = List.of(
            "arbol", "arbolito_nevado", "regalo_rojo", "regalo_verde", "regalo_azul", "pila_regalos",
            "muneco_nieve", "baston_caramelo", "corona", "calcetin", "estrella", "trineo", "reno",
            "casa_jengibre", "santa", "guirnalda", "chimenea", "farol", "poste_caramelo", "bola_gigante",
            "cascanueces", "copo_nieve", "hombre_jengibre");

    @Override
    public void onEnable() {
        saveDefaultConfig();
        var cmd = getCommand("navidad");
        if (cmd != null) { cmd.setExecutor(this); cmd.setTabCompleter(this); }
        getServer().getPluginManager().registerEvents(this, this);
        if (urlPack().isBlank()) getLogger().warning("Falta resource-pack.url en config.yml: nadie recibira el pack de Navidad.");
    }

    private String urlPack() { return getConfig().getString("resource-pack.url", "").trim(); }

    // ---------------- decoracion automatica del mapa ----------------
    private final java.util.Random azar = new java.util.Random();

    private boolean mundoAuto(org.bukkit.World w) {
        if (!getConfig().getBoolean("mapa.activado", false)) return false;
        if (w.getName().startsWith("lwevento_")) return false;   // nunca en los mapas de UHC / La lava sube (daba lag), aunque el config viejo lo pida
        for (String pre : getConfig().getStringList("mapa.mundos-prefijo"))
            if (!pre.isBlank() && w.getName().startsWith(pre)) return true;
        return false;
    }

    /** Pone una decoracion al azar sobre la superficie de la columna x,z (null si es agua, lava o pendiente fuerte). */
    private ItemDisplay sobreSuperficie(org.bukkit.World w, int x, int z) {
        int y = w.getHighestBlockYAt(x, z, org.bukkit.HeightMap.MOTION_BLOCKING_NO_LEAVES);
        Block suelo = w.getBlockAt(x, y, z);
        Material m = suelo.getType();
        if (!m.isSolid() || m == Material.ICE || m == Material.PACKED_ICE || m == Material.BLUE_ICE) return null;
        if (w.getBlockAt(x, y + 1, z).isLiquid()) return null;
        // terreno casi plano: que no quede flotando ni medio enterrado en una ladera
        for (int[] d : new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}})
            if (Math.abs(w.getHighestBlockYAt(x + d[0], z + d[1], org.bukkit.HeightMap.MOTION_BLOCKING_NO_LEAVES) - y) > 1) return null;
        List<String> lista = new ArrayList<>(getConfig().getStringList("mapa.objetos"));
        lista.retainAll(OBJETOS);
        if (lista.isEmpty()) lista = OBJETOS;
        String obj = lista.get(azar.nextInt(lista.size()));
        List<Double> escs = getConfig().getDoubleList("mapa.escalas");
        float esc = escs.isEmpty() ? 1f : escs.get(azar.nextInt(escs.size())).floatValue();
        Location base = new Location(w, x + 0.5, y + 1, z + 0.5);
        return colocar(base, azar.nextFloat() * 360f - 180f, obj, esc);
    }

    @EventHandler
    public void alCargarChunk(org.bukkit.event.world.ChunkLoadEvent e) {
        if (!e.isNewChunk() || !mundoAuto(e.getWorld())) return;
        if (azar.nextDouble() >= getConfig().getDouble("mapa.probabilidad-por-chunk", 0.05)) return;
        var ch = e.getChunk();
        int x = (ch.getX() << 4) + 2 + azar.nextInt(12), z = (ch.getZ() << 4) + 2 + azar.nextInt(12);
        Bukkit.getScheduler().runTask(this, () -> {
            if (!ch.isLoaded() || !ch.getWorld().isChunkLoaded((x + 2) >> 4, z >> 4) || !ch.getWorld().isChunkLoaded((x - 2) >> 4, z >> 4)
                    || !ch.getWorld().isChunkLoaded(x >> 4, (z + 2) >> 4) || !ch.getWorld().isChunkLoaded(x >> 4, (z - 2) >> 4)) return;
            sobreSuperficie(ch.getWorld(), x, z);
        });
    }

    /** /navidad esparcir [cantidad] [radio]: reparte decoraciones sobre la superficie alrededor del jugador. */
    private int esparcir(Location c, int cantidad, int radio) {
        int hechas = 0;
        for (int i = 0; i < cantidad * 4 && hechas < cantidad; i++) {
            int x = c.getBlockX() + azar.nextInt(radio * 2 + 1) - radio, z = c.getBlockZ() + azar.nextInt(radio * 2 + 1) - radio;
            if (!c.getWorld().isChunkLoaded((x + 2) >> 4, z >> 4) || !c.getWorld().isChunkLoaded((x - 2) >> 4, z >> 4)
                    || !c.getWorld().isChunkLoaded(x >> 4, (z + 2) >> 4) || !c.getWorld().isChunkLoaded(x >> 4, (z - 2) >> 4)) continue;
            if (sobreSuperficie(c.getWorld(), x, z) != null) hechas++;
        }
        return hechas;
    }

    // ---------------- pack ----------------
    void enviarPack(Player p) {
        if (!getConfig().getBoolean("resource-pack.activado", true) || urlPack().isBlank()) return;
        if (p.getUniqueId().version() == 0) return; // Bedrock (Geyser)
        String sha = getConfig().getString("resource-pack.sha1", "").trim().toLowerCase(Locale.ROOT);
        try {
            ResourcePackInfo info = ResourcePackInfo.resourcePackInfo(PACK_ID, URI.create(urlPack()), sha.length() == 40 ? sha : "");
            Component msg = LegacyComponentSerializer.legacySection().deserialize(
                    getConfig().getString("resource-pack.mensaje", "§aDecoraciones de Navidad"));
            p.sendResourcePacks(ResourcePackRequest.resourcePackRequest().packs(info).replace(false)
                    .required(getConfig().getBoolean("resource-pack.obligatorio", false)).prompt(msg).build());
        } catch (IllegalArgumentException ex) {
            getLogger().warning("[Pack] url invalida: " + urlPack());
        }
    }

    @EventHandler
    public void alEntrar(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> { if (p.isOnline()) enviarPack(p); }, 40L);
    }

    @EventHandler
    public void alEstado(PlayerResourcePackStatusEvent e) {
        if (!PACK_ID.equals(e.getID())) return;
        switch (e.getStatus()) {
            case FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD, DISCARDED -> {
                getLogger().warning("[Pack] " + e.getPlayer().getName() + ": " + e.getStatus() + " (revisa url/sha1 en config.yml)");
                e.getPlayer().sendMessage("§cNo se pudo cargar el pack de Navidad (" + e.getStatus() + "). Prueba /navidad pack");
            }
            case SUCCESSFULLY_LOADED -> e.getPlayer().sendActionBar(Component.text("§aTexturas de Navidad cargadas"));
            default -> { }
        }
    }

    // ---------------- decoraciones ----------------
    private static List<ItemDisplay> cercanos(Location l, double r) {
        List<ItemDisplay> out = new ArrayList<>();
        for (Entity e : l.getWorld().getNearbyEntities(l, r, r, r))
            if (e instanceof ItemDisplay d && d.getScoreboardTags().contains(TAG)) out.add(d);
        out.sort((a, b) -> Double.compare(a.getLocation().distanceSquared(l), b.getLocation().distanceSquared(l)));
        return out;
    }

    private static void escalar(ItemDisplay d, float s) {
        Transformation t = d.getTransformation();
        float vieja = t.getScale().y();
        d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(s, s, s), new AxisAngle4f()));
        // la base del modelo queda en el suelo: el centro del display esta a medio tamano de altura
        Location l = d.getLocation(); l.setY(l.getY() + (s - vieja) * 0.5); d.teleport(l);
    }

    private ItemDisplay colocar(Location base, float yawJugador, String obj, float escala) {
        base = base.clone();
        base.add(0, 0.5 * escala, 0);
        base.setYaw(Math.round((yawJugador + 180f) / 15f) * 15f); base.setPitch(0);
        return base.getWorld().spawn(base, ItemDisplay.class, d -> {
            d.setItemStack(itemModelo(obj));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(escala, escala, escala), new AxisAngle4f()));
            d.setViewRange(1.5f);
            d.setPersistent(true);
            d.addScoreboardTag(TAG);
            d.addScoreboardTag(TAG + "_" + obj);
        });
    }

    private ItemDisplay poner(Player p, String obj, float escala) {
        Block objetivo = p.getTargetBlockExact(10);
        Location base;
        if (objetivo != null) {
            BlockFace cara = p.getTargetBlockFace(10);
            base = objetivo.getRelative(cara == null ? BlockFace.UP : cara).getLocation().add(0.5, 0, 0.5);
        } else base = p.getLocation().getBlock().getLocation().add(0.5, 0, 0.5);
        return colocar(base, p.getLocation().getYaw(), obj, escala);
    }

    static ItemStack itemModelo(String obj) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta m = it.getItemMeta();
        m.setItemModel(new NamespacedKey(NS, obj));
        it.setItemMeta(m);
        return it;
    }

    // ---------------- menu e items ----------------
    final NamespacedKey kTipo = new NamespacedKey("lwnavidad", "tipo");
    final Map<UUID, Float> escalas = new HashMap<>();
    static final float[] ESCALAS = {1f, 1.5f, 2f, 3f, 0.5f};

    static final class Menu implements InventoryHolder {
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    private static String nombreBonito(String o) {
        String t = o.replace('_', ' '); return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private ItemStack marcar(ItemStack it, String tipo, String nombre, String... lore) {
        ItemMeta m = it.getItemMeta();
        m.displayName(LegacyComponentSerializer.legacySection().deserialize(nombre));
        List<Component> l = new ArrayList<>();
        for (String x : lore) l.add(LegacyComponentSerializer.legacySection().deserialize(x));
        m.lore(l);
        m.getPersistentDataContainer().set(kTipo, PersistentDataType.STRING, tipo);
        it.setItemMeta(m); return it;
    }

    private ItemStack itemObjeto(String o) {
        return marcar(itemModelo(o), "obj:" + o, "§a" + nombreBonito(o), "§7Clic derecho sobre un bloque", "§7para colocarlo (no se gasta).");
    }
    private ItemStack itemQuitar() {
        return marcar(new ItemStack(Material.BLAZE_ROD), "quitar", "§cQuitador", "§7Clic apuntando a una decoracion", "§7para borrarla.");
    }
    private ItemStack itemGirar() {
        return marcar(new ItemStack(Material.STICK), "girar", "§eGirador", "§7Clic derecho: girar 45°", "§7Clic izquierdo: girar -45°");
    }
    private float escala(Player p) { return escalas.getOrDefault(p.getUniqueId(), 1f); }

    void abrirMenu(Player p) {
        Menu h = new Menu();
        Inventory inv = Bukkit.createInventory(h, 54, Component.text("§c❄ §aDecoraciones de Navidad"));
        h.inv = inv;
        for (int i = 0; i < OBJETOS.size(); i++) inv.setItem(i, itemObjeto(OBJETOS.get(i)));
        inv.setItem(45, itemQuitar());
        inv.setItem(46, itemGirar());
        ItemStack esc = marcar(new ItemStack(Material.SPYGLASS), "escala", "§bTamano: x" + escala(p),
                "§7Clic para cambiar el tamano", "§7de lo que coloques.");
        inv.setItem(49, esc);
        inv.setItem(52, marcar(new ItemStack(Material.TNT), "limpiar", "§4Borrar cercanas", "§7Borra las decoraciones", "§7a 20 bloques de ti."));
        inv.setItem(53, marcar(new ItemStack(Material.BARRIER), "cerrar", "§cCerrar"));
        p.openInventory(inv);
    }

    @EventHandler
    public void alClicMenu(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getInventory()) return;
        ItemStack it = e.getCurrentItem();
        if (it == null || !it.hasItemMeta()) return;
        String tipo = it.getItemMeta().getPersistentDataContainer().get(kTipo, PersistentDataType.STRING);
        if (tipo == null) return;
        if (tipo.startsWith("obj:") || tipo.equals("quitar") || tipo.equals("girar")) {
            ItemStack dar = tipo.startsWith("obj:") ? itemObjeto(tipo.substring(4)) : tipo.equals("quitar") ? itemQuitar() : itemGirar();
            p.getInventory().addItem(dar);
            p.sendActionBar(Component.text("§aRecibido: ").append(dar.getItemMeta().displayName()));
        } else if (tipo.equals("escala")) {
            float cur = escala(p); int i = 0;
            for (int k = 0; k < ESCALAS.length; k++) if (ESCALAS[k] == cur) i = k;
            escalas.put(p.getUniqueId(), ESCALAS[(i + 1) % ESCALAS.length]);
            abrirMenu(p);
        } else if (tipo.equals("limpiar")) {
            var l2 = cercanos(p.getLocation(), 20); l2.forEach(Entity::remove);
            p.sendActionBar(Component.text("§aBorradas " + l2.size() + " decoraciones"));
        } else if (tipo.equals("cerrar")) p.closeInventory();
    }

    @EventHandler
    public void alSalir(PlayerQuitEvent e) { escalas.remove(e.getPlayer().getUniqueId()); }

    /** Decoracion hacia la que apunta el jugador (rayo de la vista), o null. */
    private ItemDisplay apuntado(Player p) {
        Location eye = p.getEyeLocation(); Vector dir = eye.getDirection();
        ItemDisplay mejor = null; double mejorT = 1e9;
        for (ItemDisplay d : cercanos(eye, 12)) {
            float esc = d.getTransformation().getScale().y();
            Vector centro = d.getLocation().toVector();
            Vector v = centro.clone().subtract(eye.toVector());
            double t = v.dot(dir);
            if (t < 0 || t > 12) continue;
            double dist = v.clone().subtract(dir.clone().multiply(t)).length();
            if (dist <= 0.6 * esc + 0.3 && t < mejorT) { mejor = d; mejorT = t; }
        }
        return mejor;
    }

    @EventHandler
    public void alInteractuar(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        ItemStack it = e.getItem();
        if (it == null || !it.hasItemMeta()) return;
        String tipo = it.getItemMeta().getPersistentDataContainer().get(kTipo, PersistentDataType.STRING);
        if (tipo == null) return;
        Player p = e.getPlayer();
        if (!p.hasPermission("navidad.admin")) return;
        e.setCancelled(true);
        Action a = e.getAction();
        boolean der = a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK;
        if (tipo.startsWith("obj:")) {
            if (a != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
            Location base = e.getClickedBlock().getRelative(e.getBlockFace()).getLocation().add(0.5, 0, 0.5);
            colocar(base, p.getLocation().getYaw(), tipo.substring(4), escala(p));
        } else if (tipo.equals("quitar")) {
            ItemDisplay d = apuntado(p);
            if (d == null) { p.sendActionBar(Component.text("§cApunta a una decoracion")); return; }
            d.remove(); p.sendActionBar(Component.text("§aDecoracion quitada"));
        } else if (tipo.equals("girar")) {
            ItemDisplay d = apuntado(p);
            if (d == null) { p.sendActionBar(Component.text("§cApunta a una decoracion")); return; }
            d.setRotation(d.getLocation().getYaw() + (der ? 45f : -45f), 0);
        }
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (a.length == 0 || a[0].equalsIgnoreCase("menu")) {
            if (s instanceof Player pl) abrirMenu(pl);
            else s.sendMessage("§c❄ §a/navidad §7menu | lista | poner <objeto> [escala] | quitar | girar <grados> | escala <n> | limpiar [radio] | esparcir [cantidad] [radio] | pack | recargar");
            return true;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("lista")) { s.sendMessage("§c❄ §aObjetos: §f" + String.join("§7, §f", OBJETOS)); return true; }
        if (sub.equals("recargar")) { reloadConfig(); s.sendMessage("§aConfig recargada."); return true; }
        if (!(s instanceof Player p)) { s.sendMessage("Solo jugadores."); return true; }
        switch (sub) {
            case "poner" -> {
                if (a.length < 2 || !OBJETOS.contains(a[1].toLowerCase(Locale.ROOT))) { p.sendMessage("§cUso: /navidad poner <objeto> [escala]  (ver /navidad lista)"); return true; }
                float esc = 1f;
                if (a.length > 2) try { esc = Math.max(0.25f, Math.min(8f, Float.parseFloat(a[2]))); } catch (NumberFormatException ex) { p.sendMessage("§cEscala invalida."); return true; }
                poner(p, a[1].toLowerCase(Locale.ROOT), esc);
                p.sendMessage("§aColocado §f" + a[1] + " §7(escala " + esc + "). Mira un bloque para ponerlo encima de el. /navidad quitar lo borra.");
            }
            case "quitar" -> {
                var l2 = cercanos(p.getLocation(), 6);
                if (l2.isEmpty()) { p.sendMessage("§cNo hay decoraciones a 6 bloques."); return true; }
                l2.get(0).remove(); p.sendMessage("§aQuitada la decoracion mas cercana.");
            }
            case "girar" -> {
                var l2 = cercanos(p.getLocation(), 6);
                if (l2.isEmpty() || a.length < 2) { p.sendMessage("§cUso: /navidad girar <grados> (junto a una decoracion)"); return true; }
                try { ItemDisplay d = l2.get(0); d.setRotation(d.getLocation().getYaw() + Float.parseFloat(a[1]), 0); p.sendMessage("§aGirada."); }
                catch (NumberFormatException ex) { p.sendMessage("§cGrados invalidos."); }
            }
            case "escala" -> {
                var l2 = cercanos(p.getLocation(), 6);
                if (l2.isEmpty() || a.length < 2) { p.sendMessage("§cUso: /navidad escala <numero> (junto a una decoracion)"); return true; }
                try { escalar(l2.get(0), Math.max(0.25f, Math.min(8f, Float.parseFloat(a[1])))); p.sendMessage("§aEscala cambiada."); }
                catch (NumberFormatException ex) { p.sendMessage("§cNumero invalido."); }
            }
            case "esparcir" -> {
                int cant = 20, rad = 60;
                try {
                    if (a.length > 1) cant = Math.max(1, Math.min(300, Integer.parseInt(a[1])));
                    if (a.length > 2) rad = Math.max(5, Math.min(200, Integer.parseInt(a[2])));
                } catch (NumberFormatException ex) { p.sendMessage("§cUso: /navidad esparcir [cantidad] [radio]"); return true; }
                int n = esparcir(p.getLocation(), cant, rad);
                p.sendMessage("§aPuestas §f" + n + " §adecoraciones sobre la superficie (radio " + rad + "). /navidad limpiar [radio] las borra.");
            }
            case "limpiar" -> {
                double r = 20; if (a.length > 1) try { r = Math.min(100, Double.parseDouble(a[1])); } catch (NumberFormatException ignored) { }
                var l2 = cercanos(p.getLocation(), r); l2.forEach(Entity::remove);
                p.sendMessage("§aBorradas " + l2.size() + " decoraciones.");
            }
            case "pack" -> { if (urlPack().isBlank()) p.sendMessage("§cFalta resource-pack.url en plugins/LostWorldNavidad/config.yml"); else { enviarPack(p); p.sendMessage("§aPack enviado."); } }
            default -> p.sendMessage("§cSubcomando desconocido.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) out.addAll(List.of("menu", "lista", "poner", "quitar", "girar", "escala", "limpiar", "esparcir", "pack", "recargar"));
        else if (a.length == 2 && a[0].equalsIgnoreCase("poner")) out.addAll(OBJETOS);
        else if (a.length == 3 && a[0].equalsIgnoreCase("poner")) out.addAll(List.of("1", "2", "3"));
        String p = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.startsWith(p));
        return out;
    }
}
