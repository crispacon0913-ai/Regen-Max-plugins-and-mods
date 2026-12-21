package com.lostworld.practicelite.skywars;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.arena.Arena;
import com.lostworld.practicelite.kit.BlockRule;
import com.lostworld.practicelite.kit.Kit;
import com.lostworld.practicelite.match.MatchType;
import com.lostworld.practicelite.queue.QueueType;
import com.lostworld.practicelite.util.LocRef;
import com.lostworld.practicelite.util.Text;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Modo SkyWars (individual). Junta la configuracion, el kit inicial, el botin de los cofres,
 * las estadisticas y el diario de recuperacion de los mapas.
 * Los mapas son arenas marcadas como SkyWars (arenas.yml), las partidas son {@code Match} de tipo SKYWARS.
 */
public class SkyWarsManager {

    private static final String[] ARMOR_KEYS = {"boots", "leggings", "chestplate", "helmet"};

    private final PracticePlugin plugin;
    private final File kitFile;
    private final LootTables loot;
    private final SkyWarsStats stats;
    private final RecoveryJournal journal;
    private final SavedChests chests;
    private final File rotationFile;
    private Kit kit;

    public SkyWarsManager(PracticePlugin plugin) {
        this.plugin = plugin;
        this.kitFile = new File(plugin.getDataFolder(), "skywars-kit.yml");
        this.loot = new LootTables(plugin);
        this.stats = new SkyWarsStats(plugin);
        this.journal = new RecoveryJournal(plugin);
        this.chests = new SavedChests(plugin);
        this.rotationFile = new File(plugin.getDataFolder(), "skywars-rotation.yml");
    }

    public void load() {
        loot.load();
        stats.load();
        loadKit();
        loadRotation();
    }

    /** /practice reload: config, botin y kit (las estadisticas no se tocan). */
    public void reload() {
        loot.load();
        chests.reload();
        loadKit();
    }

    public SavedChests chests() { return chests; }

    // =====================================================================
    //  Rotacion: cuando se jugo cada mapa por ultima vez (sobrevive a reinicios)
    // =====================================================================

    public void loadRotation() {
        if (!rotationFile.exists()) return;
        YamlConfiguration y = com.lostworld.practicelite.util.SafeFiles.load(plugin, rotationFile);
        for (Arena a : plugin.arenas().all()) {
            long t = y.getLong("last-used." + a.name().toLowerCase(java.util.Locale.ROOT), 0L);
            if (t > a.lastUsedAt()) a.setLastUsedAt(t);
        }
    }

    /** Se llama al empezar cada partida de SkyWars. */
    public void saveRotation() {
        YamlConfiguration y = new YamlConfiguration();
        for (Arena a : plugin.arenas().all()) {
            if (a.isSkyWars() && a.lastUsedAt() > 0) y.set("last-used." + a.name().toLowerCase(java.util.Locale.ROOT), a.lastUsedAt());
        }
        com.lostworld.practicelite.util.SafeFiles.writeAsync(plugin, rotationFile, y.saveToString());
    }

    public LootTables loot() { return loot; }
    public SkyWarsStats stats() { return stats; }
    public RecoveryJournal journal() { return journal; }

    public boolean isRecovering(String arenaName) { return journal.isRecovering(arenaName); }

    // =====================================================================
    //  Configuracion (config.yml > skywars)
    // =====================================================================

    public boolean enabled() { return plugin.getConfig().getBoolean("skywars.enabled", true); }

    public int minPlayers() { return Math.max(2, plugin.getConfig().getInt("skywars.min-players", 2)); }

    public int maxPlayers() { return Math.max(2, plugin.getConfig().getInt("skywars.max-players", 8)); }

    public int startDelaySeconds() { return Math.max(0, plugin.getConfig().getInt("skywars.start-delay-seconds", 30)); }

    public int cageSeconds() { return Math.max(1, plugin.getConfig().getInt("skywars.cage-seconds", 10)); }

    public boolean cagesEnabled() { return plugin.getConfig().getBoolean("skywars.cages", true); }

    public Material cageMaterial() {
        Material m = Material.matchMaterial(plugin.getConfig().getString("skywars.cage-material", "GLASS"));
        return m != null && m.isBlock() && m.isSolid() ? m : Material.GLASS;
    }

