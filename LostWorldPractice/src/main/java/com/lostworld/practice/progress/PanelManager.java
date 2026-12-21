package com.lostworld.practice.progress;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.gui.Menu;
import com.lostworld.practice.util.Items;
import com.lostworld.practice.util.Text;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** "Mi panel": ventana holografica (Java) o menu de cofre (Bedrock / /perfil menu). */
public class PanelManager implements Listener, CommandExecutor {

    private final PracticePlugin plugin;
    private final Map<UUID, HoloPanel> open = new HashMap<>();
    private final Map<UUID, UUID> byEntity = new HashMap<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();
    private final Map<UUID, PanelContent.Nav> chestNav = new HashMap<>();
    private final Map<UUID, List<BossBar>> hud = new HashMap<>();
    private int ticks = 0;

    public PanelManager(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public void shutdown() {
        for (HoloPanel h : new ArrayList<>(open.values())) h.remove();
        open.clear();
        for (Map.Entry<UUID, List<BossBar>> e : hud.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) for (BossBar b : e.getValue()) p.hideBossBar(b);
        }
        hud.clear();
        byEntity.clear();
    }

    /** Floodgate (Geyser) da a los jugadores de Bedrock UUIDs que empiezan con ceros: ellos no ven textos flotantes. */
    public static boolean isBedrock(Player p) {
        return p.getUniqueId().getMostSignificantBits() == 0L;
    }

    public boolean isOpen(Player p) { return open.containsKey(p.getUniqueId()); }

    /** Cambia la pestana del panel abierto (holograma o cofre). */
    public void openTab(Player p, PanelContent.Tab tab) {
        HoloPanel h = open.get(p.getUniqueId());
        if (h != null) {
            h.nav.go(tab);
            h.render();
            return;
        }
        PanelContent.Nav nav = chestNav.computeIfAbsent(p.getUniqueId(), k -> new PanelContent.Nav());
        nav.go(tab);
        if (isBedrock(p) || p.getOpenInventory().getTopInventory().getSize() > 9) openChest(p, nav);
    }

    /** Item del lobby: abre o cierra. */
    public void toggle(Player p) {
        if (!plugin.progress().enabled()) {
            Text.error(p, "El panel esta desactivado.");
            return;
        }
        if (isOpen(p)) {
            close(p);
            return;
        }
        if (isBedrock(p)) {
            openChest(p, null);
            return;
        }
        openHolo(p);
    }

