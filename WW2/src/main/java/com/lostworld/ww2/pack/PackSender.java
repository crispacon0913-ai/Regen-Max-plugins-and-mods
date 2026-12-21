package com.lostworld.ww2.pack;

import com.lostworld.ww2.WW2Plugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Manda el pack de WW2 aparte, ademas del pack de server.properties (Minecraft 1.20.3+ acepta varios a la vez).
 * Config pack.enviar: link, sha1, obligatorio, mensaje. Se cambia con /ww2 pack link URL [SHA1].
 */
public final class PackSender implements Listener {
    /** Siempre el mismo id: al mandar uno nuevo, el cliente reemplaza el viejo en vez de juntar dos. */
    public static final UUID ID = UUID.nameUUIDFromBytes("ww2:vehiculos".getBytes(StandardCharsets.UTF_8));

    private final WW2Plugin plugin;

    public PackSender(WW2Plugin plugin) {
        this.plugin = plugin;
    }

    public String url() {
        return plugin.getConfig().getString("pack.enviar.link", "").trim();
    }

    public String sha1() {
        return plugin.getConfig().getString("pack.enviar.sha1", "").trim().toLowerCase(java.util.Locale.ROOT);
    }

    public boolean enabled() {
        return !url().isEmpty() && !loTraeElPackUnico();
    }

    /** true si el pack unico de LostWorldSalas ya trae las texturas "ww2": entonces este plugin no manda su pack aparte. */
    public static boolean loTraeElPackUnico() {
        try {
            var s = org.bukkit.Bukkit.getPluginManager().getPlugin("LostWorldSalas");
            return s != null && s.isEnabled() && s.getConfig().getStringList("pack.contiene").contains("ww2");
        } catch (Exception ex) {
            return false;
        }
    }


    @EventHandler
    public void join(PlayerJoinEvent e) {
        if (!enabled()) return;
        Player p = e.getPlayer();
        // un poco despues de entrar, para que llegue despues del pack de server.properties
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) send(p);
        }, 20L);
    }

    public void send(Player p) {
        String url = url();
        if (url.isEmpty()) return;
        byte[] hash = null;
        String sha = sha1();
        if (sha.matches("[0-9a-f]{40}")) hash = HexFormat.of().parseHex(sha);
        String msg = plugin.getConfig().getString("pack.enviar.mensaje", "");
        boolean force = plugin.getConfig().getBoolean("pack.enviar.obligatorio", true);
        try {
            p.addResourcePack(ID, url, hash, msg == null || msg.isBlank() ? null : msg, force);
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("No se pudo mandar el pack a " + p.getName() + ": " + ex.getMessage());
        }
    }

    public void sendAll() {
        for (Player p : Bukkit.getOnlinePlayers()) send(p);
    }
}
