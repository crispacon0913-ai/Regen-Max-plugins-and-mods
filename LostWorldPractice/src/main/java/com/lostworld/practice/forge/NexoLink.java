package com.lostworld.practice.forge;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Enlace opcional con Nexo (sin dependencia en compilacion, todo por reflexion).
 * Al colocar un mueble de la lista (forja.muebles) crea una forja ahi mismo; al romperlo, la quita.
 */
final class NexoLink implements Listener {

    private static final String PKG = "com.nexomc.nexo.api.events.furniture.";

    private final PracticePlugin plugin;
    private final ForgeManager fm;

    NexoLink(PracticePlugin plugin, ForgeManager fm) {
        this.plugin = plugin;
        this.fm = fm;
    }

    @SuppressWarnings("unchecked")
    void register() {
        if (Bukkit.getPluginManager().getPlugin("Nexo") == null) return;
        try {
            Class<? extends Event> place = (Class<? extends Event>) Class.forName(PKG + "NexoFurniturePlaceEvent");
            Class<? extends Event> brk = (Class<? extends Event>) Class.forName(PKG + "NexoFurnitureBreakEvent");
            Bukkit.getPluginManager().registerEvent(place, this, EventPriority.MONITOR, (l, ev) -> handle(ev, true), plugin);
            Bukkit.getPluginManager().registerEvent(brk, this, EventPriority.MONITOR, (l, ev) -> handle(ev, false), plugin);
            plugin.getLogger().info("Forja: enlazada con Nexo (muebles: " + ids() + ").");
        } catch (Throwable t) {
            plugin.getLogger().warning("Forja: no pude enlazar con Nexo (" + t + "). Usa /forja estacion crear mirando al mueble.");
        }
    }

    private List<String> ids() {
        return fm.muebles();
    }

    private void handle(Event ev, boolean placing) {
        try {
            Object mech = call(ev, "getMechanic");
            Object idObj = mech == null ? null : call(mech, "getItemID");
            if (idObj == null || !ids().contains(String.valueOf(idObj))) return;
            Object ent = call(ev, "getBaseEntity");
            if (!(ent instanceof Entity base)) return;
            Block b = base.getLocation().getBlock();
            if (placing) {
                Object who = call(ev, "getPlayer");
                Player p = who instanceof Player pl ? pl : null;
                // un tick despues, cuando el mueble ya existe del todo
                Bukkit.getScheduler().runTask(plugin, () -> {
                    ForgeStation s = fm.autoStation(b, p);
                    if (s != null && p != null) Text.ok(p, "Forja <white>" + s.id + "</white> creada. Clic derecho al mueble para usarla.");
                });
            } else {
                ForgeStation s = fm.stationAt(b);
                if (s != null) Bukkit.getScheduler().runTask(plugin, () -> fm.removeStation(s.id));
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("Forja/Nexo: " + t);
        }
    }

    private static Object call(Object o, String name) throws Exception {
        Method m = o.getClass().getMethod(name);
        return m.invoke(o);
    }

    /** Da el mueble con el comando de Nexo. */
    static boolean give(Player p, String itemId) {
        if (Bukkit.getPluginManager().getPlugin("Nexo") == null) return false;
        return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "nexo give " + p.getName() + " " + itemId + " 1");
    }

    static boolean isFurnitureBlock(Block b) {
        return b != null && b.getType() == org.bukkit.Material.BARRIER;
    }

    @SuppressWarnings("unused")
    private static Location center(Block b) { return b.getLocation().add(0.5, 0, 0.5); }
}
