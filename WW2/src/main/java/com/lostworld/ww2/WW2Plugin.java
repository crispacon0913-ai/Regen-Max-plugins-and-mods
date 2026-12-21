package com.lostworld.ww2;

import com.lostworld.ww2.command.BattleCommand;
import com.lostworld.ww2.command.WW2Command;
import com.lostworld.ww2.game.GameListener;
import com.lostworld.ww2.game.GameManager;
import com.lostworld.ww2.game.GameStore;
import com.lostworld.ww2.vehicle.DefStore;
import com.lostworld.ww2.vehicle.VehicleListener;
import com.lostworld.ww2.vehicle.VehicleManager;
import com.lostworld.ww2.wand.WandListener;
import com.lostworld.ww2.wand.Wands;
import com.lostworld.ww2.war.SetListener;
import com.lostworld.ww2.war.WarSets;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Vehiculos hechos con displays (aviones, helicopteros, tanques, torretas) y sets de guerra.
 * <ul>
 *   <li>vehicle: definiciones (piezas y puntos), vehiculos en juego y su fisica por tipo (vehicle/kinds)</li>
 *   <li>wand: las hachas para armar los vehiculos desde lo construido</li>
 *   <li>ballistics: balas, bombas y proyectiles simulados</li>
 *   <li>war: sets de guerra con lugares por equipo y botones</li>
 * </ul>
 */
public final class WW2Plugin extends JavaPlugin {
    private Rules rules;
    private Teams teams;
    private DefStore defs;
    private VehicleManager vehicles;
    private WarSets sets;
    private Wands wands;
    private GameManager games;
    private com.lostworld.ww2.pack.PackManager packs;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        rules = new Rules(getConfig());
        teams = new Teams(getConfig());
        packs = new com.lostworld.ww2.pack.PackManager(this);
        defs = new DefStore(this);
        defs.loadAll();
        vehicles = new VehicleManager(this);
        sets = new WarSets(this);
        sets.load();
        wands = new Wands(this);
        GameStore store = new GameStore(this);
        store.loadAll();
        games = new GameManager(this, store);
        teams.override = games::teamOf;
        vehicles.start();
        wands.start();
        getServer().getPluginManager().registerEvents(new VehicleListener(this, vehicles), this);
        getServer().getPluginManager().registerEvents(new com.lostworld.ww2.vehicle.ship.ShipListener(vehicles.ships()), this);
        packSender = new com.lostworld.ww2.pack.PackSender(this);
        getServer().getPluginManager().registerEvents(packSender, this);
        getServer().getPluginManager().registerEvents(new WandListener(wands), this);
        getServer().getPluginManager().registerEvents(new SetListener(sets), this);
        getServer().getPluginManager().registerEvents(new GameListener(this, games), this);
        placer = new com.lostworld.ww2.game.Placer(this);
        getServer().getPluginManager().registerEvents(placer, this);
        WW2Command command = new WW2Command(this);
        PluginCommand c = getCommand("ww2");
        if (c != null) {
            c.setExecutor(command);
            c.setTabCompleter(command);
        }
        BattleCommand battle = new BattleCommand(this);
        PluginCommand b = getCommand("batalla");
        if (b != null) {
            b.setExecutor(battle);
            b.setTabCompleter(battle);
        }
    }

    @Override
    public void onDisable() {
        if (placer != null) placer.stopAll();
        if (games != null) games.stop("El servidor se esta apagando.");
        if (wands != null) wands.stop();
        if (sets != null) sets.stopAll();
        if (vehicles != null) vehicles.shutdown();
    }

    public void reloadAll() {
        placer.stopAll();
        games.stop("El plugin WW2 se recargo.");
        sets.stopAll();
        vehicles.removeAll();
        reloadConfig();
        rules = new Rules(getConfig());
        teams = new Teams(getConfig());
        teams.override = games::teamOf;
        defs.loadAll();
        sets.load();
        games.store().loadAll();
    }

    private com.lostworld.ww2.pack.PackSender packSender;

    public com.lostworld.ww2.pack.PackSender packSender() {
        return packSender;
    }

    public com.lostworld.ww2.pack.PackManager packs() {
        return packs;
    }

    private com.lostworld.ww2.game.Placer placer;

    public com.lostworld.ww2.game.Placer placer() {
        return placer;
    }

    public GameManager games() {
        return games;
    }

    public Rules rules() {
        return rules;
    }

    public Teams teams() {
        return teams;
    }

    public DefStore defs() {
        return defs;
    }

    public VehicleManager vehicles() {
        return vehicles;
    }

    public WarSets sets() {
        return sets;
    }

    public Wands wands() {
        return wands;
    }
}
