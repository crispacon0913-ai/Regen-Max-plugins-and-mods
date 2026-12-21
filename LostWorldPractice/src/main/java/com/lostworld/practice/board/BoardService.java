package com.lostworld.practice.board;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.match.Match;
import com.lostworld.practice.party.Party;
import com.lostworld.practice.stats.StatsManager;
import com.lostworld.practice.tier.Tier;
import com.lostworld.practice.util.Text;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scoreboard lateral propio de la practica PvP. Cada jugador en spawn/arenas recibe su propio
 * Scoreboard (se reutiliza, solo se actualizan los textos) y el de TAB se oculta mientras tanto.
 */
public class BoardService {

    private static final int MAX_LINES = 15;
    private static final String[] ENTRIES = new String[MAX_LINES];
    private static final String DEFAULT_TITLE = "<gradient:#55ff55:#00aa00><bold>LOST WORLD</bold></gradient> <gray>PvP</gray>";
    private static final List<String> FALLBACK = List.of("<gray>Jugador: <white>%player%", "<gray>ELO global: <yellow>%elo%");

    static {
        for (int i = 0; i < MAX_LINES; i++) ENTRIES[i] = "\u00a7" + Integer.toHexString(i) + "\u00a7r";
    }

    private static class Board {
        final Scoreboard scoreboard;
        final Objective objective;
        final Team[] lines = new Team[MAX_LINES];
        final String[] last = new String[MAX_LINES];
        int shown = 0;
        String title = null;

        Board(Scoreboard scoreboard, Objective objective) {
            this.scoreboard = scoreboard;
            this.objective = objective;
        }
    }

    private final PracticePlugin plugin;
    private final TabHook tab;
    private final Map<UUID, Board> boards = new HashMap<>();
    private final Set<UUID> tabHidden = new HashSet<>();
    private final Map<String, NamedTextColor> teamColors = new HashMap<>(); // nombre de jugador -> color de equipo
    private ZoneId zone = ZoneId.systemDefault();
    private int onlineInPractice = 0;
    private boolean warned = false;
    private long clock = 0L; // segundos desde que arranco, para rotar la pagina de tops

    private static final Pattern TOP_VAR = Pattern.compile("%top_([a-z0-9_\\-]+?)_(\\d+)_(name|value)%");
    private static final Pattern RANK_VAR = Pattern.compile("%rank_([a-z0-9_\\-]+)%");
    private static final Pattern ELO_VAR = Pattern.compile("%elo_([a-z0-9_\\-]+)%");

    public BoardService(PracticePlugin plugin) {
        this.plugin = plugin;
        this.tab = new TabHook(plugin);
        loadZone();
    }

    private void loadZone() {
        try {
            zone = ZoneId.of(plugin.getConfig().getString("scoreboard.timezone", "America/Bogota"));
        } catch (Exception ex) {
            zone = ZoneId.systemDefault();
        }
    }

    public boolean enabled() { return plugin.getConfig().getBoolean("scoreboard.enabled", true); }

