package com.lostworld.practicelite.menu;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.forge.ForgeManager;
import com.lostworld.practicelite.lite.Limits;
import com.lostworld.practicelite.stats.StatsManager;
import com.lostworld.practicelite.tier.Tier;
import com.lostworld.practicelite.trim.TrimManager;
import com.lostworld.practicelite.util.PlayerUtil;
import com.lostworld.practicelite.util.SafeFiles;
import com.lostworld.practicelite.util.Text;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Menu principal de la Lite (version simple del menu de cristal): al entrar al lobby PvP el jugador ve, solo el,
 * una pantalla fija de tarjetas de vidrio. Mira una tarjeta (se ilumina) y hace clic. Tarjetas: perfil, JUGAR y su
 * armadura forjada (muneco con su skin), y una fila de botones de config.yml > menu-principal.botones.
 * Jugadores de Bedrock no lo ven (entran directo).
 */
public class MainMenu implements Listener, CommandExecutor {

    private static final double TITLE_Y = 1.45, SUB_Y = 1.12;
    private static final double CARD_Y = 0.15, CARD_H = 1.25;
    private static final double SIDE_X = 1.85, SIDE_W = 1.45, PLAY_W = 1.75;
    private static final double FORGE_Y = -0.72;
    private static final double SMALL_Y = -1.22, SMALL_H = 0.34, SMALL_W = 1.05, SMALL_STEP = 1.2;
    private static final double INFO_Y = -1.72;

    private final PracticePlugin plugin;
    private final File spotFile;
    private Location spot;
    private final Map<UUID, Scene> open = new HashMap<>();
    private final Map<UUID, UUID> byEntity = new HashMap<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();

    static Vector forward(double yaw) {
        double r = Math.toRadians(yaw);
        return new Vector(-Math.sin(r), 0, Math.cos(r));
    }

    static Vector right(double yaw) {
        double r = Math.toRadians(yaw);
        return new Vector(-Math.cos(r), 0, -Math.sin(r));
    }

    private static final class Cell {
        final String action, info;
        final double x, y, w, h;
        BlockDisplay glass;

        Cell(String action, String info, double x, double y, double w, double h) {
            this.action = action; this.info = info;
            this.x = x; this.y = y; this.w = w; this.h = h;
        }

        boolean hit(double px, double py) { return Math.abs(px - x) <= w / 2 && Math.abs(py - y) <= h / 2; }
    }

    private final class Scene {
        final Player owner;
        final Location eye;
        final double yaw;
        final double S;
        final List<Entity> entities = new ArrayList<>();
        final List<Cell> cells = new ArrayList<>();
        TextDisplay infoText;
        Mannequin model;
        Cell hover;
        final long openedAt = System.currentTimeMillis();
        int ticks = 0;

        Scene(Player owner) {
            this.owner = owner;
            this.eye = owner.getEyeLocation();
            this.yaw = owner.getLocation().getYaw();
            this.S = Math.max(0.3, Math.min(3.0, cfg().getDouble("escala", 1.0)));
        }

        Location at(double x, double y, double depth) {
            Vector f = forward(yaw).multiply(cfg().getDouble("distancia", 4.5) + depth);
            Vector r = right(yaw).multiply(x * S);
            Location l = new Location(eye.getWorld(), eye.getX() + f.getX() + r.getX(), eye.getY() - 0.1 + y * S, eye.getZ() + f.getZ() + r.getZ());
            l.setYaw((float) yaw + 180f);
            l.setPitch(0f);
            return l;
        }

        private <T extends Entity> T own(T e) {
            e.setVisibleByDefault(false);
            owner.showEntity(plugin, e);
            entities.add(e);
            byEntity.put(e.getUniqueId(), owner.getUniqueId());
            return e;
        }

        TextDisplay text(String mm, double x, double y, float scale, int lineWidth) {
            float s = (float) (scale * S);
            return own(eye.getWorld().spawn(at(x, y, 0), TextDisplay.class, d -> {
                d.text(Text.mm(mm));
                d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                d.setAlignment(TextDisplay.TextAlignment.CENTER);
                d.setLineWidth(lineWidth);
                d.setShadowed(true);
                d.setPersistent(false);
                d.setBillboard(Display.Billboard.FIXED);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setTransformation(new Transformation(new Vector3f(0, 0, 0.02f), new Quaternionf(), new Vector3f(s), new Quaternionf()));
            }));
        }

