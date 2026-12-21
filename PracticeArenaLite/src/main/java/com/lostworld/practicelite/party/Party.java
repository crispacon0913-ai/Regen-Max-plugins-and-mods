package com.lostworld.practicelite.party;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class Party {

    private UUID leader;
    private final Set<UUID> members = new LinkedHashSet<>();
    private final Map<UUID, Long> invites = new ConcurrentHashMap<>();

    public Party(UUID leader) {
        this.leader = leader;
        this.members.add(leader);
    }

    public UUID leader() { return leader; }
    public void setLeader(UUID leader) { this.leader = leader; }
    public boolean isLeader(UUID id) { return leader.equals(id); }
    public Set<UUID> members() { return members; }

    public void invite(UUID target, long expireMillis) {
        invites.put(target, System.currentTimeMillis() + expireMillis);
    }

    public boolean hasInvite(UUID target) {
        Long exp = invites.get(target);
        if (exp == null) return false;
        if (System.currentTimeMillis() > exp) {
            invites.remove(target);
            return false;
        }
        return true;
    }

    public void removeInvite(UUID target) { invites.remove(target); }
}
