package com.lostworld.practicelite.kit;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.util.List;

/**
 * Los 7 modos de la version Lite. Vienen con items listos para jugar; el admin puede cambiar sus items
 * (/practice kit save MODO) y sus reglas (kits.yml o /practice kit set), pero no crear modos nuevos.
 */
public final class DefaultKits {

    private DefaultKits() {}

    public static final List<String> IDS = List.of("sword", "axe", "uhc", "netheriteop", "potpvp", "mace", "crystal");

    /** Reglas por defecto (lo que no este en kits.yml). */
    public static Kit create(String id) {
        Kit k = new Kit(id);
        switch (id) {
            case "sword" -> rules(k, "<aqua>Sword", Material.DIAMOND_SWORD, true, false);
            case "axe" -> rules(k, "<gold>Axe", Material.DIAMOND_AXE, true, false);
            case "uhc" -> {
                rules(k, "<yellow>UHC", Material.GOLDEN_APPLE, false, true);
                k.setPlaceable(true);
                k.setBreakable(BlockRule.PLACED);
                k.setExplodable(BlockRule.PLACED);
                k.setArenaGroup("uhc");
            }
            case "netheriteop" -> rules(k, "<dark_purple>Netherite OP", Material.NETHERITE_SWORD, true, false);
            case "potpvp" -> rules(k, "<red>Pot PvP", Material.SPLASH_POTION, true, false);
            case "mace" -> rules(k, "<light_purple>Mace", Material.MACE, true, false);
            case "crystal" -> {
                rules(k, "<light_purple>Crystal", Material.END_CRYSTAL, true, true);
                k.setPlaceable(true);
                k.setBreakable(BlockRule.ALL);
                k.setExplodable(BlockRule.ALL);
                k.setProtectBorder(true);
                k.setArenaGroup("crystal");
            }
            default -> { }
        }
        applyItems(k);
        return k;
    }

    private static void rules(Kit k, String display, Material icon, boolean regen, boolean hunger) {
        k.setDisplay(display);
        k.setIcon(icon);
        k.setNaturalRegen(regen);
        k.setHunger(hunger);
        k.setBreakable(BlockRule.NONE);
        k.setExplodable(BlockRule.NONE);
    }