        BlockDisplay glass(double x, double y, double w, double h, Material block, Color glow) {
            float sw = (float) (w * S), sh = (float) (h * S), t = 0.03f;
            BlockData data = block.createBlockData();
            return own(eye.getWorld().spawn(at(x, y, 0), BlockDisplay.class, d -> {
                d.setBlock(data);
                d.setPersistent(false);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setInterpolationDuration(3);
                d.setTransformation(new Transformation(new Vector3f(-sw / 2, -sh / 2, -t - 0.01f), new Quaternionf(), new Vector3f(sw, sh, t), new Quaternionf()));
                if (glow != null) {
                    d.setGlowing(true);
                    d.setGlowColorOverride(glow);
                }
            }));
        }

        void cell(String action, String label, String info, double x, double y, double w, double h, float textScale) {
            Cell c = new Cell(action, info, x, y, w, h);
            c.glass = glass(x, y, w, h, normalGlass(), glowColor(false));
            int lines = label.split("\n", -1).length;
            text(label, x, y - lines * 0.125 * textScale, textScale, 300);
            cells.add(c);
        }

        void spawn() {
            ConfigurationSection c = cfg();
            UUID id = owner.getUniqueId();
            String name = Text.escape(owner.getName());
            text(vars(c.getString("titulo", "<green><bold>PRACTICE</bold> <white><bold>PvP"), owner), 0, TITLE_Y, 1.6f, 400);
            text(vars(c.getString("subtitulo", "<gray>¡Bienvenido, <white>%player%<gray>!  <dark_gray>·  <green>%online% conectados"), owner), 0, SUB_Y, 0.55f, 600);

            // izquierda: perfil
            Tier tier = plugin.tiers().tierOf(id);
            StatsManager.PlayerStats st = plugin.stats().get(id, owner.getName());
            ForgeManager fm = plugin.forge();
            String prof = "<white><bold>" + name + "</bold>\n" + tier.mini() + " <white>" + tier.name()
                    + "\n<gray>ELO <yellow><bold>" + plugin.stats().globalElo(id) + "</bold>\n<green>" + st.wins + "V <red>" + st.losses + "D";
            String inv = "<aqua>Trims " + fm.totalTrims(id) + " <dark_gray>· <white>Tintes " + fm.totalDyes(id)
                    + " <dark_gray>· <light_purple>Fragmentos " + fm.fragments(id) + "/" + fm.fusionCost();
            cell("inventario", prof, inv + " <dark_gray>· <yellow>Clic: detalle en el chat", -SIDE_X, CARD_Y, SIDE_W, CARD_H, 0.5f);

            // centro: JUGAR
            cell(c.getString("jugar.accion", "jugar"), vars(c.getString("jugar.texto", "<green><bold>⚔\nJUGAR\n<gray>%online% conectados"), owner),
                    vars(c.getString("jugar.descripcion", "<white>Duelos, ranked, party, FFA y SkyWars"), owner), 0, CARD_Y, PLAY_W, CARD_H, 0.9f);

            // derecha: armadura forjada (muneco con su skin)
            glass(SIDE_X, CARD_Y, SIDE_W, CARD_H, normalGlass(), glowColor(false));
            if (c.getBoolean("mostrar-armadura", true)) spawnModel();
            cell("forja", "<gold><bold>⚒ Forja <gray>" + fm.forgedCount(id) + "/" + Limits.MAX_FORGED_PIECES,
                    "<gray>Forja trims en tus piezas (casco, pechera, pantalones, botas). Limite Lite: " + Limits.MAX_FORGED_PIECES + " piezas",
                    SIDE_X, FORGE_Y, SIDE_W, 0.3, 0.45f);

            // abajo: botones chicos
            List<Map<?, ?>> raw = c.getMapList("botones");
            List<Map<?, ?>> shown = new ArrayList<>();
            for (Map<?, ?> m : raw) {
                Object a = m.get("accion");
                if (m.get("texto") == null || a == null) continue;
                if (String.valueOf(a).equalsIgnoreCase("recompensa") && !fm.rewardAvailable(owner)) continue;
                if (String.valueOf(a).equalsIgnoreCase("pro") && !plugin.pro().showLobbyItem()) continue;
                shown.add(m);
            }
            int n = Math.min(5, shown.size());
            for (int i = 0; i < n; i++) {
                Map<?, ?> m = shown.get(i);
                Object d = m.get("descripcion");
                double x = (i - (n - 1) / 2.0) * SMALL_STEP;
                cell(String.valueOf(m.get("accion")), vars(String.valueOf(m.get("texto")), owner), d == null ? "" : vars(String.valueOf(d), owner),
                        x, SMALL_Y, SMALL_W, SMALL_H, 0.5f);
            }
            infoText = text(c.getString("pie", "<dark_gray>Mira una opcion y haz clic"), 0, INFO_Y, 0.5f, 600);

            own(eye.getWorld().spawn(at(0, -2.1, 0), Interaction.class, it -> {
                it.setInteractionWidth((float) (6.5 * S));
                it.setInteractionHeight((float) (4.0 * S));
                it.setResponsive(true);
                it.setPersistent(false);
            }));
        }

