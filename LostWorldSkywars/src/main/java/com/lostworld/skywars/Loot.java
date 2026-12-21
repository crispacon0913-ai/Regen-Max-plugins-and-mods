package com.lostworld.skywars;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Lo que sale en los cofres: isla (basico), medio (mejor) y centro (lo mejor). */
public final class Loot {

    private Loot() {}

    public static void llenar(Inventory inv, String tabla, Random r) {
        inv.clear();
        List<ItemStack> items = new ArrayList<>();
        switch (tabla) {
            case "cofre_centro" -> centro(items, r);
            case "cofre_medio" -> medio(items, r);
            default -> isla(items, r);
        }
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < inv.getSize(); i++) slots.add(i);
        Collections.shuffle(slots, r);
        for (int i = 0; i < items.size() && i < slots.size(); i++) inv.setItem(slots.get(i), items.get(i));
    }

    private static ItemStack it(Material m, int n) { return new ItemStack(m, n); }

    private static <T> T uno(Random r, T... l) { return l[r.nextInt(l.length)]; }

    private static ItemStack bloques(Random r, int n) {
        return it(uno(r, Material.COBBLESTONE, Material.OAK_PLANKS, Material.STONE_BRICKS, Material.WHITE_WOOL, Material.SANDSTONE), n);
    }

    private static ItemStack con(ItemStack i, Enchantment e, int nivel) {
        i.addUnsafeEnchantment(e, nivel);
        return i;
    }

    private static ItemStack pocion(Material tipo, PotionType t) {
        ItemStack i = new ItemStack(tipo);
        if (i.getItemMeta() instanceof PotionMeta pm) {
            pm.setBasePotionType(t);
            i.setItemMeta(pm);
        }
        return i;
    }

    private static void isla(List<ItemStack> o, Random r) {
        o.add(it(uno(r, Material.STONE_SWORD, Material.STONE_SWORD, Material.IRON_SWORD, Material.WOODEN_SWORD, Material.STONE_AXE), 1));
        o.add(bloques(r, 64));
        o.add(bloques(r, 32 + r.nextInt(33)));
        o.add(it(uno(r, Material.COOKED_BEEF, Material.COOKED_PORKCHOP, Material.BREAD), 8 + r.nextInt(9)));
        o.add(it(uno(r, Material.IRON_PICKAXE, Material.STONE_PICKAXE, Material.IRON_AXE), 1));
        if (r.nextInt(100) < 70) o.add(it(uno(r, Material.IRON_HELMET, Material.CHAINMAIL_HELMET, Material.LEATHER_HELMET), 1));
        if (r.nextInt(100) < 70) o.add(it(uno(r, Material.IRON_CHESTPLATE, Material.CHAINMAIL_CHESTPLATE, Material.LEATHER_CHESTPLATE), 1));
        if (r.nextInt(100) < 55) o.add(it(uno(r, Material.IRON_LEGGINGS, Material.CHAINMAIL_LEGGINGS, Material.LEATHER_LEGGINGS), 1));
        if (r.nextInt(100) < 55) o.add(it(uno(r, Material.IRON_BOOTS, Material.CHAINMAIL_BOOTS, Material.LEATHER_BOOTS), 1));
        if (r.nextInt(100) < 35) { o.add(it(Material.BOW, 1)); o.add(it(Material.ARROW, 10 + r.nextInt(11))); }
        if (r.nextInt(100) < 40) o.add(it(uno(r, Material.SNOWBALL, Material.EGG), 16));
        if (r.nextInt(100) < 25) o.add(it(Material.FISHING_ROD, 1));
        if (r.nextInt(100) < 20) o.add(it(Material.GOLDEN_APPLE, 1));
        if (r.nextInt(100) < 12) o.add(it(Material.ENDER_PEARL, 1));
        if (r.nextInt(100) < 18) o.add(pocion(Material.SPLASH_POTION, uno(r, PotionType.HEALING, PotionType.SWIFTNESS)));
    }

    private static void medio(List<ItemStack> o, Random r) {
        o.add(con(it(uno(r, Material.IRON_SWORD, Material.IRON_SWORD, Material.DIAMOND_SWORD), 1), Enchantment.SHARPNESS, r.nextInt(2) + 1));
        o.add(bloques(r, 64));
        o.add(bloques(r, 64));
        o.add(it(Material.COOKED_BEEF, 12));
        o.add(it(uno(r, Material.IRON_HELMET, Material.DIAMOND_HELMET), 1));
        o.add(it(uno(r, Material.IRON_CHESTPLATE, Material.IRON_CHESTPLATE, Material.DIAMOND_CHESTPLATE), 1));
        if (r.nextInt(100) < 60) o.add(it(Material.IRON_LEGGINGS, 1));
        if (r.nextInt(100) < 60) o.add(it(Material.IRON_BOOTS, 1));
        o.add(it(Material.IRON_PICKAXE, 1));
        if (r.nextInt(100) < 55) { o.add(it(Material.BOW, 1)); o.add(it(Material.ARROW, 16)); }
        o.add(it(Material.GOLDEN_APPLE, 1 + r.nextInt(2)));
        if (r.nextInt(100) < 40) o.add(it(Material.ENDER_PEARL, 1 + r.nextInt(2)));
        if (r.nextInt(100) < 35) o.add(pocion(Material.SPLASH_POTION, uno(r, PotionType.STRONG_HEALING, PotionType.SWIFTNESS, PotionType.STRENGTH)));
        if (r.nextInt(100) < 30) o.add(it(Material.SNOWBALL, 16));
    }

    private static void centro(List<ItemStack> o, Random r) {
        o.add(con(it(uno(r, Material.DIAMOND_SWORD, Material.DIAMOND_SWORD, Material.IRON_SWORD), 1), Enchantment.SHARPNESS, 1 + r.nextInt(2)));
        o.add(it(uno(r, Material.DIAMOND_HELMET, Material.IRON_HELMET), 1));
        o.add(it(uno(r, Material.DIAMOND_CHESTPLATE, Material.IRON_CHESTPLATE), 1));
        o.add(it(uno(r, Material.DIAMOND_LEGGINGS, Material.IRON_LEGGINGS), 1));
        o.add(it(uno(r, Material.DIAMOND_BOOTS, Material.IRON_BOOTS), 1));
        o.add(bloques(r, 64));
        o.add(bloques(r, 64));
        o.add(it(Material.COOKED_BEEF, 16));
        o.add(it(Material.GOLDEN_APPLE, 2 + r.nextInt(2)));
        o.add(it(Material.ENDER_PEARL, 2));
        if (r.nextInt(100) < 70) { o.add(con(it(Material.BOW, 1), Enchantment.POWER, 1)); o.add(it(Material.ARROW, 20)); }
        if (r.nextInt(100) < 50) o.add(pocion(Material.SPLASH_POTION, PotionType.STRONG_HEALING));
        if (r.nextInt(100) < 35) o.add(pocion(Material.SPLASH_POTION, PotionType.STRENGTH));
        if (r.nextInt(100) < 30) o.add(it(Material.DIAMOND_PICKAXE, 1));
    }
}
