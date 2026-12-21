package com.lostworld.practice.party;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

public class PartyManager {

    private final PracticePlugin plugin;
    private final Map<UUID, Party> byPlayer = new HashMap<>();

    public PartyManager(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    public Party get(UUID id) { return byPlayer.get(id); }

    public void create(Player p) {
        if (byPlayer.containsKey(p.getUniqueId())) {
            Text.error(p, "Ya estas en una party.");
            return;
        }
        // v2.5.0: tambien se puede crear fuera de Arena PvP (lobby de minijuegos); dentro, solo desde el lobby PvP
        if ((plugin.isPracticeWorld(p.getWorld()) && !plugin.isLobbyWorld(p.getWorld())) || plugin.matches().isInMatch(p.getUniqueId())) {
            Text.error(p, "No puedes crear una party en medio de una partida.");
            return;
        }
        plugin.queues().leave(p, false);
        byPlayer.put(p.getUniqueId(), new Party(p.getUniqueId()));
        Text.ok(p, "Party creada. Invita con <white>/party invite <jugador></white>. Tu party entra contigo a Arena PvP y a los minijuegos.");
        plugin.lobby().giveItems(p);
    }

    public void invite(Player leader, Player target) {
        Party party = get(leader.getUniqueId());
        if (party == null || !party.isLeader(leader.getUniqueId())) {
            Text.error(leader, "Solo el lider de una party puede invitar.");
            return;
        }
        if (target.equals(leader)) {
            Text.error(leader, "No puedes invitarte a ti mismo.");
            return;
        }
        if (byPlayer.containsKey(target.getUniqueId())) {
            Text.error(leader, target.getName() + " ya esta en una party.");
            return;
        }
        int max = maxSize(leader);
        if (party.members().size() >= max) {
            Text.error(leader, "Tu party esta llena (maximo " + max + " jugadores con tu rango).");
            return;
        }
        long expire = plugin.getConfig().getLong("party.invite-expire-seconds", 60) * 1000L;
        party.invite(target.getUniqueId(), expire);
        Text.ok(leader, "Invitacion enviada a " + target.getName() + ".");
        target.sendMessage(Text.mm(Text.PREFIX + "<yellow>" + leader.getName() + "</yellow> <gray>te invito a su party.</gray> "
                + "<click:run_command:'/party accept " + leader.getName() + "'><green><bold>[ACEPTAR]</bold></green></click> "
                + "<click:run_command:'/party deny " + leader.getName() + "'><red><bold>[RECHAZAR]</bold></red></click>"));
    }

    public void accept(Player p, String leaderName) {
        if (byPlayer.containsKey(p.getUniqueId())) {
            Text.error(p, "Ya estas en una party.");
            return;
        }
        Player leader = leaderName == null ? null : Bukkit.getPlayerExact(leaderName);
        Party party = leader == null ? null : get(leader.getUniqueId());
        if (party == null || !party.isLeader(leader.getUniqueId()) || !party.hasInvite(p.getUniqueId())) {
            Text.error(p, "No tienes una invitacion valida de esa party.");
            return;
        }
        if ((plugin.isPracticeWorld(p.getWorld()) && !plugin.isLobbyWorld(p.getWorld())) || plugin.matches().isInMatch(p.getUniqueId())) {
            Text.error(p, "No puedes unirte a una party en medio de una partida.");
            return;
        }
        int max = maxSize(party);
        if (party.members().size() >= max) {
            party.removeInvite(p.getUniqueId());
            Text.error(p, "Esa party ya esta llena (maximo " + max + " jugadores).");
            return;
        }
        plugin.queues().leave(p, false);
        party.removeInvite(p.getUniqueId());
        party.members().add(p.getUniqueId());
        byPlayer.put(p.getUniqueId(), party);
        broadcast(party, "<green>➕ <white>" + p.getName() + "</white> se unio a la party.");
        plugin.lobby().giveItems(p);
    }

    public void leave(Player p) {
        Party party = get(p.getUniqueId());
        if (party == null) {
            Text.error(p, "No estas en ninguna party.");
            return;
        }
        removeMember(party, p.getUniqueId(), p.getName());
        Text.info(p, "Saliste de la party.");
    }

    /** Se llama cuando alguien se desconecta. */
    public void handleQuit(Player p) {
        Party party = get(p.getUniqueId());
        if (party != null) removeMember(party, p.getUniqueId(), p.getName());
    }

    private void removeMember(Party party, UUID id, String name) {
        party.members().remove(id);
        byPlayer.remove(id);
        if (party.members().isEmpty()) return;
        if (party.isLeader(id)) {
            UUID next = party.members().iterator().next();
            party.setLeader(next);
            Player np = Bukkit.getPlayer(next);
            broadcast(party, "<yellow>👑 " + (np != null ? np.getName() : "?") + " es el nuevo lider.");
        }
        broadcast(party, "<red>➖ <white>" + name + "</white> salio de la party.");
        if (party.members().size() == 1) {
            // party de uno: se disuelve sola
            UUID last = party.members().iterator().next();
            byPlayer.remove(last);
            Player lp = Bukkit.getPlayer(last);
            if (lp != null) {
                Text.info(lp, "Tu party se disolvio (quedaste solo).");
                if (plugin.isLobbyWorld(lp.getWorld()) && !plugin.matches().isInMatch(last)) plugin.lobby().giveItems(lp);
            }
        }
    }

    public void disband(Player leader) {
        Party party = get(leader.getUniqueId());
        if (party == null || !party.isLeader(leader.getUniqueId())) {
            Text.error(leader, "Solo el lider puede disolver la party.");
            return;
        }
        Iterator<UUID> it = party.members().iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            byPlayer.remove(id);
            Player m = Bukkit.getPlayer(id);
            if (m != null) {
                Text.info(m, "La party fue disuelta.");
                if (plugin.isLobbyWorld(m.getWorld()) && !plugin.matches().isInMatch(id)) plugin.lobby().giveItems(m);
            }
        }
    }

