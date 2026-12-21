package com.lostworld.ww2.game;

import com.lostworld.ww2.WW2Plugin;
import io.papermc.paper.event.player.PlayerArmSwingEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/** Muertes, reapariciones, fuego amigo, salidas y golpes a los motores de los jugadores en partida. */
public final class GameListener implements Listener {
    private final WW2Plugin plugin;
    private final GameManager gm;

    public GameListener(WW2Plugin plugin, GameManager gm) {
        this.plugin = plugin;
        this.gm = gm;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!gm.inGame(p)) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setKeepLevel(true);
        gm.died(p);
        // reaparece solo, en el barco de su equipo
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && p.isDead()) p.spigot().respawn();
        }, 2L);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Location at = gm.respawnPoint(p);
        if (at == null) return;
        e.setRespawnLocation(at);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) gm.respawned(p);
        });
    }

    /** Sin fuego amigo entre jugadores de la partida, y nadie se lastima durante la cuenta regresiva. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPvp(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim) || !gm.inGame(victim)) return;
        Player attacker = e.getDamager() instanceof Player p ? p
                : e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player sp ? sp : null;
        if (attacker == null || attacker == victim || !gm.inGame(attacker)) return;
        Game g = gm.game();
        if (!g.started() || g.team(victim.getUniqueId()).equals(g.team(attacker.getUniqueId()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && gm.inGame(p) && !gm.game().started()) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (gm.inGame(e.getPlayer()) && plugin.getConfig().getBoolean("eventos.proteger-mapa", true)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (gm.inGame(e.getPlayer()) && plugin.getConfig().getBoolean("eventos.proteger-mapa", true)) e.setCancelled(true);
    }

    /** Golpes a los bloques de un motor enemigo. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerArmSwingEvent e) {
        Player p = e.getPlayer();
        if (!(gm.game() instanceof CruiserGame g) || !g.playing(p.getUniqueId()) || plugin.vehicles().isSeated(p)) return;
        g.swing(p, p.getTargetBlockExact(5));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onProjectile(ProjectileHitEvent e) {
        if (!(gm.game() instanceof CruiserGame g) || !(e.getEntity() instanceof AbstractArrow a)) return;
        if (!(a.getShooter() instanceof Player shooter) || !g.playing(shooter.getUniqueId())) return;
        Location at = e.getHitBlock() != null ? e.getHitBlock().getLocation().add(0.5, 0.5, 0.5) : a.getLocation();
        g.projectile(shooter, at);
    }

    /** Las entidades invisibles de los puntos clave: nunca se lastiman, el dano va al punto. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onTargetDamage(EntityDamageEvent e) {
        if (!e.getEntity().getScoreboardTags().contains(com.lostworld.ww2.vehicle.VehicleManager.TARGET_TAG)) return;
        double dmg = e.getDamage();
        e.setCancelled(true);
        if (!(gm.game() instanceof CruiserGame g)) {
            e.getEntity().remove(); // quedo de una partida que ya no existe
            return;
        }
        CruiserGame.Engine en = g.engineOf(e.getEntity());
        if (en == null || dmg <= 0) return;
        g.targetHit(en, e);
    }

    /** El mundo de la partida en curso (cruceros y helicarriers), o null. */
    private org.bukkit.World arena() {
        if (!(gm.game() instanceof CruiserGame g) || !plugin.getConfig().getBoolean("eventos.proteger-mapa", true)) return null;
        return g.world();
    }

    /** Las explosiones (granadas y cohetes de las armas, vehiculos) no rompen el mapa durante la partida. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(org.bukkit.event.entity.EntityExplodeEvent e) {
        if (e.getLocation().getWorld() == arena()) e.blockList().clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(org.bukkit.event.block.BlockExplodeEvent e) {
        if (e.getBlock().getWorld() == arena()) e.blockList().clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBurn(org.bukkit.event.block.BlockBurnEvent e) {
        if (e.getBlock().getWorld() == arena()) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onIgnite(org.bukkit.event.block.BlockIgniteEvent e) {
        if (e.getBlock().getWorld() == arena() && e.getCause() != org.bukkit.event.block.BlockIgniteEvent.IgniteCause.FLINT_AND_STEEL) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSpread(org.bukkit.event.block.BlockSpreadEvent e) {
        if (e.getSource().getType() == org.bukkit.Material.FIRE && e.getBlock().getWorld() == arena()) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        gm.quit(e.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        gm.joinedServer(e.getPlayer());
    }
}
