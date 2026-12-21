package com.lostworld.practice.listener;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.ffa.FfaArena;
import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.match.Match;
import com.lostworld.practice.util.Text;
import io.papermc.paper.event.player.PlayerShieldDisableEvent;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.util.Vector;

/**
 * Stun (v2.2.6): cuando un hacha rompe el escudo de un jugador, vanilla le da ~10 ticks de inmunidad
 * (no recibe knockback y el siguiente golpe casi no cuenta). Con el stun activo esa inmunidad se quita,
 * asi el combo hacha -> espada/maza entra al instante, como en los servidores de PvP.
 * Se activa por kit (stun: true/false) o con stun.por-defecto en config.yml.
 */
public class StunListener implements Listener {

    private final PracticePlugin plugin;

    public StunListener(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShieldDisable(PlayerShieldDisableEvent e) {
        Player victim = e.getPlayer();
        if (!(e.getDamager() instanceof Player attacker) || attacker.equals(victim)) return;
        if (!plugin.isPracticeWorld(victim.getWorld())) return;
        Kit kit = kitOf(victim);
        if (kit == null || !enabled(kit)) return;

        ConfigurationSection c = plugin.getConfig().getConfigurationSection("stun");
        double push = c == null ? 0.0 : c.getDouble("empuje", 0.0);
        double lift = c == null ? 0.0 : c.getDouble("empuje-vertical", 0.0);
        boolean notify = c == null || c.getBoolean("aviso", true);

        // La inmunidad la pone vanilla despues de este evento, asi que se quita en el tick siguiente.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!victim.isOnline() || victim.isDead()) return;
            victim.setNoDamageTicks(0);
            victim.setLastDamage(0.0);
            if (push > 0 || lift > 0) {
                Vector dir = victim.getLocation().toVector().subtract(attacker.getLocation().toVector()).setY(0);
                if (dir.lengthSquared() > 1.0E-4) dir.normalize().multiply(push);
                else dir = new Vector();
                victim.setVelocity(victim.getVelocity().add(dir.setY(lift)));
            }
            if (notify) {
                if (attacker.isOnline()) {
                    attacker.sendActionBar(Text.mm("<gold><bold>STUN!</bold></gold> <gray>remata ya"));
                    attacker.playSound(attacker.getLocation(), Sound.ITEM_SHIELD_BREAK, 0.6f, 1.6f);
                }
                victim.getWorld().spawnParticle(Particle.CRIT, victim.getLocation().add(0, 1.8, 0), 8, 0.3, 0.2, 0.3, 0.1);
            }
        });
    }

    private boolean enabled(Kit kit) {
        Boolean s = kit.stunSetting();
        return s != null ? s : plugin.getConfig().getBoolean("stun.por-defecto", true);
    }

    private Kit kitOf(Player p) {
        if (plugin.ffa().isIn(p.getUniqueId())) {
            FfaArena a = plugin.ffa().arenaOf(p.getUniqueId());
            return a == null ? null : plugin.ffa().kitOf(a);
        }
        Match m = plugin.matches().get(p.getUniqueId());
        if (m == null || m.state() != Match.State.ACTIVE || !m.isCombatant(p.getUniqueId())) return null;
        return m.kitFor(p.getUniqueId());
    }
}
