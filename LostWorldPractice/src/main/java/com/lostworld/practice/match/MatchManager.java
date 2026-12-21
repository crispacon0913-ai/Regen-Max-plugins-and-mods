package com.lostworld.practice.match;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.arena.Arena;
import com.lostworld.practice.event.EventDef;
import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.party.Party;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.logging.Level;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class MatchManager {

    private final PracticePlugin plugin;
    private final Map<UUID, Match> byPlayer = new HashMap<>();
    private final List<Match> matches = new ArrayList<>();
    private final Map<MatchType, Long> lastArenaWarn = new EnumMap<>(MatchType.class);

    public MatchManager(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    public Match get(UUID id) { return byPlayer.get(id); }

    public boolean isInMatch(UUID id) { return byPlayer.containsKey(id); }

    public List<Match> all() { return matches; }

    /**
     * Crea e inicia una partida. Devuelve null si algun jugador no es valido o no hay arena libre.
     * No saca a nadie de las colas: eso lo hace quien llama cuando el resultado no es null.
     */
    public Match create(MatchType type, Kit kit, List<UUID> a, List<UUID> b, List<UUID> ffa) {
        return create(type, kit, a, b, ffa, null);
    }

    /** Igual, pero con la arena ya elegida (SkyWars elige el mapa antes para saber cuantas islas tiene). */
    public Match create(MatchType type, Kit kit, List<UUID> a, List<UUID> b, List<UUID> ffa, Arena preset) {
        List<UUID> all = new ArrayList<>(a);
        all.addAll(b);
        all.addAll(ffa);
        for (UUID id : all) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline() || !plugin.isLobbyWorld(p.getWorld()) || isInMatch(id)) return null;
        }
        Arena arena = preset != null ? preset : plugin.arenas().findFree(type, kit);
        if (arena == null || arena.busy()) return null;

        Match m = new Match(plugin, this, arena, kit, type, a, b, ffa);
        arena.setBusy(true);
        matches.add(m);
        for (UUID id : all) {
            byPlayer.put(id, m);
            plugin.queues().leave(Bukkit.getPlayer(id), false);
        }
        m.start();
        return m;
    }

    /** Partida de evento: la arena viene elegida por el evento (no se busca una libre). */
    public Match createEvent(EventDef def, Arena arena, List<UUID> a, List<UUID> b) {
        List<UUID> all = new ArrayList<>(a);
        all.addAll(b);
        for (UUID id : all) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline() || isInMatch(id)) return null;
        }
        Kit kit = plugin.kits().get(def.blue.kit);
        if (kit == null) return null;
        Match m = new Match(plugin, this, arena, kit, MatchType.EVENT, a, b, List.of(), def);
        arena.setBusy(true);
        matches.add(m);
        for (UUID id : all) {
            byPlayer.put(id, m);
            plugin.queues().leave(Bukkit.getPlayer(id), false);
        }
        m.start();
        return m;
    }

    /** Inicia una partida de party (split rojo/azul o FFA) desde el lider. */
    public void startParty(Player leader, Kit kit, MatchType type) {
        Party party = plugin.parties().get(leader.getUniqueId());
        if (party == null || !party.isLeader(leader.getUniqueId())) {
            Text.error(leader, "Solo el lider de la party puede iniciar partidas.");
            return;
        }
        if (plugin.events().isEventKit(kit.name())) {
            Text.error(leader, "Ese kit es de un evento: solo se usa dentro del evento.");
            return;
        }
        if (!kit.hasItems()) {
            Text.error(leader, "Ese kit todavia no tiene items configurados.");
            return;
        }
        List<UUID> ids = new ArrayList<>();
        for (UUID id : party.members()) {
            Player m = Bukkit.getPlayer(id);
            // los inscritos en un evento no se meten en la partida de la party
            if (m != null && plugin.isLobbyWorld(m.getWorld()) && !isInMatch(id) && !plugin.events().isWaiting(id)) ids.add(id);
        }
        if (ids.size() < 2) {
            Text.error(leader, "Necesitas al menos 2 miembros disponibles en el lobby.");
            return;
        }
        Collections.shuffle(ids);
        Match match;
        if (type == MatchType.PARTY_FFA) {
            match = create(type, kit, List.of(), List.of(), ids);
        } else {
            List<UUID> a = new ArrayList<>();
            List<UUID> b = new ArrayList<>();
            for (int i = 0; i < ids.size(); i++) (i % 2 == 0 ? a : b).add(ids.get(i));
            match = create(MatchType.PARTY_SPLIT, kit, a, b, List.of());
        }
        if (match == null) {
            Text.error(leader, noArenaMessage(type, kit));
        }
    }

    // ---------------- mapeo jugador -> partida ----------------

    void attach(UUID id, Match m) { byPlayer.put(id, m); }

    void detachPlayer(UUID id) { byPlayer.remove(id); }

    void detachAll(Match m) { byPlayer.values().removeIf(x -> x == m); }

    /** La arena vuelve a estar disponible (ya regenerada). */
    void release(Match m) {
        matches.remove(m);
        m.arena().setBusy(false);
        if (m.isEvent()) plugin.events().matchEnded(m);
    }

    /** Partida cuya arena contiene esa ubicacion (para bloques, explosiones, fluidos...). */
    public Match getMatchAt(Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        double radius = plugin.getConfig().getDouble("match.cleanup-radius", 60.0);
        for (Match m : matches) {
            if (m.arena().contains(loc, radius)) return m;
        }
        return null;
    }

    public Match findByPlayerName(String name) {
        Player p = Bukkit.getPlayerExact(name);
        return p == null ? null : byPlayer.get(p.getUniqueId());
    }

    // ---------------- arenas en uso: nadie entra caminando ----------------

    private boolean guardEnabled() { return plugin.getConfig().getBoolean("match.block-intruders", false); }

    /** Partida en curso cuya REGION contiene esa ubicacion (null si no hay). */
    public Match getMatchByRegion(Location loc) {
        if (!guardEnabled() || loc == null || loc.getWorld() == null) return null;
        for (Match m : matches) {
            if (m.arena().hasRegion() && m.arena().inRegion(loc)) return m;
        }
        return null;
    }

    /** Saca de las arenas en uso a quien no juega ni espectea esa partida (los admins en creativo no cuentan). */
    public void evictIntruders() {
        if (!guardEnabled()) return;
        for (Match m : new ArrayList<>(matches)) {
            if (!m.arena().hasRegion()) continue;
            World w = m.arena().world();
            if (w == null) continue;
            for (Player p : new ArrayList<>(w.getPlayers())) {
                if (get(p.getUniqueId()) == m || plugin.isBypass(p)) continue;
                if (m.arena().inRegion(p.getLocation())) eject(p);
            }
        }
    }

    public void eject(Player p) {
        Location lobby = plugin.lobby().lobbyLocation();
        p.teleport(lobby != null ? lobby : p.getWorld().getSpawnLocation());
        p.setFallDistance(0f);
        Text.error(p, "Esa arena esta en uso. Usa el item <white>Espectar</white> del lobby para verla.");
    }

    // ---------------- espectar ----------------

    /** Validaciones comunes para espectar (comando y menu). */
    public void spectate(Player p, Match m) {
        if (!plugin.isLobbyWorld(p.getWorld()) || isInMatch(p.getUniqueId())) {
            Text.error(p, "Solo puedes espectar desde el lobby PvP.");
            return;
        }
        if (plugin.events().isWaiting(p.getUniqueId())) {
            Text.error(p, "Estas inscrito en un evento: sal con /event leave para poder espectar.");
            return;
        }
        if (!matches.contains(m) || m.state() == Match.State.ENDING) {
            Text.error(p, "Esa partida ya termino.");
            return;
        }
        m.addSpectator(p);
    }

    // ---------------- diagnostico de arenas ----------------

    /**
     * Explica por que un modo no puede iniciar por configuracion. Devuelve null si el unico
     * problema es que todas las arenas estan ocupadas (eso es normal).
     */
    public String arenaProblem(MatchType type) { return arenaProblem(type, null); }

    public String arenaProblem(MatchType type, Kit kit) {
        Collection<Arena> all = plugin.arenas().all();
        if (all.isEmpty()) return "no hay arenas creadas (usa /practice arena create NOMBRE)";
        List<Arena> enabled = new ArrayList<>();
        for (Arena a : all) if (a.enabled()) enabled.add(a);
        if (enabled.isEmpty()) return "todas las arenas estan desactivadas";
        boolean anyPoints = false;
        boolean anySupports = false;
        for (Arena a : enabled) {
            if (a.hasPoints(type)) anyPoints = true;
            if (a.supports(type, false)) anySupports = true;
        }
        if (!anyPoints) {
            return "ninguna arena activa tiene los puntos para " + type.display()
                    + " (revisa /practice arena info NOMBRE)";
        }
        if (!anySupports) return "el mundo de las arenas no esta cargado (" + plugin.arenaWorldName() + ")";
        boolean require = plugin.arenas().requireRegion();
        boolean anyRegion = false;
        for (Arena a : enabled) if (a.hasPoints(type) && (!require || a.hasRegion())) anyRegion = true;
        if (!anyRegion) {
            return "ninguna arena activa tiene sus dos esquinas (usa /practice arena set NOMBRE corner1 y corner2)";
        }
        String spawnIssue = null;
        boolean anySpawnOk = false;
        for (Arena a : enabled) {
            if (!a.hasPoints(type) || (require && !a.hasRegion())) continue;
            String sp = a.spawnProblem(type, plugin.lobbyWorldName());
            if (sp == null) anySpawnOk = true;
            else if (spawnIssue == null) spawnIssue = sp;
        }
        if (!anySpawnOk && spawnIssue != null) return spawnIssue;
        if (kit != null && type != MatchType.SKYWARS) { // SkyWars no usa grupos de arenas
            boolean anyForKit = false;
            for (Arena a : enabled) {
                if (plugin.arenas().usable(a, type) && plugin.arenas().allowsKit(a, kit)
                        && !plugin.events().usesArena(a.name())) anyForKit = true;
            }
            if (!anyForKit) {
                String g = com.lostworld.practice.arena.ArenaManager.groupOf(kit);
                return "no hay arenas para el kit " + kit.name() + " (grupo '" + g + "'): usa /practice arena group NOMBRE add " + g;
            }
        }
        return null;
    }

    /** Mensaje para jugadores cuando no se pudo iniciar por falta de arena (y aviso a admins si es configuracion). */
    public String noArenaMessage(MatchType type) { return noArenaMessage(type, null); }

    public String noArenaMessage(MatchType type, Kit kit) {
        String problem = arenaProblem(type, kit);
        if (problem == null) return "Todas las arenas estan ocupadas ahora mismo. Intenta en unos segundos.";
        warnAdmins(type, problem);
        return "Este modo no esta disponible por ahora. Ya se aviso a los administradores.";
    }

    /** Las colas llaman esto cuando no pueden crear partida: si no es solo ocupacion, avisa a los admins. */
    public void queueBlocked(MatchType type, Kit kit) {
        if (plugin.arenas().findFree(type, kit) != null) return;
        String problem = arenaProblem(type, kit);
        if (problem != null) warnAdmins(type, problem);
    }

    /** Maximo un aviso por minuto y por modo. */
    public void warnAdmins(MatchType type, String problem) {
        long now = System.currentTimeMillis();
        Long last = lastArenaWarn.get(type);
        if (last != null && now - last < 60_000L) return;
        lastArenaWarn.put(type, now);
        plugin.getLogger().warning("No se pudo iniciar " + type.display() + ": " + problem);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("practice.admin")) Text.error(p, "⚠ " + type.display() + ": " + problem);
        }
    }

    // ---------------- tareas ----------------

    public void startLeashTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            double radius = plugin.getConfig().getDouble("match.spectator-leash", 70.0);
            long maxMillis = plugin.getConfig().getLong("match.max-duration-seconds", 1200L) * 1000L;
            long now = System.currentTimeMillis();
            for (Match m : new ArrayList<>(matches)) {
                try {
                    m.keepSpectatorsInside(radius);
                    m.watchdog(now, maxMillis);
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.SEVERE, "Error vigilando la partida de '" + m.arena().name() + "'", t);
                }
            }
            try {
                evictIntruders();
            } catch (Throwable t) {
                plugin.getLogger().log(Level.SEVERE, "Error sacando intrusos de las arenas", t);
            }
        }, 20L, 20L);
    }

    public void shutdown() {
        for (Match m : new ArrayList<>(matches)) m.shutdown();
        matches.clear();
        byPlayer.clear();
    }
}
