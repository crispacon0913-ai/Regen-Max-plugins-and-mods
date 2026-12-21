package com.lostworld.ww2.wand;

import com.lostworld.ww2.util.Msg;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Clics con las hachas de armar vehiculos. */
public final class WandListener implements Listener {
    private final Wands wands;

    public WandListener(Wands wands) {
        this.wands = wands;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        Wands.Wand w = wands.read(p.getInventory().getItemInMainHand());
        if (w == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND || !p.hasPermission("ww2.admin")) return;
        Action a = e.getAction();
        Block b = e.getClickedBlock();
        try {
            if (w.part()) {
                if (a == Action.LEFT_CLICK_BLOCK && b != null) wands.corner(p, b, true);
                else if ((a == Action.RIGHT_CLICK_BLOCK || a == Action.RIGHT_CLICK_AIR) && p.isSneaking()) wands.savePart(p, w);
                else if (a == Action.RIGHT_CLICK_BLOCK && b != null) wands.corner(p, b, false);
            } else {
                if ((a == Action.RIGHT_CLICK_BLOCK || a == Action.RIGHT_CLICK_AIR) && p.isSneaking()) {
                    wands.savePoint(p, w, p.getLocation());
                } else if (a == Action.RIGHT_CLICK_BLOCK && b != null) {
                    Location at = e.getInteractionPoint();
                    if (at == null) at = b.getLocation().add(0.5, 1, 0.5);
                    wands.savePoint(p, w, at);
                }
            }
        } catch (IllegalArgumentException ex) {
            Msg.send(p, "<red>" + Msg.esc(ex.getMessage()) + "</red>");
        }
    }

    /** Con el hacha en la mano no se rompen bloques (sobre todo en creativo). */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent e) {
        if (wands.read(e.getPlayer().getInventory().getItemInMainHand()) != null) e.setCancelled(true);
    }
}
