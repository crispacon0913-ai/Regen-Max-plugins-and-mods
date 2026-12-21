package com.lostworld.practicelite.listener;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.match.Match;
import com.lostworld.practicelite.util.Text;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Locale;

/** Cabezas de jugador con "golden head" en el nombre: clic derecho = regeneracion + absorcion. */
public class GoldenHeadListener implements Listener {

    private final PracticePlugin plugin;

    public GoldenHeadListener(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (e.getHand() == null) return;
        ItemStack item = e.getItem();
        if (item == null || item.getType() != Material.PLAYER_HEAD || !item.hasItemMeta()) return;

        Player p = e.getPlayer();
        Match m = plugin.matches().get(p.getUniqueId());
        if (m == null || !m.isCombatant(p.getUniqueId()) || m.state() != Match.State.ACTIVE) return;

        String needle = plugin.getConfig().getString("golden-head.name-contains", "golden head").toLowerCase(Locale.ROOT);
        String name = Text.plain(item.getItemMeta().displayName()).toLowerCase(Locale.ROOT);
        if (!name.contains(needle)) return;

        e.setCancelled(true);

        ItemStack left = item.clone();
        left.setAmount(item.getAmount() - 1);
        p.getInventory().setItem(e.getHand(), left.getAmount() <= 0 ? null : left);

        int regenTicks = plugin.getConfig().getInt("golden-head.regen-seconds", 9) * 20;
        int regenAmp = plugin.getConfig().getInt("golden-head.regen-amplifier", 1);
        int absTicks = plugin.getConfig().getInt("golden-head.absorption-seconds", 120) * 20;
        int absAmp = plugin.getConfig().getInt("golden-head.absorption-amplifier", 0);
        p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, regenTicks, regenAmp));
        p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, absTicks, absAmp));
        p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_EAT, 1f, 1f);
    }
}
