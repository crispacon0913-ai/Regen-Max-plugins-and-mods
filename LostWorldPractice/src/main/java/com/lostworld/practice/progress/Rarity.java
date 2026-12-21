package com.lostworld.practice.progress;

import java.util.Locale;

public enum Rarity {
    COMUN("Comun", "<gray>", "#aaaaaa"),
    POCO_COMUN("Poco comun", "<green>", "#55ff55"),
    RARO("Raro", "<aqua>", "#55aaff"),
    EPICO("Epico", "<light_purple>", "#c060ff"),
    LEGENDARIO("Legendario", "<gold>", "#ffaa00");

    private final String display;
    private final String color;
    private final String hex;

    Rarity(String display, String color, String hex) {
        this.display = display;
        this.color = color;
        this.hex = hex;
    }

    public String display() { return display; }
    public String color() { return color; }
    public String hex() { return hex; }
    public String key() { return name().toLowerCase(Locale.ROOT); }

    public static Rarity parse(String s) {
        if (s == null) return COMUN;
        try {
            return valueOf(s.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_'));
        } catch (IllegalArgumentException e) {
            return COMUN;
        }
    }
}
