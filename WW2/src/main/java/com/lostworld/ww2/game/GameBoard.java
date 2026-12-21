package com.lostworld.ww2.game;

import com.lostworld.ww2.util.Msg;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Scoreboard lateral de las partidas de WW2 (lobby, modo, estado, equipo, vidas, tiempo y lo propio de cada modo). */
final class GameBoard {

    private static final int MAX = 15;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private final Map<UUID, List<String>> last = new HashMap<>();

    /** Se llama cada pocos ticks mientras hay partida. */
    void update(Game g) {
        // los que ya no juegan vuelven al scoreboard normal
        for (UUID id : new java.util.ArrayList<>(boards.keySet())) {
            if (g.playing(id) && !g.ended) continue;
            drop(id);
        }
        if (g.ended) return;
        for (Player p : g.players()) show(p, g.boardLines(p));
    }

    void clear() {
        for (UUID id : new java.util.ArrayList<>(boards.keySet())) drop(id);
    }

    private void drop(UUID id) {
        Scoreboard sb = boards.remove(id);
        last.remove(id);
        Player p = Bukkit.getPlayer(id);
        if (sb != null && p != null && p.getScoreboard() == sb) p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
    }

    private void show(Player p, List<String> lines) {
        UUID u = p.getUniqueId();
        Scoreboard sb = boards.get(u);
        if (sb == null) {
            sb = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective o = sb.registerNewObjective("lwww2", Criteria.DUMMY, Component.empty());
            o.setDisplaySlot(DisplaySlot.SIDEBAR);
            try {
                o.numberFormat(NumberFormat.blank());
            } catch (Throwable ignored) { }
            boards.put(u, sb);
            last.remove(u);
        }
        if (p.getScoreboard() != sb) {
            p.setScoreboard(sb);
            last.remove(u);
        }
        if (lines.equals(last.get(u))) return;
        last.put(u, lines);
        Objective o = sb.getObjective("lwww2");
        if (o == null) return;
        o.displayName(Msg.mm(lines.get(0)));
        int n = Math.min(MAX, lines.size() - 1);
        for (int i = 0; i < MAX; i++) {
            String entry = "§" + Integer.toHexString(i) + "§r";
            if (i < n) {
                Score sc = o.getScore(entry);
                sc.setScore(n - i);
                String t = lines.get(i + 1);
                sc.customName(Msg.mm(t.isBlank() ? " " : t));
            } else {
                sb.resetScores(entry);
            }
        }
    }
}
