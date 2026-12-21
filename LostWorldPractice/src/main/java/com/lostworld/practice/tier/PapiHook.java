package com.lostworld.practice.tier;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.skywars.SkyWarsStats;
import com.lostworld.practice.stats.Leaderboards;
import com.lostworld.practice.stats.StatsManager;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Placeholders para TAB, DecentHolograms, LeaderHeads y otros plugins.
 *
 * Del jugador: %lwpractice_tier% (con color), _tier_plain, _tier_name, _elo (global), _elo_KIT,
 *   _wins, _losses, _sw_wins, _sw_kills, _sw_deaths, _sw_games, _rank_TABLA (su puesto en un top).
 * Tops (sin jugador, para hologramas): %lwpractice_top_TABLA_N_name%, _value, _uuid, y %lwpractice_top_TABLA_N%
 *   (linea lista: "Nombre - valor"). TABLA = global, elo_KIT, wins, losses, sw_wins, sw_kills, sw_deaths, sw_games.
 */
public class PapiHook extends PlaceholderExpansion {

    private static final Pattern TOP = Pattern.compile("^top_(.+)_(\\d+)(?:_(name|value|uuid))?$");

    private final PracticePlugin plugin;

    private PapiHook(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    public static void tryRegister(PracticePlugin plugin) {
        new PapiHook(plugin).register();
        plugin.getLogger().info("Placeholders registrados: %lwpractice_tier%, _elo, _elo_<kit>, _wins, _sw_wins..., "
                + "y tops %lwpractice_top_<tabla>_<n>_name% / _value (ver /practice tops)");
    }

    @Override
    public String getIdentifier() { return "lwpractice"; }

    @Override
    public String getAuthor() { return "Lost World"; }

    @Override
    public String getVersion() { return "1.1.0"; }

    @Override
    public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        String p = params.toLowerCase();

        // ---- tops: no necesitan jugador (un holograma los puede pedir sin nadie) ----
        Matcher m = TOP.matcher(p);
        if (m.matches()) return top(m.group(1), Integer.parseInt(m.group(2)), m.group(3));

        // ---- forja: tampoco necesitan jugador (hologramas sobre cada yunque) ----
        if (plugin.forge() != null) {
            if (p.equals("forjas_libres")) return String.valueOf(plugin.forge().freeStations());
            if (p.equals("forjas_total")) return String.valueOf(plugin.forge().stationCount());
            if (p.startsWith("forja_")) return plugin.forge().stationStatus(p.substring(6));
        }

        if (p.equals("balones_total")) return String.valueOf(plugin.ballHunt() == null ? 0 : plugin.ballHunt().total());

        if (player == null) return "";
        if (p.equals("balones")) return String.valueOf(plugin.ballHunt() == null ? 0 : plugin.ballHunt().found(player.getUniqueId()));
        UUID id = player.getUniqueId();
        StatsManager.PlayerStats ps = plugin.stats().peek(id);
        SkyWarsStats.Row sw = plugin.skywars() == null ? null : plugin.skywars().stats().peek(id);
        switch (p) {
            case "rango": {
                com.lostworld.practice.rank.Rank r = plugin.ranks().primary(id);
                return net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().serialize(r.displayComponent());
            }
            case "rango_id":
                return plugin.ranks().primary(id).id();
            case "rango_prefijo":
                return net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().serialize(plugin.ranks().primary(id).prefix());
            case "tier":
                return plugin.tiers().tierOf(id).legacy();
            case "tier_plain":
                return plugin.tiers().tierOf(id).tag();
            case "tier_name":
                return plugin.tiers().tierOf(id).name();
            case "elo":
            case "elo_global":
                return String.valueOf(plugin.stats().globalElo(id));
            case "wins":
                return String.valueOf(ps == null ? 0 : ps.wins);
            case "losses":
                return String.valueOf(ps == null ? 0 : ps.losses);
            case "ffa_kills":
            case "ffa_deaths":
            case "ffa_streak":
            case "ffa_best_streak": {
                com.lostworld.practice.ffa.FfaStats.Row fr = plugin.ffa().stats().peek(id);
                if (fr == null) return "0";
                return String.valueOf(switch (p) {
                    case "ffa_kills" -> fr.kills;
                    case "ffa_deaths" -> fr.deaths;
                    case "ffa_streak" -> fr.streak;
                    default -> fr.bestStreak;
                });
            }
            case "ffa_arena": {
                com.lostworld.practice.ffa.FfaArena fa = plugin.ffa().arenaOf(id);
                return fa == null ? "" : fa.name();
            }
            case "sw_wins":
                return String.valueOf(sw == null ? 0 : sw.wins);
            case "sw_kills":
                return String.valueOf(sw == null ? 0 : sw.kills);
            case "sw_deaths":
                return String.valueOf(sw == null ? 0 : sw.deaths);
            case "sw_games":
                return String.valueOf(sw == null ? 0 : sw.games);
            default:
                if (p.startsWith("rank_")) {
                    int pos = plugin.leaderboards().positionOf(p.substring(5), id);
                    return pos == 0 ? "-" : String.valueOf(pos);
                }
                if (p.startsWith("elo_")) return String.valueOf(plugin.stats().elo(id, p.substring(4)));
                return null;
        }
    }

    private String top(String board, int pos, String field) {
        Leaderboards lb = plugin.leaderboards();
        Leaderboards.Entry e = lb.at(board, pos);
        if (field == null) {
            return e == null ? lb.emptyName() : e.name() + " - " + e.value();
        }
        return switch (field) {
            case "name" -> e == null ? lb.emptyName() : e.name();
            case "value" -> e == null ? lb.emptyValue() : String.valueOf(e.value());
            case "uuid" -> e == null ? "" : e.id().toString();
            default -> null;
        };
    }
}
