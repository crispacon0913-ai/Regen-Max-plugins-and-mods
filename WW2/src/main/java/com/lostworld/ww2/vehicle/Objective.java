package com.lostworld.ww2.vehicle;

import com.lostworld.ww2.ballistics.Ballistics;
import org.bukkit.Location;
import org.bukkit.World;

/** Algo que no es un vehiculo pero recibe balas y explosiones de los vehiculos (los motores de los cruceros). */
public interface Objective extends Ballistics.Target {
    World world();

    /** Le pego un disparo o una explosion de un arma de vehiculo. */
    void hit(Ballistics.Shot shot, double damage, Location at);
}