    public void openHolo(Player p) {
        if (!plugin.isLobbyWorld(p.getWorld()) || plugin.matches().isInMatch(p.getUniqueId()) || plugin.ffa().isIn(p.getUniqueId())) {
            Text.error(p, "El panel solo se abre en el lobby.");
            return;
        }
        close(p);
        plugin.progress().refreshLive(p);
        HoloPanel h = new HoloPanel(plugin, p);
        h.onEntitiesChanged = () -> register(h);
        h.spawn();
        open.put(p.getUniqueId(), h);
        register(h);
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (open.get(p.getUniqueId()) == h) h.grow(); }, 2L);
        plugin.progress().sound(p, Sound.BLOCK_BEACON_ACTIVATE, 1.8f);
        p.sendActionBar(Text.mm("<aqua>Mira una opcion y haz clic. <gray>Vuelve a usar el item para cerrar."));
    }

    public void close(Player p) {
        HoloPanel h = open.remove(p.getUniqueId());
        if (h == null) return;
        for (UUID id : h.ids()) byEntity.remove(id);
        h.remove();
        if (p.isOnline()) plugin.progress().sound(p, Sound.BLOCK_BEACON_DEACTIVATE, 1.8f);
    }

    private void tick() {
        if (++ticks % 20 == 0) for (Player p : Bukkit.getOnlinePlayers()) updateHud(p);
        for (HoloPanel h : new ArrayList<>(open.values())) {
            Player p = h.owner;
            if (!p.isOnline() || p.isDead() || !plugin.isLobbyWorld(p.getWorld()) || plugin.matches().isInMatch(p.getUniqueId())
                    || plugin.ffa().isIn(p.getUniqueId()) || p.getWorld() != h.center.getWorld()) {
                close(p);
                continue;
            }
            if (!plugin.progress().config().getBoolean("panel.sigue-al-jugador", true)
                    && p.getEyeLocation().distanceSquared(h.center) > 36) {
                close(p);
                continue;
            }
            h.follow();
        }
    }

    // ---------------- clics ----------------

    private void click(HoloPanel h) {
        Player p = h.owner;
        long now = System.currentTimeMillis();
        Long last = lastClick.get(p.getUniqueId());
        if (last != null && now - last < 180) return;
        lastClick.put(p.getUniqueId(), now);
        double[] a = h.aim();
        if (a == null) return;
        double x = a[0], y = a[1];
        // titulo: cerrar
        if (y >= HoloPanel.TITLE_Y - 0.05 && y <= HoloPanel.TITLE_Y + 0.22) {
            if (Math.abs(x - HoloPanel.CLOSE_X) < 0.25) close(p);
            return;
        }
        // mini panel: solo el boton al menu principal (y el cuadro de almas)
        if (h.mini) {
            boolean foot = y >= HoloPanel.FOOT_Y - 0.04 && y <= HoloPanel.FOOT_Y + 0.2 && Math.abs(x) < 1.3;
            boolean almas = y >= HoloPanel.BOTTOM_Y - 0.04 && y <= HoloPanel.BOTTOM_Y + 0.28 && Math.abs(x - HoloPanel.SIDE_X) < 0.6;
            if (foot || almas) {
                plugin.progress().sound(p, Sound.UI_BUTTON_CLICK, 1.4f);
                close(p);
                plugin.welcome().show(p, almas ? "tienda" : null);
            }
            return;
        }
        // pestanas
        if (y >= HoloPanel.TAB_Y - 0.03 && y <= HoloPanel.TAB_Y + 0.17) {
            for (int i = 0; i < HoloPanel.TAB_X.length; i++) {
                if (Math.abs(x - HoloPanel.TAB_X[i]) < 0.3) {
                    h.nav.go(PanelContent.Tab.values()[i]);
                    plugin.progress().sound(p, Sound.UI_BUTTON_CLICK, 1.6f);
                    h.render();
                    return;
                }
            }
            return;
        }
        // columna derecha: trim actual ◀ ▶ y almas (abre la tienda)
        if (x > HoloPanel.SIDE_X - 0.95) {
            if (y >= HoloPanel.TRIM_Y - 0.04 && y <= HoloPanel.TRIM_Y + 0.22) {
                if (Math.abs(x - (HoloPanel.SIDE_X - HoloPanel.TRIM_ARROW_DX)) < 0.2) cycleTrim(h, -1);
                else if (Math.abs(x - (HoloPanel.SIDE_X + HoloPanel.TRIM_ARROW_DX)) < 0.2) cycleTrim(h, 1);
                return;
            }
            if (y >= HoloPanel.BOTTOM_Y - 0.04 && y <= HoloPanel.BOTTOM_Y + 0.34 && Math.abs(x - HoloPanel.SIDE_X) < 0.6) {
                h.nav.go(PanelContent.Tab.TIENDA);
                plugin.progress().sound(p, Sound.UI_BUTTON_CLICK, 1.6f);
                h.render();
                return;
            }
            if (Math.abs(x) > HoloPanel.ROW_HALF_W) return;
        }
        // abajo al centro: mostrar a otros
        if (y >= HoloPanel.BOTTOM_Y + 0.01 && y <= HoloPanel.BOTTOM_Y + 0.19 && Math.abs(x) < 0.8) {
            plugin.progress().toggle(p, "panel-publico");
            plugin.progress().sound(p, Sound.UI_BUTTON_CLICK, 1.3f);
            h.render();
            return;
        }
        // pie: anterior / siguiente
        if (y >= HoloPanel.FOOT_Y - 0.03 && y <= HoloPanel.FOOT_Y + 0.17) {
            if (Math.abs(x - HoloPanel.FOOT_X[0]) < 0.25 && h.nav.page > 0) {
                h.nav.page--;
            } else if (Math.abs(x - HoloPanel.FOOT_X[2]) < 0.25 && h.nav.page < h.pages() - 1) {
                h.nav.page++;
            } else {
                return;
            }
            plugin.progress().sound(p, Sound.ITEM_BOOK_PAGE_TURN, 1.2f);
            h.render();
            return;
        }
        // filas
        if (Math.abs(x) > HoloPanel.ROW_HALF_W) return;
        for (int i = 0; i < HoloPanel.ROWS; i++) {
            double ry = HoloPanel.rowY(i);
            if (y >= ry - 0.02 && y <= ry + HoloPanel.ROW_STEP - 0.02) {
                PanelContent.Row r = h.rowAt(i);
                if (r != null && r.click() != null) {
                    plugin.progress().sound(p, Sound.UI_BUTTON_CLICK, 1.3f);
                    r.click().accept(p);
                    if (open.get(p.getUniqueId()) == h) h.render();
                }
                return;
            }
        }
    }

    private void cycleTrim(HoloPanel h, int dir) {
        PanelContent.cycleTrim(plugin, h.owner, dir);
        plugin.progress().sound(h.owner, Sound.ITEM_ARMOR_EQUIP_NETHERITE, 1.2f);
        h.render();
    }

    private void register(HoloPanel h) {
        byEntity.values().removeIf(o -> o.equals(h.owner.getUniqueId()));
        for (UUID id : h.ids()) byEntity.put(id, h.owner.getUniqueId());
    }

    // ---------------- misiones flotantes (barras arriba de la pantalla) ----------------

    private void updateHud(Player p) {
        UUID id = p.getUniqueId();
        ProgressManager pm = plugin.progress();
        boolean show = pm.enabled() && pm.config().getBoolean("misiones-flotantes.enabled", true) && pm.setting(p, "misiones-flotantes")
                && !plugin.matches().isInMatch(id) && (plugin.isLobbyWorld(p.getWorld()) || plugin.ffa().isIn(id));
        List<String[]> lines = show ? hudLines(p) : List.of(); // {texto, progreso 0-1}
        List<BossBar> bars = hud.computeIfAbsent(id, k -> new ArrayList<>());
        while (bars.size() > lines.size()) p.hideBossBar(bars.remove(bars.size() - 1));
        for (int i = 0; i < lines.size(); i++) {
            Component name = Text.mm(lines.get(i)[0]);
            float prog = Math.max(0f, Math.min(1f, Float.parseFloat(lines.get(i)[1])));
            if (i < bars.size()) {
                bars.get(i).name(name).progress(prog);
            } else {
                BossBar b = BossBar.bossBar(name, prog, BossBar.Color.BLUE, BossBar.Overlay.NOTCHED_10);
                bars.add(b);
                p.showBossBar(b);
            }
        }
        if (bars.isEmpty()) hud.remove(id);
    }

    /** Misiones activas (hasta misiones-flotantes.max); si no hay, cuanto falta para la proxima mision que puede comprar. */
    private List<String[]> hudLines(Player p) {
        ProgressManager pm = plugin.progress();
        int max = Math.max(1, pm.config().getInt("misiones-flotantes.max", 3));
        List<Mission> list = new ArrayList<>(pm.missions().values());
        list.sort(java.util.Comparator.comparingInt(m -> m.rarity().ordinal()));
        List<String[]> out = new ArrayList<>();
        for (Mission m : list) {
            if (out.size() >= max) break;
            if (pm.state(p, m.pattern()) != ProgressManager.State.ACTIVE) continue;
            double sum = 0;
            String count = "";
            for (Map.Entry<String, Integer> r : m.requirements().entrySet()) {
                int have = Math.min(r.getValue(), pm.progress(p, m, r.getKey()));
                sum += r.getValue() <= 0 ? 1 : (double) have / r.getValue();
                count = have + "/" + r.getValue();
            }
            double frac = m.requirements().isEmpty() ? 0 : sum / m.requirements().size();
            String tail = m.requirements().size() == 1 ? count : (int) Math.round(frac * 100) + "%";
            out.add(new String[]{"<aqua>✦ " + m.rarity().color() + ProgressManager.cap(m.pattern()) + " <dark_gray>· <white>" + m.text() + " <yellow>" + tail,
                    String.valueOf(frac)});
        }
        if (!out.isEmpty()) return out;
        int almas = pm.get(p.getUniqueId()).almas;
        Mission next = null;
        for (Mission m : list) {
            if (pm.state(p, m.pattern()) != ProgressManager.State.LOCKED) continue;
            if (next == null || m.price() < next.price()) next = m;
        }
        if (next == null) return out;
        String name = next.rarity().color() + ProgressManager.cap(next.pattern());
        if (almas >= next.price()) {
            out.add(new String[]{"<aqua>✦ <green>¡Ya puedes comprar la mision " + name + "<green>! <gray>(/perfil → Tienda)", "1"});
        } else {
            out.add(new String[]{"<aqua>✦ <white>Junta almas para " + name + " <yellow>" + almas + "/" + next.price(),
                    String.valueOf((double) almas / Math.max(1, next.price()))});
        }
        return out;
    }

    private HoloPanel panelOfEntity(Entity e) {
        UUID owner = byEntity.get(e.getUniqueId());
        return owner == null ? null : open.get(owner);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        HoloPanel h = panelOfEntity(e.getRightClicked());
        if (h == null) return;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND && h.owner.equals(e.getPlayer())) click(h);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttackEntity(PrePlayerAttackEntityEvent e) {
        HoloPanel h = panelOfEntity(e.getAttacked());
        if (h == null) return;
        e.setCancelled(true);
        if (h.owner.equals(e.getPlayer())) click(h);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        HoloPanel h = open.get(e.getPlayer().getUniqueId());
        if (h != null) click(h);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        close(e.getPlayer());
        lastClick.remove(e.getPlayer().getUniqueId());
        chestNav.remove(e.getPlayer().getUniqueId());
        hud.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) { close(e.getPlayer()); }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) { close(e.getEntity()); }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) plugin.progress().refreshLive(p); }, 40L);
    }

    /** Estelas: flechas y tridentes tirados en partidas o en el FFA. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(ProjectileLaunchEvent e) {
        Projectile proj = e.getEntity();
        if (!(proj instanceof AbstractArrow) && !(proj instanceof Trident)) return;
        if (!(proj.getShooter() instanceof Player p)) return;
        UUID id = p.getUniqueId();
        var m = plugin.matches().get(id);
        if ((m != null && m.isCombatant(id)) || plugin.ffa().isIn(id)) plugin.progress().trail(p, proj);
    }

    // ---------------- menu de cofre ----------------

    public void openChest(Player p, PanelContent.Nav given) {
        PanelContent.Nav nav = given != null ? given : chestNav.computeIfAbsent(p.getUniqueId(), k -> new PanelContent.Nav());
        Runnable refresh = () -> openChest(p, nav);
        PanelContent.Page page = PanelContent.build(plugin, p, nav, refresh);
        PlayerProgress pp = plugin.progress().get(p.getUniqueId());
        Menu menu = new Menu(Text.mm("<dark_aqua>Mi panel <dark_gray>· <aqua>" + pp.almas + " almas"), 6);
        PanelContent.Tab[] tabs = PanelContent.Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            PanelContent.Tab t = tabs[i];
            boolean sel = t == nav.tab;
            menu.set(2 + i, Items.make(t.icon(), (sel ? "<yellow><bold>▸ " : "<white>") + t.label(), List.of(sel ? "<green>Abierta" : "<yellow>Clic para abrir"), null), pl -> {
                nav.go(t);
                openChest(pl, nav);
            });
        }
        List<PanelContent.Row> rows = new ArrayList<>();
        if (page.header() != null) rows.add(page.header());
        int perPage = 28 - (page.header() != null ? 1 : 0);
        int pages = Math.max(1, (page.rows().size() + perPage - 1) / perPage);
        if (nav.page >= pages) nav.page = pages - 1;
        for (int i = nav.page * perPage; i < Math.min(page.rows().size(), (nav.page + 1) * perPage); i++) rows.add(page.rows().get(i));
        for (int i = 0; i < rows.size(); i++) {
            PanelContent.Row r = rows.get(i);
            ItemStack icon = Items.make(r.icon(), r.text(), r.lore(), null);
            menu.set(10 + (i / 7) * 9 + (i % 7), icon, r.click() == null ? null : pl -> r.click().accept(pl));
        }
        if (nav.page > 0) menu.set(45, Items.make(Material.ARROW, "<white>Anterior", null, null), pl -> {
            nav.page--;
            openChest(pl, nav);
        });
        if (nav.page < pages - 1) menu.set(53, Items.make(Material.ARROW, "<white>Siguiente", null, null), pl -> {
            nav.page++;
            openChest(pl, nav);
        });
        menu.set(49, Items.make(Material.BARRIER, "<red>Cerrar", null, null), Player::closeInventory);
        menu.fill(Items.make(Material.LIGHT_BLUE_STAINED_GLASS_PANE, " ", null, null));
        menu.open(p);
    }

    // ---------------- /perfil ----------------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Text.error(sender, "Solo jugadores.");
            return true;
        }
        if (args.length > 0 && (args[0].equalsIgnoreCase("menu") || args[0].equalsIgnoreCase("cofre"))) {
            openChest(p, null);
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("almas")) {
            Text.info(p, "Tienes <aqua>" + plugin.progress().get(p.getUniqueId()).almas + " almas</aqua>.");
            return true;
        }
        if (isBedrock(p) || !plugin.isLobbyWorld(p.getWorld())) openChest(p, null);
        else toggle(p);
        return true;
    }
}
