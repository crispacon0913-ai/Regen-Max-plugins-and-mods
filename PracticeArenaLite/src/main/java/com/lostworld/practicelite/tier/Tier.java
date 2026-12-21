package com.lostworld.practicelite.tier;

import java.util.Map;

/** Un escalon del sistema de rangos por ELO (Hierro, Oro, Diamante, LT5 ... HT1). */
public record Tier(String id, String name, String tag, String color, int minElo) {

    private static final Map<String, String> CODES = Map.ofEntries(
            Map.entry("black", "&0"), Map.entry("dark_blue", "&1"), Map.entry("dark_green", "&2"),
            Map.entry("dark_aqua", "&3"), Map.entry("dark_red", "&4"), Map.entry("dark_purple", "&5"),
            Map.entry("gold", "&6"), Map.entry("gray", "&7"), Map.entry("dark_gray", "&8"),
            Map.entry("blue", "&9"), Map.entry("green", "&a"), Map.entry("aqua", "&b"),
            Map.entry("red", "&c"), Map.entry("light_purple", "&d"), Map.entry("yellow", "&e"),
            Map.entry("white", "&f"));

    /** Etiqueta en formato MiniMessage (para chat, titulos, nametags nativos). */
    public String mini() {
        return "<color:" + color + ">" + tag + "</color>";
    }

    /** Etiqueta con codigos & (para TAB / PlaceholderAPI). */
    public String legacy() {
        String code;
        if (color.startsWith("#")) code = "&" + color;
        else code = CODES.getOrDefault(color.toLowerCase(), "&f");
        return code + tag;
    }
}
