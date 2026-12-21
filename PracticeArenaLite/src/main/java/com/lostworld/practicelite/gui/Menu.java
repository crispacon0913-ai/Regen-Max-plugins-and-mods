package com.lostworld.practicelite.gui;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Menu generico: cada slot tiene un item y una accion. */
public class Menu implements InventoryHolder {

    private final Inventory inventory;
    private final Map<Integer, Consumer<Player>> actions = new HashMap<>();
    private long openedAt = 0L;

    public Menu(Component title, int rows) {
        this.inventory = Bukkit.createInventory(this, rows * 9, title);
    }

    public void set(int slot, ItemStack item, Consumer<Player> onClick) {
        inventory.setItem(slot, item);
        if (onClick != null) actions.put(slot, onClick);
    }

    public void fill(ItemStack item) {
        for (int i = 0; i < inventory.getSize(); i++) {
            if (inventory.getItem(i) == null) inventory.setItem(i, item);
        }
    }

    public void click(Player p, int slot) {
        // el menu se abre con el cursor encima de un kit: se ignoran los clics del primer instante
        if (System.currentTimeMillis() - openedAt < 300L) return;
        Consumer<Player> action = actions.get(slot);
        if (action != null) action.accept(p);
    }

    public void open(Player p) {
        openedAt = System.currentTimeMillis();
        p.openInventory(inventory);
    }

    @Override
    public Inventory getInventory() { return inventory; }
}