    public boolean tabHookAvailable() { return tab.isAvailable(); }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    /** Vuelve a leer la config: se recrean los tableros en el siguiente segundo. */
    public void reload() {
        loadZone();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (boards.containsKey(p.getUniqueId())) hide(p);
        }
    }

    public void shutdown() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (boards.containsKey(p.getUniqueId())) hide(p);
        }
    }

    // ---------------- ciclo ----------------

    private void tick() {
        int count = 0;
        for (Player p : Bukkit.getOnlinePlayers()) if (plugin.isPracticeWorld(p.getWorld())) count++;
        onlineInPractice = count;
        clock++;
        for (Player p : Bukkit.getOnlinePlayers()) refresh(p);
    }

    /** Muestra, actualiza u oculta el tablero de ese jugador segun el mundo en el que esta. */
    public void refresh(Player p) {
        try {
            boolean should = enabled() && plugin.isPracticeWorld(p.getWorld());
            Board b = boards.get(p.getUniqueId());
            if (should) {
                if (b == null) b = show(p);
                update(p, b);
            } else if (b != null) {
                hide(p);
            }
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                plugin.getLogger().warning("Error actualizando el scoreboard: " + t);
            }
        }
    }

    /** Al desconectarse. */
    public void remove(Player p) {
        UUID id = p.getUniqueId();
        boards.remove(id);
        if (tabHidden.remove(id)) tab.setVisible(p, true);
    }

    private Board show(Player p) {
        Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective obj = sb.registerNewObjective("lwp", Criteria.DUMMY,
                Text.mm(plugin.getConfig().getString("scoreboard.title", DEFAULT_TITLE)));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        try {
            obj.numberFormat(NumberFormat.blank()); // sin los numeros rojos de la derecha
        } catch (Throwable ignored) {
        }
        Board b = new Board(sb, obj);
        for (int i = 0; i < MAX_LINES; i++) {
            Team t = sb.registerNewTeam("line" + i);
            t.addEntry(ENTRIES[i]);
            b.lines[i] = t;
        }
        for (Map.Entry<String, NamedTextColor> e : teamColors.entrySet()) applyColor(sb, e.getKey(), e.getValue());
        if (plugin.tabList() != null) plugin.tabList().applyTeams(sb); // prefijos de rango sobre la cabeza
        boards.put(p.getUniqueId(), b);
        p.setScoreboard(sb);
        if (plugin.getConfig().getBoolean("scoreboard.hide-tab-scoreboard", true)) {
            if (tab.setVisible(p, false)) tabHidden.add(p.getUniqueId());
        }
        return b;
    }

    private void hide(Player p) {
        UUID id = p.getUniqueId();
        boards.remove(id);
        p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        if (tabHidden.remove(id)) tab.setVisible(p, true);
    }

    // ---------------- contenido ----------------

    private void update(Player p, Board b) {
        String section = sectionOf(p);
        // titulo propio por seccion (scoreboard.titles.SECCION), si no el general
        String title = plugin.getConfig().getString("scoreboard.titles." + section,
                plugin.getConfig().getString("scoreboard.title", DEFAULT_TITLE));
        if (!title.equals(b.title)) {
            b.objective.displayName(Text.mm(title));
            b.title = title;
        }
        List<String> template = withPlace(p, section, template(p, section));
        Map<String, String> vars = variables(p);
        int n = Math.min(template.size(), MAX_LINES);
        for (int i = 0; i < n; i++) {
            String line = template.get(i);
            for (Map.Entry<String, String> v : vars.entrySet()) line = line.replace(v.getKey(), v.getValue());
            if (line.indexOf('%') >= 0) line = dynamicVars(p, line);
            if (!line.equals(b.last[i])) {
                b.lines[i].prefix(Text.mm(line));
                b.last[i] = line;
            }
            b.objective.getScore(ENTRIES[i]).setScore(n - i);
        }
        for (int i = n; i < b.shown; i++) {
            b.scoreboard.resetScores(ENTRIES[i]);
            b.last[i] = null;
        }
        b.shown = n;
    }


    /**
     * Pone en TODA seccion (sin tocar la config del server) las lineas de "donde estoy": lobby, modalidad y estado.
     * Se inserta despues de la primera linea en blanco (queda bajo la fecha). scoreboard.lugar: false lo apaga.
     */
    private List<String> withPlace(Player p, String section, List<String> base) {
        if (!plugin.getConfig().getBoolean("scoreboard.lugar", true)) return base;
        UUID id = p.getUniqueId();
        Match m = plugin.matches().get(id);
        List<String> add = new java.util.ArrayList<>();
        String lobby = "<gray>Lobby: <aqua>LOBBYNAME";
        switch (section) {
            case "lobby" -> {
                add.add(lobby);
                add.add("<gray>Modalidad: <white>Lobby");
                add.add("<gray>Estado: <green>Listo para jugar");
            }
            case "party" -> {
                add.add(lobby);
                add.add("<gray>Modalidad: <white>Party");
                add.add("<gray>Estado: <light_purple>En party");
            }
            case "queue" -> {
                add.add(lobby);
                add.add("<gray>Estado: <yellow>En cola");
            }
            case "ffa" -> {
                add.add(lobby);
                add.add("<gray>Modalidad: <white>FFA");
                add.add("<gray>Estado: <red>En combate libre");
            }
            case "spectator" -> {
                add.add(lobby);
                add.add("<gray>Lugar: <white>Arena " + (m == null ? "-" : Text.escape(m.arena().name())));
            }
            case "sw-queue", "event-wait" -> {
                add.add(lobby);
                add.add("<gray>Estado: <yellow>Esperando jugadores");
            }
            default -> {   // match, event, sw-game, sw-dead
                add.add(lobby);
                add.add("<gray>Lugar: <white>Arena " + (m == null ? "-" : Text.escape(m.arena().name())));
            }
        }
        for (int i = 0; i < add.size(); i++) add.set(i, add.get(i).replace("LOBBYNAME", plugin.getConfig().getString("scoreboard.lobby-name", "Arena PvP")));
        List<String> out = new java.util.ArrayList<>(base);
        int at = 0;
        for (int i = 0; i < Math.min(3, out.size()); i++) if (out.get(i).isEmpty()) { at = i + 1; break; }
        out.addAll(at, add);
        if (at < out.size() && !out.get(at - 1 < 0 ? 0 : at - 1).isEmpty() && at == 0) out.add(add.size(), "");
        return out;
    }

    /** Seccion de scoreboard.lines que le toca al jugador ahora. */
    private String sectionOf(Player p) {
        UUID id = p.getUniqueId();
        Match m = plugin.matches().get(id);
        String section;
        if (m != null && m.isSkyWars()) section = m.isCombatant(id) ? "sw-game" : "sw-dead";
        else if (m != null) section = m.isSpectator(id) ? "spectator" : (m.isEvent() ? "event" : "match");
        else if (plugin.ffa().isIn(id)) section = "ffa";
        else if (plugin.events().isWaiting(id)) section = "event-wait";
        else if (plugin.queues().skyWarsInfo(id) != null) section = "sw-queue";
        else if (plugin.queues().isQueued(id)) section = "queue";
        else if (plugin.parties().get(id) != null) section = "party";
        else section = "lobby";
        return section;
    }

    private List<String> template(Player p, String section) {
        if (section.equals("lobby") || section.equals("party")) {
            List<String> tops = topPage(p);
            if (tops != null) return tops;
        }
        List<String> lines = plugin.getConfig().getStringList("scoreboard.lines." + section);
        if (lines.isEmpty()) lines = plugin.getConfig().getStringList("scoreboard.lines.lobby");
        return lines.isEmpty() ? FALLBACK : lines;
    }

    /**
     * Pagina de tops que se intercala en el lobby: cada scoreboard.top-rotation.every-seconds se muestra
     * durante show-seconds el top de una tabla (va pasando por las tablas de la lista). null = toca el normal.
     */
    private List<String> topPage(Player p) {
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("scoreboard.top-rotation.enabled", true)) return null;
        int every = Math.max(5, cfg.getInt("scoreboard.top-rotation.every-seconds", 20));
        int show = Math.max(1, Math.min(every - 1, cfg.getInt("scoreboard.top-rotation.show-seconds", 7)));
        long inCycle = clock % every;
        if (inCycle < every - show) return null;
        List<String> spec = cfg.getStringList("scoreboard.top-rotation.boards");
        if (spec.isEmpty()) spec = List.of("all-elo");
        List<String> boards = plugin.leaderboards().expand(spec);
        if (boards.isEmpty()) return null;
        String board = boards.get((int) ((clock / every) % boards.size()));

        com.lostworld.practice.stats.Leaderboards lb = plugin.leaderboards();
        int size = Math.max(1, Math.min(10, cfg.getInt("scoreboard.top-rotation.size", 5)));
        String title = cfg.getString("scoreboard.top-rotation.title", "<gold><bold>TOP %board%").replace("%board%", lb.displayName(board));
        String format = cfg.getString("scoreboard.top-rotation.line", "<yellow>%pos%. <white>%name% <gray>%value%");
        List<String> out = new java.util.ArrayList<>();
        out.add("<gray>%day% %date%");
        out.add("");
        out.add(title);
        for (int i = 1; i <= size; i++) {
            com.lostworld.practice.stats.Leaderboards.Entry e = lb.at(board, i);
            String name = e == null ? lb.emptyName() : Text.escape(e.name());
            if (e != null && e.id().equals(p.getUniqueId())) name = "<green>" + name;
            out.add(format.replace("%pos%", String.valueOf(i)).replace("%name%", name)
                    .replace("%value%", e == null ? lb.emptyValue() : String.valueOf(e.value())));
        }
        out.add("");
        int pos = lb.positionOf(board, p.getUniqueId());
        String mine = cfg.getString("scoreboard.top-rotation.you", "<gray>Tu puesto: <white>%my_pos% <gray>(<yellow>%my_value%<gray>)");
        out.add(mine.replace("%my_pos%", pos == 0 ? "-" : "#" + pos).replace("%my_value%", myValue(p.getUniqueId(), board)));
        return out;
    }

    /** Valor del jugador en una tabla, aunque no este en el top. */
    private String myValue(UUID id, String board) {
        if (board.equals("global")) return String.valueOf(plugin.stats().globalElo(id));
        if (board.startsWith("elo_")) return String.valueOf(plugin.stats().elo(id, board.substring(4)));
        StatsManager.PlayerStats ps = plugin.stats().peek(id);
        com.lostworld.practice.skywars.SkyWarsStats.Row sw = plugin.skywars().stats().peek(id);
        return switch (board) {
            case "wins" -> String.valueOf(ps == null ? 0 : ps.wins);
            case "losses" -> String.valueOf(ps == null ? 0 : ps.losses);
            case "sw_wins" -> String.valueOf(sw == null ? 0 : sw.wins);
            case "sw_kills" -> String.valueOf(sw == null ? 0 : sw.kills);
            case "sw_deaths" -> String.valueOf(sw == null ? 0 : sw.deaths);
            case "sw_games" -> String.valueOf(sw == null ? 0 : sw.games);
            default -> "0";
        };
    }

    /** %top_TABLA_N_name%, %top_TABLA_N_value%, %rank_TABLA%, %elo_KIT% dentro de cualquier linea. */
    private String dynamicVars(Player p, String line) {
        com.lostworld.practice.stats.Leaderboards lb = plugin.leaderboards();
        Matcher m = TOP_VAR.matcher(line);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            com.lostworld.practice.stats.Leaderboards.Entry e = lb.at(m.group(1), Integer.parseInt(m.group(2)));
            String r = m.group(3).equals("name") ? (e == null ? lb.emptyName() : Text.escape(e.name()))
                    : (e == null ? lb.emptyValue() : String.valueOf(e.value()));
            m.appendReplacement(sb, Matcher.quoteReplacement(r));
        }
        m.appendTail(sb);
        line = sb.toString();

        m = RANK_VAR.matcher(line);
        sb = new StringBuilder();
        while (m.find()) {
            int pos = lb.positionOf(m.group(1), p.getUniqueId());
            m.appendReplacement(sb, pos == 0 ? "-" : String.valueOf(pos));
        }
        m.appendTail(sb);
        line = sb.toString();

        m = ELO_VAR.matcher(line);
        sb = new StringBuilder();
        while (m.find()) m.appendReplacement(sb, String.valueOf(plugin.stats().elo(p.getUniqueId(), m.group(1))));
        m.appendTail(sb);
        return sb.toString();
    }

    private Map<String, String> variables(Player p) {
        UUID id = p.getUniqueId();
        Map<String, String> v = new HashMap<>();
        Tier tier = plugin.tiers().tierOf(id);
        StatsManager.PlayerStats ps = plugin.stats().peek(id);
        ZonedDateTime now = ZonedDateTime.now(zone);
        String day = now.getDayOfWeek().getDisplayName(TextStyle.FULL, new Locale("es", "CO"));
        if (!day.isEmpty()) day = Character.toUpperCase(day.charAt(0)) + day.substring(1);

        v.put("%player%", Text.escape(p.getName()));
        v.put("%tier%", tier.mini());
        v.put("%tier_name%", tier.name());
        v.put("%elo%", String.valueOf(plugin.stats().globalElo(id)));
        int rank = plugin.leaderboards().positionOf("global", id);
        v.put("%rank%", rank == 0 ? "-" : "#" + rank);
        v.put("%wins%", String.valueOf(ps == null ? 0 : ps.wins));
        v.put("%losses%", String.valueOf(ps == null ? 0 : ps.losses));
        v.put("%date%", now.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        v.put("%time%", now.format(DateTimeFormatter.ofPattern("HH:mm")));
        v.put("%day%", day);
        v.put("%online%", String.valueOf(onlineInPractice));
        v.put("%matches%", String.valueOf(plugin.matches().all().size()));

        String queue = plugin.queues().describe(id);
        v.put("%queue%", queue == null ? "-" : queue);

        Match m = plugin.matches().get(id);
        v.put("%kit%", m == null ? "-" : m.kit().display());
        v.put("%mode%", m == null ? "-" : m.modeName());
        v.put("%round%", m == null ? "-" : m.statusLine());
        v.put("%opponent%", m == null ? "-" : m.opponentsText(id));
        v.put("%kit_elo%", m == null || m.isEvent() || m.isSkyWars() ? "-" : String.valueOf(plugin.stats().elo(id, m.kit().name())));
        UUID rival = m == null ? null : m.duelOpponent(id);
        v.put("%opponent_elo%", rival == null ? "-" : String.valueOf(plugin.stats().elo(rival, m.kit().name())));
        for (String key : new String[]{"%event%", "%team%", "%respawns%", "%timer%", "%ally_alive%", "%enemy_alive%",
                "%objective%", "%joined%", "%max%", "%countdown%"}) {
            v.put(key, "-");
        }
        if (m != null && !m.isEvent()) v.put("%team%", m.teamText(id));
        if (m != null && m.isEvent()) v.putAll(m.eventVars(id));
        for (String key : new String[]{"%sw_map%", "%sw_alive%", "%sw_kills%", "%sw_time%", "%sw_refill%", "%sw_timeleft%"}) {
            v.put(key, "-");
        }
        if (m != null && m.isSkyWars()) v.putAll(m.skywarsRuntime().vars(id));
        com.lostworld.practice.skywars.SkyWarsStats.Row sw = plugin.skywars().stats().peek(id);
        v.put("%sw_wins%", String.valueOf(sw == null ? 0 : sw.wins));
        v.put("%sw_total_kills%", String.valueOf(sw == null ? 0 : sw.kills));
        v.put("%sw_games%", String.valueOf(sw == null ? 0 : sw.games));
        v.put("%sw_deaths%", String.valueOf(sw == null ? 0 : sw.deaths));
        int swPos = plugin.leaderboards().positionOf("sw_wins", id);
        v.put("%sw_rank%", swPos == 0 ? "-" : "#" + swPos);
        String[] swq = plugin.queues().skyWarsInfo(id);
        if (swq != null) {
            v.put("%sw_queue_players%", swq[0]);
            v.put("%sw_queue_min%", swq[1]);
            v.put("%sw_queue_max%", swq[2]);
            v.put("%sw_queue_status%", swq[3]);
        }
        v.put("%sw_maps_free%", String.valueOf(plugin.skywars().freeMaps()));
        if (plugin.events().isWaiting(id)) v.putAll(plugin.events().waitVars());
        v.putAll(plugin.ffa().vars(id));
        v.put("%ffa_online%", String.valueOf(plugin.ffa().playing()));

        Party party = plugin.parties().get(id);
        v.put("%party_size%", party == null ? "0" : String.valueOf(party.members().size()));
        v.put("%party_max%", party == null ? "0" : String.valueOf(plugin.parties().maxSize(party)));
        String leader = "-";
        if (party != null) {
            OfflinePlayer lp = Bukkit.getOfflinePlayer(party.leader());
            if (lp.getName() != null) leader = Text.escape(lp.getName());
        }
        v.put("%party_leader%", leader);
        return v;
    }

    /** El scoreboard principal y el de cada jugador con tablero (para los equipos de rango). */
    public List<Scoreboard> scoreboards() {
        List<Scoreboard> out = new java.util.ArrayList<>();
        out.add(Bukkit.getScoreboardManager().getMainScoreboard());
        for (Board b : boards.values()) out.add(b.scoreboard);
        return out;
    }

    // ---------------- colores de equipo (Party Split) ----------------

    public void setTeamColor(String playerName, NamedTextColor color) {
        teamColors.put(playerName, color);
        applyColor(Bukkit.getScoreboardManager().getMainScoreboard(), playerName, color);
        for (Board b : boards.values()) applyColor(b.scoreboard, playerName, color);
        Player p = Bukkit.getPlayerExact(playerName);
        if (p != null) tab.setNameTagColor(p, color == NamedTextColor.RED ? "&c" : "&b");
    }

    public void clearTeamColor(String playerName) {
        teamColors.remove(playerName);
        clearColor(Bukkit.getScoreboardManager().getMainScoreboard(), playerName);
        for (Board b : boards.values()) clearColor(b.scoreboard, playerName);
        if (plugin.tabList() != null) plugin.tabList().restoreTeam(playerName);
        Player p = Bukkit.getPlayerExact(playerName);
        if (p != null) tab.setNameTagColor(p, null);
    }

    private static void applyColor(Scoreboard sb, String playerName, NamedTextColor color) {
        String teamName = color == NamedTextColor.RED ? "lwp_red" : "lwp_blue";
        clearColor(sb, playerName);
        Team t = sb.getTeam(teamName);
        if (t == null) t = sb.registerNewTeam(teamName);
        t.color(color);
        t.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.ALWAYS);
        t.addEntry(playerName);
    }

    private static void clearColor(Scoreboard sb, String playerName) {
        for (String tn : new String[]{"lwp_red", "lwp_blue"}) {
            Team t = sb.getTeam(tn);
            if (t != null) t.removeEntry(playerName);
        }
    }
}
