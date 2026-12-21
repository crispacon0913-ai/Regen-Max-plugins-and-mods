package com.lostworld.ww2armas;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ArmaRegistro {
    private final WW2ArmasPlugin plugin;
    private final Map<String, Arma> armas = new LinkedHashMap<>();

    public ArmaRegistro(WW2ArmasPlugin plugin) { this.plugin = plugin; }

    public void cargar() {
        File f = new File(plugin.getDataFolder(), "armas.yml");
        if (!f.exists()) plugin.saveResource("armas.yml", false);
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        // completa con armas nuevas del jar si faltan
        YamlConfiguration jar = YamlConfiguration.loadConfiguration(new InputStreamReader(
                plugin.getResource("armas.yml"), StandardCharsets.UTF_8));
        ConfigurationSection base = jar.getConfigurationSection("armas");
        boolean cambios = false;
        if (base != null) for (String id : base.getKeys(false)) {
            if (!y.contains("armas." + id)) { y.set("armas." + id, base.getConfigurationSection(id).getValues(true)); cambios = true; }
        }
        if (cambios) try { y.save(f); } catch (Exception ignored) { }
        armas.clear();
        ConfigurationSection s = y.getConfigurationSection("armas");
        if (s == null) return;
        for (String id : s.getKeys(false)) {
            try { armas.put(id, new Arma(id, s.getConfigurationSection(id))); }
            catch (Exception e) { plugin.getLogger().warning("Arma " + id + " mal configurada: " + e.getMessage()); }
        }
    }

    public Arma get(String id) { return id == null ? null : armas.get(id); }
    public Map<String, Arma> todas() { return armas; }
}
