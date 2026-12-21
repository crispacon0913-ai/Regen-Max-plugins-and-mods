package com.lostworld.practice.progress;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Mision que desbloquea un patron de trim. */
public record Mission(String pattern, Rarity rarity, int price, Map<String, Integer> requirements, String text) {

    /** Requisitos que se cuentan desde que se compra la mision (el resto se cumplen en el momento). */
    public static final Set<String> CUMULATIVE = Set.of("ffa_kills", "nethpot_kills", "crystal_kills", "uhc_kills", "kills",
            "partidas", "unranked_wins", "ranked_wins", "sw_wins", "eventos_jugados", "eventos_ganados");

    public static final Set<String> LIVE = Set.of("ffa_racha", "crystal_racha", "uhc_racha", "nethpot_racha", "elo", "uhc_p4");

    public boolean free() { return price <= 0 && requirements.isEmpty(); }

    public Mission {
        requirements = new LinkedHashMap<>(requirements);
    }
}
