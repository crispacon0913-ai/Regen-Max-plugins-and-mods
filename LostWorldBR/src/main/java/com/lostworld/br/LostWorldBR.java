package com.lostworld.br;

import com.lostworld.salas.api.SalasApi;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.zip.CRC32;

/** Battle Royale en ciudad: registra el modo "br" en LostWorldSalas y deja el mapa de la ciudad listo. */
public final class LostWorldBR extends JavaPlugin {

    private ArmasBridge armas;
    private Items items;
    private Loot loot;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        armas = new ArmasBridge(this);
        items = new Items(this);
        loot = new Loot(this);
        SalasApi api = SalasApi.get();
        if (api == null) {
            getLogger().severe("LostWorldSalas no esta cargado: el Battle Royale no se registra.");
            return;
        }
        instalarMapa();
        api.registrarModo(this, new ModoBR(this));
        getLogger().info("Modo br registrado." + (armas.disponible() ? "" : " WW2Armas no esta: no habra armas en el loot."));
    }

    public ArmasBridge armas() { return armas; }
    public Items items() { return items; }
    public Loot loot() { return loot; }

    /** Copia la plantilla de la ciudad y su yml a LostWorldSalas si faltan o cambiaron. */
    private void instalarMapa() {
        Plugin salas = Bukkit.getPluginManager().getPlugin("LostWorldSalas");
        if (salas == null) return;
        copiar("ciudad/ciudad.lwmap", new File(salas.getDataFolder(), "plantillas/br/ciudad.lwmap"));
        copiar("ciudad/ciudad.yml", new File(salas.getDataFolder(), "mapas/br/ciudad.yml"));
    }

    private void copiar(String recurso, File destino) {
        try (InputStream in = getResource(recurso)) {
            if (in == null) {
                getLogger().warning("Falta el recurso " + recurso + " en el jar.");
                return;
            }
            byte[] datos = in.readAllBytes();
            if (destino.isFile()) {
                CRC32 a = new CRC32(), b = new CRC32();
                a.update(datos);
                b.update(Files.readAllBytes(destino.toPath()));
                if (a.getValue() == b.getValue()) return;
            }
            destino.getParentFile().mkdirs();
            Files.write(destino.toPath(), datos);
            getLogger().info("Mapa instalado: " + destino.getName() + " (" + datos.length / 1024 + " KB)");
        } catch (Exception ex) {
            getLogger().warning("No pude instalar " + recurso + ": " + ex.getMessage());
        }
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (a.length > 0 && a[0].equalsIgnoreCase("recargar")) {
            reloadConfig();
            loot = new Loot(this);
            s.sendMessage("§aLostWorldBR recargado.");
            return true;
        }
        s.sendMessage("§6LostWorldBR " + getPluginMeta().getVersion() + " §7- /br recargar. Armas: " + (armas.disponible() ? "§aWW2Armas listo" : "§cno hay WW2Armas"));
        return true;
    }
}
