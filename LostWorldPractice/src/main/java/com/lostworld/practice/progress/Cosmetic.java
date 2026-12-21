package com.lostworld.practice.progress;

import org.bukkit.Material;

import java.util.Locale;

/** Efecto de asesinato, de muerte o rastro de flechas. Se compra con almas o llega desde la tienda (exclusivo). */
public record Cosmetic(String id, Kind kind, String name, Material icon, int price, Tier tier, String shape,
                       String particle, String particle2, String color, String color2, String sound,
                       float pitch, float volume, boolean exclusive) {

    public enum Kind {
        KILL("asesinatos", "kill", "Asesinato"), TRAIL("flechas", "flecha", "Flecha"), DEATH("muertes", "muerte", "Muerte");

        public final String section;
        public final String alias;
        public final String display;

        Kind(String section, String alias, String display) {
            this.section = section;
            this.alias = alias;
            this.display = display;
        }

        /** Prefijo guardado en progreso.yml ("kill:", "trail:", "death:"). */
        public String key() { return name().toLowerCase(Locale.ROOT); }

        public static Kind parse(String s) {
            if (s == null) return null;
            String k = s.toLowerCase(Locale.ROOT);
            for (Kind v : values()) if (v.key().equals(k) || v.alias.equals(k) || v.section.equals(k)) return v;
            if (k.equals("asesinato") || k.equals("flechas") || k.equals("estela")) return k.equals("asesinato") ? KILL : TRAIL;
            return null;
        }
    }

    public enum Tier {
        COMUN("Común", "<gray>"), NORMAL("Normal", "<green>"), RARO("Raro", "<aqua>"), LEGENDARIO("Legendario", "<gold>");

        public final String display;
        public final String color;

        Tier(String display, String color) {
            this.display = display;
            this.color = color;
        }

        public String key() { return name().toLowerCase(Locale.ROOT); }

        public static Tier parse(String s) {
            if (s == null) return COMUN;
            try {
                return valueOf(s.trim().toUpperCase(Locale.ROOT).replace("Ú", "U"));
            } catch (IllegalArgumentException e) {
                return COMUN;
            }
        }
    }

    public String ownedKey() { return kind.key() + ":" + id; }
}
