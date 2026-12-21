package com.lostworld.ww2.vehicle;

import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.util.Msg;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Eventos de todos los vehiculos: subir, disparar, bajar, dano e inventario. */
public final class VehicleListener implements Listener {
    private final WW2Plugin plugin;
    private final VehicleManager vm;

    public VehicleListener(WW2Plugin plugin, VehicleManager vm) {
        this.plugin = plugin;
        this.vm = vm;
    }

    /** Quien va en un asiento con armas (no los pasajeros, que usan sus cosas). */
    private boolean armed(Player p) {
        Vehicle v = vm.vehicleOf(p);
        Vehicle.SeatSlot s = v == null ? null : v.seatOf(p.getUniqueId());
        return s != null && v.takesInventory(s);
    }

    // ------------------------------------------------------------------ subir y disparar

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) {
        if (e.getEntity() instanceof AbstractArrow a) vm.trackArrow(a);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        if (armed(p)) {
            e.setCancelled(true);
            if (e.getHand() == EquipmentSlot.HAND) vm.trigger(p);
            return;
        }
        Vehicle v = vm.byHitbox(e.getRightClicked());
        if (v == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND || vm.isSeated(p)) return;
        vm.board(p, v, p.isSneaking());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractAt(PlayerInteractAtEntityEvent e) {
        if (armed(e.getPlayer()) || vm.byHitbox(e.getRightClicked()) != null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!armed(p)) return;
        if (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) {
            e.setCancelled(true);
            if (e.getHand() == EquipmentSlot.HAND) vm.trigger(p);
        } else if (e.getAction() == Action.LEFT_CLICK_BLOCK) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (!vm.isSeated(e.getPlayer())) return;
        e.setCancelled(true);
        vm.swapSeat(e.getPlayer());
    }

    /** Golpes a la hitbox: a las torretas les hacen dano, a los demas nada. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent e) {
        Vehicle v = vm.byHitbox(e.getAttacked());
        if (v == null) return;
        e.setCancelled(true);
        if (vm.isSeated(e.getPlayer())) return;
        vm.melee(e.getPlayer(), v);
    }

    // ------------------------------------------------------------------ bajarse

    @EventHandler(priority = EventPriority.HIGH)
    public void onDismount(EntityDismountEvent e) {
        if (!(e.getEntity() instanceof Player p) || vm.internalDismount()) return;
        Vehicle v = vm.vehicleOf(p);
        if (v == null) return;
        Vehicle.SeatSlot s = v.seatOf(p.getUniqueId());
        // no cancelable o sin shift = lo saco otra cosa (teletransporte de otro plugin, muerte...): se deja ir
        if (s == null || !e.isCancellable() || !p.getCurrentInput().isSneak()) {
            vm.detach(p, Vehicle.Exit.DENIED, true);
            return;
        }
        Vehicle.Exit how = v.exit(s, plugin.rules());
        if (how != Vehicle.Exit.DENIED) {
            vm.detach(p, how, true);
            return;
        }
        e.setCancelled(true);
        p.sendActionBar(Msg.mm("<red>" + v.exitDenied(s) + "</red>"));
    }

    // ------------------------------------------------------------------ dano

    /** Los que van adentro no reciben dano: lo recibe el vehiculo (salvo la explosion final, el vacio y /kill). */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (vm.blastFriendly(p)) {
            e.setCancelled(true);
            return;
        }
        if (!vm.shieldedSeat(p) || vm.killing(p)) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.VOID || e.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        e.setCancelled(true);
        if (e instanceof EntityDamageByEntityEvent ed && ed.getDamager() instanceof Projectile proj) {
            Player shooter = proj.getShooter() instanceof Player sp ? sp : null;
            proj.remove();
            Vehicle v = vm.vehicleOf(p);
            vm.damage(v, v instanceof com.lostworld.ww2.vehicle.kinds.TurretVehicle ? plugin.rules().turretArrowDamage : plugin.rules().arrowDamage, shooter);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHitboxDamage(EntityDamageByEntityEvent e) {
        if (vm.byHitbox(e.getEntity()) != null) e.setCancelled(true);
    }

    /**
     * Murio sentado: antes que los demas plugins (LOWEST) se le devuelven sus cosas y se lo baja, asi
     * LostWorldPractice (o quien sea) ve su inventario de verdad y no las armas del vehiculo.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        e.getDrops().removeIf(vm::isTool);
        if (!vm.isSeated(p)) return;
        ItemStack[] own = vm.takeSaved(p);
        vm.detach(p, Vehicle.Exit.DENIED, false);
        if (own == null) return;
        p.getInventory().setStorageContents(own);
        if (!e.getKeepInventory()) {
            for (ItemStack it : own) if (it != null && !it.getType().isAir()) e.getDrops().add(it);
        }
    }

    /** Por si algun plugin agrego las armas a lo que se suelta despues. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeathLate(PlayerDeathEvent e) {
        e.getDrops().removeIf(vm::isTool);
    }

    // ------------------------------------------------------------------ inventario

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent e) {
        if (vm.isTool(e.getItemDrop().getItemStack()) || armed(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p && armed(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        vm.playerGone(e.getPlayer());
    }
}