    public void kick(Player leader, Player target) {
        Party party = get(leader.getUniqueId());
        if (party == null || !party.isLeader(leader.getUniqueId())) {
            Text.error(leader, "Solo el lider puede expulsar.");
            return;
        }
        if (target.equals(leader) || !party.members().contains(target.getUniqueId())) {
            Text.error(leader, "Ese jugador no esta en tu party.");
            return;
        }
        removeMember(party, target.getUniqueId(), target.getName());
        Text.info(target, "Fuiste expulsado de la party.");
        if (plugin.isLobbyWorld(target.getWorld()) && !plugin.matches().isInMatch(target.getUniqueId())) {
            plugin.lobby().giveItems(target);
        }
    }

    /** Tamano maximo de party segun el rango (permisos) del lider. */
    public int maxSize(Player leader) {
        int size = plugin.getConfig().getInt("party.default-size", 6);
        for (Map<?, ?> m : plugin.getConfig().getMapList("party.sizes")) {
            Object perm = m.get("permission");
            Object sz = m.get("size");
            if (perm != null && sz instanceof Number n && leader.hasPermission(String.valueOf(perm))) {
                size = Math.max(size, n.intValue());
            }
        }
        return size;
    }

    public int maxSize(Party party) {
        Player leader = Bukkit.getPlayer(party.leader());
        return leader != null ? maxSize(leader) : plugin.getConfig().getInt("party.default-size", 6);
    }

    public void broadcast(Party party, String mm) {
        for (UUID id : party.members()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.sendMessage(Text.mm(Text.PREFIX + mm));
        }
    }

    /** v2.6.0: rechaza una invitacion. */
    public void deny(Player p, String leaderName) {
        Player leader = leaderName == null ? null : Bukkit.getPlayerExact(leaderName);
        Party party = leader == null ? null : get(leader.getUniqueId());
        if (party == null || !party.hasInvite(p.getUniqueId())) {
            Text.error(p, "No tienes una invitacion de esa party.");
            return;
        }
        party.removeInvite(p.getUniqueId());
        Text.info(p, "Invitacion rechazada.");
        Text.info(leader, p.getName() + " rechazo tu invitacion a la party.");
    }

    /** v2.6.0: pasa el liderazgo a otro miembro. */
    public void promote(Player leader, Player target) {
        Party party = get(leader.getUniqueId());
        if (party == null || !party.isLeader(leader.getUniqueId())) {
            Text.error(leader, "Solo el lider puede pasar el liderazgo.");
            return;
        }
        if (target.equals(leader) || !party.members().contains(target.getUniqueId())) {
            Text.error(leader, "Ese jugador no esta en tu party.");
            return;
        }
        party.setLeader(target.getUniqueId());
        broadcast(party, "<yellow>👑 " + target.getName() + " es el nuevo lider.");
    }

    /** v2.6.0: chat de party (/p mensaje). */
    public void chat(Player p, String mensaje) {
        Party party = get(p.getUniqueId());
        if (party == null) {
            Text.error(p, "No estas en ninguna party.");
            return;
        }
        for (UUID id : party.members()) {
            Player m = Bukkit.getPlayer(id);
            if (m != null) m.sendMessage(Text.mm("<aqua>[Party] </aqua>" + (party.isLeader(p.getUniqueId()) ? "<yellow>👑</yellow>" : "")
                    + "<white>" + p.getName() + "</white><gray>: </gray><white>" + Text.escape(mensaje) + "</white>"));
        }
    }
}
