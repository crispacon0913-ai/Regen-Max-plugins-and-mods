package com.lostworld.practicelite.forge;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.lite.Limits;
import com.lostworld.practicelite.util.Items;
import com.lostworld.practicelite.util.SafeFiles;
import com.lostworld.practicelite.util.Text;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Forja de la version Lite. Los trims y tintes son objetos que se gastan: cada pieza (casco, pechera, pantalones,
 * botas) se forja aparte en un yunque. Se consiguen con la recompensa de bienvenida y con fragmentos (1 cada N
 * partidas; 5 fragmentos en el altar de fusion = una caja con trims y un tinte).
 * Limites fijos de la Lite: 3 patrones, 3 tintes y 3 piezas forjadas por jugador.
 * Configuracion: config.yml -> forja. Lugares: forja.yml. Datos de jugadores: forja-jugadores.yml.
 */
public class ForgeManager implements CommandExecutor, TabCompleter {

    public static final String[] SLOTS = {"casco", "pechera", "pantalones", "botas"};
    public static final String[] SLOT_NAMES = {"Casco", "Pechera", "Pantalones", "Botas"};

    /** Lo de un jugador. */
    public static final class Data {
        final Map<String, Integer> items = new HashMap<>();   // "trim:PATRON" / "tinte:MAT" / "fragmento"
        final Map<Integer, String> pieces = new HashMap<>();  // ranura -> "patron:mineral" (se lleva puesta)
        boolean rewardClaimed;
        int games;

        public int item(String key) { return items.getOrDefault(key, 0); }

        void add(String key, int n) {
            int v = item(key) + n;
            if (v <= 0) items.remove(key);
            else items.put(key, v);
        }
    }

    private final PracticePlugin plugin;
    private final File file, dataFile;
    private final Map<UUID, Data> data = new HashMap<>();
    private boolean dirty;
    private String zoneWorld;
    private int[] zoneMin, zoneMax;
    private Location spawn;
    final Map<String, ForgeStation> stations = new LinkedHashMap<>();
    final Map<String, FusionAltar> altars = new LinkedHashMap<>();
    private final Set<UUID> inZone = new HashSet<>();
    private final Map<UUID, Location[]> selecting = new HashMap<>();

