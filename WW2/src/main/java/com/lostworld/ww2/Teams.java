package com.lostworld.ww2;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Bando de un jugador segun su equipo del scoreboard (el que pone LostWorldPractice). */
public final class Teams {
    public static final List<String> NAMES = List.of("rojo", "azul");

    private final List<String> red = new ArrayList<>();
    private final List<String> blue = new ArrayList<>();
    public final boolean noTeamCanBoard;
    /** El equipo de los jugadores que estan en una partida de WW2 (manda sobre el scoreboard). */
    public java.util.function.Function<Player, String> override;

    public Teams(FileConfiguration c) {
        for (String s : c.getStringList("equipos.rojo")) red.add(s.toLowerCase(Locale.ROOT));
        for (String s : c.getStringList("equipos.azul")) blue.add(s.toLowerCase(Locale.ROOT));
        noTeamCanBoard = c.getBoolean("equipos.sin-equipo-puede-subir", true);
    }

    /** "rojo", "azul" o null. */
    public String of(Player p) {
        if (override != null) {
            String g = override.apply(p);
            if (g != null) return g;
        }
        String t = teamName(p.getScoreboard(), p.getName());
        if (t == null) t = teamName(Bukkit.getScoreboardManager().getMainScoreboard(), p.getName());
        if (t == null) return null;
        t = t.toLowerCase(Locale.ROOT);
        if (red.contains(t)) return "rojo";
        if (blue.contains(t)) return "azul";
        return null;
    }

    private static String teamName(Scoreboard sb, String entry) {
        if (sb == null) return null;
        Team t = sb.getEntryTeam(entry);
        return t == null ? null : t.getName();
    }

    public static String normalize(String s) {
        s = s.toLowerCase(Locale.ROOT);
        return switch (s) {
            case "rojo", "red", "eje" -> "rojo";
            case "azul", "blue", "aliados" -> "azul";
            default -> null;
        };
    }

    public static String color(String team) {
        if ("rojo".equals(team)) return "red";
        if ("azul".equals(team)) return "blue";
        return "gray";
    }
}
