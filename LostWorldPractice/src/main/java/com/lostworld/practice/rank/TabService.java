package com.lostworld.practice.rank;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.Text;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Todo lo "visual" de los rangos, sin plugins externos (reemplaza TAB / chat de LuckPerms):
 * chat con prefijo, lista de jugadores (tab) ordenada por rango con cabecera y pie, y prefijo sobre la cabeza.
 */
public class TabService implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String TEAM_PREFIX = "lwr_";

    private final PracticePlugin plugin;
    private final RankManager ranks;
    /** Datos que el chat (hilo async) necesita, calculados en el hilo principal. */
    private final Map<UUID, String> tierCache = new ConcurrentHashMap<>();

    // config cacheada (el chat corre en otro hilo)
    private volatile boolean chatOn = true;
    private volatile String chatFormat = "";
    private volatile boolean tabOn = true;
    private volatile String tabName = "";
    private volatile boolean nametagsOn = true;
    private long tick = 0;

    public TabService(PracticePlugin plugin, RankManager ranks) {
        this.plugin = plugin;
        this.ranks = ranks;
        reload();
    }

    public void reload() {
        FileConfiguration c = plugin.getConfig();
        chatOn = c.getBoolean("chat.activo", true);
        chatFormat = c.getString("chat.formato", "<prefijo><jugador><sufijo> <dark_gray>»</dark_gray> <gray><mensaje>");
        tabOn = c.getBoolean("tablist.activo", true);
        tabName = c.getString("tablist.nombre", "<prefijo><jugador><sufijo> <tier>");
        nametagsOn = c.getBoolean("nametags.activo", true);
        if (!nametagsOn) {
            for (Scoreboard sb : plugin.boards().scoreboards()) clearTeams(sb);
        }
    }

    public boolean tabOn() { return tabOn; }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            tick++;
            for (Player p : Bukkit.getOnlinePlayers()) {
                tierCache.put(p.getUniqueId(), plugin.tiers().tierOf(p.getUniqueId()).mini());
            }
            int every = Math.max(1, plugin.getConfig().getInt("tablist.actualizar-segundos", 2));
            if (tabOn && tick % every == 0) for (Player p : Bukkit.getOnlinePlayers()) headerFooter(p);
        }, 20L, 20L);
    }

    // ------------------------------------------------------------------ nombre en el tab

    /**
     * Nombre en la lista de jugadores. teamColor = color de equipo en Party Split (pisa el color del rango).
     * La llama TierManager.refresh, asi que tambien se actualiza al cambiar de tier.
     */
    public void applyListName(Player p, NamedTextColor teamColor) {
        Rank r = ranks.primary(p.getUniqueId());
        if (tabOn) {
            boolean showTier = plugin.getConfig().getBoolean("tiers.tab-native", true);
            String tier = showTier ? plugin.tiers().tierOf(p.getUniqueId()).mini() : "";
            tierCache.put(p.getUniqueId(), plugin.tiers().tierOf(p.getUniqueId()).mini());
            TextColor nameColor = teamColor != null ? teamColor : r.nameColor();
            Component name = MM.deserialize(tabName.replace("<tier>", tier),
                    Placeholder.component("prefijo", teamColor != null ? Component.empty() : r.prefix()),
                    Placeholder.component("sufijo", r.suffix()),
                    Placeholder.component("jugador", Component.text(p.getName(), nameColor)),
                    Placeholder.component("rango", r.displayComponent()));
            p.playerListName(name);
            try {
                p.setPlayerListOrder(Math.max(0, r.weight()));
            } catch (Throwable ignored) {
            }
        }
        if (nametagsOn) placeInTeams(p);
    }

    private void headerFooter(Player p) {
        FileConfiguration c = plugin.getConfig();
        List<String> header = c.getStringList("tablist.cabecera");
        List<String> footer = c.getStringList("tablist.pie");
        if (header.isEmpty() && footer.isEmpty()) return;
        p.sendPlayerListHeaderAndFooter(lines(p, header), lines(p, footer));
    }

    private Component lines(Player p, List<String> lines) {
        if (lines.isEmpty()) return Component.empty();
        Rank r = ranks.primary(p.getUniqueId());
        double tps = Bukkit.getTPS()[0];
        String joined = String.join("<newline>", lines)
                .replace("%online%", String.valueOf(Bukkit.getOnlinePlayers().size()))
                .replace("%max%", String.valueOf(Bukkit.getMaxPlayers()))
                .replace("%ping%", String.valueOf(p.getPing()))
                .replace("%tps%", String.format(Locale.ROOT, "%.1f", Math.min(20.0, tps)))
                .replace("%jugador%", Text.escape(p.getName()))
                .replace("%elo%", String.valueOf(plugin.stats().globalElo(p.getUniqueId())))
                .replace("%tier%", plugin.tiers().tierOf(p.getUniqueId()).mini())
                .replace("%partidas%", String.valueOf(plugin.matches().all().size()));
        return MM.deserialize(joined, Placeholder.component("rango", r.displayComponent()));
    }

    // ------------------------------------------------------------------ nametags (prefijo sobre la cabeza)

    /** Mete al jugador en el equipo de su rango en todos los scoreboards (salvo si esta en un equipo de partida). */
    public void placeInTeams(Player p) {
        if (!nametagsOn) return;
        Rank r = ranks.primary(p.getUniqueId());
        for (Scoreboard sb : plugin.boards().scoreboards()) placeInTeam(sb, p.getName(), r);
    }

    /** Un scoreboard nuevo (el lateral de cada jugador): se le crean los equipos de rango con todos los conectados. */
    public void applyTeams(Scoreboard sb) {
        if (!nametagsOn) return;
        for (Player p : Bukkit.getOnlinePlayers()) placeInTeam(sb, p.getName(), ranks.primary(p.getUniqueId()));
    }

    private void placeInTeam(Scoreboard sb, String name, Rank r) {
        Team current = sb.getEntryTeam(name);
        if (current != null && !current.getName().startsWith(TEAM_PREFIX)) return; // lwp_red / lwp_blue de partida
        Team t = team(sb, r);
        if (current != t) t.addEntry(name);
    }

    private Team team(Scoreboard sb, Rank r) {
        String n = TEAM_PREFIX + r.id();
        if (n.length() > 32) n = n.substring(0, 32);
        Team t = sb.getTeam(n);
        if (t == null) t = sb.registerNewTeam(n);
        boolean prefixOn = plugin.getConfig().getBoolean("nametags.mostrar-prefijo", true);
        t.prefix(prefixOn ? r.prefix() : Component.empty());
        t.suffix(plugin.getConfig().getBoolean("nametags.mostrar-sufijo", true) ? r.suffix() : Component.empty());
        t.color(r.teamColor());
        return t;
    }

    /** Despues de quitar el color de equipo de partida: vuelve al equipo de su rango. */
    public void restoreTeam(String playerName) {
        Player p = Bukkit.getPlayerExact(playerName);
        if (p != null) placeInTeams(p);
    }

    private void clearTeams(Scoreboard sb) {
        for (Team t : sb.getTeams().toArray(new Team[0])) {
            if (t.getName().startsWith(TEAM_PREFIX)) t.unregister();
        }
    }

    /** Cambio de rangos (dar/quitar, editar prefijo...): se rehacen los equipos y nombres. */
    public void refreshAll() {
        if (nametagsOn) {
            for (Scoreboard sb : plugin.boards().scoreboards()) {
                // equipos de rangos borrados
                for (Team t : sb.getTeams().toArray(new Team[0])) {
                    if (t.getName().startsWith(TEAM_PREFIX) && ranks.rank(t.getName().substring(TEAM_PREFIX.length())) == null) t.unregister();
                }
            }
        }
        plugin.tiers().refreshAll(); // llama applyListName para cada jugador
    }

    // ------------------------------------------------------------------ eventos

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        tierCache.put(p.getUniqueId(), plugin.tiers().tierOf(p.getUniqueId()).mini());
        applyListName(p, null);
        if (tabOn) headerFooter(p);
        String fmt = plugin.getConfig().getString("chat.mensaje-entrada", "");
        if (fmt != null && !fmt.isEmpty()) e.joinMessage(fmt.equals("-") ? null : format(p, fmt, Component.empty()));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        String fmt = plugin.getConfig().getString("chat.mensaje-salida", "");
        if (fmt != null && !fmt.isEmpty()) e.quitMessage(fmt.equals("-") ? null : format(p, fmt, Component.empty()));
        tierCache.remove(p.getUniqueId());
        for (Scoreboard sb : plugin.boards().scoreboards()) {
            Team t = sb.getEntryTeam(p.getName());
            if (t != null && t.getName().startsWith(TEAM_PREFIX)) t.removeEntry(p.getName());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        if (!chatOn) return;
        Player p = e.getPlayer();
        Component message = e.message();
        if (p.hasPermission("practice.chat.color")) {
            String plain = PlainTextComponentSerializer.plainText().serialize(message);
            if (plain.indexOf('&') >= 0) message = LegacyComponentSerializer.legacyAmpersand().deserialize(plain);
        }
        Rank r = ranks.primary(p.getUniqueId());
        TextColor cc = r.chatColor();
        if (cc != null) message = message.colorIfAbsent(cc);
        Component rendered = format(p, chatFormat, message);
        e.renderer(ChatRenderer.viewerUnaware((source, displayName, msg) -> rendered));
    }

    /** Formato con <prefijo> <jugador> <sufijo> <rango> <tier> <mensaje>. Seguro para el hilo del chat. */
    private Component format(Player p, String fmt, Component message) {
        Rank r = ranks.primary(p.getUniqueId());
        String tier = tierCache.getOrDefault(p.getUniqueId(), "");
        TagResolver res = TagResolver.resolver(
                Placeholder.component("prefijo", r.prefix()),
                Placeholder.component("sufijo", r.suffix()),
                Placeholder.component("jugador", Component.text(p.getName(), r.nameColor())),
                Placeholder.component("rango", r.displayComponent()),
                Placeholder.component("tier", MM.deserialize(tier)),
                Placeholder.component("mensaje", message));
        return MM.deserialize(fmt, res);
    }
}
