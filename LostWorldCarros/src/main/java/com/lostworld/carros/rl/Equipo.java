package com.lostworld.carros.rl;

import org.bukkit.ChatColor;

/** Los dos equipos de Rocket League. Azul defiende el arco del lado -, naranja el del lado +. */
public enum Equipo {
    AZUL("Azul", ChatColor.BLUE, -1),
    NARANJA("Naranja", ChatColor.GOLD, 1);

    public final String nombre;
    public final ChatColor color;
    /** Hacia que lado del eje largo esta su arco. */
    public final int lado;

    Equipo(String nombre, ChatColor color, int lado) {
        this.nombre = nombre;
        this.color = color;
        this.lado = lado;
    }

    public Equipo otro() { return this == AZUL ? NARANJA : AZUL; }
}
