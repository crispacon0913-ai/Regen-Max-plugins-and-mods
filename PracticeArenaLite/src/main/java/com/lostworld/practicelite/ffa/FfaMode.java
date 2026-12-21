package com.lostworld.practicelite.ffa;

import org.bukkit.Material;

import java.util.Locale;

/**
 * Tipo de FFA. Solo sirve para el nombre, el icono y los valores con los que nace la arena:
 * despues cada opcion se cambia por separado en el menu (/practice ffa menu).
 */
public enum FfaMode {
    CRYSTAL("Crystal", "<light_purple>", Material.END_CRYSTAL),
    NETHPOT("NethPot", "<red>", Material.NETHERITE_CHESTPLATE),
    UHC("UHC", "<gold>", Material.GOLDEN_APPLE);

    private final String display;
    private final String color;
    private final Material icon;

    FfaMode(String display, String color, Material icon) {
        this.display = display;
        this.color = color;
        this.icon = icon;
    }

    public String display() { return display; }
    public String color() { return color; }
    public Material icon() { return icon; }

    public static FfaMode parse(String s) {
        if (s == null) return null;
        String v = s.trim().toLowerCase(Locale.ROOT);
        return switch (v) {
            case "crystal", "cristal", "cpvp" -> CRYSTAL;
            case "nethpot", "neth", "netherite", "netheritepot", "nethp", "pot" -> NETHPOT;
            case "uhc" -> UHC;
            default -> null;
        };
    }

    /** Valores de fabrica de cada modo. */
    public void applyDefaults(FfaArena a) {
        switch (this) {
            case CRYSTAL -> {
                a.loot = FfaArena.Loot.NADA;
                a.refillOnKill = false;
                a.healOnKill = false;
                a.breakRule = FfaArena.BreakRule.TODO;
                a.place = true;
                a.explosions = true;
                a.decaySeconds = 0;
                a.resetSeconds = 600;
                a.resetTarget = FfaArena.ResetTarget.SUPERFICIE;
                a.refillOnReset = false;
                a.naturalRegen = true;
            }
            case NETHPOT -> {
                a.loot = FfaArena.Loot.NADA;
                a.refillOnKill = true;
                a.healOnKill = true;
                a.breakRule = FfaArena.BreakRule.NADA;
                a.place = false;
                a.explosions = false;
                a.decaySeconds = 0;
                a.resetSeconds = 0;
                a.resetTarget = FfaArena.ResetTarget.SPAWNS;
                a.refillOnReset = false;
                a.naturalRegen = true;
            }
            case UHC -> {
                a.loot = FfaArena.Loot.ASESINO;
                a.refillOnKill = false;
                a.healOnKill = false;
                a.breakRule = FfaArena.BreakRule.PUESTOS;
                a.place = true;
                a.explosions = false;
                a.decaySeconds = 60;
                a.resetSeconds = 0;
                a.resetTarget = FfaArena.ResetTarget.SPAWNS;
                a.refillOnReset = false;
                a.naturalRegen = false; // en UHC solo se cura con manzanas
            }
        }
    }
}
