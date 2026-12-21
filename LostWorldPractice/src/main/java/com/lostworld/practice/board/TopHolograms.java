package com.lostworld.practice.board;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.stats.Leaderboards;
import com.lostworld.practice.util.LocRef;
import com.lostworld.practice.util.SafeFiles;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Hologramas de tops propios (TextDisplay), sin DecentHolograms. Cada holograma muestra una o varias
 * tablas y va rotando entre ellas. Las entidades no se guardan en el mundo (no persistentes): se crean
 * al cargar el chunk y se borran al apagar, asi nunca quedan duplicados.
 * Se guardan en holograms.yml y se manejan con /practice holo ...
 */
public class TopHolograms {

    public static class Holo {
        final String id;
        LocRef loc;
        List<String> boards;
        int rotateSeconds;
        int size;
        TextDisplay entity;
        int page = 0;
        int ticks = 0;
        String lastText;

        Holo(String id, LocRef loc, List<String> boards, int rotateSeconds, int size) {
            this.id = id;
            this.loc = loc;
            this.boards = boards;
            this.rotateSeconds = rotateSeconds;
            this.size = size;
        }

        public String id() { return id; }
        public LocRef loc() { return loc; }
        public List<String> boards() { return boards; }
        public int rotateSeconds() { return rotateSeconds; }
        public int size() { return size; }
    }

    private final PracticePlugin plugin;
    private final File file;
    private final NamespacedKey key;
    private final Map<String, Holo> holos = new LinkedHashMap<>();
    private boolean warned = false;

