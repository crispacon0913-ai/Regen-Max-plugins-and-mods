package com.lostworld.ww2.vehicle;

import com.lostworld.ww2.ballistics.Ballistics;
import org.bukkit.Location;

/** Avisos de donde pegan los disparos de los vehiculos (para el barco del modo defensa). */
public interface Impacts {
    /** Una bala choco con un bloque. */
    default void blockHit(Ballistics.Shot shot, Location at) {
    }

    /** Exploto una bomba, un proyectil o un estallido antiaereo, con ese radio. */
    default void blast(Ballistics.Shot shot, Location at, double radius) {
    }
}
