package com.lostworld.carros;

import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

/** Manda el resource pack de los carros al entrar (config.yml > resource-pack). Se apila con otros packs (camisetas, etc.). */
final class Packs implements Listener {
    static final UUID ID = UUID.nameUUIDFromBytes("lwcarros-pack".getBytes(StandardCharsets.UTF_8));
    private final LostWorldCarros plugin;

    Packs(LostWorldCarros plugin) { this.plugin = plugin; }

    private ConfigurationSection cfg() { return plugin.getConfig().getConfigurationSection("resource-pack"); }


    /** true si el pack unico de LostWorldSalas ya trae las texturas "lwcarros": entonces este plugin no manda su pack aparte. */
    static boolean loTraeElPackUnico() {
        try {
            var s = org.bukkit.Bukkit.getPluginManager().getPlugin("LostWorldSalas");
            return s != null && s.isEnabled() && s.getConfig().getStringList("pack.contiene").contains("lwcarros");
        } catch (Exception ex) {
            return false;
        }
    }

    boolean activo() {
        ConfigurationSection c = cfg();
        return c != null && !loTraeElPackUnico() && c.getBoolean("activado", true) && !c.getString("url", "").isBlank();
    }

    void enviar(Player p) {
        ConfigurationSection c = cfg();
        if (!activo()) return;
        if (p.getUniqueId().version() == 0) return; // jugador de Bedrock (Geyser)
        String url = c.getString("url", "").trim();
        String sha = c.getString("sha1", "").trim().toLowerCase(Locale.ROOT);
        try {
            ResourcePackInfo info = ResourcePackInfo.resourcePackInfo(ID, URI.create(url), sha.length() == 40 ? sha : "");
            p.sendResourcePacks(ResourcePackRequest.resourcePackRequest().packs(info).replace(false)
                    .required(c.getBoolean("obligatorio", false))
                    .prompt(Component.text("§6Texturas de los carros. §fAcéptalas para verlos.")).build());
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("[Pack] url invalida: " + url);
        }
    }

    @EventHandler
    public void alEntrar(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) enviar(p); }, 30L);
    }

    @EventHandler
    public void alEstado(PlayerResourcePackStatusEvent e) {
        if (!ID.equals(e.getID())) return;
        switch (e.getStatus()) {
            case FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD, DISCARDED -> {
                plugin.getLogger().warning("[Pack] " + e.getPlayer().getName() + ": " + e.getStatus() + " (revisa url y sha1 en config.yml)");
                e.getPlayer().sendMessage("§cNo se pudieron cargar las texturas de los carros (" + e.getStatus() + "). Prueba /carro pack");
            }
            case SUCCESSFULLY_LOADED -> e.getPlayer().sendActionBar(Component.text("§aTexturas de carros cargadas"));
            default -> { }
        }
    }
}
