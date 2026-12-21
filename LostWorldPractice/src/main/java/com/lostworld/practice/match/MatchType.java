package com.lostworld.practice.match;

public enum MatchType {
    UNRANKED_1V1("Unranked 1v1", false, false, Positions.DUEL),
    RANKED_1V1("Ranked 1v1", true, false, Positions.DUEL),
    CHALLENGE_1V1("Duelo", false, false, Positions.DUEL),
    PARTY_SPLIT("Party Split", false, false, Positions.PARTY),
    PARTY_FFA("Party FFA", false, true, Positions.CENTER),
    QUEUE_FFA("FFA", false, true, Positions.CENTER),
    EVENT("Evento", false, false, Positions.CENTER),
    SKYWARS("SkyWars", false, true, Positions.ISLANDS);

    public enum Positions { DUEL, PARTY, CENTER, ISLANDS }

    private final String display;
    private final boolean ranked;
    private final boolean ffa;
    private final Positions positions;

    MatchType(String display, boolean ranked, boolean ffa, Positions positions) {
        this.display = display;
        this.ranked = ranked;
        this.ffa = ffa;
        this.positions = positions;
    }

    public String display() { return display; }
    public boolean isRanked() { return ranked; }
    public boolean isFfa() { return ffa; }
    public Positions positions() { return positions; }

    public boolean isDuel1v1() {
        return this == UNRANKED_1V1 || this == RANKED_1V1 || this == CHALLENGE_1V1;
    }
}
