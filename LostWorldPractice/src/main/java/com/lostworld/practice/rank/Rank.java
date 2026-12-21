package com.lostworld.practice.rank;

import com.lostworld.practice.util.Text;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;

import java.util.ArrayList;
import java.util.List;

/** Un rango del servidor (default, VIP, Admin...). Se guarda en rangos.yml. */
public class Rank {

    final String id;          // siempre en minusculas
    String display;           // nombre bonito (MiniMessage)
    int weight;               // mayor peso = rango mas alto (tab arriba, el que se muestra si tiene varios)
    String prefix = "";       // MiniMessage o codigos &
    String suffix = "";
    String nameColor = "white"; // nombre de color (green) o hex (#55ff55)
    String chatColor = "";      // color del mensaje en el chat ("" = el del formato)
    boolean isDefault = false;
    final List<String> inherits = new ArrayList<>();
    final List<String> permissions = new ArrayList<>(); // "-permiso" = negado

    Rank(String id) {
        this.id = id.toLowerCase();
        this.display = id;
    }

    public String id() { return id; }
    public String display() { return display; }
    public int weight() { return weight; }
    public String prefixRaw() { return prefix; }
    public String suffixRaw() { return suffix; }
    public String nameColorRaw() { return nameColor; }
    public String chatColorRaw() { return chatColor; }
    public boolean isDefault() { return isDefault; }
    public List<String> inherits() { return inherits; }
    public List<String> permissions() { return permissions; }

    public Component prefix() { return prefix == null || prefix.isEmpty() ? Component.empty() : Text.user(prefix); }
    public Component suffix() { return suffix == null || suffix.isEmpty() ? Component.empty() : Text.user(suffix); }
    public Component displayComponent() { return Text.user(display); }

    public TextColor nameColor() { return parseColor(nameColor, NamedTextColor.WHITE); }

    public TextColor chatColor() { return chatColor == null || chatColor.isEmpty() ? null : parseColor(chatColor, null); }

    /** Color mas cercano de los 16 basicos (los equipos del scoreboard solo aceptan esos). */
    public NamedTextColor teamColor() { return NamedTextColor.nearestTo(nameColor()); }

    static TextColor parseColor(String s, TextColor def) {
        if (s == null || s.isBlank()) return def;
        s = s.trim().toLowerCase();
        if (s.startsWith("&") && s.length() == 2) s = legacyName(s.charAt(1));
        if (s.startsWith("#")) {
            TextColor c = TextColor.fromHexString(s);
            return c == null ? def : c;
        }
        NamedTextColor n = NamedTextColor.NAMES.value(s);
        return n == null ? def : n;
    }

    static String legacyName(char c) {
        return switch (Character.toLowerCase(c)) {
            case '0' -> "black"; case '1' -> "dark_blue"; case '2' -> "dark_green"; case '3' -> "dark_aqua";
            case '4' -> "dark_red"; case '5' -> "dark_purple"; case '6' -> "gold"; case '7' -> "gray";
            case '8' -> "dark_gray"; case '9' -> "blue"; case 'a' -> "green"; case 'b' -> "aqua";
            case 'c' -> "red"; case 'd' -> "light_purple"; case 'e' -> "yellow"; default -> "white";
        };
    }
}
