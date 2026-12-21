package com.lostworld.practice.ffa;

import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.util.LocRef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Arena FFA siempre abierta: se entra y se sale cuando uno quiere, sin cola ni party.
 * Todas las opciones se cambian con /practice ffa menu NOMBRE (se guardan en ffa.yml).
 */
public class FfaArena {

    /** Que pasa con los items del que muere. */
    public enum Loot {
        NADA("no suelta nada"), SUELO("caen al suelo"), ASESINO("van directo al asesino");
        private final String label;
        Loot(String label) { this.label = label; }
        public String label() { return label; }
    }

    /** Que bloques se pueden romper. */
    public enum BreakRule {
        NADA("ninguno"), PUESTOS("solo los puestos por jugadores"), TODO("todo el mapa");
        private final String label;
        BreakRule(String label) { this.label = label; }
        public String label() { return label; }
    }

    /** A donde van los jugadores cuando el mapa se resetea. */
    public enum ResetTarget {
        SUPERFICIE("a la superficie (justo encima de donde estaban)"), CENTRO("al punto central"),
        SPAWNS("a un spawn al azar"), NINGUNO("se quedan donde estan");
        private final String label;
        ResetTarget(String label) { this.label = label; }
        public String label() { return label; }
    }

    /** Al morir: reaparecer en la arena con el kit, o volver al lobby. */
    public enum OnDeath {
        REAPARECER("reaparece en la arena con el kit"), LOBBY("vuelve al lobby");
        private final String label;
        OnDeath(String label) { this.label = label; }
        public String label() { return label; }
    }

    private final String name;
    FfaMode mode;
    boolean enabled = true;
    String display;
    Material icon;

    // kit: uno de kits.yml (respeta el editor de kits) o uno propio guardado en ffa.yml
    String kitName;
    Kit ownKit;

    LocRef region1, region2, center;
    final List<LocRef> spawns = new ArrayList<>();

    // reglas
    Loot loot = Loot.NADA;
    boolean refillOnKill = false;
    boolean healOnKill = false;
    BreakRule breakRule = BreakRule.NADA;
    boolean place = false;
    boolean explosions = false;
    boolean dropBlocks = false;       // los bloques rotos sueltan su item
    boolean protectBorder = true;     // las paredes/techo/piso del cuboide nunca se rompen
    int decaySeconds = 0;             // bloques puestos desaparecen a los N segundos (0 = nunca)
    int resetSeconds = 0;             // reset completo del mapa cada N segundos (0 = nunca)
    ResetTarget resetTarget = ResetTarget.SPAWNS;
    boolean refillOnReset = false;
    int spawnProtection = 3;
    int combatSeconds = 15;
    OnDeath onDeath = OnDeath.REAPARECER;
    int maxPlayers = 0;               // 0 = sin limite
    boolean hunger = true;
    boolean naturalRegen = true;
    boolean fallDamage = true;
    boolean enderPearls = true;
    boolean itemDrop = true;
    final Set<Material> unbreakable = EnumSet.of(Material.BEDROCK, Material.BARRIER);

    // ---- estado en memoria ----
    final Set<UUID> players = new LinkedHashSet<>();
    final FfaBlocks blocks = new FfaBlocks();
    long nextResetAt = 0L;
    boolean resetting = false;

    public FfaArena(String name, FfaMode mode) {
        this.name = name;
        this.mode = mode;
        this.display = mode.color() + mode.display() + " FFA";
        this.icon = mode.icon();
        mode.applyDefaults(this);
    }

    /** Arenas generadas (/practice mundos): esquinas, centro, spawns y kit (si no tenia) de una vez. */
    public void configurar(LocRef r1, LocRef r2, LocRef centro, List<LocRef> puntos, String kit) {
        region1 = r1;
        region2 = r2;
        center = centro;
        spawns.clear();
        spawns.addAll(puntos);
        if (kitName == null || kitName.isBlank()) kitName = kit;
    }

    public String name() { return name; }
    public FfaMode mode() { return mode; }
    public boolean enabled() { return enabled; }
    public String display() { return display; }
    public Material icon() { return icon; }
    public Set<UUID> players() { return players; }
    public FfaBlocks blocks() { return blocks; }
    public List<LocRef> spawns() { return spawns; }
    public LocRef center() { return center; }
    public Loot loot() { return loot; }
    public boolean refillOnKill() { return refillOnKill; }
    public boolean healOnKill() { return healOnKill; }
    public BreakRule breakRule() { return breakRule; }
    public boolean canPlace() { return place; }
    public boolean explosions() { return explosions; }
    public boolean dropBlocks() { return dropBlocks; }
    public int decaySeconds() { return decaySeconds; }
    public int resetSeconds() { return resetSeconds; }
    public ResetTarget resetTarget() { return resetTarget; }
    public int spawnProtection() { return spawnProtection; }
    public int combatSeconds() { return combatSeconds; }
    public OnDeath onDeath() { return onDeath; }
    public int maxPlayers() { return maxPlayers; }
    public boolean hunger() { return hunger; }
    public boolean naturalRegen() { return naturalRegen; }
    public boolean fallDamage() { return fallDamage; }
    public boolean enderPearls() { return enderPearls; }
    public boolean itemDrop() { return itemDrop; }
    public boolean resetting() { return resetting; }
    public long nextResetAt() { return nextResetAt; }

