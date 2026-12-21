package com.lostworld.practice.forge;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.progress.Mission;
import com.lostworld.practice.progress.PlayerProgress;
import com.lostworld.practice.progress.ProgressManager;
import com.lostworld.practice.progress.Rarity;
import com.lostworld.practice.trim.TrimManager;
import com.lostworld.practice.util.Items;
import com.lostworld.practice.util.SafeFiles;
import com.lostworld.practice.util.Text;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * v2.1: trims y tintes son objetos que se gastan; cada pieza (casco, pechera, pantalones, botas) se forja aparte
 * en una forja con yunque dentro de la zona de forja. Configuracion: retos.yml -> forja. Lugares: forja.yml.
 */
public class ForgeManager implements CommandExecutor, TabCompleter {

    public static final String[] SLOTS = {"casco", "pechera", "pantalones", "botas"};
    public static final String[] SLOT_NAMES = {"Casco", "Pechera", "Pantalones", "Botas"};

    private final PracticePlugin plugin;
    private final File file;
    // zona de forja (cuboide)
    private String zoneWorld;
    private int[] zoneMin, zoneMax;
    private Location spawn;
    final Map<String, ForgeStation> stations = new LinkedHashMap<>();
    final Map<String, FusionAltar> altars = new LinkedHashMap<>();
    private final Set<UUID> inZone = new HashSet<>();
    private final Map<UUID, Location[]> selecting = new java.util.HashMap<>();
    private ForgeListener listener;
    private final ForgeHall hall;
    private Location hallOrigin;

