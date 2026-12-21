package com.lostworld.practicelite.util;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;

public final class Items {

    private static NamespacedKey TAG;

    private Items() {}

    public static void init(Plugin plugin) {
        TAG = new NamespacedKey(plugin, "practice_item");
    }

    public static ItemStack make(Material mat, String name, List<String> lore, String tag) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Text.noItalic(name));
        if (lore != null && !lore.isEmpty()) {
            meta.lore(lore.stream().map(Text::noItalic).toList());
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        if (tag != null) {
            meta.getPersistentDataContainer().set(TAG, PersistentDataType.STRING, tag);
        }
        item.setItemMeta(meta);
        return item;
    }

    /** Devuelve el id interno de un item del lobby, o null si no es uno de los nuestros. */
    public static String tag(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(TAG, PersistentDataType.STRING);
    }

    /** Quita del inventario todos los items del lobby (por etiqueta, no por material). */
    public static void strip(Player p) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (tag(inv.getItem(i)) != null) inv.setItem(i, null);
        }
    }
}
