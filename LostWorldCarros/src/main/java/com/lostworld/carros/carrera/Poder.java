package com.lostworld.carros.carrera;

import org.bukkit.Material;

/** Poderes de las cajas. Los pesos cambian segun el puesto: los de atras reciben cosas mas fuertes. */
public enum Poder {
    TURBO("turbo", "&6&lTurbo", Material.BLAZE_POWDER, "Acelera de golpe unos segundos"),
    DISPARO("disparo", "&c&lDisparo", Material.FIRE_CHARGE, "Bola de fuego hacia adelante (con S, hacia atras). Rebota en los muros"),
    MISIL("misil", "&4&lMisil", Material.FIREWORK_ROCKET, "Sigue la pista y busca al que va delante tuyo"),
    ESCUDO("escudo", "&b&lEscudo", Material.SHIELD, "Aguanta un golpe (disparo, misil, aceite o rayo)"),
    ACEITE("aceite", "&8&lMancha de aceite", Material.INK_SAC, "Deja una trampa detras: el que la pisa da vueltas"),
    IMAN("iman", "&d&lIman", Material.LODESTONE, "Te jala hacia el carro de adelante"),
    RAYO("rayo", "&e&lRayo", Material.LIGHTNING_ROD, "Frena y hace girar a todos los que van delante tuyo");

    public final String id;
    public final String nombre;
    public final Material icono;
    public final String descripcion;

    Poder(String id, String nombre, Material icono, String descripcion) {
        this.id = id;
        this.nombre = nombre;
        this.icono = icono;
        this.descripcion = descripcion;
    }

    /**
     * Peso para el sorteo. f = 0 para el primero, 1 para el ultimo.
     */
    public double peso(double f, int pilotos) {
        return switch (this) {
            case TURBO -> 3 + 3 * f;
            case DISPARO -> 4 - 2 * f;
            case MISIL -> pilotos < 2 || f == 0 ? 0 : 1 + 3 * f;
            case ESCUDO -> 3 - f;
            case ACEITE -> 4 - 3 * f;
            case IMAN -> pilotos < 2 || f == 0 ? 0 : 0.5 + 2 * f;
            case RAYO -> pilotos < 3 || f < 0.6 ? 0 : 2.5 * f;
        };
    }

    public static Poder porId(String id) {
        for (Poder p : values()) if (p.id.equalsIgnoreCase(id)) return p;
        return null;
    }
}
