package com.lostworld.practice.board;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.match.Match;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.RenderType;
import org.bukkit.scoreboard.Scoreboard;

import java.util.UUID;

/**
 * Corazones bajo el nombre de quien esta peleando (duelos, FFA, SkyWars, eventos): se ve la vida
 * del rival sin mirar el chat. Se pone en el tablero de cada jugador y en el principal.
 * Config: vida-bajo-nombre.activo (true por defecto).
 */
public class VidaBajoNombre {

    private static final String OBJ = "lwvida";
    private final PracticePlugin plugin;
    private BukkitTask task;

    public VidaBajoNombre(PracticePlugin plugin) { this.plugin = plugin; }

    public void start() {
        if (task != null) task.cancel();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 4L);
    }

    public void shutdown() {
        if (task != null) task.cancel();
        task = null;
        for (Scoreboard sb : plugin.boards().scoreboards()) {
            Objective o = sb.getObjective(OBJ);
            if (o != null) o.unregister();
        }
    }

    private boolean peleando(Player p) {
        UUID id = p.getUniqueId();
        Match m = plugin.matches().get(id);
        if (m != null) return !m.isSpectator(id);
        return plugin.ffa().isIn(id);
    }

    private void tick() {
        try {
            boolean on = plugin.getConfig().getBoolean("vida-bajo-nombre.activo", true);
            for (Scoreboard sb : plugin.boards().scoreboards()) {
                Objective o = sb.getObjective(OBJ);
                if (!on) {
                    if (o != null) o.unregister();
                    continue;
                }
                if (o == null) {
                    o = sb.registerNewObjective(OBJ, Criteria.DUMMY, Text.mm("<red>❤"), RenderType.HEARTS);
                    o.setDisplaySlot(DisplaySlot.BELOW_NAME);
                }
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (on && peleando(p)) {
                        o.getScore(p.getName()).setScore((int) Math.ceil(Math.max(0, p.getHealth() + p.getAbsorptionAmount())));
                    } else {
                        sb.resetScores(p.getName());
                    }
                }
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("Error en la vida bajo el nombre: " + t);
        }
    }
}
