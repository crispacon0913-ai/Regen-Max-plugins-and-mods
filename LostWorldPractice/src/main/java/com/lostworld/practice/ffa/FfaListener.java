package com.lostworld.practice.ffa;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.Items;
import com.lostworld.practice.util.LocRef;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Jugadores dentro de una arena FFA. PracticeListener deja pasar a estos jugadores
 * (dano, muerte, reaparicion, movimiento...) y todo se decide aqui.
 */
public class FfaListener implements Listener {

    public static final String WAND_PREFIX = "ffawand:";
    /** v2.5.2: jugadores que estan reapareciendo en su arena (2 ticks). */
    private final java.util.Set<java.util.UUID> reviviendo = new java.util.HashSet<>();

    private record Anchor(UUID player, Location at, long time) {}

    private final PracticePlugin plugin;
    private final FfaManager ffa;
    private final Map<UUID, UUID> crystalOwner = new HashMap<>();
    private Anchor lastAnchor;

    public FfaListener(PracticePlugin plugin) {
        this.plugin = plugin;
        this.ffa = plugin.ffa();
    }

    // ---------------- varita de esquinas ----------------

    @EventHandler(priority = EventPriority.LOW)
    public void onWand(PlayerInteractEvent e) {
        String tag = Items.tag(e.getItem());
        if (tag == null || !tag.startsWith(WAND_PREFIX)) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (e.getHand() != EquipmentSlot.HAND || !p.hasPermission("practice.admin")) return;
        FfaArena a = ffa.get(tag.substring(WAND_PREFIX.length()));
        if (a == null) {
            Text.error(p, "Esa arena FFA ya no existe.");
            return;
        }
        Block b = e.getClickedBlock();
        if (b == null) {
            Text.error(p, "Haz clic sobre un bloque (izquierdo = esquina 1, derecho = esquina 2).");
            return;
        }
        boolean first = e.getAction() == Action.LEFT_CLICK_BLOCK;
        if (!first && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (first) a.region1 = LocRef.of(b.getLocation());
        else a.region2 = LocRef.of(b.getLocation());
        ffa.save();
        Text.ok(p, "Esquina " + (first ? "1" : "2") + " de la arena FFA <white>" + a.name() + "</white>: "
                + b.getX() + " " + b.getY() + " " + b.getZ());
        if (a.hasRegion()) {
            Text.info(p, "Cuboide: " + (a.maxX() - a.minX() + 1) + " x " + (a.maxY() - a.minY() + 1) + " x "
                    + (a.maxZ() - a.minZ() + 1) + " bloques" + (a.maxY() == a.minY() ? " <yellow>(misma altura: pon una esquina en el piso y otra en el techo)" : ""));
        }
    }

    /** Anclas de reaparicion: el que la explota se lleva la kill. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onAnchor(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null
                || e.getClickedBlock().getType() != Material.RESPAWN_ANCHOR) return;
        if (!ffa.isIn(e.getPlayer().getUniqueId())) return;
        lastAnchor = new Anchor(e.getPlayer().getUniqueId(), e.getClickedBlock().getLocation(), System.currentTimeMillis());
    }

    // ---------------- dano ----------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        FfaArena a = ffa.arenaOf(p.getUniqueId());
        if (a == null) return;
        if (ffa.isProtected(p.getUniqueId()) && e.getCause() != EntityDamageEvent.DamageCause.VOID) {
            e.setCancelled(true);
            return;
        }
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && !a.fallDamage()) {
            e.setCancelled(true);
            return;
        }
        if (e.getCause() == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION && lastAnchor != null
                && System.currentTimeMillis() - lastAnchor.time() < 1500
                && lastAnchor.at().getWorld() == p.getWorld() && lastAnchor.at().distanceSquared(p.getLocation()) < 144) {
            if (a == ffa.arenaOf(lastAnchor.player())) ffa.tag(p.getUniqueId(), lastAnchor.player());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Player attacker = resolveAttacker(e);
        // golpear un cristal: el que lo explota se lleva lo que haga
        if (e.getEntity() instanceof EnderCrystal crystal) {
            if (attacker != null && ffa.isIn(attacker.getUniqueId())) crystalOwner.put(crystal.getUniqueId(), attacker.getUniqueId());
            return;
        }
        if (!(e.getEntity() instanceof Player victim)) return;
        FfaArena va = ffa.arenaOf(victim.getUniqueId());
        FfaArena aa = attacker == null ? null : ffa.arenaOf(attacker.getUniqueId());
        if (va == null) {
            if (aa != null) e.setCancelled(true); // desde el FFA no se le pega a nadie de afuera
            return;
        }
        if (attacker == null) return; // lava, fuego, cristal sin dueno...
        if (aa != va) {
            e.setCancelled(true);
            return;
        }
        if (attacker.equals(victim)) return; // su propio cristal / flecha
        if (ffa.isProtected(victim.getUniqueId())) {
            e.setCancelled(true);
            attacker.sendActionBar(Text.mm("<gray>Ese jugador acaba de aparecer (protegido)."));
            return;
        }
        ffa.clearProtection(attacker.getUniqueId()); // atacar quita la proteccion de aparicion
        ffa.tag(victim.getUniqueId(), attacker.getUniqueId());
    }

    private Player resolveAttacker(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p) return p;
        if (e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player sp) return sp;
        if (e.getDamager() instanceof TNTPrimed t && t.getSource() instanceof Player tp) return tp;
        if (e.getDamager() instanceof EnderCrystal c) {
            UUID owner = crystalOwner.get(c.getUniqueId());
            if (owner != null) return Bukkit.getPlayer(owner);
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCrystalGone(org.bukkit.event.entity.EntityRemoveEvent e) {
        if (e.getEntity() instanceof EnderCrystal) {
            UUID id = e.getEntity().getUniqueId();
            // el dano de la explosion llega en el mismo tick: se borra un poco despues
            Bukkit.getScheduler().runTaskLater(plugin, () -> crystalOwner.remove(id), 2L);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        FfaArena a = ffa.arenaOf(p.getUniqueId());
        if (a != null && !a.hunger() && e.getFoodLevel() < p.getFoodLevel()) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRegen(EntityRegainHealthEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (e.getRegainReason() != EntityRegainHealthEvent.RegainReason.SATIATED) return;
        FfaArena a = ffa.arenaOf(p.getUniqueId());
        if (a != null && !a.naturalRegen()) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPearl(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof EnderPearl) || !(e.getEntity().getShooter() instanceof Player p)) return;
        FfaArena a = ffa.arenaOf(p.getUniqueId());
        if (a != null && !a.enderPearls()) {
            e.setCancelled(true);
            p.sendActionBar(Text.mm("<red>En esta arena no se pueden usar perlas.</red>"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        FfaArena a = ffa.arenaOf(e.getPlayer().getUniqueId());
        if (a != null && !a.itemDrop()) e.setCancelled(true);
    }

    // ---------------- muerte y reaparicion ----------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        FfaArena a = ffa.arenaOf(p.getUniqueId());
        if (a == null) return;
        e.getDrops().clear();
        e.setKeepInventory(true); // el botin lo reparte el FFA (suelo / asesino / nada) y el inventario queda vacio
        e.setShouldDropExperience(false);
        e.setDroppedExp(0);
        e.deathMessage(null);
        Player killer = ffa.killerOf(p, p.getKiller());
        ffa.processDeath(p, a, killer, false);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && p.isDead()) p.spigot().respawn();
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        FfaArena a = ffa.arenaOf(p.getUniqueId());
        if (a == null) return;
        if (a.onDeath() == FfaArena.OnDeath.LOBBY || !a.enabled()) {
            ffa.remove(p);
            Location l = plugin.lobby().lobbyLocation();
            if (l != null) e.setRespawnLocation(l);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && !plugin.matches().isInMatch(p.getUniqueId()) && !ffa.isIn(p.getUniqueId())) {
                    // v2.5.2: si otro plugin lo saco de los mundos PvP al revivir, vuelve al lobby PvP
                    if (!plugin.isPracticeWorld(p.getWorld())) {
                        Location back = plugin.lobby().lobbyLocation();
                        if (back == null) return;
                        p.teleport(back);
                    }
                    plugin.lobby().prepare(p);
                    Text.info(p, "Vuelve a entrar con <white>/ffa</white> o el item FFA del lobby.");
                }
            }, 2L);
            return;
        }
        Location spawn = ffa.spawnPoint(a);
        if (spawn != null) e.setRespawnLocation(spawn);
        reviviendo.add(p.getUniqueId()); // mientras revive no se le saca del FFA aunque otro plugin lo mueva de mundo
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            reviviendo.remove(p.getUniqueId());
            if (!p.isOnline() || ffa.arenaOf(p.getUniqueId()) != a) return;
            // v2.5.2: otro plugin (un /spawn al morir, el lobby de minijuegos...) pudo cambiar donde revive: se le devuelve a la arena
            if (spawn != null && (p.getWorld() != spawn.getWorld() || !a.inRegion(p.getLocation()))) {
                if (p.getWorld() != spawn.getWorld()) plugin.getLogger().warning("[FFA] " + p.getName() + " revivio en el mundo '"
                        + p.getWorld().getName() + "' en vez de la arena " + a.name() + ": otro plugin cambio la reaparicion. Se le devuelve.");
                p.teleport(spawn);
            }
            ffa.equip(p, a);
        }, 2L);
    }

    // ---------------- limites de la arena ----------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location from = e.getFrom();
        Location to = e.getTo();
        if (from.getBlockX() == to.getBlockX() && from.getBlockY() == to.getBlockY() && from.getBlockZ() == to.getBlockZ()) return;
        Player p = e.getPlayer();
        FfaArena a = ffa.arenaOf(p.getUniqueId());
        if (a == null || !a.hasRegion() || p.isDead()) return;
        if (to.getBlockY() < a.minY() - 1) {
            // cayo por debajo del cuboide: muere (la kill es del ultimo que le pego)
            if (ffa.isProtected(p.getUniqueId())) {
                Location s = ffa.spawnPoint(a);
                if (s != null) e.setTo(s);
            } else {
                p.setHealth(0.0);
            }
            return;
        }
        if (!a.inColumn(to) && a.inColumn(from)) {
            Location back = from.clone();
            back.setYaw(to.getYaw());
            back.setPitch(to.getPitch());
            e.setTo(back);
            p.sendActionBar(Text.mm("<red>Ese es el borde de la arena."));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        FfaArena a = ffa.arenaOf(p.getUniqueId());
        if (a == null || !a.hasRegion()) return;
        PlayerTeleportEvent.TeleportCause c = e.getCause();
        if ((c == PlayerTeleportEvent.TeleportCause.ENDER_PEARL || c == PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT)
                && !a.inColumn(e.getTo())) {
            e.setCancelled(true);
        } else if (c == PlayerTeleportEvent.TeleportCause.COMMAND && !a.inRegion(e.getTo())) {
            ffa.removeAndStrip(p); // un admin lo saco con /tp: deja de estar en el FFA (sin llevarse el kit)
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        FfaArena a = ffa.arenaOf(p.getUniqueId());
        if (a == null || reviviendo.contains(p.getUniqueId())) return;
        String w = a.world();
        if (w == null || !w.equalsIgnoreCase(p.getWorld().getName())) ffa.removeAndStrip(p);
    }

    /** Comandos permitidos dentro de una arena FFA (ffa.allowed-commands). */
    public static boolean commandAllowed(PracticePlugin plugin, String label) {
        List<String> allowed = plugin.getConfig().getStringList("ffa.allowed-commands");
        if (allowed.isEmpty()) allowed = List.of("ffa", "salir", "pvplobby", "msg", "tell", "r");
        return allowed.contains(label) || label.equals("ffa") || label.equals("lwffa");
    }
}