    public ForgeManager(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "forja.yml");
        this.hall = new ForgeHall(plugin, this);
    }

    // =====================================================================
    //  Config
    // =====================================================================

    private YamlConfiguration cfg() { return plugin.progress().config(); }

    List<String> muebles() { return cfg().getStringList("forja.muebles"); }

    public boolean enabled() { return plugin.progress() != null && plugin.progress().enabled() && cfg().getBoolean("forja.enabled"); }

    public int trimPrice(Rarity r) { return Math.max(0, cfg().getInt("forja.precio-trim." + r.key())); }

    public int dyePrice(String mat) {
        ConfigurationSection s = plugin.progress().section("forja.precio-tinte");
        return s == null ? 15 : Math.max(0, s.getInt(mat, 15));
    }

    public Rarity rarity(String pattern) {
        Mission m = plugin.progress().mission(pattern);
        return m == null ? Rarity.COMUN : m.rarity();
    }

    /** Puede comprar trims de ese patron: comunes siempre; el resto desbloqueado (mision, rango, caja) o admin. */
    public boolean unlocked(Player p, String pattern) {
        if (rarity(pattern) == Rarity.COMUN && cfg().getBoolean("forja.comunes-libres")) return true;
        return plugin.progress().patternAllowed(p, pattern);
    }

    public double scale() { return Math.max(0.4, Math.min(2.0, cfg().getDouble("forja.tamano"))); }

    // =====================================================================
    //  Inventario
    // =====================================================================

    public int trims(UUID id, String pattern) { return plugin.progress().get(id).item("trim:" + pattern); }
    public int dyes(UUID id, String mat) { return plugin.progress().get(id).item("tinte:" + mat); }
    public int fragments(UUID id) { return plugin.progress().get(id).item("fragmento"); }

    public void give(UUID id, String key, int n) {
        plugin.progress().get(id).addItem(key, n);
        plugin.progress().markDirty();
    }

    public boolean buyTrim(Player p, String pattern) {
        ProgressManager pm = plugin.progress();
        if (!unlocked(p, pattern)) {
            Mission m = pm.mission(pattern);
            Text.error(p, "Ese patron esta bloqueado. " + (m == null ? "" : "Mision: <white>" + m.text() + "</white> (en Misiones) o sacalo de una caja de fragmentos."));
            pm.sound(p, Sound.ENTITY_VILLAGER_NO, 1f);
            return false;
        }
        int price = trimPrice(rarity(pattern));
        if (!pm.spend(p, price)) {
            Text.error(p, "Te faltan almas: el trim cuesta <aqua>" + price + "</aqua>, tienes <aqua>" + pm.get(p.getUniqueId()).almas + "</aqua>.");
            pm.sound(p, Sound.ENTITY_VILLAGER_NO, 1f);
            return false;
        }
        give(p.getUniqueId(), "trim:" + pattern, 1);
        Text.ok(p, "Compraste 1 trim " + rarity(pattern).color() + ProgressManager.cap(pattern) + "<green>. Llevalo a la forja para usarlo en una pieza.");
        pm.sound(p, Sound.ENTITY_PLAYER_LEVELUP, 1.4f);
        return true;
    }

    public boolean buyDye(Player p, String mat) {
        ProgressManager pm = plugin.progress();
        int price = dyePrice(mat);
        if (!pm.spend(p, price)) {
            Text.error(p, "Te faltan almas: el tinte cuesta <aqua>" + price + "</aqua>, tienes <aqua>" + pm.get(p.getUniqueId()).almas + "</aqua>.");
            pm.sound(p, Sound.ENTITY_VILLAGER_NO, 1f);
            return false;
        }
        give(p.getUniqueId(), "tinte:" + mat, 1);
        Text.ok(p, "Compraste 1 tinte <white>" + matName(mat) + "</white>.");
        pm.sound(p, Sound.ENTITY_PLAYER_LEVELUP, 1.4f);
        return true;
    }

    /** Patrones de los que tiene al menos un trim, por rareza. */
    public List<String> ownedPatterns(UUID id) {
        List<String> out = new ArrayList<>();
        for (String pat : sortedPatterns()) if (trims(id, pat) > 0) out.add(pat);
        return out;
    }

    public List<String> ownedDyes(UUID id) {
        List<String> out = new ArrayList<>();
        for (String m : plugin.trims().availableMaterials()) if (dyes(id, m) > 0) out.add(m);
        return out;
    }

    public List<String> sortedPatterns() {
        List<String> out = new ArrayList<>(plugin.trims().availablePatterns());
        out.sort(java.util.Comparator.comparingInt(p -> rarity(p).ordinal()));
        return out;
    }

    // =====================================================================
    //  Piezas forjadas
    // =====================================================================

    public static String pieceKey(int slot, String pattern, String mat) { return SLOTS[slot] + ":" + pattern + ":" + mat; }

    /** Piezas forjadas de una ranura, como "patron:mineral". */
    public List<String> pieces(UUID id, int slot) {
        List<String> out = new ArrayList<>();
        String pre = SLOTS[slot] + ":";
        for (String k : plugin.progress().get(id).pieces) if (k.startsWith(pre)) out.add(k.substring(pre.length()));
        return out;
    }

    public String wearing(UUID id, int slot) { return plugin.progress().get(id).wearing.get(SLOTS[slot]); }

    public int forgedCount(UUID id) {
        int n = 0;
        for (int i = 0; i < 4; i++) if (wearing(id, i) != null) n++;
        return n;
    }

    /** Pasa a la siguiente pieza forjada de esa ranura (o a ninguna). */
    public void cycleWearing(Player p, int slot) {
        PlayerProgress pp = plugin.progress().get(p.getUniqueId());
        List<String> opts = new ArrayList<>();
        opts.add(null);
        opts.addAll(pieces(p.getUniqueId(), slot));
        if (opts.size() == 1) {
            Text.info(p, "Todavia no forjaste ningun " + SLOT_NAMES[slot].toLowerCase(Locale.ROOT) + ". Ve a la forja.");
            return;
        }
        int i = Math.max(0, opts.indexOf(pp.wearing.get(SLOTS[slot])));
        String next = opts.get((i + 1) % opts.size());
        if (next == null) pp.wearing.remove(SLOTS[slot]);
        else pp.wearing.put(SLOTS[slot], next);
        plugin.progress().markDirty();
    }

    public ArmorTrim wornTrim(UUID id, int slot) {
        if (slot < 0 || slot > 3) return null;
        String w = wearing(id, slot);
        return w == null ? null : trim(w);
    }

    /** "patron:mineral" -> ArmorTrim (o null). */
    public static ArmorTrim trim(String patMat) {
        if (patMat == null) return null;
        String[] pm = patMat.split(":", 2);
        if (pm.length < 2) return null;
        return trim(pm[0], pm[1]);
    }

    public static ArmorTrim trim(String pattern, String mat) {
        if (pattern == null || mat == null) return null;
        TrimPattern tp = Registry.TRIM_PATTERN.get(NamespacedKey.minecraft(pattern));
        TrimMaterial tm = Registry.TRIM_MATERIAL.get(NamespacedKey.minecraft(mat));
        return tp == null || tm == null ? null : new ArmorTrim(tm, tp);
    }

    public String pieceName(String patMat) {
        if (patMat == null) return "<gray>Sin trim";
        String[] pm = patMat.split(":", 2);
        return rarity(pm[0]).color() + ProgressManager.cap(pm[0]) + " <gray>+ <white>" + (pm.length > 1 ? matName(pm[1]) : "-");
    }

    /** Gasta 1 trim y 1 tinte, guarda la pieza y se la pone. false si le falta algo. */
    public boolean forge(Player p, int slot, String pattern, String mat) {
        UUID id = p.getUniqueId();
        if (trims(id, pattern) <= 0 || dyes(id, mat) <= 0) {
            Text.error(p, "Te falta el trim o el tinte. Compralos en el Vestidor > Tienda de trims.");
            return false;
        }
        if (trim(pattern, mat) == null) return false;
        PlayerProgress pp = plugin.progress().get(id);
        pp.addItem("trim:" + pattern, -1);
        pp.addItem("tinte:" + mat, -1);
        String key = pieceKey(slot, pattern, mat);
        if (!pp.pieces.contains(key)) pp.pieces.add(key);
        pp.wearing.put(SLOTS[slot], pattern + ":" + mat);
        plugin.progress().markDirty();
        return true;
    }

    // =====================================================================
    //  Recompensa de bienvenida y datos viejos
    // =====================================================================

    public boolean rewardAvailable(Player p) {
        return enabled() && cfg().getBoolean("forja.bienvenida.enabled") && !plugin.progress().get(p.getUniqueId()).welcomeClaimed;
    }

    public void claimReward(Player p) {
        if (!rewardAvailable(p)) return;
        PlayerProgress pp = plugin.progress().get(p.getUniqueId());
        pp.welcomeClaimed = true;
        List<String> commons = new ArrayList<>();
        for (String pat : plugin.trims().availablePatterns()) if (rarity(pat) == Rarity.COMUN) commons.add(pat);
        List<String> mats = cfg().getStringList("forja.bienvenida.tintes-posibles");
        if (mats.isEmpty()) mats = plugin.trims().availableMaterials();
        List<String> got = new ArrayList<>();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < cfg().getInt("forja.bienvenida.trims") && !commons.isEmpty(); i++) {
            String pat = commons.get(r.nextInt(commons.size()));
            pp.addItem("trim:" + pat, 1);
            got.add("<gray>1 trim " + ProgressManager.cap(pat));
        }
        for (int i = 0; i < cfg().getInt("forja.bienvenida.tintes") && !mats.isEmpty(); i++) {
            String m = mats.get(r.nextInt(mats.size())).toLowerCase(Locale.ROOT);
            pp.addItem("tinte:" + m, 1);
            got.add("<white>1 tinte " + matName(m));
        }
        plugin.progress().markDirty();
        p.showTitle(Title.title(Text.mm("<gold><bold>🎁 ¡Recompensa!"), Text.mm("<white>Lleva tus trims y tintes a la forja"),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2500), Duration.ofMillis(500))));
        Text.ok(p, "Recibiste: " + String.join("<gray>, ", got) + "<green>. Abre el <white>Vestidor</white> y ve a la <white>forja</white> para crear tus piezas.");
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
    }

    /** Una vez por jugador: el trim de set completo pasa a 4 piezas, los tintes comprados a tintes gastables, etc. */
    public void migrate(Player p) {
        if (!enabled()) return;
        PlayerProgress pp = plugin.progress().get(p.getUniqueId());
        if (pp.forgeMigrated) return;
        pp.forgeMigrated = true;
        List<String> what = new ArrayList<>();
        String pat = plugin.trims().pattern(p.getUniqueId()), mat = plugin.trims().material(p.getUniqueId());
        if (pat != null && mat != null && trim(pat, mat) != null && plugin.trims().canUsePattern(p, pat)) {
            for (int i = 0; i < 4; i++) {
                String k = pieceKey(i, pat, mat);
                if (!pp.pieces.contains(k)) pp.pieces.add(k);
                pp.wearing.putIfAbsent(SLOTS[i], pat + ":" + mat);
            }
            what.add("tu trim " + ProgressManager.cap(pat) + " ahora son 4 piezas forjadas");
        }
        int perDye = cfg().getInt("forja.migracion.tintes-por-tinte-comprado");
        int dyes = 0;
        for (String k : new ArrayList<>(pp.owned)) {
            if (!k.startsWith("tinte:")) continue;
            pp.addItem(k, perDye);
            dyes += perDye;
        }
        if (dyes > 0) what.add(dyes + " tintes por los que ya habias comprado");
        int perPat = cfg().getInt("forja.migracion.trims-por-patron");
        int trims = 0;
        for (String u : pp.unlocked) {
            pp.addItem("trim:" + u, perPat);
            trims += perPat;
        }
        if (trims > 0) what.add(trims + " trims de tus patrones desbloqueados");
        plugin.progress().markDirty();
        if (!what.isEmpty()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) Text.ok(p, "<gold>Nueva forja:</gold> " + String.join(", ", what) + ".");
            }, 60L);
        }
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
        hallOrigin = readLoc(y.getConfigurationSection("sala"));
        ConfigurationSection fu = y.getConfigurationSection("fusion");
        if (fu != null) for (String id : fu.getKeys(false)) {
            Location l = readLoc(fu.getConfigurationSection(id));
            if (l != null) altars.put(id.toLowerCase(Locale.ROOT), new FusionAltar(plugin, this, id.toLowerCase(Locale.ROOT), l));
        }
        hall.configure(hallOrigin);
    }

    // ---------------- sala de forja (v2.12) ----------------

    void setZoneRaw(World w, int[] min, int[] max) { zoneWorld = w.getName(); zoneMin = min; zoneMax = max; }

    void setSpawnRaw(Location l) { spawn = l; }

    void putStation(String id, Location a) {
        ForgeStation old = stations.put(id, new ForgeStation(plugin, this, id, a));
        if (old != null) old.end(false);
    }

    void putAltar(String id, Location l) {
        FusionAltar old = altars.put(id, new FusionAltar(plugin, this, id, l));
        if (old != null) old.end();
    }

    void removeAltarQuiet(String id) {
        FusionAltar a = altars.remove(id);
        if (a != null) { a.end(); save(); }
    }

    /** Guarda todo y arranca (o apaga con null) el ambiente de la sala. */
    void setHallOrigin(Location o) {
        hallOrigin = o == null ? null : o.clone();
        save();
        hall.configure(hallOrigin);
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        if (zoneWorld != null && zoneMin != null) {
            y.set("zona.mundo", zoneWorld);
            y.set("zona.min", List.of(zoneMin[0], zoneMin[1], zoneMin[2]));
            y.set("zona.max", List.of(zoneMax[0], zoneMax[1], zoneMax[2]));
        }
        if (spawn != null) writeLoc(y.createSection("spawn"), spawn);
        if (hallOrigin != null) writeLoc(y.createSection("sala"), hallOrigin);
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

    public ForgeStation stationAt(Block b) {
        for (ForgeStation s : stations.values()) {
            Location a = s.anvil;
            if (a.getWorld() == b.getWorld() && a.getBlockX() == b.getX() && a.getBlockY() == b.getY() && a.getBlockZ() == b.getZ()) return s;
        }
        return null;
    }

    /** Crea una forja en el bloque (mueble de Nexo); la pantalla mira hacia quien lo puso. */
    ForgeStation autoStation(Block b, Player p) {
        if (stationAt(b) != null) return null;
        int n = 1;
        while (stations.containsKey("nexo" + n)) n++;
        String id = "nexo" + n;
        Location a = b.getLocation();
        if (p != null) {
            double dx = p.getLocation().getX() - (b.getX() + 0.5), dz = p.getLocation().getZ() - (b.getZ() + 0.5);
            a.setYaw(Math.round((float) Math.toDegrees(Math.atan2(dx, -dz)) / 90f) * 90f);
        }
        ForgeStation st = new ForgeStation(plugin, this, id, a);
        stations.put(id, st);
        save();
        return st;
    }

    void removeStation(String id) {
        ForgeStation s = stations.remove(id);
        if (s != null) { s.end(false); save(); }
    }

    public FusionAltar altarAt(Block b) {
        for (FusionAltar a : altars.values()) {
            Location l = a.block;
            if (l.getWorld() == b.getWorld() && l.getBlockX() == b.getX() && l.getBlockY() == b.getY() && l.getBlockZ() == b.getZ()) return a;
        }
        return null;
    }

    // ---------------- fragmentos (v2.2) ----------------

    public int fusionCost() { return Math.max(1, cfg().getInt("forja.fusion.fragmentos")); }

    public int gamesPerFragment() { return Math.max(1, cfg().getInt("forja.fragmentos.cada-partidas")); }

    /** Una partida terminada (que pago almas): cada N partidas, 1 fragmento directo al inventario. */
    public void countGame(Player p) {
        if (!enabled() || !cfg().getBoolean("forja.fragmentos.enabled")) return;
        PlayerProgress pp = plugin.progress().get(p.getUniqueId());
        pp.gamesForFragment++;
        int need = gamesPerFragment();
        if (pp.gamesForFragment < need) {
            plugin.progress().markDirty();
            return;
        }
        pp.gamesForFragment = 0;
        pp.addItem("fragmento", 1);
        plugin.progress().markDirty();
        int have = pp.item("fragmento");
        int cost = Math.max(1, cfg().getInt("forja.fusion.fragmentos"));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            p.showTitle(Title.title(Text.mm("<light_purple><bold>✦ Fragmento"), Text.mm("<gray>" + have + "/" + cost + (have >= cost ? " <green>¡Ve a la fusion de fragmentos!" : "")),
                    Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(1800), Duration.ofMillis(400))));
            p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 0.9f, 1.3f);
            Text.ok(p, "Ganaste un <light_purple>fragmento</light_purple> (" + have + "/" + cost + "). "
                    + (have >= cost ? "Abre una caja en la <white>fusion de fragmentos</white>." : "Sale uno cada " + need + " partidas."));
        }, 40L);
    }

    public ForgeStation sessionOf(UUID id) {
        for (ForgeStation s : stations.values()) if (s.user != null && s.user.getUniqueId().equals(id)) return s;
        return null;
    }

    public Location spawn() { return spawn; }

    /** Lleva al jugador a la zona de forja (desde el menu o /forja). */
    public void sendToForge(Player p) {
        if (!enabled()) {
            Text.error(p, "La forja esta desactivada.");
            return;
        }
        Location to = spawn;
        if (to == null && !stations.isEmpty()) {
            ForgeStation s = stations.values().iterator().next();
            to = s.standPoint();
        }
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
        listener = new ForgeListener(plugin, this);
        Bukkit.getPluginManager().registerEvents(listener, plugin);
        new NexoLink(plugin, this).register();
        load();
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickZone, 10L, 5L);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (ForgeStation s : stations.values()) s.tick();
            for (FusionAltar a : altars.values()) a.tick();
        }, 1L, 1L);
    }

    public int stationCount() { return stations.size(); }

    public int freeStations() {
        int n = 0;
        for (ForgeStation s : stations.values()) if (!s.busy()) n++;
        return n;
    }

    /** Texto Libre/En uso de un yunque, para PlaceholderAPI (%lwpractice_forja_<id>%). */
    public String stationStatus(String id) {
        ForgeStation s = stations.get(id.toLowerCase(Locale.ROOT));
        if (s == null) return "§7?";
        return s.busy() ? cfg().getString("forja.texto-en-uso", "§cEn uso") : cfg().getString("forja.texto-libre", "§aLibre");
    }

    public void shutdown() {
        hall.stop();
        for (ForgeStation s : stations.values()) s.end(false);
        for (FusionAltar a : altars.values()) a.end();
    }

    private void tickZone() {
        if (!enabled()) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            boolean busy = plugin.matches().isInMatch(id) || plugin.ffa().isIn(id) || plugin.welcome().isOpen(p);
            boolean now = !busy && inZone(p.getLocation());
            boolean was = inZone.contains(id);
            if (now && was) embers(p);
            if (now && was) zoneItems(p);   // si algo le devolvio los items de duelo (cola, party...), se vuelven a ir
            if (now == was) continue;
            if (now) enter(p);
            else exit(p, busy);
        }
        inZone.removeIf(id -> Bukkit.getPlayer(id) == null);
    }

    /** Brasas y ceniza alrededor del jugador dentro de la zona (solo las ve el). */
    private void embers(Player p) {
        if (!cfg().getBoolean("forja.particulas.zona")) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Location base = p.getLocation();
        for (int i = 0; i < 3; i++) {
            Location l = base.clone().add(r.nextDouble(-6, 6), r.nextDouble(0, 4), r.nextDouble(-6, 6));
            if (!inZone(l)) continue;
            switch (r.nextInt(4)) {
                case 0 -> p.spawnParticle(Particle.LAVA, l, 1, 0, 0, 0, 0);
                case 1 -> p.spawnParticle(Particle.FLAME, l, 1, 0.05, 0.05, 0.05, 0.005);
                case 2 -> p.spawnParticle(Particle.ASH, l, 3, 0.3, 0.3, 0.3, 0);
                default -> p.spawnParticle(Particle.SMALL_FLAME, l, 1, 0.05, 0.1, 0.05, 0.01);
            }
        }
    }

    private void enter(Player p) {
        inZone.add(p.getUniqueId());
        zoneItems(p);   // fuera los items de duelo, entran los de la forja (inventario y volver)
        p.sendActionBar(Text.mm(cfg().getString("forja.mensaje-entrar", "<gold>⚒ Zona de forja</gold> <gray>· clic derecho en un yunque libre para forjar")));
        p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.3f, 1.4f);
    }

    void exit(Player p, boolean busy) {
        if (!inZone.remove(p.getUniqueId())) return;
        stripZoneItems(p);
        ForgeStation s = sessionOf(p.getUniqueId());
        if (s != null) s.end(false);
        // vuelve a tener sus items de duelo (si sigue en el lobby y no entro a una partida)
        if (!busy && p.isOnline() && plugin.isLobbyWorld(p.getWorld())) plugin.lobby().giveItems(p);
    }

    // ---------------- items de la zona (v2.2.8): inventario + volver al spawn PvP ----------------

    public static final String TAG_INV = "forja-inventario", TAG_BACK = "forja-spawn";

    private ItemStack zoneItem(String key, String defMat, String defName, List<String> defLore, String tag) {
        String base = "forja.items-zona." + key + ".";
        Material m = Material.matchMaterial(cfg().getString(base + "material", defMat));
        if (m == null || !m.isItem()) m = Material.matchMaterial(defMat);
        List<String> lore = cfg().isList(base + "lore") ? cfg().getStringList(base + "lore") : defLore;
        return Items.make(m, cfg().getString(base + "nombre", defName), lore, tag);
    }

    /** Quita los items de duelo y deja los dos de la forja en su ranura. */
    private void zoneItems(Player p) {
        PlayerInventory inv = p.getInventory();
        boolean hasInv = false, hasBack = false;
        for (int i = 0; i < inv.getSize(); i++) {
            String tag = Items.tag(inv.getItem(i));
            if (tag == null) continue;
            if (tag.equals(TAG_INV) && !hasInv) { hasInv = true; continue; }
            if (tag.equals(TAG_BACK) && !hasBack) { hasBack = true; continue; }
            inv.setItem(i, null);
        }
        if (!cfg().getBoolean("forja.items-zona.activado", true)) {
            stripZoneItems(p);
            return;
        }
        if (!hasInv) inv.setItem(Math.max(0, Math.min(8, cfg().getInt("forja.items-zona.inventario.ranura", 3))),
                zoneItem("inventario", "LIGHT_BLUE_STAINED_GLASS", "<aqua><bold>Inventario", List.of("<gray>Mira tus trims, tintes y fragmentos", "<yellow>Clic derecho"), TAG_INV));
        if (!hasBack) inv.setItem(Math.max(0, Math.min(8, cfg().getInt("forja.items-zona.volver.ranura", 5))),
                zoneItem("volver", "RECOVERY_COMPASS", "<green><bold>Volver al spawn PvP", List.of("<gray>Sales de la forja al spawn PvP", "<yellow>Clic derecho"), TAG_BACK));
    }

    private static void stripZoneItems(Player p) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            String tag = Items.tag(inv.getItem(i));
            if (TAG_INV.equals(tag) || TAG_BACK.equals(tag)) inv.setItem(i, null);
        }
    }

    /** Menu de solo lectura: trims, tintes y fragmentos que tiene. */
    public void openInventory(Player p) {
        UUID id = p.getUniqueId();
        com.lostworld.practice.gui.Menu menu = new com.lostworld.practice.gui.Menu(Text.mm("<dark_aqua>Tu inventario"), 6);
        ItemStack pane = Items.make(Material.BLACK_STAINED_GLASS_PANE, " ", null, null);
        menu.fill(pane);
        int frag = fragments(id);
        menu.set(4, Items.make(Material.RESIN_CLUMP, "<light_purple><bold>Fragmentos <white>x" + frag,
                List.of("<gray>Juntas <white>" + fusionCost() + "</white> y los fusionas en el altar", "<gray>para sacar un patron raro."), null), null);
        List<String> pats = ownedPatterns(id);
        if (pats.isEmpty()) {
            menu.set(13, Items.make(Material.BARRIER, "<gray>No tienes trims", List.of("<gray>Compralos en el menu principal >", "<white>Vestidor > Tienda de trims"), null), null);
        }
        for (int i = 0; i < pats.size() && i < 18; i++) {
            String pat = pats.get(i);
            Rarity r = rarity(pat);
            int n = trims(id, pat);
            ItemStack it = Items.make(plugin.trims().patternIcon(pat), r.color() + "<bold>" + ProgressManager.cap(pat) + " <white>x" + n,
                    List.of("<gray>Rareza: " + r.color() + r.display(), "<gray>Se gasta 1 al forjar una pieza"), null);
            it.setAmount(Math.max(1, Math.min(64, n)));
            menu.set(9 + i, it, null);
        }
        List<String> mats = ownedDyes(id);
        if (mats.isEmpty()) {
            menu.set(31, Items.make(Material.BARRIER, "<gray>No tienes tintes", List.of("<gray>Compralos en el menu principal >", "<white>Vestidor > Tienda de trims"), null), null);
        }
        for (int i = 0; i < mats.size() && i < 18; i++) {
            String mat = mats.get(i);
            int n = dyes(id, mat);
            ItemStack it = Items.make(plugin.trims().materialIcon(mat), "<yellow><bold>Tinte " + matName(mat) + " <white>x" + n,
                    List.of("<gray>Se gasta 1 al forjar una pieza"), null);
            it.setAmount(Math.max(1, Math.min(64, n)));
            menu.set(27 + i, it, null);
        }
        menu.set(49, Items.make(Material.BARRIER, "<red>Cerrar", null, null), Player::closeInventory);
        menu.open(p);
        p.playSound(p.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.5f, 1.2f);
    }

    public void onQuit(Player p) {
        ForgeStation s = sessionOf(p.getUniqueId());
        if (s != null) s.end(false);
        inZone.remove(p.getUniqueId());
        selecting.remove(p.getUniqueId());
    }

    // =====================================================================
    //  /forja
    // =====================================================================

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        boolean admin = sender.hasPermission("practice.admin");
        if (args.length == 0 || !admin) {
            if (!(sender instanceof Player p)) {
                Text.error(sender, "Solo jugadores.");
                return true;
            }
            if (args.length > 0 && args[0].equalsIgnoreCase("recompensa")) {
                if (rewardAvailable(p)) claimReward(p);
                else Text.info(p, "Ya reclamaste tu recompensa de bienvenida.");
                return true;
            }
            if (plugin.matches().isInMatch(p.getUniqueId()) || plugin.ffa().isIn(p.getUniqueId())) {
                Text.error(p, "No puedes ir a la forja en una partida.");
                return true;
            }
            if (plugin.welcome().isOpen(p)) plugin.welcome().close(p, false);
            if (!plugin.isLobbyWorld(p.getWorld())) plugin.lobby().sendToLobby(p);
            sendToForge(p);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        Player p = sender instanceof Player pl ? pl : null;
        switch (sub) {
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
                Text.ok(p, "Punto de llegada de la forja guardado aqui (boton \"Ir a la forja\" y /forja).");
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
                if (b == null || !(b.getType().name().contains("ANVIL") || b.getType() == Material.BARRIER)) {
                    Text.error(p, "Mira a un yunque o a un mueble de Nexo (a menos de 6 bloques). Ponte donde quieres que se pare el jugador.");
                    return true;
                }
                if (stationAt(b) != null) {
                    Text.error(p, "Ese yunque ya es la forja " + stationAt(b).id + ".");
                    return true;
                }
                // la pantalla mira hacia donde esta parado el admin
                Location a = b.getLocation();
                double dx = p.getLocation().getX() - (b.getX() + 0.5), dz = p.getLocation().getZ() - (b.getZ() + 0.5);
                float yaw = (float) Math.toDegrees(Math.atan2(dx, -dz));   // yaw de quien mira desde el admin hacia el yunque
                yaw = Math.round(yaw / 90f) * 90f;                          // alineado a la cuadricula
                a.setYaw(yaw);
                ForgeStation old = stations.put(id, new ForgeStation(plugin, this, id, a));
                if (old != null) old.end(false);
                save();
                Text.ok(p, "Forja <white>" + id + "</white> creada. Los jugadores le dan clic derecho al yunque para usarla (uno a la vez).");
                if (zoneMin == null || !inZone(a)) Text.info(p, "<yellow>Ojo:</yellow> el yunque no esta dentro de la zona de forja (/forja zona pos1|pos2).");
            }
            case "construir" -> {
                if (p == null) { Text.error(sender, "Solo jugadores."); return true; }
                String act = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
                if (act.equals("deshacer")) { hall.undo(p); return true; }
                if (!act.equals("confirmar")) {
                    Text.info(p, "<gold>Sala de forja</gold> <gray>(49 x 39 x 24 bloques, techo y cimiento incluidos)");
                    Text.info(p, "<gray>Se pega <white>centrada donde estas parado</white> (el piso queda un bloque abajo) y <red>reemplaza todo lo que haya en ese volumen</red>.");
                    Text.info(p, "<gray>Trae: lava bajo cristal, 10 estaciones (sala1-sala10), altar de fusion, hornos y yunques de adorno, zona y llegada.");
                    Text.info(p, "<white>/forja construir confirmar</white> <gray>para pegarla | <white>/forja construir deshacer</white> <gray>para quitarla (ultimo pegado)");
                    return true;
                }
                hall.paste(p);
            }
            case "mueble" -> {
                if (p == null) { Text.error(sender, "Solo jugadores."); return true; }
                String id = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "blacksmith_anvil";
                if (!NexoLink.give(p, id)) Text.error(p, "No pude dar el mueble (Nexo instalado? id correcto?).");
                else Text.ok(p, "Colocalo donde quieras: se vuelve una forja sola. Ids: " + muebles());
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
                        + ". Clic derecho con " + Math.max(1, cfg().getInt("forja.fusion.fragmentos")) + " fragmentos abre una caja.");
            }
            case "dar" -> {
                // /forja dar JUGADOR trim:PATRON|tinte:MINERAL|fragmento [N]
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
                if (!key.equals("fragmento") && !key.startsWith("trim:") && !key.startsWith("tinte:")) {
                    Text.error(sender, "Item: trim:PATRON, tinte:MINERAL o fragmento.");
                    return true;
                }
                int n = 1;
                try {
                    if (args.length > 3) n = Integer.parseInt(args[3]);
                } catch (NumberFormatException ignored) {
                }
                give(op.getUniqueId(), key, n);
                Text.ok(sender, op.getName() + " ahora tiene " + plugin.progress().get(op.getUniqueId()).item(key) + " de " + key + ".");
            }
            case "recompensa" -> {
                // /forja recompensa JUGADOR reiniciar  -> puede volver a reclamarla
                if (args.length < 2) {
                    if (p != null && rewardAvailable(p)) claimReward(p);
                    return true;
                }
                org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(args[1]);
                if (op == null) {
                    Text.error(sender, "No conozco a ese jugador.");
                    return true;
                }
                plugin.progress().get(op.getUniqueId()).welcomeClaimed = false;
                plugin.progress().markDirty();
                Text.ok(sender, op.getName() + " puede volver a reclamar la recompensa de bienvenida.");
            }
            case "ir" -> {
                if (p != null) sendToForge(p);
            }
            default -> {
                Text.info(sender, "<gold>Forja</gold> <gray>(guia: GUIA-FORJA.md)");
                Text.info(sender, "<white>/forja</white> <gray>- ir a la forja");
                Text.info(sender, "<white>/forja zona pos1|pos2</white> <gray>- cuboide donde desaparecen los items de duelo");
                Text.info(sender, "<white>/forja spawn</white> <gray>- punto de llegada");
                Text.info(sender, "<white>/forja estacion crear|quitar|lista NOMBRE</white>");
                Text.info(sender, "<white>/forja construir [confirmar|deshacer]</white> <gray>- pega la sala de forja completa (lava, 10 estaciones, hornos)");
                Text.info(sender, "<white>/forja mueble [id]</white> <gray>- te da el yunque/forja de Nexo; al colocarlo ya es una forja");
                Text.info(sender, "<white>/forja fusion crear|quitar|lista NOMBRE</white> <gray>- altar de fusion de fragmentos");
                Text.info(sender, "<white>/forja dar JUGADOR trim:PATRON|tinte:MINERAL|fragmento [N]</white>");
                Text.info(sender, "<white>/forja recompensa JUGADOR</white> <gray>- deja reclamar otra vez la de bienvenida");
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("practice.admin")) return args.length == 1 ? List.of("recompensa") : List.of();
        if (args.length == 1) return filter(List.of("zona", "spawn", "estacion", "construir", "mueble", "fusion", "dar", "recompensa", "ir"), args[0]);
        if (args.length == 2 && args[0].equalsIgnoreCase("construir")) return filter(List.of("confirmar", "deshacer"), args[1]);
        if (args.length == 2 && args[0].equalsIgnoreCase("zona")) return filter(List.of("pos1", "pos2"), args[1]);
        if (args.length == 2 && (args[0].equalsIgnoreCase("estacion") || args[0].equalsIgnoreCase("fusion"))) return filter(List.of("crear", "quitar", "lista"), args[1]);
        if (args.length == 3 && args[0].equalsIgnoreCase("fusion") && args[1].equalsIgnoreCase("quitar")) return filter(new ArrayList<>(altars.keySet()), args[2]);
        if (args.length == 3 && args[0].equalsIgnoreCase("estacion") && args[1].equalsIgnoreCase("quitar")) return filter(new ArrayList<>(stations.keySet()), args[2]);
        if (args.length == 3 && args[0].equalsIgnoreCase("dar")) {
            List<String> o = new ArrayList<>();
            o.add("fragmento");
            for (String pat : TrimManager.PATTERNS) o.add("trim:" + pat);
            for (String m : TrimManager.MATERIALS) o.add("tinte:" + m);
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
            default -> ProgressManager.cap(mat);
        };
    }

    /** Color de fondo de la vista previa segun el tinte (ARGB). */
    public static int dyeColor(String mat) {
        int rgb = switch (mat == null ? "" : mat) {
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
        return rgb;
    }
}
