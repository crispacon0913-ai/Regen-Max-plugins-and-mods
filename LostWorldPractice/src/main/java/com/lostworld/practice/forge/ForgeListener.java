package com.lostworld.practice.forge;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.Text;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Clics en los yunques de la forja y en su pantalla. */
public class ForgeListener implements Listener {

    private final PracticePlugin plugin;
    private final ForgeManager fm;

    ForgeListener(PracticePlugin plugin, ForgeManager fm) {
        this.plugin = plugin;
        this.fm = fm;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (!fm.enabled()) return;
        Player p = e.getPlayer();
        ForgeStation mine = fm.sessionOf(p.getUniqueId());
        Block b = e.getClickedBlock();
        FusionAltar altar = b == null ? null : fm.altarAt(b);
        if (altar != null) {
            e.setCancelled(true);
            if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getHand() == EquipmentSlot.HAND) altar.use(p);
            return;
        }
        ForgeStation st = b == null ? null : fm.stationAt(b);
        if (st != null) {
            e.setCancelled(true);   // no abre el menu del yunque
            if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getHand() == EquipmentSlot.HAND) {
                if (st == mine) mine.click();
                else st.open(p);
            } else if (mine != null && e.getHand() == EquipmentSlot.HAND) {
                mine.click();
            }
            return;
        }
        // yunques sueltos dentro de la zona tampoco abren su menu
        if (b != null && b.getType().name().contains("ANVIL") && fm.inZone(b.getLocation())) {
            e.setCancelled(true);
            if (e.getAction() == Action.RIGHT_CLICK_BLOCK) Text.info(p, "Ese yunque no es una forja.");
            return;
        }
        // adornos de la sala (hornos, piedras de afilar, mesas, calderos...): no abren nada
        if (b != null && e.getAction() == Action.RIGHT_CLICK_BLOCK && fm.inZone(b.getLocation()) && isDecor(b.getType())
                && !(p.getGameMode() == org.bukkit.GameMode.CREATIVE && p.hasPermission("practice.admin"))) {
            e.setCancelled(true);
            return;
        }
        if (mine != null) {
            e.setCancelled(true);
            if (e.getHand() == EquipmentSlot.HAND) mine.click();
        }
    }

    private static boolean isDecor(org.bukkit.Material m) {
        String n = m.name();
        return n.contains("FURNACE") || n.equals("SMOKER") || n.equals("GRINDSTONE") || n.equals("SMITHING_TABLE") || n.equals("CRAFTING_TABLE")
                || n.equals("STONECUTTER") || n.equals("LOOM") || n.equals("BARREL") || n.equals("CHEST") || n.equals("CAMPFIRE") || n.equals("SOUL_CAMPFIRE")
                || n.contains("CAULDRON") || n.equals("ENCHANTING_TABLE") || n.equals("FLETCHING_TABLE") || n.equals("CARTOGRAPHY_TABLE");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        ForgeStation mine = fm.sessionOf(e.getPlayer().getUniqueId());
        if (mine != null) mine.click();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        ForgeStation mine = fm.sessionOf(e.getPlayer().getUniqueId());
        if (mine == null || !mine.ids.contains(e.getRightClicked().getUniqueId())) return;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND) mine.click();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttackEntity(PrePlayerAttackEntityEvent e) {
        ForgeStation mine = fm.sessionOf(e.getPlayer().getUniqueId());
        if (mine == null || !mine.ids.contains(e.getAttacked().getUniqueId())) return;
        e.setCancelled(true);
        mine.click();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        fm.migrate(p);
        if (fm.rewardAvailable(p)) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && fm.rewardAvailable(p)) {
                    Text.info(p, "<gold>🎁 Tienes una recompensa de bienvenida:</gold> <white>2 trims y 2 tintes</white>. Reclamala en el menu principal o con <white>/forja recompensa</white>.");
                }
            }, 80L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { fm.onQuit(e.getPlayer()); }
}
