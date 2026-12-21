package com.lostworld.practice.listener;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.arena.Arena;
import com.lostworld.practice.event.IntroPlayer;
import com.lostworld.practice.util.LocRef;
import com.lostworld.practice.gui.Menu;
import com.lostworld.practice.gui.Menus;
import com.lostworld.practice.match.LandingRuntime;
import com.lostworld.practice.match.Match;
import com.lostworld.practice.queue.QueueType;
import com.lostworld.practice.util.Items;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.InventoryHolder;
import com.lostworld.practice.gui.KitEditorMenu;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Trident;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Todo lo que tiene que ver con jugadores. Cada handler sale de inmediato si el jugador
 * NO esta en los mundos de practica, asi el survival nunca se ve afectado.
 */
public class PracticeListener implements Listener {

    private final PracticePlugin plugin;

    public PracticeListener(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    // =====================================================================
    //  Entrada / salida / cambio de mundo
    // =====================================================================

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) {
                plugin.tiers().refresh(p, null);
                plugin.boards().refresh(p);
            }
        }, 20L);
        if (!plugin.getConfig().getBoolean("lobby.teleport-on-join", true)) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && plugin.isPracticeWorld(p.getWorld()) && !plugin.isBypass(p)) {
                plugin.lobby().sendToLobby(p);
            }
        }, 10L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        plugin.boards().remove(p);
        plugin.ffa().handleQuit(p);
        LandingRuntime test = LandingRuntime.testOf(id);
        if (test != null) test.endTest();
        plugin.events().handleQuit(p);
        plugin.queues().leave(p, false);
        Match m = plugin.matches().get(id);
        if (m != null) m.handleLeave(p);
        plugin.parties().handleQuit(p);
        plugin.challenges().clear(id);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) plugin.boards().refresh(p);
        }, 5L);
        boolean fromPractice = plugin.isPracticeWorld(e.getFrom());
        boolean toPractice = plugin.isPracticeWorld(p.getWorld());

        if (fromPractice && !toPractice) {
            // salio de los mundos de practica (por /spawn, admin, etc.)
            plugin.events().leave(p, false);
            plugin.queues().leave(p, false);
            Match m = plugin.matches().get(id);
            if (m != null) m.handleLeave(p);
            if (!plugin.isBypass(p)) {
                Items.strip(p);
                GameMode gm = p.getGameMode();
                if (gm == GameMode.SPECTATOR || gm == GameMode.ADVENTURE) p.setGameMode(GameMode.SURVIVAL);
            }
            return;
        }
        if (toPractice) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline() || plugin.matches().isInMatch(id) || plugin.ffa().isIn(id) || plugin.isBypass(p)) return;
                if (plugin.isLobbyWorld(p.getWorld())) {
                    plugin.lobby().prepare(p);
                } else if (plugin.isArenaWorld(p.getWorld())) {
                    plugin.lobby().sendToLobby(p);
                }
            }, 3L);
        }
    }

    // =====================================================================
    //  Items del lobby / interacciones
    // =====================================================================

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!plugin.isPracticeWorld(p.getWorld())) return;
        if (plugin.welcome() != null && plugin.welcome().isOpen(p)) return; // la pantalla de bienvenida se lleva el clic
        Action action = e.getAction();

        if (action == Action.PHYSICAL) {
            if (!plugin.isBypass(p)) e.setCancelled(true); // pisar tierra de cultivo, placas, etc.
            return;
        }

        String tag = Items.tag(e.getItem());
        if (tag != null && tag.startsWith(WAND_PREFIX)) {
            e.setCancelled(true);
            if (e.getHand() == EquipmentSlot.HAND) useWand(p, tag.substring(WAND_PREFIX.length()), action, e.getClickedBlock());
            return;
        }
        if (tag != null) {
            e.setCancelled(true);
            boolean right = action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK;
            if (right && e.getHand() == EquipmentSlot.HAND && plugin.isLobbyWorld(p.getWorld())) {
                handleLobbyItem(p, tag);
            }
            return;
        }

        LandingRuntime test = LandingRuntime.testOf(p.getUniqueId());
        if (test != null && e.getHand() == EquipmentSlot.HAND && e.getClickedBlock() != null
                && (action == Action.RIGHT_CLICK_BLOCK || action == Action.LEFT_CLICK_BLOCK)
                && test.handleClick(p, e.getClickedBlock(), action == Action.RIGHT_CLICK_BLOCK)) {
            e.setCancelled(true);
            return;
        }
        Match lm = plugin.matches().get(p.getUniqueId());
        if (lm != null && lm.isEvent() && e.getHand() == EquipmentSlot.HAND && e.getClickedBlock() != null
                && (action == Action.RIGHT_CLICK_BLOCK || action == Action.LEFT_CLICK_BLOCK)
                && lm.landingClick(p, e.getClickedBlock(), action == Action.RIGHT_CLICK_BLOCK)) {
            e.setCancelled(true);
            return;
        }

        if (action == Action.RIGHT_CLICK_BLOCK && !plugin.isBypass(p)
                && !plugin.matches().isInMatch(p.getUniqueId())) {
            Block b = e.getClickedBlock();
            // en el FFA se pueden usar anclas, puertas, etc., pero no abrir cofres del mapa
            boolean ffaOk = plugin.ffa().isIn(p.getUniqueId()) && b != null
                    && !(b.getState(false) instanceof org.bukkit.block.Container);
            if (b != null && b.getType().isInteractable() && !ffaOk) e.setCancelled(true);
        }
    }

    public static final String WAND_PREFIX = "wand:";

    /** Comandos para salir que nunca se bloquean (aunque no esten en allowed-commands). */
    private static final List<String> ALWAYS_ALLOWED = List.of("pvplobby", "pvpspawn", "salir", "leavematch", "salirpartida");

    /** Varita de /practice arena wand: clic izquierdo = esquina 1, clic derecho = esquina 2 (sobre un bloque). */
    private void useWand(Player p, String arenaName, Action action, Block clicked) {
        if (!p.hasPermission("practice.admin")) return;
        Arena a = plugin.arenas().get(arenaName);
        if (a == null) {
            Text.error(p, "La arena '" + Text.escape(arenaName) + "' ya no existe.");
            return;
        }
        if (clicked == null) {
            Text.error(p, "Haz clic sobre un bloque (izquierdo = esquina 1, derecho = esquina 2).");
            return;
        }
        String point = action == Action.LEFT_CLICK_BLOCK ? "region1" : action == Action.RIGHT_CLICK_BLOCK ? "region2" : null;
        if (point == null) return;
        a.setPoint(point, LocRef.of(clicked.getLocation()));
        plugin.arenas().save();
        Text.ok(p, "Esquina " + (point.equals("region1") ? "1" : "2") + " de <white>" + a.name() + "</white>: "
                + clicked.getX() + " " + clicked.getY() + " " + clicked.getZ());
        if (a.hasRegion()) {
            Text.info(p, "Cuboide: " + (a.maxX() - a.minX() + 1) + " x " + (a.maxY() - a.minY() + 1) + " x "
                    + (a.maxZ() - a.minZ() + 1) + " bloques" + (a.is3D() ? "" : " <yellow>(las dos esquinas estan a la misma altura: pon una en el piso y otra en el techo)"));
            plugin.arenas().showOutline(p, a, 5);
        }
    }

    private void handleLobbyItem(Player p, String id) {
        switch (id) {
            case "unranked" -> Menus.kitSelect(plugin, p, "<aqua>Cola Unranked",
                    kit -> plugin.queues().join(p, QueueType.UNRANKED, kit));
            case "ranked" -> Menus.kitSelect(plugin, p, "<gold>Cola Ranked",
                    kit -> plugin.queues().join(p, QueueType.RANKED, kit));
            case "ffa" -> {
                // v1.10: el item abre las arenas FFA siempre abiertas (ffa.lobby-item: cola = la cola FFA vieja)
                if ("cola".equalsIgnoreCase(plugin.getConfig().getString("ffa.lobby-item", "arenas"))) {
                    Menus.kitSelect(plugin, p, "<red>Cola FFA", kit -> plugin.queues().join(p, QueueType.FFA, kit));
                } else {
                    com.lostworld.practice.ffa.FfaMenus.select(plugin, p);
                }
            }
            case "skywars" -> plugin.skywars().join(p);
            case "arcade" -> plugin.lobby().salirAlArcade(p);
            case "party" -> Menus.party(plugin, p);
            case "kiteditor" -> Menus.editorHome(plugin, p);
            case "perfil" -> plugin.panels().toggle(p);
            case "forja-inventario" -> plugin.forge().openInventory(p);
            case "forja-spawn" -> {
                plugin.lobby().sendToLobby(p);
                p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.3f);
            }
            case "spectate" -> Menus.spectate(plugin, p);
            case "eventinfo" -> plugin.events().sendInfo(p);
            case "leavequeue" -> {
                if (plugin.events().isWaiting(p.getUniqueId())) {
                    plugin.events().leave(p, true);
                } else {
                    plugin.queues().leave(p, true);
                    plugin.lobby().giveItems(p);
                }
            }
            default -> { }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        if (!plugin.isPracticeWorld(p.getWorld()) || plugin.isBypass(p)) return;
        if (e.getRightClicked() instanceof ArmorStand || e.getRightClicked() instanceof Hanging) {
            e.setCancelled(true);
        }
    }

    // =====================================================================
    //  Menus e inventarios
    // =====================================================================

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent e) {
        InventoryHolder holder = e.getView().getTopInventory().getHolder(false);
        if (holder instanceof KitEditorMenu editor) {
            handleEditorClick(e, editor);
            return;
        }
        if (holder instanceof Menu menu) {
            e.setCancelled(true);
            if (e.getClick() == ClickType.LEFT && e.getClickedInventory() == e.getView().getTopInventory()
                    && e.getWhoClicked() instanceof Player p) {
                final int slot = e.getSlot();
                Bukkit.getScheduler().runTask(plugin, () -> menu.click(p, slot));
            }
            return;
        }
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (lobbyLocked(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent e) {
        InventoryHolder dragHolder = e.getView().getTopInventory().getHolder(false);
        if (dragHolder instanceof Menu || dragHolder instanceof KitEditorMenu) {
            e.setCancelled(true);
            return;
        }
        if (e.getWhoClicked() instanceof Player p && lobbyLocked(p)) e.setCancelled(true);
    }

    /** En el lobby nadie puede mover items (salvo admins creativos o editando un kit). */
    private boolean lobbyLocked(Player p) {
        if (!plugin.isLobbyWorld(p.getWorld())) return false;
        if (plugin.isBypass(p)) return false;
        return !plugin.matches().isInMatch(p.getUniqueId());
    }

    private boolean outsideMatchLocked(Player p) {
        if (!plugin.isPracticeWorld(p.getWorld()) || plugin.isBypass(p)) return false;
        if (plugin.ffa().isIn(p.getUniqueId())) return false;
        return !plugin.matches().isInMatch(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        Player p = e.getPlayer();
        if (outsideMatchLocked(p)) {
            e.setCancelled(true);
            return;
        }
        Match m = plugin.matches().get(p.getUniqueId());
        if (m != null && m.isCombatant(p.getUniqueId()) && !m.kitFor(p.getUniqueId()).itemDrop()) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (outsideMatchLocked(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (outsideMatchLocked(p)) {
            e.setCancelled(true);
            return;
        }
        // espectadores y eliminados (justo al reaparecer) no se llevan el botin de los que siguen peleando
        Match m = plugin.matches().get(p.getUniqueId());
        if (m != null && !m.isCombatant(p.getUniqueId())) e.setCancelled(true);
    }

    // =====================================================================
    //  Dano, hambre, regeneracion
    // =====================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (!plugin.isPracticeWorld(p.getWorld())) return;
        UUID id = p.getUniqueId();
        if (plugin.ffa().isIn(id)) return; // lo decide FfaListener
        Match m = plugin.matches().get(id);

        if (m == null || !m.isCombatant(id)) {
            e.setCancelled(true);
            if (m == null && e.getCause() == EntityDamageEvent.DamageCause.VOID && !plugin.isBypass(p)) {
                plugin.lobby().teleportToLobby(p);
            }
            return;
        }
        if (m.state() != Match.State.ACTIVE || m.isProtected(id)) {
            e.setCancelled(true);
            return;
        }
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && !m.kitFor(id).fallDamage()) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPearl(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof EnderPearl) || !(e.getEntity().getShooter() instanceof Player p)) return;
        Match m = plugin.matches().get(p.getUniqueId());
        if (m != null && m.isCombatant(p.getUniqueId()) && !m.kitFor(p.getUniqueId()).enderPearls()) {
            e.setCancelled(true);
            p.sendActionBar(Text.mm("<red>En este kit no se pueden usar perlas.</red>"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPvp(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        if (!plugin.isPracticeWorld(victim.getWorld())) return;
        Player attacker = resolveAttacker(e);
        if (attacker == null) return;
        if (plugin.ffa().isIn(victim.getUniqueId()) || plugin.ffa().isIn(attacker.getUniqueId())) return; // FfaListener

        Match mv = plugin.matches().get(victim.getUniqueId());
        Match ma = plugin.matches().get(attacker.getUniqueId());
        if (mv == null || mv != ma || mv.state() != Match.State.ACTIVE
                || !mv.isCombatant(victim.getUniqueId()) || !mv.isCombatant(attacker.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        if (!attacker.equals(victim) && mv.areTeammates(attacker, victim)) {
            e.setCancelled(true);
            return;
        }
        if (mv.isSeated(attacker.getUniqueId())) { // nadie pelea desde la lancha (ahi es inmortal)
            e.setCancelled(true);
            return;
        }
        mv.clearProtection(attacker.getUniqueId()); // atacar quita la proteccion de reaparicion
        if (mv.isSkyWars()) mv.skywarsRuntime().onHit(attacker, victim); // para dar la kill si cae al vacio
    }

    private Player resolveAttacker(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p) return p;
        if (e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player sp) return sp;
        if (e.getDamager() instanceof TNTPrimed t && t.getSource() instanceof Player tp) return tp;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player p) || !plugin.isPracticeWorld(p.getWorld())) return;
        if (plugin.ffa().isIn(p.getUniqueId())) return;
        Match m = plugin.matches().get(p.getUniqueId());
        if (m == null || !m.isCombatant(p.getUniqueId()) || !m.hunger()) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRegen(EntityRegainHealthEvent e) {
        if (!(e.getEntity() instanceof Player p) || !plugin.isPracticeWorld(p.getWorld())) return;
        if (e.getRegainReason() != EntityRegainHealthEvent.RegainReason.SATIATED) return;
        Match m = plugin.matches().get(p.getUniqueId());
        if (m != null && m.isCombatant(p.getUniqueId()) && !m.naturalRegen()) e.setCancelled(true);
    }

    // =====================================================================
    //  Muerte y reaparicion
    // =====================================================================

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!plugin.isPracticeWorld(p.getWorld())) return;
        UUID id = p.getUniqueId();
        if (plugin.ffa().isIn(id)) return; // FfaListener reparte el botin y lo hace reaparecer

        Match m = plugin.matches().get(id);
        // en SkyWars el que muere suelta su botin (se limpia al terminar la partida)
        if (m == null || !m.isSkyWars() || !m.isCombatant(id)) e.getDrops().clear();
        e.setShouldDropExperience(false);
        e.deathMessage(null);

        if (m != null && !m.isSkyWars() && m.isCombatant(id) && m.dropsOnDeath(id)) {
            // se sueltan copias de todo lo que llevaba (inventario, armadura, offhand) y se vacia el inventario,
            // asi funciona igual aunque el mundo tenga keepInventory activado
            e.setKeepInventory(true);
            m.dropInventory(p);
        }
        if (m != null && m.isCombatant(id)) m.handleDeath(p, p.getKiller());

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && p.isDead()) p.spigot().respawn();
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        if (plugin.ffa().isIn(p.getUniqueId())) return;
        Match m = plugin.matches().get(p.getUniqueId());
        if (m != null) {
            Location c = m.arena().centerLocation();
            if (c != null) e.setRespawnLocation(c);
            // v2.5.2: si otro plugin cambia donde revive, se le devuelve a la arena de su partida
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline() || plugin.matches().get(p.getUniqueId()) != m || c == null) return;
                if (p.getWorld() != c.getWorld()) p.teleport(c);
            }, 2L);
            return;
        }
        if (plugin.isPracticeWorld(p.getWorld())) {
            Location l = plugin.lobby().lobbyLocation();
            if (l != null) e.setRespawnLocation(l);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline() || plugin.matches().isInMatch(p.getUniqueId())) return;
                // v2.4.2: si otro plugin lo saco a otro mundo al revivir, vuelve al lobby PvP (murio en Arena PvP)
                if (!plugin.isPracticeWorld(p.getWorld())) {
                    Location back = plugin.lobby().lobbyLocation();
                    if (back == null) return;
                    p.teleport(back);
                }
                plugin.lobby().prepare(p);
            }, 2L);
        }
    }

    // =====================================================================
    //  Movimiento, teletransportes, comandos, mobs
    // =====================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location from = e.getFrom();
        Location to = e.getTo();
        if (to == null) return;
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        if (IntroPlayer.isWatching(id)) {
            // presentacion del evento: la camara queda fija, solo se puede mirar alrededor
            if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
                Location fixed = from.clone();
                fixed.setYaw(to.getYaw());
                fixed.setPitch(to.getPitch());
                e.setTo(fixed);
            }
            return;
        }
        if (plugin.ffa().isIn(id)) return; // limites del FFA: FfaListener
        Match m = plugin.matches().get(id);

        if (m == null) {
            if (to.getY() < plugin.lobbyVoidY() && plugin.isLobbyWorld(to.getWorld()) && !plugin.isBypass(p)) {
                plugin.lobby().teleportToLobby(p);
            } else if ((from.getBlockX() != to.getBlockX() || from.getBlockZ() != to.getBlockZ()) && !plugin.isBypass(p)) {
                // nadie que no juegue ni espectee puede entrar a una arena con partida en curso
                Match target = plugin.matches().getMatchByRegion(to);
                if (target != null) {
                    if (target.arena().inRegion(from)) {
                        plugin.matches().eject(p); // ya estaba dentro
                    } else {
                        e.setCancelled(true);      // la arena en uso funciona como una pared
                        p.sendActionBar(Text.mm("<red>Esa arena esta en uso.</red> <gray>Usa Espectar en el lobby para verla.</gray>"));
                    }
                }
            }
            return;
        }
        if (!m.isCombatant(id)) {
            // espectadores y eliminados no pueden salir del cuboide de la arena
            if ((m.isSpectator(id) || m.isDeadWatcher(id)) && m.arena().hasRegion() && !m.arena().inRegion(to)
                    && m.arena().inRegion(from)) {
                Location back = from.clone();
                back.setYaw(to.getYaw());
                back.setPitch(to.getPitch());
                e.setTo(back);
            }
            return;
        }

        if (m.state() == Match.State.COUNTDOWN) {
            if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
                Location fixed = from.clone();
                fixed.setYaw(to.getYaw());
                fixed.setPitch(to.getPitch());
                e.setTo(fixed);
            }
            return;
        }
        if (m.state() == Match.State.ACTIVE && m.arena().hasRegion()
                && plugin.getConfig().getBoolean("match.out-of-bounds-kills", true)
                && (from.getBlockX() != to.getBlockX() || from.getBlockY() != to.getBlockY() || from.getBlockZ() != to.getBlockZ())
                && m.arena().outOfBounds(to)) {
            m.killForBoundary(p);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        Location to = e.getTo();
        if (to == null) return;
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.SPECTATE && IntroPlayer.isWatching(p.getUniqueId())) {
            e.setCancelled(true); // en la presentacion no se salta a otros jugadores
            return;
        }
        if (plugin.ffa().isIn(p.getUniqueId())) return;
        Match m = plugin.matches().get(p.getUniqueId());
        double radius = plugin.getConfig().getDouble("match.spectator-leash", 70.0);

        // tampoco se puede entrar a una arena en uso por teletransporte (perlas, comandos, warps...)
        if (m == null && !plugin.isBypass(p) && e.getCause() != PlayerTeleportEvent.TeleportCause.SPECTATE) {
            Match target = plugin.matches().getMatchByRegion(to);
            Location lobbySpawn = plugin.lobby().lobbyLocation();
            boolean toLobby = lobbySpawn != null && lobbySpawn.getWorld() == to.getWorld()
                    && lobbySpawn.getBlockX() == to.getBlockX() && lobbySpawn.getBlockZ() == to.getBlockZ();
            if (target != null && !toLobby) {
                e.setCancelled(true);
                Text.error(p, "Esa arena esta en uso. Usa el item <white>Espectar</white> del lobby para verla.");
                return;
            }
        }

        if (e.getCause() == PlayerTeleportEvent.TeleportCause.SPECTATE) {
            if (!plugin.isPracticeWorld(p.getWorld())) return;
            if (m == null) {
                if (!p.hasPermission("practice.admin")) e.setCancelled(true);
                return;
            }
            if (!m.arena().contains(to, radius)) e.setCancelled(true);
            return;
        }
        if (m != null && e.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL
                && m.arena().hasRegion() && !m.arena().inRegion(to)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (p.hasPermission("practice.admin")) return;
        boolean inMatch = plugin.matches().get(p.getUniqueId()) != null;
        boolean queued = plugin.queues().isQueued(p.getUniqueId()) || plugin.events().isWaiting(p.getUniqueId());
        boolean inFfa = plugin.ffa().isIn(p.getUniqueId());
        if (!inMatch && !queued && !inFfa) return; // fuera de cola y de partida: no se bloquea nada

        String msg = e.getMessage();
        if (msg.length() < 2) return;
        String label = msg.substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        int colon = label.indexOf(':');
        if (colon >= 0) label = label.substring(colon + 1);

        if (ALWAYS_ALLOWED.contains(label)) return;
        if (inFfa) {
            if (!com.lostworld.practice.ffa.FfaListener.commandAllowed(plugin, label)) {
                e.setCancelled(true);
                Text.error(p, "No puedes usar ese comando en el FFA. Usa <white>/salir</white> para volver al lobby.");
            }
            return;
        }
        List<String> allowed;
        if (inMatch) {
            allowed = plugin.getConfig().getStringList("match.allowed-commands");
        } else {
            allowed = plugin.getConfig().getStringList("queue.allowed-commands");
            if (allowed.isEmpty()) allowed = List.of("leavequeue", "salircola");
            if (!allowed.contains("event") || !allowed.contains("skywars")) {
                List<String> merged = new java.util.ArrayList<>(allowed);
                for (String c : new String[]{"event", "skywars", "sw"}) if (!merged.contains(c)) merged.add(c);
                allowed = merged;
            }
        }
        if (!allowed.contains(label)) {
            e.setCancelled(true);
            if (inMatch) {
                Text.error(p, "No puedes usar ese comando en una partida. Usa <white>/pvplobby</white> para abandonar.");
            } else {
                Text.error(p, "Estas en cola o en la sala de un evento: usa <white>/leavequeue</white> (o el item rojo) para salir, o <white>/event leave</white>.");
            }
        }
    }

    /** Lanchas: en pleno viaje nadie se baja con shift. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onDismount(org.bukkit.event.entity.EntityDismountEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        LandingRuntime test = LandingRuntime.testOf(p.getUniqueId());
        if (test != null) {
            if (test.handleDismount(p, e.isCancellable()) && e.isCancellable()) e.setCancelled(true);
            return;
        }
        Match m = plugin.matches().get(p.getUniqueId());
        if (m == null || !m.isEvent()) return;
        if (m.landingDismount(p, e.isCancellable()) && e.isCancellable()) e.setCancelled(true);
    }

    /** Flechas clavadas en bloques: desaparecen al rato (muchas flechas juntas generan lag). */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onArrowHit(ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof AbstractArrow arrow) || arrow instanceof Trident || e.getHitBlock() == null) return;
        if (!plugin.isPracticeWorld(arrow.getWorld())) return;
        long ticks = plugin.getConfig().getLong("match.arrow-despawn-ticks", 20L);
        if (ticks < 0) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (arrow.isValid()) arrow.remove();
        }, Math.max(1L, ticks));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!plugin.isPracticeWorld(e.getLocation().getWorld())) return;
        switch (e.getSpawnReason()) {
            case NATURAL, CHUNK_GEN, SPAWNER, REINFORCEMENTS, PATROL, RAID, VILLAGE_INVASION -> e.setCancelled(true);
            default -> { }
        }
    }

    // =====================================================================
    //  Editor de kits: ventana blindada
    // =====================================================================

    /**
     * Todo queda cancelado salvo el clic izquierdo normal (tomar / soltar / intercambiar un stack completo)
     * dentro de la zona editable. Shift-click, teclas numericas, F, soltar, doble clic, clic derecho,
     * clic fuera de la ventana y clics en el inventario del jugador: todo cancelado.
     */
    private void handleEditorClick(InventoryClickEvent e, KitEditorMenu editor) {
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int raw = e.getRawSlot();
        int size = e.getView().getTopInventory().getSize();
        if (raw < 0 || raw >= size) return;
        if (e.getClick() != ClickType.LEFT) return;

        if (raw < 36) {
            switch (e.getAction()) {
                case PICKUP_ALL, PLACE_ALL, SWAP_WITH_CURSOR -> e.setCancelled(false);
                default -> { }
            }
            return;
        }
        if (raw == KitEditorMenu.SAVE) {
            Bukkit.getScheduler().runTask(plugin, () -> editor.save(p));
        } else if (raw == KitEditorMenu.RESTORE) {
            Bukkit.getScheduler().runTask(plugin, () -> editor.restore(p));
        } else if (raw == KitEditorMenu.CANCEL) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                p.closeInventory();
                Text.info(p, "Edicion cancelada.");
            });
        }
    }

    /** Si se cierra la ventana con un item en la mano (cursor), se destruye: nunca llega al inventario. */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onInventoryClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder(false) instanceof KitEditorMenu && e.getPlayer() instanceof Player p) {
            p.setItemOnCursor(null);
        }
    }

    // =====================================================================
    //  Comandos de PvP prohibidos fuera de los mundos de practica
    // =====================================================================

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPracticeCommandOutside(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (plugin.isPracticeWorld(p.getWorld())) return;
        String msg = e.getMessage();
        if (msg.length() < 2) return;
        String label = msg.substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        PluginCommand pc = Bukkit.getPluginCommand(label);
        if (pc != null && pc.getPlugin() == plugin && !pc.getName().equalsIgnoreCase("event")
                && !pc.getName().equalsIgnoreCase("party") && !pc.getName().equalsIgnoreCase("pvplobby")) {
            e.setCancelled(true);
            Text.error(p, "Los comandos de PvP solo funcionan en los mundos <white>" + plugin.lobbyWorldName()
                    + "</white> y <white>" + plugin.arenaWorldName() + "</white>.");
        }
    }
}
