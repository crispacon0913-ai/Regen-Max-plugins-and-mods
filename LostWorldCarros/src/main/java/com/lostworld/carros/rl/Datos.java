package com.lostworld.carros.rl;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Monedas, carros y efectos de cada jugador. Se guarda en jugadores.yml. */
public final class Datos {

    /** Lo que tiene un jugador. */
    public static final class Perfil {
        public final UUID id;
        public int monedas;
        public final Set<String> carros = new LinkedHashSet<>();
        public final Set<String> efectos = new LinkedHashSet<>();
        public final Set<String> pinturas = new LinkedHashSet<>();   // carro:pintura
        public final Map<String, String> pintado = new HashMap<>();   // carro -> pintura puesta
        public String carro = "";
        public String efecto = "";
        public int partidos, victorias, goles;

        Perfil(UUID id) { this.id = id; }
    }

    private final JavaPlugin plugin;
    private final File archivo;
    private YamlConfiguration yml;
    private final Map<UUID, Perfil> cache = new HashMap<>();

    private int monedasInicio = 0;
    private List<String> carrosGratis = new ArrayList<>();
    private List<String> efectosGratis = new ArrayList<>();

    public Datos(JavaPlugin plugin) {
        this.plugin = plugin;
        this.archivo = new File(plugin.getDataFolder(), "jugadores.yml");
        this.yml = YamlConfiguration.loadConfiguration(archivo);
    }

    public void configurar(ConfigurationSection s) {
        if (s == null) return;
        monedasInicio = s.getInt("monedas-inicio", 0);
        carrosGratis = s.getStringList("carros-gratis");
        efectosGratis = s.getStringList("efectos-gratis");
        if (carrosGratis.isEmpty()) carrosGratis = new ArrayList<>(List.of("provisional", "deportivo", "kart"));
        if (efectosGratis.isEmpty()) efectosGratis = new ArrayList<>(List.of("chispas"));
    }

    public List<String> carrosGratis() { return carrosGratis; }

    public Perfil de(Player p) { return de(p.getUniqueId()); }

    public Perfil de(UUID id) {
        Perfil pf = cache.get(id);
        if (pf != null) return pf;
        pf = new Perfil(id);
        ConfigurationSection s = yml.getConfigurationSection(id.toString());
        if (s != null) {
            pf.monedas = s.getInt("monedas", monedasInicio);
            pf.carros.addAll(s.getStringList("carros"));
            pf.efectos.addAll(s.getStringList("efectos"));
            pf.pinturas.addAll(s.getStringList("pinturas"));
            ConfigurationSection pt = s.getConfigurationSection("pintado");
            if (pt != null) for (String k : pt.getKeys(false)) pf.pintado.put(k, pt.getString(k, ""));
            pf.carro = s.getString("carro", "");
            pf.efecto = s.getString("efecto", "");
            pf.partidos = s.getInt("partidos");
            pf.victorias = s.getInt("victorias");
            pf.goles = s.getInt("goles");
        } else {
            pf.monedas = monedasInicio;
        }
        pf.carros.addAll(carrosGratis);
        pf.efectos.addAll(efectosGratis);
        if (pf.carro.isEmpty() && !pf.carros.isEmpty()) pf.carro = pf.carros.iterator().next();
        if (pf.efecto.isEmpty() && !pf.efectos.isEmpty()) pf.efecto = pf.efectos.iterator().next();
        cache.put(id, pf);
        return pf;
    }

    public void guardar(Perfil pf) {
        String k = pf.id.toString();
        yml.set(k + ".monedas", pf.monedas);
        yml.set(k + ".carros", new ArrayList<>(pf.carros));
        yml.set(k + ".efectos", new ArrayList<>(pf.efectos));
        yml.set(k + ".pinturas", new ArrayList<>(pf.pinturas));
        yml.set(k + ".pintado", null);
        for (Map.Entry<String, String> e : pf.pintado.entrySet())
            if (!e.getValue().isEmpty()) yml.set(k + ".pintado." + e.getKey(), e.getValue());
        yml.set(k + ".carro", pf.carro);
        yml.set(k + ".efecto", pf.efecto);
        yml.set(k + ".partidos", pf.partidos);
        yml.set(k + ".victorias", pf.victorias);
        yml.set(k + ".goles", pf.goles);
    }

    public void guardarTodo() {
        for (Perfil pf : cache.values()) guardar(pf);
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            yml.save(archivo);
        } catch (IOException e) {
            plugin.getLogger().warning("No pude guardar jugadores.yml: " + e.getMessage());
        }
    }

    /** Top por victorias (carga a todos los del archivo, no solo a los conectados). */
    public List<Perfil> top(int n) {
        for (String k : yml.getKeys(false)) {
            try { de(UUID.fromString(k)); } catch (IllegalArgumentException ignored) { }
        }
        List<Perfil> all = new ArrayList<>(cache.values());
        all.sort((a, b) -> b.victorias - a.victorias);
        return all.subList(0, Math.min(n, all.size()));
    }
}