    public TopHolograms(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "holograms.yml");
        this.key = new NamespacedKey(plugin, "top_holo");
    }

    // ---------------- archivo ----------------

    public void load() {
        despawnAll();
        holos.clear();
        YamlConfiguration y = SafeFiles.load(plugin, file);
        ConfigurationSection root = y.getConfigurationSection("holograms");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null || s.getConfigurationSection("location") == null) continue;
            LocRef loc = LocRef.load(s.getConfigurationSection("location"));
            if (loc == null) continue;
            List<String> boards = s.getStringList("boards");
            if (boards.isEmpty()) boards = List.of("global");
            holos.put(id.toLowerCase(Locale.ROOT), new Holo(id.toLowerCase(Locale.ROOT), loc, new ArrayList<>(boards),
                    Math.max(0, s.getInt("rotate-seconds", defaultRotate())), clampSize(s.getInt("size", defaultSize()))));
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Holo h : holos.values()) {
            String base = "holograms." + h.id;
            h.loc.save(y.createSection(base + ".location"));
            y.set(base + ".boards", h.boards);
            y.set(base + ".rotate-seconds", h.rotateSeconds);
            y.set(base + ".size", h.size);
        }
        SafeFiles.writeAsync(plugin, file, y.saveToString());
    }

    private int defaultRotate() { return plugin.getConfig().getInt("holograms.rotate-seconds", 8); }
    private int defaultSize() { return plugin.getConfig().getInt("holograms.size", 10); }
    private static int clampSize(int n) { return Math.max(1, Math.min(20, n)); }

    // ---------------- ciclo ----------------

    public void start() {
        // borra restos de una version anterior o de un /reload brusco en los chunks ya cargados
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntitiesByClass(TextDisplay.class)) {
                if (e.getPersistentDataContainer().has(key, PersistentDataType.STRING)) e.remove();
            }
        }
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, 20L);
    }

    public void shutdown() { despawnAll(); }

    private void despawnAll() {
        for (Holo h : holos.values()) {
            if (h.entity != null) h.entity.remove();
            h.entity = null;
            h.lastText = null;
        }
    }

    private void tick() {
        try {
            for (Holo h : holos.values()) update(h);
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                plugin.getLogger().warning("Error actualizando los hologramas de tops: " + t);
            }
        }
    }

    private void update(Holo h) {
        Location l = h.loc.toLocation();
        if (l == null || l.getWorld() == null) return;
        boolean loaded = l.getWorld().isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4);
        if (!loaded) {
            h.entity = null; // el chunk se descargo y la entidad (no persistente) se fue con el
            h.lastText = null;
            return;
        }
        if (h.entity != null && !h.entity.isDead() && !h.entity.isValid()) return; // chunk sin tickear: esperar, no duplicar
        if (h.entity == null || !h.entity.isValid()) {
            if (h.entity != null) h.entity.remove();
            h.entity = spawn(l, h.id);
            h.lastText = null;
        }
        List<String> boards = plugin.leaderboards().expand(h.boards);
        if (boards.isEmpty()) {
            setText(h, "<gold><bold>TOP</bold></gold>\n<gray>Todavia no hay datos\n<dark_gray>(" + String.join(", ", h.boards) + ")");
            return;
        }
        if (h.rotateSeconds > 0 && boards.size() > 1 && ++h.ticks >= h.rotateSeconds) {
            h.ticks = 0;
            h.page++;
        }
        if (h.page >= boards.size()) h.page = 0;
        setText(h, render(boards.get(h.page), h.size, h.page, boards.size()));
    }

    private TextDisplay spawn(Location l, String id) {
        return l.getWorld().spawn(l, TextDisplay.class, d -> {
            d.setPersistent(false);
            d.setBillboard(Display.Billboard.CENTER);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setShadowed(true);
            d.setLineWidth(400);
            d.setViewRange((float) Math.max(0.1, plugin.getConfig().getDouble("holograms.view-range", 1.0)));
            String bg = plugin.getConfig().getString("holograms.background", "#40000000");
            Color c = parseArgb(bg);
            if (c != null) d.setBackgroundColor(c);
            d.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        });
    }

    private static Color parseArgb(String s) {
        try {
            String hex = s.startsWith("#") ? s.substring(1) : s;
            if (hex.length() == 6) hex = "FF" + hex;
            long v = Long.parseLong(hex, 16);
            return Color.fromARGB((int) (v >>> 24) & 0xFF, (int) (v >>> 16) & 0xFF, (int) (v >>> 8) & 0xFF, (int) v & 0xFF);
        } catch (Exception ex) {
            return null;
        }
    }

    private void setText(Holo h, String text) {
        if (text.equals(h.lastText)) return;
        h.lastText = text;
        h.entity.text(Text.mm(text));
    }

    /** Texto de una pagina: titulo, puestos y pie con la pagina actual. */
    private String render(String board, int size, int page, int pages) {
        Leaderboards lb = plugin.leaderboards();
        var cfg = plugin.getConfig();
        String title = cfg.getString("holograms.title", "<gradient:#ffd700:#ff8c00><bold>TOP %board%</bold></gradient>")
                .replace("%board%", lb.displayName(board));
        String line = cfg.getString("holograms.line", "%color%#%pos% <white>%name% <dark_gray>- <yellow>%value%");
        List<String> colors = cfg.getStringList("holograms.position-colors");
        if (colors.isEmpty()) colors = List.of("<gold><bold>", "<white><bold>", "<#cd7f32><bold>");
        String rest = cfg.getString("holograms.other-color", "<gray>");

        StringBuilder sb = new StringBuilder(title).append("\n");
        for (int i = 1; i <= size; i++) {
            Leaderboards.Entry e = lb.at(board, i);
            String color = i <= colors.size() ? colors.get(i - 1) : rest;
            sb.append("\n").append(line
                    .replace("%color%", color)
                    .replace("%pos%", String.valueOf(i))
                    .replace("%name%", e == null ? lb.emptyName() : Text.escape(e.name()))
                    .replace("%value%", e == null ? lb.emptyValue() : String.valueOf(e.value())));
        }
        String footer = pages > 1
                ? cfg.getString("holograms.footer-pages", "<dark_gray>%page%/%pages%")
                : cfg.getString("holograms.footer", "");
        if (footer != null && !footer.isEmpty()) {
            sb.append("\n\n").append(footer.replace("%page%", String.valueOf(page + 1)).replace("%pages%", String.valueOf(pages)));
        }
        return sb.toString();
    }

    // ---------------- comandos ----------------

    public Holo get(String id) { return holos.get(id.toLowerCase(Locale.ROOT)); }

    public Collection<Holo> all() { return holos.values(); }

    public Holo create(String id, Location at, List<String> boards) {
        Holo h = new Holo(id.toLowerCase(Locale.ROOT), LocRef.of(at), new ArrayList<>(boards), defaultRotate(), clampSize(defaultSize()));
        holos.put(h.id, h);
        save();
        update(h);
        return h;
    }

    public boolean remove(String id) {
        Holo h = holos.remove(id.toLowerCase(Locale.ROOT));
        if (h == null) return false;
        if (h.entity != null) h.entity.remove();
        save();
        return true;
    }

    public void move(Holo h, Location to) {
        h.loc = LocRef.of(to);
        if (h.entity != null) h.entity.remove();
        h.entity = null;
        save();
        update(h);
    }

    public void setBoards(Holo h, List<String> boards) {
        h.boards = new ArrayList<>(boards);
        h.page = 0;
        h.ticks = 0;
        save();
        update(h);
    }

    public void setRotate(Holo h, int seconds) {
        h.rotateSeconds = Math.max(0, seconds);
        save();
    }

    public void setSize(Holo h, int size) {
        h.size = clampSize(size);
        save();
        update(h);
    }

    /** Para /practice reload: vuelve a crear las entidades con la config nueva. */
    public void reload() {
        load();
    }
}
