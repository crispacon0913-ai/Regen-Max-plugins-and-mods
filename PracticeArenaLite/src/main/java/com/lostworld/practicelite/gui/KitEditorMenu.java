package com.lostworld.practicelite.gui;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.kit.Kit;
import com.lostworld.practicelite.util.Items;
import com.lostworld.practicelite.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Editor de kits 100% por interfaz. Los items del kit viven SOLO dentro de esta ventana:
 * el listener bloquea shift-click, teclas numericas, F, soltar, arrastrar y clics en el inventario
 * del jugador, asi que nada se puede sacar. Filas 1-3 = inventario, fila 4 = hotbar.
 */
public class KitEditorMenu implements InventoryHolder {

    public static final int SAVE = 45;
    public static final int RESTORE = 47;
    public static final int CANCEL = 53;

    private final PracticePlugin plugin;
    private final Kit kit;
    private final Inventory inventory;
    private final Map<Integer, Integer> savedLayout;

    public KitEditorMenu(PracticePlugin plugin, Player p, Kit kit) {
        this.plugin = plugin;
        this.kit = kit;
        this.savedLayout = plugin.layouts().get(p.getUniqueId(), kit.name());
        this.inventory = Bukkit.createInventory(this, 54, Text.mm("<green>Editor: <white>" + kit.display()));
        fillEditable(savedLayout);
        fillControls();
    }

    /** Slot de la ventana (0-35) -> slot real del inventario (hotbar 0-8, resto 9-35). */
    public static int guiToStorage(int gui) { return gui < 27 ? 9 + gui : gui - 27; }

    public static int storageToGui(int storage) { return storage >= 9 ? storage - 9 : 27 + storage; }

    private void fillEditable(Map<Integer, Integer> layout) {
        for (int i = 0; i < 36; i++) inventory.setItem(i, null);
        ItemStack[] base = kit.contents();
        for (int i = 0; i < 36; i++) {
            if (base[i] == null) continue;
            int target = layout != null ? layout.getOrDefault(i, i) : i;
            if (target < 0 || target >= 36 || inventory.getItem(storageToGui(target)) != null) target = i;
            inventory.setItem(storageToGui(target), base[i].clone());
        }
    }

    private void fillControls() {
        ItemStack pane = Items.make(Material.GRAY_STAINED_GLASS_PANE, " ", null, null);
        for (int i = 36; i < 54; i++) inventory.setItem(i, pane);

        ItemStack[] armor = kit.armor(); // botas, pantalones, peto, casco
        preview(38, armor[3]);
        preview(39, armor[2]);
        preview(40, armor[1]);
        preview(41, armor[0]);
        preview(43, kit.offhand());

        inventory.setItem(SAVE, Items.make(Material.LIME_WOOL, "<green><bold>Guardar",
                List.of("<gray>Guarda esta distribucion."), null));
        inventory.setItem(RESTORE, Items.make(Material.YELLOW_WOOL, "<yellow><bold>Restaurar orden original",
                List.of("<gray>Vuelve a la distribucion por defecto", "<gray>(luego pulsa Guardar)."), null));
        inventory.setItem(49, Items.make(Material.BOOK, "<aqua><bold>Como se usa",
                List.of("<gray>Clic izquierdo en un item para tomarlo", "<gray>y otro clic en un slot para soltarlo.",
                        "<gray>Solo puedes reordenar, no sacar items.", "<gray>Armadura y offhand no se editan."), null));
        inventory.setItem(CANCEL, Items.make(Material.RED_WOOL, "<red><bold>Cancelar",
                List.of("<gray>Cierra sin guardar."), null));
    }

    private void preview(int slot, ItemStack item) {
        if (item != null) inventory.setItem(slot, item.clone());
    }

    public void open(Player p) { p.openInventory(inventory); }

    /** Vuelve la ventana al orden original (no se guarda hasta pulsar Guardar). */
    public void restore(Player p) {
        if (hasCursor(p)) {
            Text.error(p, "Suelta primero el item que tienes en la mano.");
            return;
        }
        fillEditable(null);
        Text.info(p, "Orden original restaurado. Pulsa <green>Guardar</green> si lo quieres conservar.");
    }

    public void save(Player p) {
        if (hasCursor(p)) {
            Text.error(p, "Suelta primero el item que tienes en la mano en un slot.");
            return;
        }
        ItemStack[] base = kit.contents();
        boolean[] used = new boolean[36];
        Map<Integer, Integer> map = new HashMap<>();

        for (int g = 0; g < 36; g++) {
            ItemStack it = inventory.getItem(g);
            if (it == null || it.getType().isAir()) continue;
            int found = -1;
            for (int o = 0; o < 36; o++) {
                if (used[o] || base[o] == null) continue;
                if (base[o].isSimilar(it) && base[o].getAmount() == it.getAmount()) {
                    found = o;
                    break;
                }
            }
            if (found < 0) {
                Text.error(p, "Algo no cuadra con los items (¿juntaste stacks?). Pulsa Restaurar y vuelve a intentar.");
                return;
            }
            used[found] = true;
            map.put(found, guiToStorage(g));
        }
        int expected = 0;
        for (ItemStack it : base) if (it != null) expected++;
        if (map.size() != expected) {
            Text.error(p, "Faltan items del kit en la ventana. Pulsa Restaurar y vuelve a intentar.");
            return;
        }

        plugin.layouts().put(p.getUniqueId(), kit.name(), map);
        p.closeInventory();
        Text.ok(p, "Distribucion de <white>" + kit.display() + "</white> guardada.");
    }

    private static boolean hasCursor(Player p) {
        ItemStack c = p.getItemOnCursor();
        return c != null && !c.getType().isAir();
    }

    @Override
    public Inventory getInventory() { return inventory; }
}
