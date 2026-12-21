package com.lostworld.ww2.vehicle.ship;

import io.papermc.paper.event.packet.PlayerChunkLoadEvent;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;

/** Lo que pasa alrededor de los barcos caminables: caidas, vuelo, clics que borran bloques falsos, chunks. */
public final class ShipListener implements Listener {
    private final ShipManager ships;

    public ShipListener(ShipManager ships) {
        this.ships = ships;
    }

    /** Sin dano de caida ni ahogo arriba de un barco (el servidor no ve el piso falso). */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void damage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || ships.ships().isEmpty()) return;
        var c = e.getCause();
        if ((c == EntityDamageEvent.DamageCause.FALL || c == EntityDamageEvent.DamageCause.DROWNING
                || c == EntityDamageEvent.DamageCause.SUFFOCATION) && ships.recentlyAboard(p)) e.setCancelled(true);
    }

    /** El vuelo que prende el plugin es solo para que no lo pateen: no se puede volar con doble salto. */
    @EventHandler(ignoreCancelled = true)
    public void flight(PlayerToggleFlightEvent e) {
        if (e.isFlying() && ships.grantedFlight(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void interact(PlayerInteractEvent e) {
        if (!ships.ships().isEmpty()) ships.clicked(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void swing(PlayerAnimationEvent e) {
        if (!ships.ships().isEmpty()) ships.clicked(e.getPlayer());
    }

    /** No se pueden poner bloques ni agua donde esta el barco (quedarian flotando cuando el barco se va). */
    @EventHandler(ignoreCancelled = true)
    public void place(BlockPlaceEvent e) {
        Block b = e.getBlockPlaced();
        if (!ships.ships().isEmpty() && ships.covered(b.getWorld(), b.getX(), b.getY(), b.getZ())) {
            e.setCancelled(true);
            ships.clicked(e.getPlayer());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void bucket(PlayerBucketEmptyEvent e) {
        Block b = e.getBlock();
        if (!ships.ships().isEmpty() && ships.covered(b.getWorld(), b.getX(), b.getY(), b.getZ())) {
            e.setCancelled(true);
            ships.clicked(e.getPlayer());
        }
    }

    @EventHandler
    public void chunk(PlayerChunkLoadEvent e) {
        if (!ships.ships().isEmpty()) ships.chunkSent(e.getPlayer(), e.getChunk().getX(), e.getChunk().getZ());
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        ships.quit(e.getPlayer());
    }

    @EventHandler
    public void death(org.bukkit.event.entity.PlayerDeathEvent e) {
        if (ships.isRiding(e.getPlayer())) ships.quit(e.getPlayer());
    }

    /** Montado en la cubierta, shift no lo baja (se baja solo cuando el barco queda quieto). */
    @EventHandler(priority = EventPriority.HIGH)
    public void dismount(org.bukkit.event.entity.EntityDismountEvent e) {
        if (!(e.getEntity() instanceof Player p) || !e.isCancellable() || ships.internalDismount()) return;
        if (ships.ridingSeat(p, e.getDismounted())) e.setCancelled(true);
    }

    /** Al cuerpo que ven los demas no se le hace dano: se le pasa al jugador. */
    @EventHandler(priority = EventPriority.LOW)
    public void bodyHit(EntityDamageEvent e) {
        if (!e.getEntity().getScoreboardTags().contains(ShipManager.BODY_TAG)) return;
        e.setCancelled(true);
        if (!(e instanceof org.bukkit.event.entity.EntityDamageByEntityEvent ed) || ed.getDamager() instanceof org.bukkit.entity.Projectile) return;
        Player owner = ships.bodyOwner(e.getEntity());
        if (owner != null && !owner.equals(ed.getDamager())) owner.damage(e.getDamage(), e.getDamageSource());
    }

    /**
     * Flechas y tridentes: el que toca el cuerpo le hace el dano al jugador; el que toca al jugador de verdad (que va
     * invisible arriba y atras, con la camara) lo atraviesa.
     */
    @EventHandler(ignoreCancelled = true)
    public void bodyArrow(org.bukkit.event.entity.ProjectileHitEvent e) {
        var hit = e.getHitEntity();
        if (hit == null) return;
        if (hit instanceof Player p && ships.ridingWithBody(p)) {
            e.setCancelled(true);
            return;
        }
        if (!hit.getScoreboardTags().contains(ShipManager.BODY_TAG)) return;
        e.setCancelled(true);
        Player owner = ships.bodyOwner(hit);
        var proj = e.getEntity();
        if (owner == null || (proj.getShooter() instanceof Player sp && sp.equals(owner))) return;
        double dmg = proj instanceof org.bukkit.entity.AbstractArrow a ? Math.ceil(a.getDamage() * a.getVelocity().length()) : 1;
        if (proj.getShooter() instanceof org.bukkit.entity.Entity src) owner.damage(dmg, src);
        else owner.damage(dmg);
        proj.remove();
    }
}
