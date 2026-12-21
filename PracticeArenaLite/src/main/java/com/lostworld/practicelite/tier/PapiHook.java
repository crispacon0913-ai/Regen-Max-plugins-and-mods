package com.lostworld.practicelite.tier;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.stats.Leaderboards;
import com.lostworld.practicelite.stats.StatsManager;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Placeholders para TAB, DecentHolograms, LeaderHeads y otros plugins.
 *
 * Del jugador: %practicelite_tier% (con color), _tier_plain, _tier_name, _elo (global), _wins, _losses,
 *   _rank_global, _ffa_kills, _ffa_deaths, _ffa_streak, _ffa_best_streak, _rank_name (= tier), _forja_piezas, _trims, _tintes, _fragmentos.
 * Top (sin jugador, para hologramas): %practicelite_top_global_N_name%, _value, _uuid, y %practicelite_top_global_N%.
 */
public class PapiHook extends PlaceholderExpansion {

    private static final Pattern TOP = Pattern.compile("^top_(.+)_(\\d+)(?:_(name|value|uuid))?$");

    private final PracticePlugin plugin;

    private PapiHook(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    public static void tryRegister(PracticePlugin plugin) {
        new PapiHook(plugin).register();
        plugin.getLogger().info("Placeholders registrados: %practicelite_tier%, _elo, _wins, _losses, _rank_name, "
                + "y %practicelite_top_global_<n>_name% / _value (ver /practice tops)");
    }

    @Override
    public String getIdentifier() { return "practicelite"; }

    @Override
    public String getAuthor() { return "PracticeArena"; }

    @Override
    public String getVersion() { return plugin.getPluginMeta().getVersion(); }

    @Override
    public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        String p = params.toLowerCase();

        // ---- tops: no necesitan jugador (un holograma los puede pedir sin nadie) ----
        Matcher m = TOP.matcher(p);
        if (m.matches()) return top(m.group(1), Integer.parseInt(m.group(2)), m.group(3));

        if (player == null) return "";
        UUID id = player.getUniqueId();
        StatsManager.PlayerStats ps = plugin.stats().peek(id);
        switch (p) {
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
                com.lostworld.practicelite.ffa.FfaStats.Row fr = plugin.ffa().stats().peek(id);
                if (fr == null) return "0";
                return String.valueOf(switch (p) {
                    case "ffa_kills" -> fr.kills;
                    case "ffa_deaths" -> fr.deaths;
                    case "ffa_streak" -> fr.streak;
                    default -> fr.bestStreak;
                });
            }
            case "ffa_arena": {
                com.lostworld.practicelite.ffa.FfaArena fa = plugin.ffa().arenaOf(id);
                return fa == null ? "" : fa.name();
            }
            case "sw_wins":
            case "sw_kills":
            case "sw_deaths":
            case "sw_games": {
                com.lostworld.practicelite.skywars.SkyWarsStats.Row sw = plugin.skywars().stats().peek(id);
                if (sw == null) return "0";
                return String.valueOf(switch (p) {
                    case "sw_wins" -> sw.wins;
                    case "sw_kills" -> sw.kills;
                    case "sw_deaths" -> sw.deaths;
                    default -> sw.games;
                });
            }
            case "rank_name": {   // v1.2: sin LuckPerms; se mantiene por compatibilidad y devuelve el tier
                return net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
                        .serialize(com.lostworld.practicelite.util.Text.mm(plugin.tiers().tierOf(id).mini() + " " + plugin.tiers().tierOf(id).name()));
            }
            case "forja_piezas": return plugin.forge().forgedCount(id) + "/" + com.lostworld.practicelite.lite.Limits.MAX_FORGED_PIECES;
            case "trims": return String.valueOf(plugin.forge().totalTrims(id));
            case "tintes": return String.valueOf(plugin.forge().totalDyes(id));
            case "fragmentos": return String.valueOf(plugin.forge().fragments(id));
            default:
                if (p.startsWith("rank_")) {
                    int pos = plugin.leaderboards().positionOf(p.substring(5), id);
                    return pos == 0 ? "-" : String.valueOf(pos);
                }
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
