package com.lostworld.skywars;

import com.lostworld.salas.api.SalasApi;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

/** SkyWars para LostWorldSalas: registra el modo "skywars"; los 8 mapas se generan por codigo al primer arranque. */
public final class LostWorldSkywars extends JavaPlugin {

    @Override
    public void onEnable() {
        saveDefaultConfig();
        SalasApi api = SalasApi.get();
        if (api == null) {
            getLogger().severe("LostWorldSalas no esta cargado: el SkyWars no se registra.");
            return;
        }
        api.registrarModo(this, new ModoSkywars(this));
        getLogger().info("Modo skywars registrado (" + GeneradorSky.TEMAS.length + " mapas).");
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (a.length > 0 && a[0].equalsIgnoreCase("recargar")) {
            reloadConfig();
            s.sendMessage("§aLostWorldSkywars recargado.");
            return true;
        }
        s.sendMessage("§6LostWorldSkywars " + getPluginMeta().getVersion() + " §7- /skywars recargar. Mapas: §f" + String.join(", ", GeneradorSky.TEMAS));
        return true;
    }
}