        void spawnModel() {
            Location l = at(SIDE_X, CARD_Y - CARD_H / 2 + 0.25, -0.35);
            try {
                model = own(eye.getWorld().spawn(l, Mannequin.class, m -> {
                    m.setPersistent(false);
                    m.setGravity(false);
                    m.setInvulnerable(true);
                    m.setSilent(true);
                    m.setCollidable(false);
                    m.setImmovable(true);
                    m.setDescription(null);
                    m.setProfile(ResolvableProfile.resolvableProfile(owner.getPlayerProfile()));
                    AttributeInstance sc = m.getAttribute(Attribute.SCALE);
                    if (sc != null) sc.setBaseValue(0.5 * S);
                    equip(m);
                }));
            } catch (Throwable t) {
                model = null;
            }
        }

        void equip(Mannequin m) {
            ItemStack[] out = new ItemStack[4];
            for (int i = 0; i < 4; i++) {
                ItemStack it = new ItemStack(TrimManager.PREVIEW[i]);
                ArmorTrim t = plugin.forge().wornTrim(owner.getUniqueId(), i);
                if (t != null && it.getItemMeta() instanceof ArmorMeta am) {
                    am.setTrim(t);
                    it.setItemMeta(am);
                }
                out[i] = it;
            }
            EntityEquipment eq = m.getEquipment();
            eq.setHelmet(out[0]);
            eq.setChestplate(out[1]);
            eq.setLeggings(out[2]);
            eq.setBoots(out[3]);
        }

        Cell aimed() {
            Location e = owner.getEyeLocation();
            Vector d = e.getDirection();
            Vector f = forward(yaw);
            double denom = d.dot(f);
            if (denom <= 0.05) return null;
            Location c = at(0, 0, 0);
            double t = c.toVector().subtract(e.toVector()).dot(f) / denom;
            if (t <= 0) return null;
            Vector rel = e.toVector().add(d.multiply(t)).subtract(c.toVector());
            double x = rel.dot(right(yaw)) / S, y = rel.getY() / S;
            for (Cell cell : cells) if (cell.hit(x, y)) return cell;
            return null;
        }

        void setHover(Cell h) {
            if (h == hover) return;
            if (hover != null && hover.glass.isValid()) {
                hover.glass.setBlock(normalGlass().createBlockData());
                hover.glass.setGlowColorOverride(glowColor(false));
            }
            if (h != null && h.glass.isValid()) {
                h.glass.setBlock(hoverGlass().createBlockData());
                h.glass.setGlowColorOverride(glowColor(true));
                owner.playSound(owner.getLocation(), Sound.UI_BUTTON_CLICK, 0.2f, 2f);
            }
            hover = h;
            if (infoText != null && infoText.isValid())
                infoText.text(Text.mm(h == null || h.info.isBlank() ? cfg().getString("pie", "<dark_gray>Mira una opcion y haz clic") : h.info));
        }

        void tick() {
            ticks++;
            setHover(aimed());
            if (model != null && model.isValid()) {
                float my = (float) yaw + 180f + (float) Math.sin(ticks * 0.05) * 30f;
                model.setRotation(my, 0f);
                model.setBodyYaw(my);
                if (ticks % 4 == 0) {
                    Location p = at(SIDE_X, CARD_Y - CARD_H / 2 + 0.28, -0.35);
                    double a = ticks * 0.25;
                    p.add(Math.cos(a) * 0.3 * S, 0, Math.sin(a) * 0.3 * S);
                    owner.spawnParticle(Particle.END_ROD, p, 1, 0, 0.02, 0, 0.0);
                }
            }
        }

        void remove() {
            for (Entity e : entities) {
                byEntity.remove(e.getUniqueId());
                if (e.isValid()) e.remove();
            }
            entities.clear();
        }
    }

