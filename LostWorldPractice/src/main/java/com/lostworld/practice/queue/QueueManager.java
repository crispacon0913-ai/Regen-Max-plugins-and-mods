package com.lostworld.practice.queue;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.arena.Arena;
import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.match.Match;
import com.lostworld.practice.match.MatchType;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class QueueManager {

    private static class Queue {
        final QueueType type;
        final String kitName;
        final LinkedHashMap<UUID, Long> players = new LinkedHashMap<>();
        long minReachedAt = 0;
        boolean forced = false;

        Queue(QueueType type, String kitName) {
            this.type = type;
            this.kitName = kitName;
        }
    }

    private final PracticePlugin plugin;
    private final Map<String, Queue> queues = new HashMap<>();
    private final Map<UUID, String> playerQueue = new HashMap<>();

    public QueueManager(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    public boolean isQueued(UUID id) { return playerQueue.containsKey(id); }

    private static String key(QueueType type, String kit) { return type.name() + ":" + kit.toLowerCase(); }

    public void join(Player p, QueueType type, Kit kit) {
        UUID id = p.getUniqueId();
        if (plugin.events().isWaiting(id)) {
            Text.error(p, "Estas inscrito en un evento: sal con /event leave para usar las colas.");
            return;
        }
        if (!plugin.isLobbyWorld(p.getWorld())) {
            Text.error(p, "Solo puedes entrar a la cola desde el lobby PvP.");
            return;
        }
        if (plugin.matches().isInMatch(id)) {
            Text.error(p, "Ya estas en una partida.");
            return;
        }
        if (plugin.parties().get(id) != null) {
            Text.error(p, "Estas en una party: no puedes buscar partida. Juega desde el menu de party o sal con /party leave.");
            return;
        }
        if (plugin.events().isEventKit(kit.name())) {
            Text.error(p, "Ese kit es de un evento: solo se usa dentro del evento.");
            return;
        }
        if (type != QueueType.SKYWARS && !kit.hasItems()) { // en SkyWars se puede empezar sin items
            Text.error(p, "Ese kit todavia no tiene items configurados.");
            return;
        }
        if (key(type, kit.name()).equals(playerQueue.get(id))) {
            Text.info(p, "Ya estas buscando partida en esa cola.");
            return;
        }
        leave(p, false);
        Queue q = queues.computeIfAbsent(key(type, kit.name()), k -> new Queue(type, kit.name()));
        q.players.put(id, System.currentTimeMillis());
        playerQueue.put(id, key(type, kit.name()));
        Text.ok(p, "Entraste a la cola <white>" + type.display() + "</white> de <white>" + kit.display() + "</white>.");
        plugin.lobby().giveItems(p);
    }

    public void leave(Player p, boolean notify) {
        if (p == null) return;
        String k = playerQueue.remove(p.getUniqueId());
        if (k == null) return;
        Queue q = queues.get(k);
        if (q != null) q.players.remove(p.getUniqueId());
        if (notify) Text.info(p, "Saliste de la cola.");
    }

    /** Texto para el scoreboard: "Ranked | Sword | 12s" (null si no esta en cola). */
    public String describe(UUID id) {
        String k = playerQueue.get(id);
        if (k == null) return null;
        Queue q = queues.get(k);
        if (q == null) return null;
        Long since = q.players.get(id);
        long secs = since == null ? 0 : (System.currentTimeMillis() - since) / 1000L;
        if (q.type == QueueType.SKYWARS) return q.type.display() + " | " + secs + "s";
        Kit kit = plugin.kits().get(q.kitName);
        return q.type.display() + " | " + (kit != null ? kit.display() : q.kitName) + " | " + secs + "s";
    }

    // ---------------- emparejamiento ----------------

    private void tick() {
        long now = System.currentTimeMillis();
        for (Queue q : new ArrayList<>(queues.values())) {
            q.players.keySet().removeIf(id -> {
                Player p = Bukkit.getPlayer(id);
                boolean bad = p == null || !p.isOnline() || !plugin.isLobbyWorld(p.getWorld())
                        || plugin.matches().isInMatch(id) || plugin.events().isWaiting(id)
                        || plugin.parties().get(id) != null;
                if (bad) playerQueue.remove(id);
                return bad;
            });
            boolean skywars = q.type == QueueType.SKYWARS;
            Kit kit = skywars ? plugin.skywars().kit() : plugin.kits().get(q.kitName);
            boolean usable = skywars ? plugin.skywars().enabled() : kit != null && kit.hasItems();
            if (!usable) {
                for (UUID id : new ArrayList<>(q.players.keySet())) {
                    playerQueue.remove(id);
                    Player p = Bukkit.getPlayer(id);
                    if (p != null) {
                        Text.error(p, skywars ? "SkyWars se desactivo. Saliste de la cola." : "Ese kit ya no esta disponible. Saliste de la cola.");
                        plugin.lobby().giveItems(p);
                    }
                }
                q.players.clear();
                continue;
            }
            switch (q.type) {
                case UNRANKED -> matchUnranked(q, kit);
                case RANKED -> matchRanked(q, kit, now);
                case FFA -> matchFfa(q, kit, now);
                case SKYWARS -> matchSkyWars(q, kit, now);
            }
            actionBars(q, kit, now);
        }
        queues.values().removeIf(q -> q.players.isEmpty());
    }

    private void matchUnranked(Queue q, Kit kit) {
        while (q.players.size() >= 2) {
            List<UUID> ids = new ArrayList<>(q.players.keySet());
            UUID a = ids.get(0);
            UUID b = ids.get(1);
            Match m = plugin.matches().create(q.type.matchType(), kit, List.of(a), List.of(b), List.of());
            if (m == null) {
                plugin.matches().queueBlocked(q.type.matchType(), kit);
                return; // sin arena libre: siguen esperando
            }
            remove(q, a);
            remove(q, b);
        }
    }

    private void matchRanked(Queue q, Kit kit, long now) {
        double initial = plugin.getConfig().getDouble("queue.ranked.initial-range", 100);
        double expand = plugin.getConfig().getDouble("queue.ranked.expand-per-second", 10);
        double max = plugin.getConfig().getDouble("queue.ranked.max-range", 600);

        boolean found = true;
        while (found && q.players.size() >= 2) {
            found = false;
            List<UUID> ids = new ArrayList<>(q.players.keySet());
            search:
            for (int i = 0; i < ids.size(); i++) {
                for (int j = i + 1; j < ids.size(); j++) {
                    UUID a = ids.get(i);
                    UUID b = ids.get(j);
                    long waited = Math.max(now - q.players.get(a), now - q.players.get(b)) / 1000L;
                    double range = Math.min(max, initial + expand * waited);
                    int diff = Math.abs(plugin.stats().elo(a, kit.name()) - plugin.stats().elo(b, kit.name()));
                    if (diff <= range) {
                        Match m = plugin.matches().create(q.type.matchType(), kit, List.of(a), List.of(b), List.of());
                        if (m == null) {
                            plugin.matches().queueBlocked(q.type.matchType(), kit);
                            return; // sin arena libre
                        }
                        remove(q, a);
                        remove(q, b);
                        found = true;
                        break search;
                    }
                }
            }
        }
    }

    private void matchFfa(Queue q, Kit kit, long now) {
        int min = Math.max(2, plugin.getConfig().getInt("queue.ffa.min-players", 2));
        int max = Math.max(min, plugin.getConfig().getInt("queue.ffa.max-players", 12));
        long delay = plugin.getConfig().getLong("queue.ffa.start-delay-seconds", 15) * 1000L;

        if (q.players.size() < min) {
            q.minReachedAt = 0;
            return;
        }
        if (q.minReachedAt == 0) q.minReachedAt = now;
        boolean full = q.players.size() >= max;
        boolean timeUp = now - q.minReachedAt >= delay;
        if (!full && !timeUp) return;

        List<UUID> chosen = new ArrayList<>();
        for (UUID id : q.players.keySet()) {
            if (chosen.size() >= max) break;
            chosen.add(id);
        }
        Match m = plugin.matches().create(q.type.matchType(), kit, List.of(), List.of(), chosen);
        if (m == null) {
            plugin.matches().queueBlocked(q.type.matchType(), kit);
            return;
        }
        for (UUID id : chosen) remove(q, id);
        q.minReachedAt = 0;
    }

    /**
     * Para el scoreboard de la cola de SkyWars: {jugadores, minimo, maximo, estado}. null si no esta en esa cola.
     */
    public String[] skyWarsInfo(UUID id) {
        String k = playerQueue.get(id);
        if (k == null) return null;
        Queue q = queues.get(k);
        if (q == null || q.type != QueueType.SKYWARS) return null;
        int min = plugin.skywars().minPlayers();
        int max = plugin.skywars().maxPlayers();
        String status;
        if (q.players.size() < min) status = "<yellow>Faltan " + (min - q.players.size()) + " jugador" + (min - q.players.size() == 1 ? "" : "es");
        else if (plugin.skywars().freeMaps() == 0) status = "<red>Esperando mapa libre";
        else if (q.minReachedAt > 0) {
            long left = Math.max(0, plugin.skywars().startDelaySeconds() - (System.currentTimeMillis() - q.minReachedAt) / 1000L);
            status = "<green>Empieza en " + left + "s";
        } else status = "<green>Empezando...";
        return new String[]{String.valueOf(q.players.size()), String.valueOf(min), String.valueOf(max), status};
    }

    /** SkyWars: primero se elige el mapa (rotacion) y con sus islas se sabe cuantos entran. */
    private void matchSkyWars(Queue q, Kit kit, long now) {
        int min = plugin.skywars().minPlayers();
        long delay = plugin.skywars().startDelaySeconds() * 1000L;
        if (q.players.size() < min && !q.forced) {
            q.minReachedAt = 0;
            return;
        }
        if (q.players.size() < 2) {
            q.forced = false;
            q.minReachedAt = 0;
            return;
        }
        Arena arena = plugin.arenas().findFree(MatchType.SKYWARS, kit);
        if (arena == null) {
            plugin.matches().queueBlocked(MatchType.SKYWARS, kit);
            return; // todos los mapas ocupados (o regenerandose): siguen esperando
        }
        int max = Math.max(2, Math.min(plugin.skywars().maxPlayers(), arena.islands().size()));
        if (q.minReachedAt == 0) q.minReachedAt = now;
        boolean full = q.players.size() >= max;
        boolean timeUp = now - q.minReachedAt >= delay;
        if (!full && !timeUp && !q.forced) return;

        List<UUID> chosen = new ArrayList<>();
        for (UUID id : q.players.keySet()) {
            if (chosen.size() >= max) break;
            chosen.add(id);
        }
        Match m = plugin.matches().create(MatchType.SKYWARS, kit, List.of(), List.of(), chosen, arena);
        if (m == null) {
            plugin.matches().queueBlocked(MatchType.SKYWARS, kit);
            return;
        }
        for (UUID id : chosen) remove(q, id);
        q.forced = false;
        // los que sobraron empiezan a contar de nuevo
        q.minReachedAt = q.players.size() >= min ? now : 0;
    }

    /** Admin: arrancar ya la cola (minimo 2 jugadores). */
    public boolean forceStart(QueueType type) {
        boolean any = false;
        for (Queue q : queues.values()) {
            if (q.type == type && q.players.size() >= 2) {
                q.forced = true;
                any = true;
            }
        }
        return any;
    }

    private void remove(Queue q, UUID id) {
        q.players.remove(id);
        playerQueue.remove(id);
    }

    private void actionBars(Queue q, Kit kit, long now) {
        int ffaMin = Math.max(2, plugin.getConfig().getInt("queue.ffa.min-players", 2));
        int swMin = plugin.skywars().minPlayers();
        boolean enoughPlayers = q.players.size() >= (q.type == QueueType.FFA ? ffaMin : q.type == QueueType.SKYWARS ? swMin : 2);
        String arenaNote = enoughPlayers && plugin.arenas().findFree(q.type.matchType(), kit) == null
                ? " <dark_gray>|</dark_gray> <red>esperando arena libre</red>" : "";
        for (Map.Entry<UUID, Long> e : q.players.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) continue;
            long secs = (now - e.getValue()) / 1000L;
            String extra = "";
            if (q.type == QueueType.SKYWARS) {
                extra = " <dark_gray>|</dark_gray> <white>" + q.players.size() + "/" + swMin + "+</white> jugadores";
                if (q.minReachedAt > 0 && arenaNote.isEmpty()) {
                    long left = Math.max(0, plugin.skywars().startDelaySeconds() - (now - q.minReachedAt) / 1000L);
                    extra += " <dark_gray>|</dark_gray> <green>empieza en " + left + "s</green>";
                }
            } else if (q.type == QueueType.FFA) {
                int min = plugin.getConfig().getInt("queue.ffa.min-players", 2);
                extra = " <dark_gray>|</dark_gray> <white>" + q.players.size() + "/" + min + "+</white> jugadores";
            } else if (q.type == QueueType.RANKED) {
                extra = " <dark_gray>|</dark_gray> ELO <white>" + plugin.stats().elo(e.getKey(), kit.name());
            }
            p.sendActionBar(Text.mm("<yellow>Buscando partida</yellow> <dark_gray>|</dark_gray> <white>"
                    + kit.display() + "</white> <dark_gray>|</dark_gray> <white>" + secs + "s</white>" + extra + arenaNote));
        }
    }
}
