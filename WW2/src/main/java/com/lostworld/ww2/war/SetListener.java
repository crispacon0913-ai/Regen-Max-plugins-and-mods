package com.lostworld.ww2.war;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Botones de los sets: funciona aunque otro plugin (por ejemplo la proteccion de la arena) cancele el clic. */
public final class SetListener implements Listener {
    private final WarSets sets;

    public SetListener(WarSets sets) {
        this.sets = sets;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClick(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND || e.getClickedBlock() == null) return;
        sets.press(e.getPlayer(), e.getClickedBlock());
    }
}
