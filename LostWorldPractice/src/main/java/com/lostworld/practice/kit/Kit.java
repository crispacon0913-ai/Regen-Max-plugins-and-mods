package com.lostworld.practice.kit;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class Kit {

    private final String name;
    private String display;
    private Material icon = Material.IRON_SWORD;
    private GameMode gamemode = GameMode.SURVIVAL;
    private boolean naturalRegen = true;
    private boolean hunger = true;
    private Boolean placeable = null; // null = automatico
    private BlockRule breakable = BlockRule.NONE;
    private BlockRule explodable = BlockRule.NONE;
    private String arenaGroup = null;          // grupo de arenas (null = el nombre del kit)
    private boolean protectBorder = true;      // los bordes del cuboide nunca se rompen ni explotan
    private final Set<Material> unbreakable = EnumSet.of(Material.BEDROCK, Material.BARRIER);
    private boolean enderPearls = true;
    private boolean fallDamage = true;
    private boolean itemDrop = true;
    private DeathDrops deathDrops = DeathDrops.NEVER;
    private Boolean stun = null; // null = usa stun.por-defecto de config.yml

    private ItemStack[] contents = new ItemStack[36];
    private ItemStack[] armor = new ItemStack[4]; // botas, pantalones, peto, casco
    private ItemStack offhand;

    public Kit(String name) {
        this.name = name;
        this.display = name;
    }

    public String name() { return name; }
    public String display() { return display; }
    public void setDisplay(String display) { this.display = display; }
    public Material icon() { return icon; }
    public void setIcon(Material icon) { this.icon = icon; }
    public GameMode gamemode() { return gamemode; }
    public void setGamemode(GameMode gamemode) { this.gamemode = gamemode; }
    public boolean naturalRegen() { return naturalRegen; }
    public void setNaturalRegen(boolean v) { this.naturalRegen = v; }
    public boolean hunger() { return hunger; }
    public void setHunger(boolean v) { this.hunger = v; }
    public Boolean placeableSetting() { return placeable; }
    public void setPlaceable(Boolean v) { this.placeable = v; }
    public BlockRule breakable() { return breakable; }
    public void setBreakable(BlockRule r) { this.breakable = r; }
    public BlockRule explodable() { return explodable; }
    public void setExplodable(BlockRule r) { this.explodable = r; }

    public String arenaGroup() { return arenaGroup; }
    public void setArenaGroup(String g) { this.arenaGroup = (g == null || g.isBlank()) ? null : g.trim().toLowerCase(Locale.ROOT); }
    public boolean protectBorder() { return protectBorder; }
    public void setProtectBorder(boolean v) { this.protectBorder = v; }
    public Set<Material> unbreakable() { return unbreakable; }
    public void setUnbreakable(Collection<Material> list) {
        unbreakable.clear();
        unbreakable.addAll(list);
    }
    public boolean enderPearls() { return enderPearls; }
    public void setEnderPearls(boolean v) { this.enderPearls = v; }
    public boolean fallDamage() { return fallDamage; }
    public void setFallDamage(boolean v) { this.fallDamage = v; }
    public boolean itemDrop() { return itemDrop; }
    public void setItemDrop(boolean v) { this.itemDrop = v; }

    public Boolean stunSetting() { return stun; }
    public void setStun(Boolean v) { this.stun = v; }

    public DeathDrops deathDrops() { return deathDrops; }
    public void setDeathDrops(DeathDrops d) { this.deathDrops = d == null ? DeathDrops.NEVER : d; }

    public boolean canPlace() {
        return placeable != null ? placeable : !breakable.isNone();
    }

    public ItemStack[] contents() { return contents; }
    public ItemStack[] armor() { return armor; }
    public ItemStack offhand() { return offhand; }

    public void setItems(ItemStack[] contents, ItemStack[] armor, ItemStack offhand) {
        this.contents = new ItemStack[36];
        for (int i = 0; i < 36 && i < contents.length; i++) {
            this.contents[i] = clean(contents[i]);
        }
        this.armor = new ItemStack[4];
        for (int i = 0; i < 4 && i < armor.length; i++) {
            this.armor[i] = clean(armor[i]);
        }
        this.offhand = clean(offhand);
    }

    private static ItemStack clean(ItemStack it) {
        return (it == null || it.getType().isAir()) ? null : it.clone();
    }

    public boolean hasItems() {
        for (ItemStack it : contents) if (it != null) return true;
        for (ItemStack it : armor) if (it != null) return true;
        return offhand != null;
    }

    /**
     * Entrega el kit. layout: slot original -> slot elegido por el jugador (editor de kits).
     */
    public void apply(Player p, Map<Integer, Integer> layout) {
        PlayerInventory inv = p.getInventory();
        inv.clear();

        ItemStack[] storage = new ItemStack[36];
        for (int i = 0; i < 36; i++) {
            if (contents[i] == null) continue;
            int target = layout != null ? layout.getOrDefault(i, i) : i;
            if (target < 0 || target >= 36 || storage[target] != null) target = i;
            storage[target] = contents[i].clone();
        }
        inv.setStorageContents(storage);

        ItemStack[] arm = new ItemStack[4];
        for (int i = 0; i < 4; i++) arm[i] = armor[i] == null ? null : armor[i].clone();
        inv.setArmorContents(arm);

        inv.setItemInOffHand(offhand == null ? new ItemStack(Material.AIR) : offhand.clone());
        p.updateInventory();
    }
}
