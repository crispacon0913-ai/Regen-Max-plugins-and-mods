package com.lostworld.practicelite.queue;

import com.lostworld.practicelite.match.MatchType;

public enum QueueType {
    UNRANKED("Unranked", MatchType.UNRANKED_1V1),
    RANKED("Ranked", MatchType.RANKED_1V1),
    SKYWARS("SkyWars", MatchType.SKYWARS);

    private final String display;
    private final MatchType matchType;

    QueueType(String display, MatchType matchType) {
        this.display = display;
        this.matchType = matchType;
    }

    public String display() { return display; }
    public MatchType matchType() { return matchType; }
}