    public MainMenu(PracticePlugin plugin) {
        this.plugin = plugin;
        this.spotFile = new File(plugin.getDataFolder(), "menu.yml");
    }

    private ConfigurationSection cfg() {
        ConfigurationSection c = plugin.getConfig().getConfigurationSection("menu-principal");
        return c != null ? c : plugin.getConfig().createSection("menu-principal");
    }

    public boolean enabled() { return cfg().getBoolean("enabled", true); }

    private Material normalGlass() { return mat(cfg().getString("vidrio", "LIME_STAINED_GLASS"), Material.LIME_STAINED_GLASS); }
    private Material hoverGlass() { return mat(cfg().getString("vidrio-seleccion", "WHITE_STAINED_GLASS"), Material.WHITE_STAINED_GLASS); }

    private static Material mat(String s, Material def) {
        Material m = s == null ? null : Material.matchMaterial(s);
        return m == null || !m.isBlock() ? def : m;
    }

    private Color glowColor(boolean hover) {
        String hex = cfg().getString(hover ? "borde-seleccion" : "borde", hover ? "#ffffff" : "#55ff55");
        try {
            return Color.fromRGB(Integer.parseInt(hex.replace("#", ""), 16));
        } catch (NumberFormatException e) {
            return Color.LIME;
        }
    }

    private String vars(String s, Player p) {
        return s.replace("%player%", Text.escape(p.getName()))
                .replace("%online%", String.valueOf(Bukkit.getOnlinePlayers().size()))
                .replace("%elo%", String.valueOf(plugin.stats().globalElo(p.getUniqueId())));
    }