    public List<Integer> refillSeconds() {
        List<Integer> out = new ArrayList<>();
        for (Integer i : plugin.getConfig().getIntegerList("skywars.refill-seconds")) if (i != null && i > 0) out.add(i);
        return out;
    }

    public int timeLimitSeconds() { return Math.max(0, plugin.getConfig().getInt("skywars.time-limit-seconds", 420)); }

    /** Al acabarse el tiempo: "kills" = gana el vivo con mas kills (empate: mas vida); "none" = sin ganador. */
    public boolean timeLimitPicksWinner() {
        return !"none".equalsIgnoreCase(plugin.getConfig().getString("skywars.time-limit-winner", "kills"));
    }

    // ---------- borde que se cierra (propio de cada mapa, no es el borde del mundo) ----------

    public boolean borderEnabled() { return plugin.getConfig().getBoolean("skywars.border.enabled", true); }

    /** Segundos desde que se abren las jaulas hasta que el borde empieza a cerrarse. */
    public int borderStartSeconds() { return Math.max(0, plugin.getConfig().getInt("skywars.border.start-after-seconds", 30)); }

    /** Cuanto tarda en cerrarse del tamano inicial al final. */
    public int borderShrinkSeconds() { return Math.max(10, plugin.getConfig().getInt("skywars.border.shrink-seconds", 240)); }

    public double borderFinalSize() { return Math.max(2.0, plugin.getConfig().getDouble("skywars.border.final-size", 10.0)); }

    /** Dano por segundo fuera del borde (2.0 = un corazon). */
    public double borderDamage() { return Math.max(0.0, plugin.getConfig().getDouble("skywars.border.damage-per-second", 2.0)); }

    /** Tamano inicial (lado del cuadrado, en bloques): el de config, o lo justo para cubrir los limites del mapa. */
    public double borderInitialSize(Arena a) {
        double cfg = plugin.getConfig().getDouble("skywars.border.initial-size", 0.0);
        if (cfg > 0) return Math.max(borderFinalSize(), cfg);
        LocRef c = a.getPoint("center");
        if (c == null || !a.hasRegion()) return 150.0;
        double half = Math.max(Math.max(Math.abs(c.x() - a.minX()), Math.abs(a.maxX() + 1 - c.x())),
                Math.max(Math.abs(c.z() - a.minZ()), Math.abs(a.maxZ() + 1 - c.z())));
        return Math.max(borderFinalSize(), Math.ceil(half * 2));
    }

    public double middleRadius() { return Math.max(0.0, plugin.getConfig().getDouble("skywars.middle-radius", 15.0)); }

    /** Altura a la que se muere al caer: la del mapa, o la isla mas baja menos skywars.void-depth. */
    public double voidY(Arena a) {
        if (a.voidYSetting() != null) return a.voidYSetting();
        double lowest = Double.MAX_VALUE;
        for (LocRef r : a.islands()) lowest = Math.min(lowest, r.y());
        if (a.getPoint("center") != null) lowest = Math.min(lowest, a.getPoint("center").y());
        if (lowest == Double.MAX_VALUE) return -64;
        return lowest - Math.max(5, plugin.getConfig().getInt("skywars.void-depth", 30));
    }

    // =====================================================================
    //  Kit inicial (NO es un kit normal: no aparece en colas, editor ni ELO global)
    // =====================================================================

    public Kit kit() { return kit; }

