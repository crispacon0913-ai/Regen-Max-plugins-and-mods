package com.lostworld.practice.event;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.SafeFiles;
import com.lostworld.practice.arena.Arena;
import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.match.EventRuntime;
import com.lostworld.practice.match.Match;
import com.lostworld.practice.party.Party;
import com.lostworld.practice.util.LocRef;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Definiciones de eventos (events.yml) y ciclo de vida: abrir inscripciones, unirse, balancear equipos, iniciar. */
public class EventManager {

    public enum State { IDLE, REGISTERING, RUNNING }

    private final PracticePlugin plugin;
    private final File file;
    private final Map<String, EventDef> defs = new LinkedHashMap<>();

    private State state = State.IDLE;
    private EventDef active;
    private Arena arena;
    private final Set<UUID> joined = new LinkedHashSet<>();
    private long registrationEnd;
    private long registrationTotal;
    private BukkitTask registrationTask;
    private Match running;
    private long nextAuto;
    private boolean autoWarned = false;

    public EventManager(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "events.yml");
    }

    // =====================================================================
    //  Definiciones: carga / guardado
    // =====================================================================

    private static int safeInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public void load() {
        defs.clear();
        if (!file.exists()) return;
        YamlConfiguration y = SafeFiles.load(plugin, file);
        ConfigurationSection root = y.getConfigurationSection("events");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            try {
                defs.put(id.toLowerCase(Locale.ROOT), read(id, s));
            } catch (Exception ex) {
                plugin.getLogger().warning("Evento '" + id + "' invalido en events.yml: " + ex.getMessage());
            }
        }
    }

    private EventDef read(String id, ConfigurationSection s) {
        EventDef d = new EventDef(id);
        d.display = s.getString("display", id);
        d.arena = s.getString("arena");
        d.minPlayers = s.getInt("min-players", 2);
        d.maxPlayers = s.getInt("max-players", 30);
        d.respawns = s.getInt("respawns", 5);
        d.respawnDelay = s.getInt("respawn-delay", 5);
        d.protection = s.getInt("protection", 3);
        d.timeLimit = s.getInt("time-limit", 0);
        d.spawnRadius = s.getDouble("spawn-radius", 3.0);
        d.onTimeout = s.getString("on-timeout", "draw");
        d.hunger = s.getBoolean("hunger", false);
        d.naturalRegen = s.getBoolean("natural-regen", true);

        for (String key : new String[]{"blue", "red"}) {
            ConfigurationSection t = s.getConfigurationSection("teams." + key);
            if (t == null) continue;
            EventDef.Team team = d.team(key);
            team.name = t.getString("name", team.name);
            team.kit = t.getString("kit");
            team.respawns = t.getInt("respawns", -1);
            ConfigurationSection sp = t.getConfigurationSection("spawns");
            if (sp != null) {
                List<String> keys = new ArrayList<>(sp.getKeys(false));
                keys.sort(Comparator.comparingInt(EventManager::safeInt));
                for (String k : keys) {
                    LocRef r = LocRef.load(sp.getConfigurationSection(k));
                    if (r != null) team.spawns.add(r);
                }
            }
        }
        ConfigurationSection os = s.getConfigurationSection("objectives");
        if (os != null) {
            List<String> keys = new ArrayList<>(os.getKeys(false));
            keys.sort(Comparator.comparingInt(EventManager::safeInt));
            for (String k : keys) {
                ConfigurationSection o = os.getConfigurationSection(k);
                if (o == null) continue;
                try {
                    EventDef.Objective ob = new EventDef.Objective();
                    ob.type = EventDef.Objective.Type.valueOf(o.getString("type", "ELIMINATE").toUpperCase(Locale.ROOT));
                    ob.team = o.getString("team", "blue");
                    ob.hp = Math.max(1, o.getInt("hp", 20));
                    ob.block = LocRef.load(o.getConfigurationSection("block"));
                    d.objectives.add(ob);
                } catch (IllegalArgumentException ex) {
                    plugin.getLogger().warning("Objetivo invalido en el evento '" + id + "': " + ex.getMessage());
                }
            }
        }
        ConfigurationSection is = s.getConfigurationSection("intro");
        if (is != null) {
            for (String k : is.getKeys(false)) {
                ConfigurationSection sc = is.getConfigurationSection(k);
                int n = safeInt(k);
                if (sc == null || n < 1) continue;
                EventDef.Scene scene = new EventDef.Scene();
                scene.camera = LocRef.load(sc.getConfigurationSection("camera"));
                scene.seconds = Math.max(1, sc.getInt("seconds", 5));
                scene.text = sc.getString("text", "");
                d.scenes.put(n, scene);
            }
        }
        d.info.addAll(s.getStringList("info"));
        ConfigurationSection ls = s.getConfigurationSection("lanes");
        if (ls != null) {
            for (String k : ls.getKeys(false)) {
                ConfigurationSection l = ls.getConfigurationSection(k);
                int n = safeInt(k);
                if (l == null || n < 1) continue;
                EventDef.Lane lane = new EventDef.Lane();
                lane.corner1 = LocRef.load(l.getConfigurationSection("corner1"));
                lane.corner2 = LocRef.load(l.getConfigurationSection("corner2"));
                lane.landing = LocRef.load(l.getConfigurationSection("landing"));
                lane.button = LocRef.load(l.getConfigurationSection("button"));
                lane.team = l.getString("team", "blue");
                d.lanes.put(n, lane);
            }
        }
        ConfigurationSection bs = s.getConfigurationSection("bombing");
        if (bs != null) {
            d.bombMinSeconds = Math.max(1, bs.getInt("min-seconds", 17));
            d.bombMaxSeconds = Math.max(d.bombMinSeconds, bs.getInt("max-seconds", 30));
            d.bombHearts = Math.max(0.0, bs.getDouble("hearts", 2.0));
            d.bombCount = Math.max(1, bs.getInt("count", 1));
            d.bombSpread = Math.max(0.0, bs.getDouble("spread", 3.0));
            d.bombRadius = Math.max(1.0, bs.getDouble("radius", 4.0));
            ConfigurationSection pts = bs.getConfigurationSection("points");
            if (pts != null) {
                List<String> keys = new ArrayList<>(pts.getKeys(false));
                keys.sort(Comparator.comparingInt(EventManager::safeInt));
                for (String k : keys) {
                    LocRef r = LocRef.load(pts.getConfigurationSection(k));
                    if (r != null) d.bombPoints.add(r);
                }
            }
        }
        return d;
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        ConfigurationSection root = y.createSection("events");
        for (EventDef d : defs.values()) {
            ConfigurationSection s = root.createSection(d.id);
            s.set("display", d.display);
            if (d.arena != null) s.set("arena", d.arena);
            s.set("min-players", d.minPlayers);
            s.set("max-players", d.maxPlayers);
            s.set("respawns", d.respawns);
            s.set("respawn-delay", d.respawnDelay);
            s.set("protection", d.protection);
            s.set("time-limit", d.timeLimit);
            s.set("spawn-radius", d.spawnRadius);
            s.set("on-timeout", d.onTimeout);
            s.set("hunger", d.hunger);
            s.set("natural-regen", d.naturalRegen);
            for (String key : new String[]{"blue", "red"}) {
                EventDef.Team team = d.team(key);
                ConfigurationSection t = s.createSection("teams." + key);
                t.set("name", team.name);
                if (team.kit != null) t.set("kit", team.kit);
                t.set("respawns", team.respawns);
                ConfigurationSection sp = t.createSection("spawns");
                for (int i = 0; i < team.spawns.size(); i++) {
                    team.spawns.get(i).save(sp.createSection(String.valueOf(i)));
                }
            }
            ConfigurationSection os = s.createSection("objectives");
            for (int i = 0; i < d.objectives.size(); i++) {
                EventDef.Objective ob = d.objectives.get(i);
                ConfigurationSection o = os.createSection(String.valueOf(i));
                o.set("type", ob.type.name());
                o.set("team", ob.team);
                o.set("hp", ob.hp);
                if (ob.block != null) ob.block.save(o.createSection("block"));
            }
            if (!d.scenes.isEmpty()) {
                ConfigurationSection is = s.createSection("intro");
                for (Map.Entry<Integer, EventDef.Scene> e : d.scenes.entrySet()) {
                    ConfigurationSection sc = is.createSection(String.valueOf(e.getKey()));
                    sc.set("seconds", e.getValue().seconds);
                    sc.set("text", e.getValue().text);
                    if (e.getValue().camera != null) e.getValue().camera.save(sc.createSection("camera"));
                }
            }
            if (!d.info.isEmpty()) s.set("info", new ArrayList<>(d.info));
            if (!d.lanes.isEmpty()) {
                ConfigurationSection ls = s.createSection("lanes");
                for (Map.Entry<Integer, EventDef.Lane> e : d.lanes.entrySet()) {
                    ConfigurationSection l = ls.createSection(String.valueOf(e.getKey()));
                    EventDef.Lane lane = e.getValue();
                    l.set("team", lane.team);
                    if (lane.corner1 != null) lane.corner1.save(l.createSection("corner1"));
                    if (lane.corner2 != null) lane.corner2.save(l.createSection("corner2"));
                    if (lane.landing != null) lane.landing.save(l.createSection("landing"));
                    if (lane.button != null) lane.button.save(l.createSection("button"));
                }
            }
            ConfigurationSection bs = s.createSection("bombing");
            bs.set("min-seconds", d.bombMinSeconds);
            bs.set("max-seconds", d.bombMaxSeconds);
            bs.set("hearts", d.bombHearts);
            bs.set("count", d.bombCount);
            bs.set("spread", d.bombSpread);
            bs.set("radius", d.bombRadius);
            ConfigurationSection pts = bs.createSection("points");
            for (int i = 0; i < d.bombPoints.size(); i++) d.bombPoints.get(i).save(pts.createSection(String.valueOf(i)));
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("No se pudo guardar events.yml: " + e.getMessage());
        }
    }

    public EventDef get(String id) { return id == null ? null : defs.get(id.toLowerCase(Locale.ROOT)); }

    public Collection<EventDef> all() { return defs.values(); }

    public EventDef create(String id) {
        EventDef d = new EventDef(id);
        defs.put(id.toLowerCase(Locale.ROOT), d);
        save();
        return d;
    }

    public boolean delete(String id) {
        EventDef d = get(id);
        if (d == null || d == active) return false;
        defs.remove(id.toLowerCase(Locale.ROOT));
        save();
        return true;
    }

    /** Kit usado por algun equipo de un evento: no sale en las colas, duelos ni parties, ni cuenta para el ELO. */
    public boolean isEventKit(String kitName) {
        if (kitName == null) return false;
        for (EventDef d : defs.values()) {
            if (kitName.equalsIgnoreCase(d.blue.kit) || kitName.equalsIgnoreCase(d.red.kit)) return true;
        }
        return false;
    }

    /** Las arenas usadas por eventos no se prestan a las colas normales. */
    public boolean usesArena(String arenaName) {
        for (EventDef d : defs.values()) {
            if (d.arena != null && d.arena.equalsIgnoreCase(arenaName)) return true;
        }
        return false;
    }

    /** Lo que falta para que el evento se pueda iniciar (lista vacia = listo). */
    public List<String> problems(EventDef d) {
        List<String> out = new ArrayList<>();
        Arena a = d.arena == null ? null : plugin.arenas().get(d.arena);
        if (a == null) {
            out.add("falta la arena (/practice eventos arena " + d.id + " NOMBRE)");
        } else {
            if (!a.enabled()) out.add("la arena esta desactivada");
            if (a.centerLocation() == null) out.add("la arena necesita el punto center (o su mundo no esta cargado)");
            if (!a.hasRegion() && plugin.arenas().requireRegion()) {
                out.add("la arena necesita sus 2 esquinas (/practice arena wand " + a.name() + ")");
            }
        }
        for (String key : new String[]{"blue", "red"}) {
            EventDef.Team t = d.team(key);
            Kit k = t.kit == null ? null : plugin.kits().get(t.kit);
            if (k == null || !k.hasItems()) {
                out.add("el equipo " + key + " necesita un kit con items (/practice eventos kit " + d.id + " " + key + " KIT)");
            }
            if (t.spawns.isEmpty()) {
                out.add("el equipo " + key + " no tiene zonas de spawn (/practice eventos spawn add " + d.id + " " + key + ")");
            }
        }
        if (d.objectives.isEmpty()) out.add("no hay objetivos (/practice eventos objective " + d.id + " ...)");
        for (EventDef.Objective o : d.objectives) {
            if (o.type == EventDef.Objective.Type.DESTROY_BLOCK && o.block == null) out.add("un objetivo de bloque no tiene bloque");
        }
        return out;
    }

    // =====================================================================
    //  Inscripciones y arranque
    // =====================================================================

    public boolean isWaiting(UUID id) { return state == State.REGISTERING && joined.contains(id); }

    public State state() { return state; }

    public void open(CommandSender host, String id) {
        EventDef d = get(id);
        if (d == null) {
            if (host != null) Text.error(host, "No existe ese evento.");
            return;
        }
        open(host, d);
    }

    /** host == null: apertura automatica. */
    public void open(CommandSender host, EventDef d) {
        if (state != State.IDLE) {
            if (host != null) Text.error(host, "Ya hay un evento abierto o en curso.");
            return;
        }
        List<String> problems = problems(d);
        if (!problems.isEmpty()) {
            if (host != null) {
                Text.error(host, "El evento no esta listo:");
                for (String p : problems) Text.error(host, " - " + p);
            } else {
                plugin.getLogger().warning("No se pudo abrir el evento '" + d.id + "': " + String.join("; ", problems));
            }
            return;
        }
        Arena a = plugin.arenas().get(d.arena);
        if (a == null || a.busy()) {
            if (host != null) Text.error(host, "La arena del evento esta en uso ahora mismo.");
            return;
        }
        a.setBusy(true);
        arena = a;
        active = d;
        state = State.REGISTERING;
        joined.clear();
        registrationTotal = Math.max(15L, plugin.getConfig().getLong("events.registration-seconds", 180L));
        registrationEnd = System.currentTimeMillis() + registrationTotal * 1000L;
        announceOpen(host == null ? "Automatico" : host.getName());
        registrationTask = Bukkit.getScheduler().runTaskTimer(plugin, this::registrationTick, 20L, 20L);
    }

    private void announceOpen(String hostName) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage(Text.mm(""));
            p.sendMessage(Text.mm(Text.PREFIX + "<gold><bold>¡EVENTO!</bold></gold> <white>" + active.display + "</white> <gray>(" + Text.escape(hostName) + ")</gray>"));
            p.sendMessage(Text.mm("<aqua>" + active.blue.name + "</aqua> <gray>→</gray> " + EventRuntime.goals(active, "blue")));
            p.sendMessage(Text.mm("<red>" + active.red.name + "</red> <gray>→</gray> " + EventRuntime.goals(active, "red")));
            p.sendMessage(Text.mm("<gray>Inscripciones: <white>" + registrationTotal + "s</white> | Cupos: <white>" + active.maxPlayers
                    + "</white> | Respawns: <white>" + active.respawns + "</white>"));
            p.sendMessage(Text.mm("<click:run_command:'/event join'><green><bold>[ UNIRSE AL EVENTO ]</bold></green></click> <gray>o escribe /event join</gray>"));
        }
    }

    private void registrationTick() {
        if (state != State.REGISTERING || active == null) return;
        long left = (registrationEnd - System.currentTimeMillis() + 999) / 1000;
        if (left <= 0) {
            startMatch(false);
            return;
        }
        if (left == 60 && registrationTotal > 90) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (joined.contains(p.getUniqueId())) continue;
                p.sendMessage(Text.mm(Text.PREFIX + "<yellow>Evento <white>" + active.display + "</white> empieza en 1 minuto.</yellow> "
                        + "<click:run_command:'/event join'><green><bold>[UNIRSE]</bold></green></click>"));
            }
        }
        for (UUID id : joined) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.sendActionBar(Text.mm("<gold>" + active.display + "</gold> <gray>| empieza en <white>" + EventRuntime.fmt(left)
                        + "</white> | jugadores <white>" + joined.size() + "/" + active.maxPlayers + "</white>"));
            }
        }
        if (joined.size() >= active.maxPlayers && left > 10) registrationEnd = System.currentTimeMillis() + 10_000L;
    }

    public void join(Player p) {
        UUID id = p.getUniqueId();
        if (state != State.REGISTERING || active == null) {
            Text.error(p, "No hay ningun evento con inscripciones abiertas ahora mismo.");
            return;
        }
        if (joined.contains(id)) {
            Text.info(p, "Ya estas inscrito en el evento.");
            return;
        }
        if (joined.size() >= active.maxPlayers) {
            Text.error(p, "El evento esta lleno.");
            return;
        }
        if (plugin.matches().isInMatch(id)) {
            Text.error(p, "Estas en una partida. Terminala o abandonala antes de unirte.");
            return;
        }
        if (!plugin.isPracticeWorld(p.getWorld()) && !plugin.getConfig().getBoolean("events.join-from-other-worlds", true)) {
            Text.error(p, "Debes estar en el lobby PvP para unirte.");
            return;
        }
        plugin.queues().leave(p, false);
        joined.add(id);
        plugin.lobby().sendToLobby(p);
        Text.ok(p, "Te inscribiste en <white>" + active.display + "</white> (" + joined.size() + "/" + active.maxPlayers
                + "). Espera en el lobby; sales con <white>/event leave</white>.");
        if (plugin.getConfig().getBoolean("events.info-item.enabled", true)) {
            Text.info(p, "Usa el item <yellow>Informacion</yellow> (clic derecho) para ver de que se trata el evento.");
        }
    }

    /** Explicacion rapida del evento abierto (item "Informacion" del lobby). */
    public void sendInfo(Player p) {
        EventDef d = active;
        if (d == null || state != State.REGISTERING) {
            Text.error(p, "No hay ningun evento con inscripciones abiertas.");
            return;
        }
        p.sendMessage(Text.mm(""));
        p.sendMessage(Text.mm("<dark_gray>▬▬▬▬▬▬▬▬</dark_gray> <gold><bold>" + d.display + "</bold></gold> <dark_gray>▬▬▬▬▬▬▬▬</dark_gray>"));
        if (!d.info.isEmpty()) {
            for (String line : d.info) p.sendMessage(Text.user(line));
        } else {
            p.sendMessage(Text.mm("<aqua>" + d.blue.name + "</aqua> <gray>→</gray> <white>" + EventRuntime.goals(d, "blue")));
            p.sendMessage(Text.mm("<red>" + d.red.name + "</red> <gray>→</gray> <white>" + EventRuntime.goals(d, "red")));
        }
        int blue = d.respawnsFor("blue");
        int red = d.respawnsFor("red");
        p.sendMessage(Text.mm("<gray>Vidas por jugador: <white>" + (blue == red ? String.valueOf(blue) : d.blue.name + " " + blue + ", " + d.red.name + " " + red)
                + "</white> <gray>(si las pierdes todas quedas eliminado)" + (d.timeLimit > 0 ? " | Tiempo: <white>" + EventRuntime.fmt(d.timeLimit) : "")));
        p.sendMessage(Text.mm("<gray>Inscritos: <white>" + joined.size() + "/" + d.maxPlayers + "</white> | Los equipos se arman al empezar."));
        p.sendMessage(Text.mm("<dark_gray>▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬</dark_gray>"));
    }

    public void leave(Player p, boolean notify) {
        if (state != State.REGISTERING || !joined.remove(p.getUniqueId())) {
            if (notify) Text.error(p, "No estas inscrito en ningun evento.");
            return;
        }
        if (notify) {
            Text.info(p, "Saliste del evento.");
            if (plugin.isLobbyWorld(p.getWorld())) plugin.lobby().giveItems(p);
        }
    }

    public void handleQuit(Player p) { leave(p, false); }

    /** El evento esta abierto o en curso en su arena (no se prueba nada ahi mientras tanto). */
    public boolean arenaInUse(EventDef d) {
        return state != State.IDLE && active != null && active == d;
    }

    public void stopActive(CommandSender who) {
        if (state == State.REGISTERING) {
            cancel("El evento fue cancelado por " + who.getName() + ".");
            Text.ok(who, "Inscripciones canceladas.");
        } else if (state == State.RUNNING && running != null) {
            running.abort();
            Text.ok(who, "Evento detenido.");
        } else {
            Text.error(who, "No hay ningun evento abierto o en curso.");
        }
    }

    private void cancel(String reason) {
        if (registrationTask != null) registrationTask.cancel();
        registrationTask = null;
        List<UUID> waiting = new ArrayList<>(joined);
        joined.clear();
        if (arena != null) arena.setBusy(false);
        arena = null;
        active = null;
        state = State.IDLE;
        for (UUID id : waiting) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            Text.info(p, reason);
            if (plugin.isLobbyWorld(p.getWorld())) plugin.lobby().giveItems(p);
        }
    }

    /** force: el host lo inicia ya (con al menos 2 jugadores). */
    public void startNow(CommandSender who) {
        if (state != State.REGISTERING) {
            Text.error(who, "No hay inscripciones abiertas.");
            return;
        }
        startMatch(true);
    }

    private void startMatch(boolean force) {
        if (registrationTask != null) registrationTask.cancel();
        registrationTask = null;
        EventDef def = active;
        List<Player> players = new ArrayList<>();
        for (UUID id : joined) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline() && plugin.isLobbyWorld(p.getWorld()) && !plugin.matches().isInMatch(id)) players.add(p);
        }
        int needed = force ? 2 : def.minPlayers;
        if (players.size() < needed) {
            cancel("No se juntaron los jugadores minimos (" + needed + "). Evento cancelado.");
            return;
        }
        List<UUID> a = new ArrayList<>();
        List<UUID> b = new ArrayList<>();
        balance(players, a, b);
        if (a.isEmpty() || b.isEmpty()) {
            cancel("No se pudieron armar dos equipos. Evento cancelado.");
            return;
        }
        state = State.RUNNING;
        Match m = plugin.matches().createEvent(def, arena, a, b);
        if (m == null) {
            state = State.REGISTERING;
            cancel("No se pudo iniciar el evento.");
            return;
        }
        if (state == State.RUNNING) { // si la partida ya termino por un error al arrancar, matchEnded ya dejo todo en IDLE
            running = m;
            joined.clear();
        }
    }

    /** Lo llama el MatchManager cuando la partida del evento termina y la arena queda libre. */
    public void matchEnded(Match m) {
        if (state != State.RUNNING) return;
        running = null;
        active = null;
        arena = null;
        joined.clear();
        state = State.IDLE;
    }

    public void shutdown() {
        if (registrationTask != null) registrationTask.cancel();
        if (state == State.REGISTERING && arena != null) arena.setBusy(false);
    }

    // ---------------- equipos balanceados ----------------

    private int eloSum(List<Player> unit) {
        int sum = 0;
        for (Player p : unit) sum += plugin.stats().globalElo(p.getUniqueId());
        return sum;
    }

    /**
     * Equipos parejos: la diferencia de cantidad es como maximo 1 y ningun equipo queda vacio.
     * Las parties van juntas si caben en el cupo de un equipo; si una party es mas grande que medio evento,
     * se reparte. Dentro de eso, cada grupo va al equipo con menos ELO global acumulado.
     */
    private void balance(List<Player> players, List<UUID> a, List<UUID> b) {
        Map<Object, List<Player>> units = new LinkedHashMap<>();
        for (Player p : players) {
            Party party = plugin.parties().get(p.getUniqueId());
            Object key = party != null ? party : p.getUniqueId();
            units.computeIfAbsent(key, k -> new ArrayList<>()).add(p);
        }
        List<List<Player>> list = new ArrayList<>(units.values());
        list.sort((x, y) -> {
            int c = Integer.compare(y.size(), x.size());
            return c != 0 ? c : Integer.compare(eloSum(y), eloSum(x));
        });
        int total = players.size();
        int capA = (total + 1) / 2;
        int capB = total / 2;
        long[] elo = {0L, 0L};
        List<Player> leftovers = new ArrayList<>();
        for (List<Player> unit : list) {
            boolean fitsA = a.size() + unit.size() <= capA;
            boolean fitsB = b.size() + unit.size() <= capB;
            if (!fitsA && !fitsB) {
                leftovers.addAll(unit); // party demasiado grande: se reparte al final
                continue;
            }
            boolean toA = fitsA && (!fitsB || elo[0] <= elo[1]);
            for (Player p : unit) add(p, toA, a, b, elo);
        }
        leftovers.sort((x, y) -> Integer.compare(plugin.stats().globalElo(y.getUniqueId()), plugin.stats().globalElo(x.getUniqueId())));
        for (Player p : leftovers) {
            boolean toA;
            if (a.size() >= capA) toA = false;
            else if (b.size() >= capB) toA = true;
            else toA = elo[0] <= elo[1];
            add(p, toA, a, b, elo);
        }
    }

    private void add(Player p, boolean toA, List<UUID> a, List<UUID> b, long[] elo) {
        int e = plugin.stats().globalElo(p.getUniqueId());
        if (toA) {
            a.add(p.getUniqueId());
            elo[0] += e;
        } else {
            b.add(p.getUniqueId());
            elo[1] += e;
        }
    }

    // =====================================================================
    //  Estado y scoreboard
    // =====================================================================

    public void status(Player p) {
        switch (state) {
            case IDLE -> Text.info(p, "No hay ningun evento abierto ahora mismo.");
            case REGISTERING -> {
                long left = Math.max(0, (registrationEnd - System.currentTimeMillis()) / 1000);
                Text.info(p, "Evento <white>" + active.display + "</white>: inscripciones abiertas, empieza en <white>"
                        + EventRuntime.fmt(left) + "</white> (" + joined.size() + "/" + active.maxPlayers + "). Usa <white>/event join</white>.");
            }
            case RUNNING -> Text.info(p, "Hay un evento en curso. Puedes verlo con el item Espectar del lobby.");
        }
    }

    public Map<String, String> waitVars() {
        Map<String, String> v = new HashMap<>();
        if (active == null) return v;
        long left = Math.max(0, (registrationEnd - System.currentTimeMillis()) / 1000);
        v.put("%event%", active.display);
        v.put("%joined%", String.valueOf(joined.size()));
        v.put("%max%", String.valueOf(active.maxPlayers));
        v.put("%countdown%", EventRuntime.fmt(left));
        return v;
    }

    // =====================================================================
    //  Apertura automatica cada cierto tiempo
    // =====================================================================

    public void startAuto() {
        long interval = Math.max(1L, plugin.getConfig().getLong("events.auto.interval-minutes", 120L)) * 60_000L;
        nextAuto = System.currentTimeMillis() + interval;
        Bukkit.getScheduler().runTaskTimer(plugin, this::autoTick, 20L * 60, 20L * 60);
    }

    private void autoTick() {
        if (!plugin.getConfig().getBoolean("events.auto.enabled", false) || state != State.IDLE) return;
        long now = System.currentTimeMillis();
        if (now < nextAuto) return;
        long interval = Math.max(1L, plugin.getConfig().getLong("events.auto.interval-minutes", 120L)) * 60_000L;
        EventDef d = get(plugin.getConfig().getString("events.auto.event", ""));
        if (d == null) {
            if (!autoWarned) {
                autoWarned = true;
                plugin.getLogger().warning("events.auto.event no apunta a un evento existente: no se abrira ninguno solo.");
            }
            nextAuto = now + interval;
            return;
        }
        if (Bukkit.getOnlinePlayers().size() < plugin.getConfig().getInt("events.auto.min-online", 6)) {
            nextAuto = now + 10 * 60_000L; // pocos jugadores: reintenta en 10 minutos
            return;
        }
        nextAuto = now + interval;
        open(null, d);
    }
}
