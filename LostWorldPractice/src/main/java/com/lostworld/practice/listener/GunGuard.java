package com.lostworld.practice.listener;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.Recipe;
import org.bukkit.scheduler.BukkitTask;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Armas de un datapack (Guns ++) solo dentro de las partidas.
 * Fuera de partida: no se pueden craftear (ni en mesa ni en crafter), no salen en el libro de recetas,
 * no se pueden recoger del suelo y se quitan del inventario cada pocos segundos.
 * Dentro de partida las da el kit. Tambien manda el resource pack del datapack al entrar al servidor.
 * Los admins en creativo (bypass) quedan libres para armar los kits.
 */
public class GunGuard implements Listener {

    /** Id fijo del pack: asi no choca con el de server.properties ni con el del plugin WW2. */
    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("lwpractice-armas-pack".getBytes(StandardCharsets.UTF_8));

    private final PracticePlugin plugin;
    private boolean enabled;
    private Set<String> namespaces = Set.of();
    private List<String> marks = List.of();
    private Set<NamespacedKey> recipeKeys = Set.of();
    /** Mundos donde las armas se pueden tener siempre (eventos de otros plugins, como los helicarriers de WW2). */
    private Set<String> freeWorlds = Set.of();
    private BukkitTask sweep;

    public GunGuard(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Lee la config (al arrancar y en /practice reload) y reinicia la revision de inventarios.
     * Sin valor por defecto en los get: asi, si la seccion no esta en el config.yml del servidor, valen los del jar.
     */
    public void reload() {
        enabled = plugin.getConfig().getBoolean("armas-datapack.enabled");
        Set<String> ns = new HashSet<>();
        for (String s : plugin.getConfig().getStringList("armas-datapack.namespaces")) ns.add(s.toLowerCase(Locale.ROOT).trim());
        namespaces = ns;
        List<String> mk = new ArrayList<>();
        for (String s : plugin.getConfig().getStringList("armas-datapack.marcas")) {
            if (!s.isBlank()) mk.add(s.toLowerCase(Locale.ROOT).trim());
        }
        marks = mk;
        Set<String> fw = new HashSet<>();
        for (String s : plugin.getConfig().getStringList("armas-datapack.mundos-libres")) if (!s.isBlank()) fw.add(s.toLowerCase(Locale.ROOT).trim());
        freeWorlds = fw;
        recipeKeys = findRecipeKeys();
        if (sweep != null) sweep.cancel();
        sweep = null;
        if (!enabled) return;
        long every = Math.max(1, plugin.getConfig().getInt("armas-datapack.revisar-cada-segundos")) * 20L;
        sweep = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) if (!allowed(p)) removeGuns(p);
        }, every, every);
        plugin.getLogger().info("Armas del datapack: " + recipeKeys.size() + " recetas bloqueadas fuera de partida (namespaces "
                + namespaces + "). Si sale 0, revisa armas-datapack.namespaces con /practice armas info.");
    }

    private Set<NamespacedKey> findRecipeKeys() {
        Set<NamespacedKey> out = new HashSet<>();
        Iterator<Recipe> it = Bukkit.recipeIterator();
        while (it.hasNext()) {
            Recipe r = it.next();
            if (r instanceof Keyed k && namespaces.contains(k.getKey().getNamespace())) out.add(k.getKey());
        }
        return out;
    }

    /** Puede tener armas: esta en una partida (jugando o espectando) o es admin en creativo. */
    public boolean allowed(Player p) {
        return plugin.matches().isInMatch(p.getUniqueId()) || plugin.isBypass(p)
                || freeWorlds.contains(p.getWorld().getName().toLowerCase(Locale.ROOT));
    }

    /** Item del datapack: su receta es de uno de los namespaces o sus componentes contienen alguna marca. */
    public boolean isGun(ItemStack item) {
        if (item == null || item.isEmpty() || !item.hasItemMeta() || marks.isEmpty()) return false;
        String comps = item.getItemMeta().getAsComponentString().toLowerCase(Locale.ROOT);
        for (String m : marks) if (comps.contains(m)) return true;
        return false;
    }

    private boolean blockedRecipe(Recipe r, ItemStack result) {
        if (r instanceof Keyed k && namespaces.contains(k.getKey().getNamespace())) return true;
        return isGun(result);
    }

    private int removeGuns(Player p) {
        PlayerInventory inv = p.getInventory();
        int removed = 0;
        for (int i = 0; i < inv.getSize(); i++) {
            if (isGun(inv.getItem(i))) {
                inv.setItem(i, null);
                removed++;
            }
        }
        if (isGun(p.getItemOnCursor())) {
            p.setItemOnCursor(null);
            removed++;
        }
        if (removed > 0) {
            String msg = plugin.getConfig().getString("armas-datapack.mensaje-quitadas");
            if (msg != null && !msg.isBlank()) p.sendMessage(Text.mm(Text.PREFIX + msg));
        }
        return removed;
    }

    // =====================================================================
    //  Crafteo
    // =====================================================================

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepare(PrepareItemCraftEvent e) {
        if (!enabled || e.getRecipe() == null) return;
        if (!(e.getView().getPlayer() instanceof Player p) || allowed(p)) return;
        if (blockedRecipe(e.getRecipe(), e.getInventory().getResult())) e.getInventory().setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        if (!enabled || !(e.getWhoClicked() instanceof Player p) || allowed(p)) return;
        if (blockedRecipe(e.getRecipe(), e.getCurrentItem())) {
            e.setCancelled(true);
            String msg = plugin.getConfig().getString("armas-datapack.mensaje-crafteo");
            if (msg != null && !msg.isBlank()) p.sendMessage(Text.mm(Text.PREFIX + msg));
        }
    }

    /** El crafter (bloque de redstone) no tiene jugador: nunca puede fabricar armas. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent e) {
        if (enabled && blockedRecipe(e.getRecipe(), e.getResult())) e.setCancelled(true);
    }

    // =====================================================================
    //  Recoger, entrar, salir
    // =====================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!enabled || !(e.getEntity() instanceof Player p) || allowed(p)) return;
        if (isGun(e.getItem().getItemStack())) {
            e.setCancelled(true);
            e.getItem().remove(); // por ejemplo lo que suelta un mob armado del datapack
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!enabled) return;
        Player p = e.getPlayer();
        if (!recipeKeys.isEmpty()) p.undiscoverRecipes(recipeKeys); // que no salgan en el libro de recetas
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            if (!allowed(p)) removeGuns(p);
            sendPack(p);
        }, 40L); // despues del pack de server.properties
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        // se guardan sin armas aunque se vayan en medio del mundo global
        if (enabled && !allowed(e.getPlayer())) removeGuns(e.getPlayer());
    }

    private void sendPack(Player p) {
        String link = plugin.getConfig().getString("armas-datapack.pack.link");
        if (link == null || link.isBlank()) return;
        byte[] hash = parseSha1(plugin.getConfig().getString("armas-datapack.pack.sha1"));
        String prompt = plugin.getConfig().getString("armas-datapack.pack.mensaje");
        boolean force = plugin.getConfig().getBoolean("armas-datapack.pack.obligatorio");
        p.addResourcePack(PACK_ID, link.trim(), hash, prompt == null || prompt.isBlank() ? null : prompt, force);
    }

    private static byte[] parseSha1(String s) {
        if (s == null) return null;
        s = s.trim();
        if (s.length() != 40) return null;
        byte[] out = new byte[20];
        try {
            for (int i = 0; i < 20; i++) out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        } catch (NumberFormatException ex) {
            return null;
        }
        return out;
    }

    // =====================================================================
    //  /practice armas
    // =====================================================================

    public void command(org.bukkit.command.CommandSender sender, String[] args) {
        String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "info";
        switch (sub) {
            case "item" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo en el juego.");
                    return;
                }
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand.isEmpty()) {
                    Text.error(sender, "Ten un item en la mano.");
                    return;
                }
                String comps = hand.hasItemMeta() ? hand.getItemMeta().getAsComponentString() : "[]";
                Text.info(sender, "Item: <white>" + hand.getType().getKey() + "</white> "
                        + (isGun(hand) ? "<green>es arma del datapack</green>" : "<red>NO se detecta como arma</red>"));
                sender.sendMessage(Text.mm("<gray>" + Text.escape(comps.length() > 600 ? comps.substring(0, 600) + "..." : comps)));
                plugin.getLogger().info("[armas] componentes de " + hand.getType().getKey() + ": " + comps);
            }
            case "menu" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo en el juego.");
                    return;
                }
                if (!plugin.isBypass(p)) {
                    Text.error(sender, "Ponte en creativo: fuera de partida las armas se quitan solas a los que no estan en creativo.");
                    return;
                }
                int page = 0;
                if (args.length > 2) {
                    try { page = Math.max(0, Integer.parseInt(args[2]) - 1); } catch (NumberFormatException ignored) { }
                }
                openMenu(p, page);
            }
            case "quitar" -> {
                Player target = args.length > 2 ? Bukkit.getPlayerExact(args[2]) : (sender instanceof Player sp ? sp : null);
                if (target == null) {
                    Text.error(sender, "Jugador no encontrado.");
                    return;
                }
                Text.ok(sender, "Quitadas " + removeGuns(target) + " armas a " + target.getName() + ".");
            }
            default -> {
                Text.info(sender, "Armas del datapack: " + (enabled ? "<green>activado" : "<red>desactivado (armas-datapack.enabled)"));
                Text.info(sender, "Namespaces: <white>" + namespaces + "</white>, recetas bloqueadas: <white>" + recipeKeys.size());
                Text.info(sender, "Marcas: <white>" + marks);
                Map<String, Integer> others = new TreeMap<>();
                Iterator<Recipe> it = Bukkit.recipeIterator();
                while (it.hasNext()) {
                    if (it.next() instanceof Keyed k && !k.getKey().getNamespace().equals(NamespacedKey.MINECRAFT)) {
                        others.merge(k.getKey().getNamespace(), 1, Integer::sum);
                    }
                }
                Text.info(sender, "Recetas que no son de Minecraft: <white>" + (others.isEmpty() ? "ninguna" : others));
                String link = plugin.getConfig().getString("armas-datapack.pack.link");
                Text.info(sender, "Pack: <white>" + (link == null || link.isBlank() ? "no se manda" : Text.escape(link)));
                Text.info(sender, "<gray>/practice armas menu</gray> (sacar armas, en creativo) | <gray>/practice armas item</gray> (con un arma en la mano) | <gray>/practice armas quitar [jugador]");
            }
        }
    }

    /** Lo que fabrican las recetas del datapack, sin repetidos, ordenado por nombre de receta. */
    private List<ItemStack> craftableItems() {
        List<NamespacedKey> keys = new ArrayList<>(recipeKeys);
        keys.sort(java.util.Comparator.comparing(NamespacedKey::toString));
        List<ItemStack> out = new ArrayList<>();
        for (NamespacedKey key : keys) {
            Recipe r = Bukkit.getRecipe(key);
            if (r == null || r.getResult().isEmpty()) continue;
            ItemStack res = r.getResult();
            boolean dup = false;
            for (ItemStack o : out) if (o.isSimilar(res)) { dup = true; break; }
            if (!dup) out.add(res.clone());
        }
        return out;
    }

    /** Menu de admin: clic en un item = te da un stack (las armas no se apilan, asi que es una). */
    private void openMenu(Player p, int page) {
        List<ItemStack> items = craftableItems();
        if (items.isEmpty()) {
            Text.error(p, "No hay recetas del datapack (revisa /practice armas info).");
            return;
        }
        int pages = (items.size() + 44) / 45;
        int pg = Math.min(page, pages - 1);
        com.lostworld.practice.gui.Menu menu = new com.lostworld.practice.gui.Menu(
                Text.mm("Armas del datapack (" + (pg + 1) + "/" + pages + ")"), 6);
        for (int i = 0; i < 45; i++) {
            int idx = pg * 45 + i;
            if (idx >= items.size()) break;
            ItemStack shown = items.get(idx);
            menu.set(i, shown, pl -> {
                ItemStack give = shown.clone();
                give.setAmount(give.getMaxStackSize());
                for (ItemStack left : pl.getInventory().addItem(give).values()) pl.getWorld().dropItem(pl.getLocation(), left);
            });
        }
        if (pg > 0) menu.set(45, com.lostworld.practice.util.Items.make(org.bukkit.Material.ARROW, "<yellow>Anterior", List.of(), null), pl -> openMenu(pl, pg - 1));
        if (pg < pages - 1) menu.set(53, com.lostworld.practice.util.Items.make(org.bukkit.Material.ARROW, "<yellow>Siguiente", List.of(), null), pl -> openMenu(pl, pg + 1));
        menu.open(p);
    }
}
