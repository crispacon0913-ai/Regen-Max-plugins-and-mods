package com.lostworld.practicelite.kit;

import com.lostworld.practicelite.match.MatchType;

import java.util.Locale;

/** Si al morir el jugador suelta sus items (para que el que lo mato recoja sus gaps, flechas, etc.). */
public enum DeathDrops {
    NEVER("Nunca"),
    PARTY("Solo en partidas de party"),
    ALWAYS("Siempre");

    private final String label;

    DeathDrops(String label) {
        this.label = label;
    }

    public String label() { return label; }

    public boolean applies(MatchType type) {
        return switch (this) {
            case NEVER -> false;
            case ALWAYS -> true;
            case PARTY -> type == MatchType.PARTY_SPLIT || type == MatchType.PARTY_FFA;
        };
    }

    public DeathDrops next() { return values()[(ordinal() + 1) % values().length]; }

    /** null si el texto no es valido. */
    public static DeathDrops parse(String s) {
        if (s == null) return null;
        try {
            return valueOf(s.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