    public String kitLabel() {
        if (ownKit != null && ownKit.hasItems()) return "propio (guardado en la arena)";
        return kitName == null ? "ninguno" : kitName;
    }

    // ---------------- cuboide ----------------

    public boolean hasRegion() {
        return region1 != null && region2 != null && region1.world().equalsIgnoreCase(region2.world());
    }

    private static int bx(double v) { return (int) Math.floor(v); }
    public int minX() { return Math.min(bx(region1.x()), bx(region2.x())); }
    public int maxX() { return Math.max(bx(region1.x()), bx(region2.x())); }
    public int minY() { return Math.min(bx(region1.y()), bx(region2.y())); }
    public int maxY() { return Math.max(bx(region1.y()), bx(region2.y())); }
    public int minZ() { return Math.min(bx(region1.z()), bx(region2.z())); }
    public int maxZ() { return Math.max(bx(region1.z()), bx(region2.z())); }
    public String world() {
        if (hasRegion()) return region1.world();
        if (center != null) return center.world();
        return spawns.isEmpty() ? null : spawns.get(0).world();
    }

    public boolean inRegion(Location l) {
        if (!hasRegion() || l == null || l.getWorld() == null) return false;
        return inRegion(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ());
    }

    public boolean inRegion(Block b) {
        return hasRegion() && inRegion(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
    }

    private boolean inRegion(String world, int x, int y, int z) {
        return world.equalsIgnoreCase(region1.world()) && x >= minX() && x <= maxX()
                && y >= minY() && y <= maxY() && z >= minZ() && z <= maxZ();
    }

    /** Dentro de las X/Z del cuboide (sin mirar la altura). */
    public boolean inColumn(Location l) {
        if (!hasRegion() || l == null || l.getWorld() == null || !l.getWorld().getName().equalsIgnoreCase(region1.world())) return false;
        return l.getBlockX() >= minX() && l.getBlockX() <= maxX() && l.getBlockZ() >= minZ() && l.getBlockZ() <= maxZ();
    }

    public boolean isBorder(Block b) {
        return b.getX() == minX() || b.getX() == maxX() || b.getZ() == minZ() || b.getZ() == maxZ()
                || (maxY() > minY() && (b.getY() == minY() || b.getY() == maxY()));
    }

    /** Se puede romper este bloque (por un jugador o una explosion)? */
    public boolean allowBreak(Block b, boolean explosion) {
        if (blocks.restoring() || !inRegion(b)) return false;
        if (protectBorder && isBorder(b)) return false;
        if (unbreakable.contains(b.getType())) return false;
        if (explosion && !explosions) return false;
        if (blocks.isPlaced(b)) return breakRule != BreakRule.NADA || explosion;
        return breakRule == BreakRule.TODO;
    }

    public boolean allowPlace(Block b) {
        if (!place || blocks.restoring() || !inRegion(b)) return false;
        return !(protectBorder && isBorder(b));
    }

    /** Problema que impide jugar en la arena, o null si esta lista. */
    public String problem(Kit kit) {
        if (spawns.isEmpty() && center == null) return "no tiene spawns ni centro";
        if (kit == null || !kit.hasItems()) return "no tiene kit";
        return null;
    }

    // ---------------- guardar / cargar ----------------

    public void save(ConfigurationSection s) {
        s.set("mode", mode.name().toLowerCase(Locale.ROOT));
        s.set("enabled", enabled);
        s.set("display", display);
        s.set("icon", icon.name());
        s.set("kit", kitName);
        if (ownKit != null && ownKit.hasItems()) {
            ConfigurationSection k = s.createSection("own-kit");
            k.set("contents", encode(ownKit.contents()));
            k.set("armor", encode(ownKit.armor()));
            k.set("offhand", encode(new ItemStack[]{ownKit.offhand()}));
        }
        if (region1 != null) region1.save(s.createSection("region1"));
        if (region2 != null) region2.save(s.createSection("region2"));
        if (center != null) center.save(s.createSection("center"));
        ConfigurationSection sp = s.createSection("spawns");
        for (int i = 0; i < spawns.size(); i++) spawns.get(i).save(sp.createSection(String.valueOf(i + 1)));
        s.set("loot", loot.name());
        s.set("refill-on-kill", refillOnKill);
        s.set("heal-on-kill", healOnKill);
        s.set("break", breakRule.name());
        s.set("place", place);
        s.set("explosions", explosions);
        s.set("drop-blocks", dropBlocks);
        s.set("protect-border", protectBorder);
        s.set("decay-seconds", decaySeconds);
        s.set("reset-seconds", resetSeconds);
        s.set("reset-target", resetTarget.name());
        s.set("refill-on-reset", refillOnReset);
        s.set("spawn-protection", spawnProtection);
        s.set("combat-seconds", combatSeconds);
        s.set("on-death", onDeath.name());
        s.set("max-players", maxPlayers);
        s.set("hunger", hunger);
        s.set("natural-regen", naturalRegen);
        s.set("fall-damage", fallDamage);
        s.set("ender-pearls", enderPearls);
        s.set("item-drop", itemDrop);
        List<String> ub = new ArrayList<>();
        for (Material m : unbreakable) ub.add(m.name());
        s.set("unbreakable", ub);
    }

    /** Igual que kits.yml: cada item en base64 ("" = hueco vacio). */
    private static List<String> encode(ItemStack[] arr) {
        List<String> out = new ArrayList<>();
        for (ItemStack it : arr) {
            out.add(it == null || it.getType().isAir() ? "" : java.util.Base64.getEncoder().encodeToString(it.serializeAsBytes()));
        }
        return out;
    }

    private static ItemStack[] decode(List<String> raw, int size) {
        ItemStack[] out = new ItemStack[size];
        if (raw == null) return out;
        for (int i = 0; i < size && i < raw.size(); i++) {
            String v = raw.get(i);
            if (v == null || v.isEmpty()) continue;
            try {
                out[i] = ItemStack.deserializeBytes(java.util.Base64.getDecoder().decode(v));
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private static <E extends Enum<E>> E enumOf(Class<E> type, String v, E def) {
        if (v == null) return def;
        try {
            return Enum.valueOf(type, v.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return def;
        }
    }

    public static FfaArena load(String name, ConfigurationSection s) {
        FfaMode mode = FfaMode.parse(s.getString("mode"));
        FfaArena a = new FfaArena(name, mode == null ? FfaMode.NETHPOT : mode);
        a.enabled = s.getBoolean("enabled", true);
        a.display = s.getString("display", a.display);
        Material ic = Material.matchMaterial(s.getString("icon", ""));
        if (ic != null && ic.isItem()) a.icon = ic;
        a.kitName = s.getString("kit");
        ConfigurationSection k = s.getConfigurationSection("own-kit");
        if (k != null) {
            Kit own = new Kit("ffa-" + name);
            own.setItems(decode(k.getStringList("contents"), 36), decode(k.getStringList("armor"), 4),
                    decode(k.getStringList("offhand"), 1)[0]);
            if (own.hasItems()) a.ownKit = own;
        }
        a.region1 = LocRef.load(s.getConfigurationSection("region1"));
        a.region2 = LocRef.load(s.getConfigurationSection("region2"));
        a.center = LocRef.load(s.getConfigurationSection("center"));
        ConfigurationSection sp = s.getConfigurationSection("spawns");
        if (sp != null) {
            for (String key : sp.getKeys(false)) {
                LocRef r = LocRef.load(sp.getConfigurationSection(key));
                if (r != null) a.spawns.add(r);
            }
        }
        a.loot = enumOf(Loot.class, s.getString("loot"), a.loot);
        a.refillOnKill = s.getBoolean("refill-on-kill", a.refillOnKill);
        a.healOnKill = s.getBoolean("heal-on-kill", a.healOnKill);
        a.breakRule = enumOf(BreakRule.class, s.getString("break"), a.breakRule);
        a.place = s.getBoolean("place", a.place);
        a.explosions = s.getBoolean("explosions", a.explosions);
        a.dropBlocks = s.getBoolean("drop-blocks", a.dropBlocks);
        a.protectBorder = s.getBoolean("protect-border", a.protectBorder);
        a.decaySeconds = Math.max(0, s.getInt("decay-seconds", a.decaySeconds));
        a.resetSeconds = Math.max(0, s.getInt("reset-seconds", a.resetSeconds));
        a.resetTarget = enumOf(ResetTarget.class, s.getString("reset-target"), a.resetTarget);
        a.refillOnReset = s.getBoolean("refill-on-reset", a.refillOnReset);
        a.spawnProtection = Math.max(0, s.getInt("spawn-protection", a.spawnProtection));
        a.combatSeconds = Math.max(0, s.getInt("combat-seconds", a.combatSeconds));
        a.onDeath = enumOf(OnDeath.class, s.getString("on-death"), a.onDeath);
        a.maxPlayers = Math.max(0, s.getInt("max-players", a.maxPlayers));
        a.hunger = s.getBoolean("hunger", a.hunger);
        a.naturalRegen = s.getBoolean("natural-regen", a.naturalRegen);
        a.fallDamage = s.getBoolean("fall-damage", a.fallDamage);
        a.enderPearls = s.getBoolean("ender-pearls", a.enderPearls);
        a.itemDrop = s.getBoolean("item-drop", a.itemDrop);
        if (s.isList("unbreakable")) {
            a.unbreakable.clear();
            for (String m : s.getStringList("unbreakable")) {
                Material mat = Material.matchMaterial(m);
                if (mat != null) a.unbreakable.add(mat);
            }
        }
        return a;
    }
}