    public ForgeManager(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "forja.yml");
        this.dataFile = new File(plugin.getDataFolder(), "forja-jugadores.yml");
    }

    // =====================================================================
    //  Config
    // =====================================================================

    ConfigurationSection cfg() {
        ConfigurationSection c = plugin.getConfig().getConfigurationSection("forja");
        return c != null ? c : plugin.getConfig().createSection("forja");
    }

    public boolean enabled() { return cfg().getBoolean("enabled", true); }

    public double scale() { return Math.max(0.4, Math.min(2.0, cfg().getDouble("tamano", 1.0))); }

    public int stationCount() { return stations.size(); }

    public int altarCount() { return altars.size(); }

    // =====================================================================
    //  Datos de jugadores
    // =====================================================================

    public Data get(UUID id) { return data.computeIfAbsent(id, k -> new Data()); }

    void markDirty() { dirty = true; }

    private void loadData() {
        data.clear();
        YamlConfiguration y = SafeFiles.load(plugin, dataFile);
        ConfigurationSection root = y.getConfigurationSection("jugadores");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                continue;
            }
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            Data d = new Data();
            ConfigurationSection inv = s.getConfigurationSection("inventario");
            if (inv != null) for (String k : inv.getKeys(false)) {
                int n = inv.getInt(k);
                if (n > 0) d.items.put(k.replaceFirst("_", ":"), n);
            }
            ConfigurationSection pc = s.getConfigurationSection("piezas");
            if (pc != null) for (int i = 0; i < 4; i++) {
                String v = pc.getString(SLOTS[i]);
                if (v != null && v.contains(":") && d.pieces.size() < Limits.MAX_FORGED_PIECES) d.pieces.put(i, v);
            }
            d.rewardClaimed = s.getBoolean("recompensa");
            d.games = s.getInt("partidas");
            data.put(id, d);
        }
    }

    private String dataYaml() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, Data> e : data.entrySet()) {
            Data d = e.getValue();
            String base = "jugadores." + e.getKey() + ".";
            for (Map.Entry<String, Integer> it : d.items.entrySet()) y.set(base + "inventario." + it.getKey().replace(':', '_'), it.getValue());
            for (Map.Entry<Integer, String> pc : d.pieces.entrySet()) y.set(base + "piezas." + SLOTS[pc.getKey()], pc.getValue());
            if (d.rewardClaimed) y.set(base + "recompensa", true);
            if (d.games > 0) y.set(base + "partidas", d.games);
        }
        return y.saveToString();
    }

    public void saveAsync() {
        if (!dirty) return;
        dirty = false;
        SafeFiles.writeAsync(plugin, dataFile, dataYaml());
    }

    public void saveNow() {
        SafeFiles.write(plugin, dataFile, dataYaml());
        dirty = false;
    }

    // =====================================================================
    //  Inventario
    // =====================================================================

    public int trims(UUID id, String pattern) { return get(id).item("trim:" + pattern); }
    public int dyes(UUID id, String mat) { return get(id).item("tinte:" + mat); }
    public int fragments(UUID id) { return get(id).item("fragmento"); }

    public void give(UUID id, String key, int n) {
        get(id).add(key, n);
        markDirty();
    }

    /** Patrones activos de los que tiene al menos un trim. */
    public List<String> ownedPatterns(UUID id) {
        List<String> out = new ArrayList<>();
        for (String pat : plugin.trims().availablePatterns()) if (trims(id, pat) > 0) out.add(pat);
        return out;
    }

    public List<String> ownedDyes(UUID id) {
        List<String> out = new ArrayList<>();
        for (String m : plugin.trims().availableMaterials()) if (dyes(id, m) > 0) out.add(m);
        return out;
    }

    public int totalTrims(UUID id) {
        int n = 0;
        for (String pat : plugin.trims().availablePatterns()) n += trims(id, pat);
        return n;
    }

    public int totalDyes(UUID id) {
        int n = 0;
        for (String m : plugin.trims().availableMaterials()) n += dyes(id, m);
        return n;
    }

    // =====================================================================
    //  Piezas forjadas
    // =====================================================================

    public String wearing(UUID id, int slot) { return get(id).pieces.get(slot); }

    public int forgedCount(UUID id) { return get(id).pieces.size(); }

    /** Puede forjar en esa ranura: ya la tiene (se reforja) o aun no llega a las 3 piezas. */
    public boolean slotAllowed(UUID id, int slot) {
        Data d = get(id);
        return d.pieces.containsKey(slot) || d.pieces.size() < Limits.MAX_FORGED_PIECES;
    }

    public ArmorTrim wornTrim(UUID id, int slot) {
        if (slot < 0 || slot > 3) return null;
        String w = wearing(id, slot);
        if (w == null) return null;
        String[] pm = w.split(":", 2);
        if (pm.length < 2 || !plugin.trims().isPattern(pm[0]) || !plugin.trims().isMaterial(pm[1])) return null;
        return trim(pm[0], pm[1]);
    }

    public static ArmorTrim trim(String pattern, String mat) {
        if (pattern == null || mat == null) return null;
        TrimPattern tp = Registry.TRIM_PATTERN.get(NamespacedKey.minecraft(pattern));
        TrimMaterial tm = Registry.TRIM_MATERIAL.get(NamespacedKey.minecraft(mat));
        return tp == null || tm == null ? null : new ArmorTrim(tm, tp);
    }

    public static String pieceName(String patMat) {
        if (patMat == null) return "<gray>Sin trim";
        String[] pm = patMat.split(":", 2);
        return "<aqua>" + cap(pm[0]) + " <gray>+ <white>" + (pm.length > 1 ? matName(pm[1]) : "-");
    }

    /** Gasta 1 trim y 1 tinte y guarda la pieza (reemplaza la de esa ranura). false si le falta algo o llego al limite. */
    public boolean forge(Player p, int slot, String pattern, String mat) {
        UUID id = p.getUniqueId();
        if (!plugin.trims().isPattern(pattern) || !plugin.trims().isMaterial(mat) || trim(pattern, mat) == null) return false;
        if (trims(id, pattern) <= 0 || dyes(id, mat) <= 0) {
            Text.error(p, "Te falta el trim o el tinte. Consiguelos con fragmentos (1 cada " + gamesPerFragment() + " partidas).");
            return false;
        }
        if (!slotAllowed(id, slot)) {
            plugin.pro().limitReached(p, "Ya tienes " + Limits.MAX_FORGED_PIECES + " piezas forjadas, el maximo de la version Lite. Reforja una de ellas o quita una con /forja quitar PIEZA.");
            return false;
        }
        Data d = get(id);
        d.add("trim:" + pattern, -1);
        d.add("tinte:" + mat, -1);
        d.pieces.put(slot, pattern + ":" + mat);
        markDirty();
        return true;
    }

    public boolean removePiece(UUID id, int slot) {
        if (get(id).pieces.remove(slot) == null) return false;
        markDirty();
        return true;
    }

    // =====================================================================
    //  Recompensa de bienvenida
    // =====================================================================

    public boolean rewardAvailable(Player p) {
        return enabled() && cfg().getBoolean("bienvenida.enabled", true) && !get(p.getUniqueId()).rewardClaimed;
    }

    public void claimReward(Player p) {
        if (!rewardAvailable(p)) return;
        Data d = get(p.getUniqueId());
        d.rewardClaimed = true;
        List<String> pats = plugin.trims().availablePatterns(), mats = plugin.trims().availableMaterials();
        List<String> got = new ArrayList<>();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < Math.max(0, cfg().getInt("bienvenida.trims", 2)) && !pats.isEmpty(); i++) {
            String pat = pats.get(r.nextInt(pats.size()));
            d.add("trim:" + pat, 1);
            got.add("<aqua>1 trim " + cap(pat));
        }
        for (int i = 0; i < Math.max(0, cfg().getInt("bienvenida.tintes", 2)) && !mats.isEmpty(); i++) {
            String m = mats.get(r.nextInt(mats.size()));
            d.add("tinte:" + m, 1);
            got.add("<white>1 tinte " + matName(m));
        }
        markDirty();
        p.showTitle(Title.title(Text.mm("<gold><bold>🎁 ¡Recompensa!"), Text.mm("<white>Lleva tus trims y tintes a la forja"),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2500), Duration.ofMillis(500))));
        Text.ok(p, "Recibiste: " + String.join("<gray>, ", got) + "<green>. Ve a la <white>forja</white> (/forja) para crear tus piezas.");
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
    }

    // =====================================================================
    //  Fragmentos
    // =====================================================================

    public int fusionCost() { return Math.max(1, cfg().getInt("fusion.fragmentos", 5)); }

    public int gamesPerFragment() { return Math.max(1, cfg().getInt("fragmentos.cada-partidas", 10)); }

    /** Partida terminada: cada N partidas, 1 fragmento. */
    public void countGame(Player p) {
        if (!enabled() || !cfg().getBoolean("fragmentos.enabled", true)) return;
        Data d = get(p.getUniqueId());
        d.games++;
        markDirty();
        int need = gamesPerFragment();
        if (d.games < need) return;
        d.games = 0;
        d.add("fragmento", 1);
        int have = d.item("fragmento");
        int cost = fusionCost();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            p.showTitle(Title.title(Text.mm("<light_purple><bold>✦ Fragmento"), Text.mm("<gray>" + have + "/" + cost + (have >= cost ? " <green>¡Ve al altar de fusion!" : "")),
                    Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(1800), Duration.ofMillis(400))));
            p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 0.9f, 1.3f);
            Text.ok(p, "Ganaste un <light_purple>fragmento</light_purple> (" + have + "/" + cost + "). "
                    + (have >= cost ? "Abre una caja en el <white>altar de fusion</white> de la forja." : "Sale uno cada " + need + " partidas."));
        }, 40L);
    }

    // =====================================================================
    //  Zona y forjas (forja.yml)
    // =====================================================================

    public void load() {
        for (ForgeStation s : stations.values()) s.end(false);
        stations.clear();
        for (FusionAltar a : altars.values()) a.end();
        altars.clear();
        YamlConfiguration y = SafeFiles.load(plugin, file);
        zoneWorld = y.getString("zona.mundo");
        zoneMin = zoneMax = null;
        if (zoneWorld != null && y.isList("zona.min") && y.isList("zona.max")) {
            zoneMin = y.getIntegerList("zona.min").stream().mapToInt(Integer::intValue).toArray();
            zoneMax = y.getIntegerList("zona.max").stream().mapToInt(Integer::intValue).toArray();
            if (zoneMin.length != 3 || zoneMax.length != 3) zoneMin = zoneMax = null;
        }
        spawn = readLoc(y.getConfigurationSection("spawn"));
        ConfigurationSection st = y.getConfigurationSection("estaciones");
        if (st != null) for (String id : st.getKeys(false)) {
            Location l = readLoc(st.getConfigurationSection(id));
            if (l != null) stations.put(id.toLowerCase(Locale.ROOT), new ForgeStation(plugin, this, id.toLowerCase(Locale.ROOT), l));
        }
        ConfigurationSection fu = y.getConfigurationSection("fusion");
        if (fu != null) for (String id : fu.getKeys(false)) {
            Location l = readLoc(fu.getConfigurationSection(id));
            if (l != null) altars.put(id.toLowerCase(Locale.ROOT), new FusionAltar(plugin, this, id.toLowerCase(Locale.ROOT), l));
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        if (zoneWorld != null && zoneMin != null) {
            y.set("zona.mundo", zoneWorld);
            y.set("zona.min", List.of(zoneMin[0], zoneMin[1], zoneMin[2]));
            y.set("zona.max", List.of(zoneMax[0], zoneMax[1], zoneMax[2]));
        }
        if (spawn != null) writeLoc(y.createSection("spawn"), spawn);
        for (ForgeStation s : stations.values()) writeLoc(y.createSection("estaciones." + s.id), s.anvil);
        for (FusionAltar a : altars.values()) writeLoc(y.createSection("fusion." + a.id), a.block);
        SafeFiles.write(plugin, file, y.saveToString());
    }

    private static Location readLoc(ConfigurationSection s) {
        if (s == null) return null;
        World w = Bukkit.getWorld(s.getString("mundo", ""));
        if (w == null) return null;
        return new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), (float) s.getDouble("yaw"), 0f);
    }

    private static void writeLoc(ConfigurationSection s, Location l) {
        s.set("mundo", l.getWorld().getName());
        s.set("x", l.getX());
        s.set("y", l.getY());
        s.set("z", l.getZ());
        s.set("yaw", (double) l.getYaw());
    }

    public boolean inZone(Location l) {
        if (zoneMin == null || l.getWorld() == null || !l.getWorld().getName().equals(zoneWorld)) return false;
        return l.getX() >= zoneMin[0] && l.getX() < zoneMax[0] + 1 && l.getY() >= zoneMin[1] && l.getY() < zoneMax[1] + 1
                && l.getZ() >= zoneMin[2] && l.getZ() < zoneMax[2] + 1;
    }

    public boolean isInZone(UUID id) { return inZone.contains(id); }

    ForgeStation stationAt(Block b) {
        for (ForgeStation s : stations.values()) {
            Location a = s.anvil;
            if (a.getWorld() == b.getWorld() && a.getBlockX() == b.getX() && a.getBlockY() == b.getY() && a.getBlockZ() == b.getZ()) return s;
        }
        return null;
    }

    FusionAltar altarAt(Block b) {
        for (FusionAltar a : altars.values()) {
            Location l = a.block;
            if (l.getWorld() == b.getWorld() && l.getBlockX() == b.getX() && l.getBlockY() == b.getY() && l.getBlockZ() == b.getZ()) return a;
        }
        return null;
    }

    ForgeStation sessionOf(UUID id) {
        for (ForgeStation s : stations.values()) if (s.user != null && s.user.getUniqueId().equals(id)) return s;
        return null;
    }

    /** Lleva al jugador a la zona de forja (menu principal o /forja). */
    public void sendToForge(Player p) {
        if (!enabled()) {
            Text.error(p, "La forja esta desactivada.");
            return;
        }
        Location to = spawn;
        if (to == null && !stations.isEmpty()) to = stations.values().iterator().next().standPoint();
        if (to == null) {
            Text.error(p, "La forja todavia no esta armada (el admin la pone con /forja).");
            return;
        }
        p.teleport(to);
        p.playSound(to, Sound.BLOCK_ANVIL_PLACE, 0.5f, 1.2f);
    }

    // =====================================================================
    //  Ciclo
    // =====================================================================

    public void start() {
        loadData();
        Bukkit.getPluginManager().registerEvents(new ForgeListener(plugin, this), plugin);
        load();
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickZone, 10L, 5L);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (ForgeStation s : stations.values()) s.tick();
            for (FusionAltar a : altars.values()) a.tick();
        }, 1L, 1L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::saveAsync, 20L * 60, 20L * 60);
    }

    public void shutdown() {
        for (ForgeStation s : stations.values()) s.end(false);
        for (FusionAltar a : altars.values()) a.end();
    }

    private void tickZone() {
        if (!enabled()) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            boolean busy = plugin.matches().isInMatch(id) || plugin.ffa().isIn(id) || plugin.menu().isOpen(p);
            boolean now = !busy && inZone(p.getLocation());
            boolean was = inZone.contains(id);
            if (now && was) Items.strip(p);
            if (now == was) continue;
            if (now) enter(p);
            else exit(p, busy);
        }
        inZone.removeIf(id -> Bukkit.getPlayer(id) == null);
    }

    private void enter(Player p) {
        inZone.add(p.getUniqueId());
        Items.strip(p);
        p.sendActionBar(Text.mm(cfg().getString("mensaje-entrar", "<gold>⚒ Zona de forja</gold> <gray>· clic derecho en un yunque libre para forjar")));
        p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.3f, 1.4f);
    }

    void exit(Player p, boolean busy) {
        if (!inZone.remove(p.getUniqueId())) return;
        ForgeStation s = sessionOf(p.getUniqueId());
        if (s != null) s.end(false);
        if (!busy && p.isOnline() && plugin.isLobbyWorld(p.getWorld())) plugin.lobby().giveItems(p);
    }

    void onQuit(Player p) {
        ForgeStation s = sessionOf(p.getUniqueId());
        if (s != null) s.end(false);
        inZone.remove(p.getUniqueId());
        selecting.remove(p.getUniqueId());
    }

    /** Resumen del inventario de forja en el chat (/forja inventario). */
    public void showInventory(Player p) {
        UUID id = p.getUniqueId();
        Text.info(p, "<gold><bold>Tu inventario de forja");
        List<String> t = new ArrayList<>(), d = new ArrayList<>();
        for (String pat : plugin.trims().availablePatterns()) t.add("<aqua>" + cap(pat) + " <white>x" + trims(id, pat));
        for (String m : plugin.trims().availableMaterials()) d.add("<white>" + matName(m) + " x" + dyes(id, m));
        Text.info(p, "<gray>Trims: " + String.join("<gray>, ", t));
        Text.info(p, "<gray>Tintes: " + String.join("<gray>, ", d));
        Text.info(p, "<gray>Fragmentos: <light_purple>" + fragments(id) + "/" + fusionCost() + " <gray>(partidas para el siguiente: "
                + (gamesPerFragment() - get(id).games) + ")");
        Text.info(p, "<gray>Piezas forjadas (" + forgedCount(id) + "/" + Limits.MAX_FORGED_PIECES + "):");
        for (int i = 0; i < 4; i++) Text.info(p, "  <white>" + SLOT_NAMES[i] + ": " + pieceName(wearing(id, i)));
    }

    // =====================================================================
    //  /forja
    // =====================================================================

    private static int slotArg(String s) {
        for (int i = 0; i < 4; i++) if (SLOTS[i].equalsIgnoreCase(s)) return i;
        return -1;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        boolean admin = sender.hasPermission("practice.admin");
        String first = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
        // comandos de jugador
        if (args.length == 0 || first.equals("recompensa") && args.length == 1 || first.equals("inventario") || first.equals("quitar")
                || first.equals("ir") || !admin) {
            if (!(sender instanceof Player p)) {
                Text.error(sender, "Solo jugadores.");
                return true;
            }
            switch (first) {
                case "recompensa" -> {
                    if (rewardAvailable(p)) claimReward(p);
                    else Text.info(p, "Ya reclamaste tu recompensa de bienvenida.");
                    return true;
                }
                case "inventario", "inv" -> {
                    showInventory(p);
                    return true;
                }
                case "quitar" -> {
                    int slot = args.length > 1 ? slotArg(args[1]) : -1;
                    if (slot < 0) {
                        Text.info(p, "<white>/forja quitar casco|pechera|pantalones|botas</white> <gray>- borra esa pieza forjada para hacer otra");
                        return true;
                    }
                    if (removePiece(p.getUniqueId(), slot)) Text.ok(p, SLOT_NAMES[slot] + " forjado borrado. Ahora tienes " + forgedCount(p.getUniqueId()) + "/" + Limits.MAX_FORGED_PIECES + " piezas.");
                    else Text.error(p, "No tienes " + SLOT_NAMES[slot].toLowerCase(Locale.ROOT) + " forjado.");
                    return true;
                }
                default -> { }
            }
            if (plugin.matches().isInMatch(p.getUniqueId()) || plugin.ffa().isIn(p.getUniqueId())) {
                Text.error(p, "No puedes ir a la forja en una partida.");
                return true;
            }
            if (plugin.menu().isOpen(p)) plugin.menu().close(p, false);
            if (!plugin.isLobbyWorld(p.getWorld())) plugin.lobby().sendToLobby(p);
            sendToForge(p);
            return true;
        }
        Player p = sender instanceof Player pl ? pl : null;
        switch (first) {
            case "zona" -> {
                if (p == null || args.length < 2) {
                    Text.info(sender, "<white>/forja zona pos1|pos2</white> <gray>- marca las esquinas del cuboide donde estas parado");
                    return true;
                }
                Location[] sel = selecting.computeIfAbsent(p.getUniqueId(), k -> new Location[2]);
                int i = args[1].equalsIgnoreCase("pos2") ? 1 : 0;
                sel[i] = p.getLocation().getBlock().getLocation();
                Text.ok(p, "Esquina " + (i + 1) + " marcada en " + sel[i].getBlockX() + " " + sel[i].getBlockY() + " " + sel[i].getBlockZ() + ".");
                if (sel[0] != null && sel[1] != null) {
                    if (sel[0].getWorld() != sel[1].getWorld()) {
                        Text.error(p, "Las dos esquinas tienen que estar en el mismo mundo.");
                        return true;
                    }
                    zoneWorld = sel[0].getWorld().getName();
                    zoneMin = new int[]{Math.min(sel[0].getBlockX(), sel[1].getBlockX()), Math.min(sel[0].getBlockY(), sel[1].getBlockY()), Math.min(sel[0].getBlockZ(), sel[1].getBlockZ())};
                    zoneMax = new int[]{Math.max(sel[0].getBlockX(), sel[1].getBlockX()), Math.max(sel[0].getBlockY(), sel[1].getBlockY()), Math.max(sel[0].getBlockZ(), sel[1].getBlockZ())};
                    selecting.remove(p.getUniqueId());
                    save();
                    Text.ok(p, "Zona de forja guardada (" + (zoneMax[0] - zoneMin[0] + 1) + "x" + (zoneMax[1] - zoneMin[1] + 1) + "x" + (zoneMax[2] - zoneMin[2] + 1)
                            + "). Tip: incluye unos bloques de alto para que no se salgan al saltar.");
                }
            }
            case "spawn", "aqui" -> {
                if (p == null) return true;
                spawn = p.getLocation().clone();
                save();
                Text.ok(p, "Punto de llegada de la forja guardado aqui (boton Forja del menu y /forja).");
            }
            case "estacion", "forja" -> {
                if (p == null || args.length < 2) {
                    Text.info(sender, "<white>/forja estacion crear NOMBRE</white> <gray>- mirando al yunque, parado donde se pone el jugador");
                    Text.info(sender, "<white>/forja estacion quitar NOMBRE</white> <gray>| <white>/forja estacion lista");
                    return true;
                }
                String act = args[1].toLowerCase(Locale.ROOT);
                if (act.equals("lista")) {
                    if (stations.isEmpty()) Text.info(p, "No hay forjas.");
                    for (ForgeStation s : stations.values()) {
                        Location a = s.anvil;
                        Text.info(p, "<white>" + s.id + "</white> <gray>" + a.getWorld().getName() + " " + a.getBlockX() + " " + a.getBlockY() + " " + a.getBlockZ()
                                + (s.user != null ? " <yellow>(en uso: " + s.user.getName() + ")" : ""));
                    }
                    return true;
                }
                if (args.length < 3) {
                    Text.error(p, "Falta el nombre.");
                    return true;
                }
                String id = args[2].toLowerCase(Locale.ROOT);
                if (act.equals("quitar") || act.equals("borrar")) {
                    ForgeStation s = stations.remove(id);
                    if (s == null) Text.error(p, "No existe la forja " + id + ".");
                    else {
                        s.end(false);
                        save();
                        Text.ok(p, "Forja " + id + " quitada (el yunque queda, quitalo tu si quieres).");
                    }
                    return true;
                }
                Block b = p.getTargetBlockExact(6);
                if (b == null || !b.getType().name().contains("ANVIL")) {
                    Text.error(p, "Mira a un yunque (a menos de 6 bloques). Ponte donde quieres que se pare el jugador.");
                    return true;
                }
                if (stationAt(b) != null) {
                    Text.error(p, "Ese yunque ya es la forja " + stationAt(b).id + ".");
                    return true;
                }
                Location a = b.getLocation();
                double dx = p.getLocation().getX() - (b.getX() + 0.5), dz = p.getLocation().getZ() - (b.getZ() + 0.5);
                float yaw = (float) Math.toDegrees(Math.atan2(dx, -dz));
                yaw = Math.round(yaw / 90f) * 90f;
                a.setYaw(yaw);
                ForgeStation old = stations.put(id, new ForgeStation(plugin, this, id, a));
                if (old != null) old.end(false);
                save();
                Text.ok(p, "Forja <white>" + id + "</white> creada. Los jugadores le dan clic derecho al yunque para usarla (uno a la vez).");
                if (zoneMin == null || !inZone(a)) Text.info(p, "<yellow>Ojo:</yellow> el yunque no esta dentro de la zona de forja (/forja zona pos1|pos2).");
            }
            case "fusion" -> {
                if (p == null || args.length < 2) {
                    Text.info(sender, "<white>/forja fusion crear NOMBRE</white> <gray>- mirando al bloque del altar (un vault, un caldero, lo que quieras)");
                    Text.info(sender, "<white>/forja fusion quitar NOMBRE</white> <gray>| <white>/forja fusion lista");
                    return true;
                }
                String act = args[1].toLowerCase(Locale.ROOT);
                if (act.equals("lista")) {
                    if (altars.isEmpty()) Text.info(p, "No hay altares de fusion.");
                    for (FusionAltar a : altars.values())
                        Text.info(p, "<white>" + a.id + "</white> <gray>" + a.block.getWorld().getName() + " " + a.block.getBlockX() + " " + a.block.getBlockY() + " " + a.block.getBlockZ());
                    return true;
                }
                if (args.length < 3) {
                    Text.error(p, "Falta el nombre.");
                    return true;
                }
                String id = args[2].toLowerCase(Locale.ROOT);
                if (act.equals("quitar") || act.equals("borrar")) {
                    FusionAltar a = altars.remove(id);
                    if (a == null) Text.error(p, "No existe el altar " + id + ".");
                    else {
                        a.end();
                        save();
                        Text.ok(p, "Altar " + id + " quitado.");
                    }
                    return true;
                }
                Block b = p.getTargetBlockExact(6);
                if (b == null || b.getType().isAir()) {
                    Text.error(p, "Mira al bloque del altar (a menos de 6 bloques).");
                    return true;
                }
                FusionAltar old = altars.put(id, new FusionAltar(plugin, this, id, b.getLocation()));
                if (old != null) old.end();
                save();
                Text.ok(p, "Altar de fusion <white>" + id + "</white> creado en " + b.getType().name().toLowerCase(Locale.ROOT)
                        + ". Clic derecho con " + fusionCost() + " fragmentos abre una caja.");
            }
            case "dar" -> {
                if (args.length < 3) {
                    Text.info(sender, "<white>/forja dar JUGADOR trim:PATRON|tinte:MINERAL|fragmento [N]");
                    return true;
                }
                org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(args[1]);
                if (op == null) {
                    Text.error(sender, "No conozco a ese jugador.");
                    return true;
                }
                String key = args[2].toLowerCase(Locale.ROOT);
                boolean valid = key.equals("fragmento") || key.startsWith("trim:") && plugin.trims().isPattern(key.substring(5))
                        || key.startsWith("tinte:") && plugin.trims().isMaterial(key.substring(6));
                if (!valid) {
                    Text.error(sender, "Item: fragmento, trim:" + String.join("|trim:", plugin.trims().availablePatterns())
                            + " o tinte:" + String.join("|tinte:", plugin.trims().availableMaterials()) + ".");
                    return true;
                }
                int n = 1;
                try {
                    if (args.length > 3) n = Integer.parseInt(args[3]);
                } catch (NumberFormatException ignored) {
                }
                give(op.getUniqueId(), key, n);
                Text.ok(sender, op.getName() + " ahora tiene " + get(op.getUniqueId()).item(key) + " de " + key + ".");
            }
            case "recompensa" -> {
                org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(args[1]);
                if (op == null) {
                    Text.error(sender, "No conozco a ese jugador.");
                    return true;
                }
                get(op.getUniqueId()).rewardClaimed = false;
                markDirty();
                Text.ok(sender, op.getName() + " puede volver a reclamar la recompensa de bienvenida.");
            }
            default -> {
                Text.info(sender, "<gold>Forja</gold> <gray>(guia: GUIA-LITE.md)");
                Text.info(sender, "<white>/forja</white> <gray>- ir a la forja | <white>/forja inventario</white> | <white>/forja quitar PIEZA</white> | <white>/forja recompensa</white>");
                Text.info(sender, "<white>/forja zona pos1|pos2</white> <gray>- cuboide donde desaparecen los items de duelo");
                Text.info(sender, "<white>/forja spawn</white> <gray>- punto de llegada");
                Text.info(sender, "<white>/forja estacion crear|quitar|lista NOMBRE</white>");
                Text.info(sender, "<white>/forja fusion crear|quitar|lista NOMBRE</white> <gray>- altar de fusion de fragmentos");
                Text.info(sender, "<white>/forja dar JUGADOR trim:PATRON|tinte:MINERAL|fragmento [N]</white>");
                Text.info(sender, "<white>/forja recompensa JUGADOR</white> <gray>- deja reclamar otra vez la de bienvenida");
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> player = List.of("inventario", "quitar", "recompensa", "ir");
        if (args.length == 2 && args[0].equalsIgnoreCase("quitar")) return filter(List.of(SLOTS), args[1]);
        if (!sender.hasPermission("practice.admin")) return args.length == 1 ? filter(player, args[0]) : List.of();
        if (args.length == 1) {
            List<String> all = new ArrayList<>(player);
            all.addAll(List.of("zona", "spawn", "estacion", "fusion", "dar"));
            return filter(all, args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("zona")) return filter(List.of("pos1", "pos2"), args[1]);
        if (args.length == 2 && (args[0].equalsIgnoreCase("estacion") || args[0].equalsIgnoreCase("fusion"))) return filter(List.of("crear", "quitar", "lista"), args[1]);
        if (args.length == 3 && args[0].equalsIgnoreCase("fusion") && args[1].equalsIgnoreCase("quitar")) return filter(new ArrayList<>(altars.keySet()), args[2]);
        if (args.length == 3 && args[0].equalsIgnoreCase("estacion") && args[1].equalsIgnoreCase("quitar")) return filter(new ArrayList<>(stations.keySet()), args[2]);
        if (args.length == 3 && args[0].equalsIgnoreCase("dar")) {
            List<String> o = new ArrayList<>();
            o.add("fragmento");
            for (String pat : plugin.trims().availablePatterns()) o.add("trim:" + pat);
            for (String m : plugin.trims().availableMaterials()) o.add("tinte:" + m);
            return filter(o, args[2]);
        }
        return null;
    }

    private static List<String> filter(List<String> opts, String start) {
        List<String> out = new ArrayList<>();
        for (String o : opts) if (o.startsWith(start.toLowerCase(Locale.ROOT))) out.add(o);
        return out;
    }

    // =====================================================================
    //  Utilidades
    // =====================================================================

    public static String cap(String s) {
        if (s == null || s.isEmpty()) return "";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public static String matName(String mat) {
        return switch (mat) {
            case "quartz" -> "Cuarzo";
            case "iron" -> "Hierro";
            case "netherite" -> "Netherita";
            case "redstone" -> "Redstone";
            case "copper" -> "Cobre";
            case "gold" -> "Oro";
            case "emerald" -> "Esmeralda";
            case "diamond" -> "Diamante";
            case "lapis" -> "Lapislázuli";
            case "amethyst" -> "Amatista";
            case "resin" -> "Resina";
            default -> cap(mat);
        };
    }

    /** Color de fondo de la vista previa segun el tinte (RGB). */
    public static int dyeColor(String mat) {
        return switch (mat == null ? "" : mat) {
            case "quartz" -> 0xe8e2d6;
            case "iron" -> 0xb9c2c4;
            case "netherite" -> 0x4a3f40;
            case "redstone" -> 0xb3170c;
            case "copper" -> 0xc46d47;
            case "gold" -> 0xe8c43a;
            case "emerald" -> 0x1fae4a;
            case "diamond" -> 0x4fd8d0;
            case "lapis" -> 0x2a4fa8;
            case "amethyst" -> 0x9a5cc6;
            case "resin" -> 0xe07a1a;
            default -> 0x303040;
        };
    }
}
