package com.lostworld.constructor;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** La varita de seleccion: clic izquierdo = esquina 1, clic derecho = esquina 2. */
public final class Selections implements Listener {
    public static final String WAND = "seleccion";

    public static final class Sel {
        public Location a, b;

        public boolean complete() {
            return a != null && b != null && a.getWorld() != null && a.getWorld().equals(b.getWorld());
        }

        public World world() {
            return a.getWorld();
        }

        public int[] box() {
            return new int[]{Math.min(a.getBlockX(), b.getBlockX()), Math.min(a.getBlockY(), b.getBlockY()), Math.min(a.getBlockZ(), b.getBlockZ()),
                    Math.max(a.getBlockX(), b.getBlockX()), Math.max(a.getBlockY(), b.getBlockY()), Math.max(a.getBlockZ(), b.getBlockZ())};
        }

        public String dims() {
            int[] b = box();
            return (b[3] - b[0] + 1) + "x" + (b[4] - b[1] + 1) + "x" + (b[5] - b[2] + 1);
        }
    }

    private final ConstructorPlugin plugin;
    private final Map<UUID, Sel> sels = new HashMap<>();

    public Selections(ConstructorPlugin plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::show, 10L, 10L);
    }

    public Sel get(Player p) {
        return sels.computeIfAbsent(p.getUniqueId(), k -> new Sel());
    }

    /** La seleccion completa, o null avisando al jugador. */
    public Sel need(Player p) {
        Sel s = sels.get(p.getUniqueId());
        if (s == null || !s.complete()) {
            Text.error(p, "Primero marca las 2 esquinas con la varita (<white>/forma varita</white>): clic izquierdo y clic derecho.");
            return null;
        }
        return s;
    }

    public static ItemStack wand() {
        return Tools.make(WAND, Material.BREEZE_ROD, "<gold><bold>Varita de seleccion",
                "Clic izquierdo en un bloque: esquina 1", "Clic derecho en un bloque: esquina 2",
                "Despues: /forma guardar, /camino perfil...");
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (!WAND.equals(Tools.id(e.getItem()))) return;
        Player p = e.getPlayer();
        e.setCancelled(true);
        if (!p.hasPermission("constructor.admin")) return;
        Block b = e.getClickedBlock();
        if (b == null) {
            b = p.getTargetBlockExact(120);
            if (b == null) return;
        }
        Sel s = get(p);
        boolean first = e.getAction() == Action.LEFT_CLICK_BLOCK || e.getAction() == Action.LEFT_CLICK_AIR;
        if (first) s.a = b.getLocation();
        else s.b = b.getLocation();
        if (s.a != null && s.b != null && !s.a.getWorld().equals(s.b.getWorld())) {
            if (first) s.b = null;
            else s.a = null;
        }
        String where = b.getX() + " " + b.getY() + " " + b.getZ();
        p.sendActionBar(Text.mm("<gold>Esquina " + (first ? 1 : 2) + "</gold> <white>" + where
                + (s.complete() ? "</white> <gray>· seleccion " + s.dims() : "")));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (Tools.id(e.getPlayer().getInventory().getItemInMainHand()) != null) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        sels.remove(e.getPlayer().getUniqueId());
    }

    private void show() {
        for (Map.Entry<UUID, Sel> en : sels.entrySet()) {
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null) continue;
            if (!WAND.equals(Tools.id(p.getInventory().getItemInMainHand()))) continue;
            Sel s = en.getValue();
            if (s.complete() && s.world().equals(p.getWorld())) {
                int[] b = s.box();
                Tools.outline(p, b[0], b[1], b[2], b[3], b[4], b[5], Tools.dust(0xFFAA00, 1.2f), 400);
            } else {
                Location l = s.a != null ? s.a : s.b;
                if (l != null && l.getWorld().equals(p.getWorld()))
                    Tools.outline(p, l.getBlockX(), l.getBlockY(), l.getBlockZ(), l.getBlockX(), l.getBlockY(), l.getBlockZ(), Tools.dust(0xFFAA00, 1.2f), 40);
            }
        }
    }
}
