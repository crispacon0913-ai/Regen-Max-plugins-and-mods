package com.lostworld.practice.match;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Retos 1v1 directos (/duel jugador kit). El retado debe aceptar. */
public class ChallengeManager {

    private record Challenge(UUID from, String kit, long expires) {}

    private final PracticePlugin plugin;
    // clave: retado -> (retador -> reto). Un jugador puede tener varios retos pendientes a la vez.
    private final Map<UUID, Map<UUID, Challenge>> pending = new HashMap<>();
    private final Map<UUID, Long> lastSent = new HashMap<>();     // clave: retador

    public ChallengeManager(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    private boolean available(Player p) {
        return plugin.isLobbyWorld(p.getWorld())
                && !plugin.matches().isInMatch(p.getUniqueId())
                && plugin.parties().get(p.getUniqueId()) == null
                && !plugin.events().isWaiting(p.getUniqueId());
    }

    public void send(Player from, Player to, Kit kit) {
        if (from.equals(to)) {
            Text.error(from, "No puedes retarte a ti mismo.");
            return;
        }
        if (plugin.events().isEventKit(kit.name())) {
            Text.error(from, "Ese kit es de un evento: solo se usa dentro del evento.");
            return;
        }
        if (!kit.hasItems()) {
            Text.error(from, "Ese kit todavia no tiene items configurados.");
            return;
        }
        if (!available(from)) {
            Text.error(from, "Debes estar en el lobby PvP, sin partida ni party.");
            return;
        }
        if (!available(to)) {
            Text.error(from, to.getName() + " no esta disponible para un duelo ahora mismo.");
            return;
        }
        long now = System.currentTimeMillis();

        // cooldown entre retos del mismo jugador
        long cooldown = plugin.getConfig().getLong("challenge.cooldown-seconds", 10) * 1000L;
        Long last = lastSent.get(from.getUniqueId());
        if (cooldown > 0 && last != null && now - last < cooldown) {
            long left = (cooldown - (now - last) + 999) / 1000;
            Text.error(from, "Espera " + left + "s para volver a retar.");
            return;
        }
        // no repetir un reto que sigue activo hacia la misma persona
        Challenge existing = pending.getOrDefault(to.getUniqueId(), Map.of()).get(from.getUniqueId());
        if (existing != null && now <= existing.expires()) {
            Text.error(from, "Ya le mandaste un reto a " + to.getName() + ". Espera a que responda o expire.");
            return;
        }

        long expire = plugin.getConfig().getLong("challenge.expire-seconds", 30) * 1000L;
        pending.computeIfAbsent(to.getUniqueId(), k -> new LinkedHashMap<>())
                .put(from.getUniqueId(), new Challenge(from.getUniqueId(), kit.name(), now + expire));
        lastSent.put(from.getUniqueId(), now);
        Text.ok(from, "Reto enviado a " + to.getName() + " (" + kit.name() + ").");
        to.sendMessage(Text.mm(Text.PREFIX + "<yellow>" + from.getName() + "</yellow> <gray>te reto a un duelo de</gray> <white>"
                + kit.display() + "</white><gray>.</gray> "
                + "<click:run_command:'/duel accept " + from.getName() + "'><green><bold>[ACEPTAR]</bold></green></click> "
                + "<click:run_command:'/duel deny " + from.getName() + "'><red><bold>[RECHAZAR]</bold></red></click>"));
    }

    /** Reto pendiente (no vencido) de ese retador, o el mas reciente si fromName es null. */
    private Challenge find(Player to, String fromName) {
        Map<UUID, Challenge> map = pending.get(to.getUniqueId());
        if (map == null) return null;
        long now = System.currentTimeMillis();
        map.values().removeIf(c -> now > c.expires());
        if (map.isEmpty()) {
            pending.remove(to.getUniqueId());
            return null;
        }
        if (fromName == null) {
            Challenge last = null;
            for (Challenge c : map.values()) last = c;
            return last;
        }
        for (Challenge c : map.values()) {
            Player f = Bukkit.getPlayer(c.from());
            if (f != null && f.getName().equalsIgnoreCase(fromName)) return c;
        }
        return null;
    }

    private void removePending(UUID to, UUID from) {
        Map<UUID, Challenge> map = pending.get(to);
        if (map == null) return;
        map.remove(from);
        if (map.isEmpty()) pending.remove(to);
    }

    public void accept(Player to, String fromName) {
        Challenge c = find(to, fromName);
        if (c == null) {
            Text.error(to, fromName == null ? "No tienes retos pendientes." : "No tienes un reto pendiente de ese jugador.");
            return;
        }
        Player from = Bukkit.getPlayer(c.from());
        if (from == null) {
            removePending(to.getUniqueId(), c.from());
            Text.error(to, "Ese reto ya no es valido.");
            return;
        }
        Kit kit = plugin.kits().get(c.kit());
        if (kit == null || !available(from) || !available(to)) {
            removePending(to.getUniqueId(), c.from());
            Text.error(to, "El duelo ya no se puede iniciar.");
            return;
        }
        Match m = plugin.matches().create(MatchType.CHALLENGE_1V1, kit, List.of(from.getUniqueId()),
                List.of(to.getUniqueId()), List.of());
        if (m == null) {
            String msg = plugin.matches().noArenaMessage(MatchType.CHALLENGE_1V1, kit);
            Text.error(to, msg);
            Text.error(from, msg);
            return;
        }
        pending.remove(to.getUniqueId()); // ya esta en partida: los demas retos que tenia quedan sin efecto
    }

    public void deny(Player to) { deny(to, null); }

    public void deny(Player to, String fromName) {
        Challenge c = find(to, fromName);
        if (c == null) {
            Text.error(to, "No tienes retos pendientes.");
            return;
        }
        removePending(to.getUniqueId(), c.from());
        Player from = Bukkit.getPlayer(c.from());
        Text.info(to, "Reto rechazado.");
        if (from != null) Text.info(from, to.getName() + " rechazo tu reto.");
    }

    public void clear(UUID id) {
        lastSent.remove(id);
        pending.remove(id);
        for (Map<UUID, Challenge> map : pending.values()) map.remove(id);
        pending.values().removeIf(Map::isEmpty);
    }
}
