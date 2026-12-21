package com.lostworld.br;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/** Items propios del Battle Royale (todos llevan la etiqueta "br_item" para reconocerlos). */
public final class Items {

    public static final String VENDA = "venda", BOTIQUIN = "botiquin", CHALECO = "chaleco",
            BARRICADA = "barricada", BENGALA = "bengala", SALTAR = "saltar", PARACAIDAS = "paracaidas";

    private final NamespacedKey clave;

    public Items(LostWorldBR plugin) { this.clave = new NamespacedKey(plugin, "br_item"); }

    private ItemStack hacer(Material m, int n, String id, String nombre, NamedTextColor color, String... lore) {
        ItemStack it = new ItemStack(m, Math.max(1, n));
        ItemMeta meta = it.getItemMeta();
        meta.itemName(Component.text(nombre, color).decoration(TextDecoration.ITALIC, false));
        meta.lore(java.util.Arrays.stream(lore).map(l -> Component.text(l, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)).toList());
        meta.getPersistentDataContainer().set(clave, PersistentDataType.STRING, id);
        it.setItemMeta(meta);
        return it;
    }

    public ItemStack venda(int n) { return hacer(Material.PAPER, n, VENDA, "Venda", NamedTextColor.WHITE, "Clic derecho: cura 3 corazones"); }

    public ItemStack botiquin(int n) { return hacer(Material.RED_DYE, n, BOTIQUIN, "Botiquin", NamedTextColor.RED, "Clic derecho: cura toda la vida"); }

    public ItemStack chaleco(int n) { return hacer(Material.IRON_INGOT, n, CHALECO, "Chaleco", NamedTextColor.AQUA, "Clic derecho: +4 corazones de escudo"); }

    public ItemStack barricada(int n) { return hacer(Material.SANDSTONE, n, BARRICADA, "Barricada", NamedTextColor.GOLD, "Clic derecho: pone una pared de sacos delante", "Dura unos segundos"); }

    public ItemStack bengala() {
        ItemStack it = hacer(Material.CROSSBOW, 1, BENGALA, "Pistola de bengalas", NamedTextColor.RED, "Clic derecho: dispara una bengala", "Cae un suministro con el mejor loot", "Un solo uso: todos ven donde cae");
        ItemMeta m = it.getItemMeta();
        m.setEnchantmentGlintOverride(true);
        it.setItemMeta(m);
        return it;
    }

    public ItemStack saltar() { return hacer(Material.FEATHER, 1, SALTAR, "Saltar del avion", NamedTextColor.GREEN, "Clic derecho o Shift: salta"); }

    public ItemStack paracaidas() {
        ItemStack it = hacer(Material.ELYTRA, 1, PARACAIDAS, "Paracaidas", NamedTextColor.WHITE, "Planeas hasta abrirlo");
        ItemMeta m = it.getItemMeta();
        m.setUnbreakable(true);
        m.addEnchant(Enchantment.BINDING_CURSE, 1, true);
        it.setItemMeta(m);
        return it;
    }

    public String id(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(clave, PersistentDataType.STRING);
    }

    public boolean es(ItemStack it, String id) { return id.equals(id(it)); }

    public List<String> todos() { return List.of(VENDA, BOTIQUIN, CHALECO, BARRICADA, BENGALA); }
}
