package com.lostworld.ww2.vehicle.kinds;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.vehicle.Vehicle;
import com.lostworld.ww2.vehicle.VehicleDef;
import com.lostworld.ww2.vehicle.VehicleManager;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.List;

/** Decorado (islote, roca): solo el modelo, quieto, sin asientos. Sirve para verlo con /ww2 ver o ponerlo en un set. */
public final class DecorVehicle extends Vehicle {
    public DecorVehicle(int id, VehicleDef def, Location at, String team, boolean test, String setName, int slot) {
        super(id, def, at, team, test, setName, slot, 0);
    }

    @Override
    public double baseHealth(Rules r) {
        return 100000;
    }

    @Override
    public Outcome tick(Rules r, Player driver, long tick) {
        return Outcome.OK;
    }

    @Override
    public List<Tool> tools(SeatSlot s, Rules r) {
        return List.of();
    }

    @Override
    public void fire(VehicleManager m, Player p, SeatSlot s, String tool, Rules r) {
    }

    @Override
    public Exit exit(SeatSlot s, Rules r) {
        return Exit.SIDE;
    }

    @Override
    public String hud(SeatSlot s, Rules r, long tick, long reload) {
        return "";
    }

    @Override
    public String help(SeatSlot s, Rules r) {
        return "";
    }

    @Override
    public String canBoard() {
        return "Es un decorado.";
    }
}