    private void loadKit() {
        Kit k = new Kit("skywars");
        k.setDisplay(plugin.getConfig().getString("skywars.display", "<aqua>SkyWars"));
        Material icon = Material.matchMaterial(plugin.getConfig().getString("skywars.icon", "NETHER_STAR"));
        k.setIcon(icon != null ? icon : Material.GRASS_BLOCK);
        k.setGamemode(GameMode.SURVIVAL);
        k.setHunger(plugin.getConfig().getBoolean("skywars.hunger", true));
        k.setNaturalRegen(plugin.getConfig().getBoolean("skywars.natural-regen", true));
        k.setPlaceable(true);
        k.setBreakable(BlockRule.ALL);
        k.setExplodable(plugin.getConfig().getBoolean("skywars.allow-explosions", true) ? BlockRule.ALL : BlockRule.NONE);
        if (kitFile.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(kitFile);
            ItemStack[] contents = new ItemStack[36];
            ConfigurationSection c = y.getConfigurationSection("contents");
            if (c != null) {
                for (String key : c.getKeys(false)) {
                    try {
                        int slot = Integer.parseInt(key);
                        if (slot >= 0 && slot < 36) contents[slot] = decode(c.getString(key));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            ItemStack[] armor = new ItemStack[4];
            ConfigurationSection a = y.getConfigurationSection("armor");
            if (a != null) for (int i = 0; i < 4; i++) armor[i] = decode(a.getString(ARMOR_KEYS[i]));
            k.setItems(contents, armor, decode(y.getString("offhand")));
        }
        this.kit = k;
    }

    /** Guarda el inventario del admin como kit inicial de SkyWars (vacio = se empieza sin nada). */
    public void saveKit(Player p) {
        YamlConfiguration y = new YamlConfiguration();
        ItemStack[] contents = p.getInventory().getStorageContents();
        ConfigurationSection c = y.createSection("contents");
        for (int i = 0; i < contents.length && i < 36; i++) {
            String enc = encode(contents[i]);
            if (enc != null) c.set(String.valueOf(i), enc);
        }
        ItemStack[] armor = p.getInventory().getArmorContents();
        ConfigurationSection a = y.createSection("armor");
        for (int i = 0; i < 4 && i < armor.length; i++) {
            String enc = encode(armor[i]);
            if (enc != null) a.set(ARMOR_KEYS[i], enc);
        }
        String off = encode(p.getInventory().getItemInOffHand());
        if (off != null) y.set("offhand", off);
        try {
            plugin.getDataFolder().mkdirs();
            y.save(kitFile);
        } catch (IOException e) {
            plugin.getLogger().severe("No se pudo guardar skywars-kit.yml: " + e.getMessage());
        }
        loadKit();
    }

    public void clearKit() {
        if (kitFile.exists() && !kitFile.delete()) plugin.getLogger().warning("No se pudo borrar skywars-kit.yml");
        loadKit();
    }

    private static String encode(ItemStack it) {
        if (it == null || it.getType().isAir()) return null;
        return Base64.getEncoder().encodeToString(it.serializeAsBytes());
    }

    private static ItemStack decode(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            return ItemStack.deserializeBytes(Base64.getDecoder().decode(s));
        } catch (Exception ex) {
            return null;
        }
    }

    // =====================================================================
    //  Jugadores
    // =====================================================================

    /** Item del lobby o /skywars join. */
    public void join(Player p) {
        if (!enabled()) {
            Text.error(p, "SkyWars esta desactivado por ahora.");
            return;
        }
        if (readyMaps().isEmpty()) {
            Text.error(p, plugin.matches().noArenaMessage(MatchType.SKYWARS));
            return;
        }
        plugin.queues().join(p, QueueType.SKYWARS, kit);
    }

    /** Mapas listos y libres ahora mismo (sin partida ni regeneracion pendiente). */
    public int freeMaps() {
        int n = 0;
        for (Arena a : readyMaps()) if (!a.busy() && !isRecovering(a.name())) n++;
        return n;
    }

    /** Mapas de SkyWars activos que cumplen todo para jugarse (ocupados o no). */
    public List<Arena> readyMaps() {
        List<Arena> out = new ArrayList<>();
        for (Arena a : plugin.arenas().all()) {
            if (a.isSkyWars() && plugin.arenas().usable(a, MatchType.SKYWARS)) out.add(a);
        }
        return out;
    }

    /** Lo que le falta a un mapa para poder jugarse (lista vacia = listo). */
    public List<String> problems(Arena a) {
        List<String> out = new ArrayList<>();
        if (!a.isSkyWars()) out.add("no es un mapa de SkyWars");
        if (a.getPoint("center") == null) out.add("falta el centro (/practice skywars center " + a.name() + ")");
        if (!a.hasRegion()) out.add("faltan los limites (/practice skywars region " + a.name() + " 1 y 2)");
        if (a.islands().size() < 2) out.add("necesita al menos 2 islas (/practice skywars addspawn " + a.name() + ")");
        if (a.chests().isEmpty()) out.add("no tiene cofres (/practice skywars scanchests " + a.name() + ")");
        if (a.centerLocation() == null) out.add("su mundo no esta cargado");
        if (!a.enabled()) out.add("esta desactivado (/practice arena enable " + a.name() + ")");
        if (isRecovering(a.name())) out.add("se esta regenerando despues de un reinicio");
        return out;
    }
}