    public void start() {
        YamlConfiguration y = SafeFiles.load(plugin, spotFile);
        String w = y.getString("mundo");
        World world = w == null ? null : Bukkit.getWorld(w);
        if (world != null) spot = new Location(world, y.getDouble("x"), y.getDouble("y"), y.getDouble("z"), (float) y.getDouble("yaw"), 0f);
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public void shutdown() {
        for (Scene s : new ArrayList<>(open.values())) close(s.owner, false);
        open.clear();
        byEntity.clear();
    }

    public boolean isOpen(Player p) { return open.containsKey(p.getUniqueId()); }

    public void show(Player p) {
        if (PlayerUtil.isBedrock(p)) return;
        close(p, false);
        if (spot != null) p.teleport(spot.clone());
        p.setRotation(p.getLocation().getYaw(), 0f);
        Scene s = new Scene(p);
        s.spawn();
        open.put(p.getUniqueId(), s);
        for (Scene o : open.values()) {
            if (o == s) continue;
            p.hidePlayer(plugin, o.owner);
            o.owner.hidePlayer(plugin, p);
        }
        p.playSound(p.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.6f, 1.3f);
    }

    public void close(Player p, boolean sound) {
        Scene s = open.remove(p.getUniqueId());
        if (s == null) return;
        s.remove();
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o == p) continue;
            if (!open.containsKey(o.getUniqueId())) {
                p.showPlayer(plugin, o);
                o.showPlayer(plugin, p);
            }
        }
        if (sound && p.isOnline()) p.playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.6f, 1.6f);
    }

    private void tick() {
        for (Scene s : new ArrayList<>(open.values())) {
            Player p = s.owner;
            if (!p.isOnline() || p.getWorld() != s.eye.getWorld() || plugin.matches().isInMatch(p.getUniqueId()) || plugin.ffa().isIn(p.getUniqueId())) {
                close(p, false);
                continue;
            }
            s.tick();
        }
    }

    private void click(Player p) {
        Scene s = open.get(p.getUniqueId());
        if (s == null) return;
        long now = System.currentTimeMillis();
        Long last = lastClick.get(p.getUniqueId());
        if (last != null && now - last < 220) return;
        lastClick.put(p.getUniqueId(), now);
        if (now - s.openedAt < 700) return;
        Cell c = s.aimed();
        if (c == null) return;
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
        run(p, c.action);
    }

    private void run(Player p, String action) {
        String low = action.trim().toLowerCase(Locale.ROOT);
        if (low.startsWith("mensaje:")) {
            p.sendMessage(Text.mm(action.substring(action.indexOf(':') + 1).trim()));
            return;
        }
        if (low.equals("inventario")) {
            plugin.forge().showInventory(p);
            return;
        }
        if (low.equals("recompensa")) {
            if (plugin.forge().rewardAvailable(p)) {
                plugin.forge().claimReward(p);
                show(p);   // se redibuja sin el boton
            }
            return;
        }
        if (low.equals("pro")) {
            plugin.pro().info(p);
            return;
        }
        close(p, true);
        plugin.lobby().sendToLobby(p);
        if (low.equals("forja")) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) plugin.forge().sendToForge(p); }, 2L);
        } else if (low.equals("jugar") || low.equals("listo")) {
            String msg = cfg().getString("al-jugar", "<green><bold>¡A jugar!");
            if (!msg.isBlank()) p.showTitle(net.kyori.adventure.title.Title.title(Text.mm(msg), Text.mm("")));
        } else if (low.startsWith("comando:")) {
            String cmd = action.substring(action.indexOf(':') + 1).trim();
            if (cmd.startsWith("/")) cmd = cmd.substring(1);
            String run = cmd.replace("%player%", p.getName());
            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) p.performCommand(run); }, 5L);
        }
    }

    // ---------------- eventos ----------------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        for (Scene s : open.values()) s.owner.hidePlayer(plugin, p);
        String mode = cfg().getString("mostrar", "siempre").toLowerCase(Locale.ROOT);
        if (!enabled() || mode.equals("nunca")) return;
        if (mode.equals("primera-vez") && p.hasPlayedBefore()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || !plugin.isLobbyWorld(p.getWorld()) || plugin.matches().isInMatch(p.getUniqueId()) || plugin.ffa().isIn(p.getUniqueId())) return;
            show(p);
        }, Math.max(20L, cfg().getLong("retraso-ticks", 25L)));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        close(e.getPlayer(), false);
        lastClick.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) { close(e.getPlayer(), false); }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!open.containsKey(e.getPlayer().getUniqueId())) return;
        Location from = e.getFrom(), to = e.getTo();
        if (from.getX() != to.getX() || from.getZ() != to.getZ() || from.getY() != to.getY()) {
            Location keep = from.clone();
            keep.setYaw(to.getYaw());
            keep.setPitch(to.getPitch());
            e.setTo(keep);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && open.containsKey(p.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (open.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        UUID owner = byEntity.get(e.getRightClicked().getUniqueId());
        if (owner == null && !open.containsKey(e.getPlayer().getUniqueId())) return;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND && open.containsKey(e.getPlayer().getUniqueId())) click(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttackEntity(PrePlayerAttackEntityEvent e) {
        UUID owner = byEntity.get(e.getAttacked().getUniqueId());
        if (owner == null && !open.containsKey(e.getPlayer().getUniqueId())) return;
        e.setCancelled(true);
        if (open.containsKey(e.getPlayer().getUniqueId())) click(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent e) {
        if (!open.containsKey(e.getPlayer().getUniqueId())) return;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND) click(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() == PlayerAnimationType.ARM_SWING && open.containsKey(e.getPlayer().getUniqueId())) click(e.getPlayer());
    }

    // ---------------- /menu ----------------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Text.error(sender, "Solo jugadores.");
            return true;
        }
        if (args.length > 0 && p.hasPermission("practice.admin")) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("aqui")) {
                spot = p.getLocation().clone();
                spot.setPitch(0f);
                YamlConfiguration y = new YamlConfiguration();
                y.set("mundo", spot.getWorld().getName());
                y.set("x", spot.getX());
                y.set("y", spot.getY());
                y.set("z", spot.getZ());
                y.set("yaw", (double) spot.getYaw());
                SafeFiles.write(plugin, spotFile, y.saveToString());
                Text.ok(p, "Menu principal guardado aqui: los jugadores aparecen en este punto y la pantalla sale hacia donde miras.");
                return true;
            }
            if (sub.equals("quitar")) {
                spot = null;
                SafeFiles.write(plugin, spotFile, "");
                Text.ok(p, "Punto quitado: el menu sale donde este el jugador.");
                return true;
            }
        }
        if (isOpen(p)) {
            close(p, true);
            plugin.lobby().sendToLobby(p);
            return true;
        }
        if (plugin.matches().isInMatch(p.getUniqueId()) || plugin.ffa().isIn(p.getUniqueId())) {
            Text.error(p, "No puedes abrir el menu principal en una partida.");
            return true;
        }
        if (PlayerUtil.isBedrock(p)) {
            plugin.forge().showInventory(p);
            Text.info(p, "<gray>Usa <white>/forja</white> para ir a la forja.");
            return true;
        }
        if (!plugin.isLobbyWorld(p.getWorld())) plugin.lobby().sendToLobby(p);
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) show(p); }, 2L);
        return true;
    }
}
