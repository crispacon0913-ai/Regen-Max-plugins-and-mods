package com.lostworld.practice.listener;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.ffa.FfaArena;
import com.lostworld.practice.match.Match;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerBucketFillEvent;

/**
 * Bloques, fluidos, fuego y explosiones. Todo lo que cambia durante una partida se registra
 * en el BlockTracker de la partida para regenerarlo despues. Fuera de una partida, las arenas
 * y el lobby estan congelados. Los demas mundos NO se tocan.
 */
public class WorldListener implements Listener {

    private final PracticePlugin plugin;

    public WorldListener(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    /** Partida en la que el jugador esta vivo y peleando. */
    private Match fighting(Player p) {
        Match m = plugin.matches().get(p.getUniqueId());
        if (m != null && m.isCombatant(p.getUniqueId()) && m.state() == Match.State.ACTIVE) return m;
        return null;
    }

    // ---------------- bloque objetivo de eventos ----------------

    /**
     * Cada golpe (movimiento del brazo) mirando el bloque objetivo le quita 1 de vida. No depende de que el
     * bloque se pueda romper: funciona en modo aventura, con bloques irrompibles y aunque WorldGuard bloquee construir.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player p = e.getPlayer();
        if (!plugin.isArenaWorld(p.getWorld())) return;
        Match m = fighting(p);
        if (m == null || !m.isEvent()) return;
        Block target = p.getTargetBlockExact(5);
        if (target != null) m.handleObjectiveHit(p, target);
    }

    // ---------------- romper / poner ----------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (!plugin.isPracticeWorld(p.getWorld()) || plugin.isBypass(p)) return;
        Block b = e.getBlock();
        FfaArena fa = plugin.ffa().arenaOf(p.getUniqueId());
        if (fa != null) {
            if (!fa.allowBreak(b, false)) {
                e.setCancelled(true);
                return;
            }
            boolean placed = fa.blocks().isPlaced(b);
            fa.blocks().recordBefore(b);
            fa.blocks().unmarkPlaced(b);
            if (!placed && !fa.dropBlocks()) e.setDropItems(false); // los bloques puestos por jugadores si se recogen
            e.setExpToDrop(0);
            return;
        }
        Match m = fighting(p);
        if (m != null && m.isEvent() && m.isObjective(b)) {
            e.setCancelled(true); // el bloque objetivo nunca se rompe normal: su vida baja con cada golpe (onSwing)
            return;
        }
        if (m != null && m.allowBreak(b)) {
            m.tracker().recordBefore(b);
            if (!m.isSkyWars()) e.setDropItems(false); // en SkyWars los bloques se recogen para construir
            e.setExpToDrop(0);
            return;
        }
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        if (!plugin.isPracticeWorld(p.getWorld()) || plugin.isBypass(p)) return;
        FfaArena fa = plugin.ffa().arenaOf(p.getUniqueId());
        if (fa != null) {
            if (!fa.allowPlace(e.getBlockPlaced())) {
                e.setCancelled(true);
                return;
            }
            if (e instanceof BlockMultiPlaceEvent multi) {
                for (BlockState s : multi.getReplacedBlockStates()) {
                    fa.blocks().recordState(s);
                    fa.blocks().markPlaced(s.getBlock());
                }
            } else {
                fa.blocks().recordState(e.getBlockReplacedState());
                fa.blocks().markPlaced(e.getBlock());
            }
            return;
        }
        Match m = fighting(p);
        if (m == null || !m.allowPlace(e.getBlockPlaced())) {
            e.setCancelled(true);
            return;
        }
        if (e instanceof BlockMultiPlaceEvent multi) {
            for (BlockState s : multi.getReplacedBlockStates()) {
                m.tracker().recordState(s);
                m.tracker().markPlaced(s.getBlock());
            }
        } else {
            m.tracker().recordState(e.getBlockReplacedState());
            m.tracker().markPlaced(e.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        Player p = e.getPlayer();
        if (!plugin.isPracticeWorld(p.getWorld()) || plugin.isBypass(p)) return;
        FfaArena fa = plugin.ffa().arenaOf(p.getUniqueId());
        if (fa != null) {
            if (!fa.allowPlace(e.getBlock())) {
                e.setCancelled(true);
                return;
            }
            fa.blocks().recordBefore(e.getBlock());
            fa.blocks().markPlaced(e.getBlock());
            return;
        }
        Match m = fighting(p);
        if (m == null || !m.allowPlace(e.getBlock())) {
            e.setCancelled(true);
            return;
        }
        m.tracker().recordBefore(e.getBlock());
        m.tracker().markPlaced(e.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        Player p = e.getPlayer();
        if (!plugin.isPracticeWorld(p.getWorld()) || plugin.isBypass(p)) return;
        FfaArena fa = plugin.ffa().arenaOf(p.getUniqueId());
        if (fa != null) {
            if (!fa.allowPlace(e.getBlock())) e.setCancelled(true);
            else fa.blocks().recordBefore(e.getBlock());
            return;
        }
        Match m = fighting(p);
        if (m == null || !m.allowPlace(e.getBlock())) {
            e.setCancelled(true);
            return;
        }
        m.tracker().recordBefore(e.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        Block b = e.getBlock();
        if (!plugin.isArenaWorld(b.getWorld())) return;
        FfaArena fa = plugin.ffa().arenaAt(b);
        if (fa != null) {
            if (!fa.allowPlace(b)) {
                e.setCancelled(true);
                return;
            }
            fa.blocks().recordBefore(b);
            fa.blocks().markPlaced(b);
            return;
        }
        Match m = plugin.matches().getMatchAt(b.getLocation());
        if (m == null || !m.allowPlace(b)) {
            e.setCancelled(true);
            return;
        }
        m.tracker().recordBefore(b);
        m.tracker().markPlaced(b);
    }

    // ---------------- cambios del entorno (fluidos, fuego, hielo, hojas...) ----------------

    private boolean allowEnvironment(Block b) {
        if (!plugin.isArenaWorld(b.getWorld())) return true;
        FfaArena fa = plugin.ffa().arenaAt(b);
        if (fa != null) {
            // agua/lava que corre, fuego, piedra que se forma... solo si en esa arena se construye o se rompe
            if (fa.blocks().restoring() || (!fa.canPlace() && fa.breakRule() == FfaArena.BreakRule.NADA)) return false;
            fa.blocks().recordBefore(b);
            return true;
        }
        Match m = plugin.matches().getMatchAt(b.getLocation());
        if (m == null) return false;
        m.tracker().recordBefore(b);
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFluid(BlockFromToEvent e) {
        if (!allowEnvironment(e.getToBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (!allowEnvironment(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFade(BlockFadeEvent e) {
        if (!allowEnvironment(e.getBlock())) e.setCancelled(true);
    }

    /** Incluye BlockSpreadEvent (fuego que se propaga, etc.). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onForm(BlockFormEvent e) {
        if (!allowEnvironment(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent e) {
        if (!allowEnvironment(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLeaves(LeavesDecayEvent e) {
        if (!allowEnvironment(e.getBlock())) e.setCancelled(true);
    }

    // ---------------- explosiones ----------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        if (!plugin.isArenaWorld(e.getLocation().getWorld())) return;
        FfaArena fa = plugin.ffa().arenaAt(e.getLocation());
        if (fa != null) {
            if (!fa.dropBlocks()) e.setYield(0f);
            filterFfaExplosion(fa, e.blockList());
            return;
        }
        filterExplosion(plugin.matches().getMatchAt(e.getLocation()), e.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        if (!plugin.isArenaWorld(e.getBlock().getWorld())) return;
        FfaArena fa = plugin.ffa().arenaAt(e.getBlock().getLocation());
        if (fa != null) {
            if (!fa.dropBlocks()) e.setYield(0f);
            filterFfaExplosion(fa, e.blockList());
            return;
        }
        filterExplosion(plugin.matches().getMatchAt(e.getBlock().getLocation()), e.blockList());
    }

    /** Cristales y anclas en el FFA: rompen lo que la arena permita y todo se regenera con el reset. */
    private void filterFfaExplosion(FfaArena fa, java.util.List<Block> blocks) {
        blocks.removeIf(b -> !fa.allowBreak(b, true));
        for (Block b : blocks) {
            fa.blocks().recordBefore(b);
            fa.blocks().unmarkPlaced(b);
        }
    }

    private void filterExplosion(Match m, java.util.List<Block> blocks) {
        if (m == null) {
            blocks.clear();
            return;
        }
        blocks.removeIf(b -> !m.allowExplode(b));
        for (Block b : blocks) m.tracker().recordBefore(b);
    }

    // ---------------- otros ----------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        if (plugin.isArenaWorld(e.getBlock().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        if (plugin.isArenaWorld(e.getBlock().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent e) {
        if (plugin.isPracticeWorld(e.getEntity().getWorld())) e.setCancelled(true);
    }
}