    /** Items de fabrica del modo (inventario, armadura botas->casco y offhand). */
    public static void applyItems(Kit k) {
        ItemStack[] c = new ItemStack[36];
        ItemStack[] a = new ItemStack[4];
        ItemStack off = null;
        switch (k.name().toLowerCase(java.util.Locale.ROOT)) {
            case "sword" -> {
                armor(a, "DIAMOND", 0, 0);
                c[0] = ench(Material.DIAMOND_SWORD, Enchantment.UNBREAKING, 3);
                c[8] = new ItemStack(Material.COOKED_BEEF, 32);
            }
            case "axe" -> {
                armor(a, "DIAMOND", 0, 0);
                c[0] = new ItemStack(Material.DIAMOND_AXE);
                c[1] = new ItemStack(Material.DIAMOND_SWORD);
                c[2] = new ItemStack(Material.CROSSBOW);
                c[3] = new ItemStack(Material.BOW);
                c[8] = new ItemStack(Material.ARROW, 6);
                off = new ItemStack(Material.SHIELD);
            }
            case "uhc" -> {
                armor(a, "DIAMOND", 2, 0);
                c[0] = ench(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 3);
                c[1] = ench(Material.DIAMOND_AXE, Enchantment.SHARPNESS, 1);
                c[2] = ench(Material.BOW, Enchantment.POWER, 2);
                c[3] = new ItemStack(Material.FISHING_ROD);
                c[4] = new ItemStack(Material.GOLDEN_APPLE, 8);
                c[5] = new ItemStack(Material.WATER_BUCKET);
                c[6] = new ItemStack(Material.LAVA_BUCKET);
                c[7] = new ItemStack(Material.COBBLESTONE, 64);
                c[8] = new ItemStack(Material.OAK_PLANKS, 64);
                c[9] = new ItemStack(Material.ARROW, 32);
                c[10] = new ItemStack(Material.DIAMOND_PICKAXE);
                c[11] = new ItemStack(Material.COOKED_BEEF, 32);
                c[14] = new ItemStack(Material.WATER_BUCKET);
                c[15] = new ItemStack(Material.LAVA_BUCKET);
                off = new ItemStack(Material.SHIELD);
            }
            case "netheriteop" -> {
                armor(a, "NETHERITE", 4, 0);
                c[0] = ench(ench(Material.NETHERITE_SWORD, Enchantment.SHARPNESS, 5), Enchantment.FIRE_ASPECT, 2);
                c[1] = ench(Material.NETHERITE_AXE, Enchantment.SHARPNESS, 5);
                c[2] = new ItemStack(Material.GOLDEN_APPLE, 64);
                c[3] = new ItemStack(Material.ENDER_PEARL, 16);
                c[4] = new ItemStack(Material.TOTEM_OF_UNDYING);
                c[8] = new ItemStack(Material.COOKED_BEEF, 64);
                off = new ItemStack(Material.TOTEM_OF_UNDYING);
            }
            case "potpvp" -> {
                armor(a, "DIAMOND", 2, 3);
                c[0] = ench(ench(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 2), Enchantment.FIRE_ASPECT, 1);
                c[1] = new ItemStack(Material.ENDER_PEARL, 16);
                c[2] = potion(Material.POTION, PotionType.STRONG_SWIFTNESS);
                c[8] = new ItemStack(Material.COOKED_BEEF, 64);
                c[17] = potion(Material.POTION, PotionType.STRONG_SWIFTNESS);
                for (int i = 3; i < 36; i++) {
                    if (c[i] == null) c[i] = potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING);
                }
            }
            case "mace" -> {
                armor(a, "DIAMOND", 4, 0);
                c[0] = ench(Material.MACE, Enchantment.DENSITY, 4);
                c[1] = ench(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 3);
                c[2] = new ItemStack(Material.WIND_CHARGE, 64);
                c[3] = new ItemStack(Material.ENDER_PEARL, 16);
                c[4] = new ItemStack(Material.GOLDEN_APPLE, 16);
                c[8] = new ItemStack(Material.COOKED_BEEF, 64);
                off = new ItemStack(Material.SHIELD);
            }
            case "crystal" -> {
                armor(a, "NETHERITE", 4, 0);
                a[1] = ench(Material.NETHERITE_LEGGINGS, Enchantment.BLAST_PROTECTION, 4);
                c[0] = ench(Material.NETHERITE_SWORD, Enchantment.SHARPNESS, 5);
                c[1] = new ItemStack(Material.END_CRYSTAL, 64);
                c[2] = new ItemStack(Material.OBSIDIAN, 64);
                c[3] = new ItemStack(Material.RESPAWN_ANCHOR, 64);
                c[4] = new ItemStack(Material.GLOWSTONE, 64);
                c[5] = new ItemStack(Material.ENDER_PEARL, 16);
                c[6] = new ItemStack(Material.GOLDEN_APPLE, 64);
                c[7] = new ItemStack(Material.EXPERIENCE_BOTTLE, 64);
                c[8] = new ItemStack(Material.TOTEM_OF_UNDYING);
                c[9] = new ItemStack(Material.END_CRYSTAL, 64);
                c[10] = new ItemStack(Material.OBSIDIAN, 64);
                for (int i = 27; i < 36; i++) c[i] = new ItemStack(Material.TOTEM_OF_UNDYING);
                off = new ItemStack(Material.TOTEM_OF_UNDYING);
            }
            default -> { }
        }
        k.setItems(c, a, off);
    }

    /** Armadura completa del material (DIAMOND/NETHERITE) con Proteccion y Irrompibilidad opcionales. */
    private static void armor(ItemStack[] a, String mat, int prot, int unbreaking) {
        String[] parts = {"BOOTS", "LEGGINGS", "CHESTPLATE", "HELMET"};
        for (int i = 0; i < 4; i++) {
            ItemStack it = new ItemStack(Material.valueOf(mat + "_" + parts[i]));
            if (prot > 0) it.addUnsafeEnchantment(Enchantment.PROTECTION, prot);
            if (unbreaking > 0) it.addUnsafeEnchantment(Enchantment.UNBREAKING, unbreaking);
            a[i] = it;
        }
    }

    private static ItemStack ench(Material m, Enchantment e, int level) {
        return ench(new ItemStack(m), e, level);
    }

    private static ItemStack ench(ItemStack it, Enchantment e, int level) {
        it.addUnsafeEnchantment(e, level);
        return it;
    }

    private static ItemStack potion(Material m, PotionType type) {
        ItemStack it = new ItemStack(m);
        if (it.getItemMeta() instanceof PotionMeta meta) {
            meta.setBasePotionType(type);
            it.setItemMeta(meta);
        }
        return it;
    }
}
