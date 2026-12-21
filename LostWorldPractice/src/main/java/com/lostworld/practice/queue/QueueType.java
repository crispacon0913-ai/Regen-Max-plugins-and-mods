package com.lostworld.practice.queue;

import com.lostworld.practice.match.MatchType;

public enum QueueType {
    UNRANKED("Unranked", MatchType.UNRANKED_1V1),
    RANKED("Ranked", MatchType.RANKED_1V1),
    FFA("FFA", MatchType.QUEUE_FFA),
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
