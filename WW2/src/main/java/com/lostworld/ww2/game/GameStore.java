package com.lostworld.ww2.game;

import com.lostworld.ww2.Teams;
import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.ai.Pilot;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Los modos de juego en plugins/WW2/modos/NOMBRE.yml. */
public final class GameStore {
    private final WW2Plugin plugin;
    private final File dir;
    private final Map<String, GameDef> defs = new TreeMap<>();

    public GameStore(WW2Plugin plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "modos");
    }

    public GameDef get(String name) {
        return name == null ? null : defs.get(name.toLowerCase(Locale.ROOT));
    }

    public Map<String, GameDef> all() {
        return defs;
    }

    public GameDef create(String name, GameDef.Type type) throws IOException {
        GameDef d = new GameDef(name, type);
        defs.put(name, d);
        save(d);
        return d;
    }

    public void delete(String name) {
        defs.remove(name);
        File f = new File(dir, name + ".yml");
        if (f.exists() && !f.delete()) plugin.getLogger().warning("No se pudo borrar " + f);
    }

    // ------------------------------------------------------------------ leer

    public void loadAll() {
        defs.clear();
        if (!dir.exists() && !dir.mkdirs()) return;
        File[] files = dir.listFiles((d, n) -> n.endsWith(".yml"));
        if (files == null) return;
        for (File f : files) {
            try {
                GameDef d = load(f);
                if (d != null) defs.put(d.name, d);
            } catch (RuntimeException e) {
                plugin.getLogger().warning("No se pudo leer el modo " + f.getName() + ": " + e);
            }
        }
    }

    private GameDef load(File f) {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        String name = f.getName().substring(0, f.getName().length() - 4).toLowerCase(Locale.ROOT);
        GameDef.Type type = GameDef.Type.of(y.getString("tipo", ""));
        if (type == null) {
            plugin.getLogger().warning("Modo " + name + ": tipo invalido (defensa o cruceros).");
            return null;
        }
        GameDef d = new GameDef(name, type);
        d.display = y.getString("nombre", name);
        for (String t : Teams.NAMES) {
            d.teamNames.put(t, y.getString("equipos." + t + ".nombre", d.teamName(t)));
            String goal = y.getString("equipos." + t + ".objetivo");
            if (goal != null) d.goals.put(t, goal);
            for (Object o : y.getList("equipos." + t + ".spawns", List.of())) {
                Spot s = Spot.load(o);
                if (s != null) d.spawns.get(t).add(s);
            }
            ConfigurationSection kit = y.getConfigurationSection("equipos." + t + ".kit");
            if (kit != null) {
                ItemStack[] items = new ItemStack[41];
                for (String k : kit.getKeys(false)) {
                    try {
                        int slot = Integer.parseInt(k);
                        if (slot >= 0 && slot < items.length) items[slot] = kit.getItemStack(k);
                    } catch (NumberFormatException ignored) {
                    }
                }
                d.kits.put(t, items);
            }
            for (Object o : y.getList("equipos." + t + ".motores", List.of())) {
                Spot s = Spot.load(o);
                if (s != null) d.engines.get(t).add(new GameDef.Engine(s, o instanceof Map<?, ?> m && m.get("radio") != null ? Spot.num(m.get("radio")) : 2.5));
            }
        }
        d.minPlayers = y.getInt("jugadores-min", d.minPlayers);
        d.maxPlayers = y.getInt("jugadores-max", d.maxPlayers);
        d.lives = y.getInt("vidas", d.lives);
        d.respawnSeconds = y.getInt("reaparicion-segundos", d.respawnSeconds);
        d.timeLimit = y.getInt("tiempo-limite", d.timeLimit);
        d.registration = y.getInt("inscripcion-segundos", -1);
        d.warSet = y.getString("set-guerra");
        d.exit = Spot.load(y.get("salida"));

        d.shipA = Spot.load(y.get("barco.esquina1"));
        d.shipB = Spot.load(y.get("barco.esquina2"));
        d.shipHealth = y.getDouble("barco.vida", d.shipHealth);
        for (Object o : y.getList("enemigos.apariciones", List.of())) {
            Spot s = Spot.load(o);
            if (s != null) d.enemySpawns.add(s);
        }
        d.enemies.addAll(y.getStringList("enemigos.vehiculos"));
        d.autoWaves = y.getInt("enemigos.oleadas-auto", d.autoWaves);
        d.maxAlive = y.getInt("enemigos.max-vivos", d.maxAlive);
        d.rest = y.getInt("enemigos.descanso-segundos", d.rest);
        d.hpGrowth = y.getDouble("enemigos.vida-extra-por-oleada", d.hpGrowth);
        for (Map<?, ?> w : y.getMapList("oleadas")) {
            GameDef.Wave wave = new GameDef.Wave();
            if (w.get("descanso") != null) wave.rest = (int) Spot.num(w.get("descanso"));
            if (w.get("enemigos") instanceof List<?> list) {
                for (Object o : list) {
                    if (!(o instanceof Map<?, ?> g) || g.get("vehiculo") == null) continue;
                    wave.groups.add(new GameDef.Group(String.valueOf(g.get("vehiculo")).toLowerCase(Locale.ROOT),
                            Math.max(1, (int) Spot.num(g.get("cantidad") == null ? 1 : g.get("cantidad"))),
                            Pilot.Pattern.of(g.get("patron") == null ? null : String.valueOf(g.get("patron"))),
                            Pilot.Aim.of(g.get("objetivo") == null ? null : String.valueOf(g.get("objetivo"))),
                            Spot.num(g.get("vida"))));
                }
            }
            d.waves.add(wave);
        }
        GameDef.Decor dc = d.decor;
        dc.models.addAll(y.getStringList("decorado.modelos"));
        dc.count = y.getInt("decorado.cantidad", dc.count);
        dc.speed = y.getDouble("decorado.velocidad", dc.speed);
        dc.length = y.getDouble("decorado.largo", dc.length);
        dc.sideMin = y.getDouble("decorado.lado-min", dc.sideMin);
        dc.sideMax = y.getDouble("decorado.lado-max", dc.sideMax);
        dc.wake = y.getBoolean("decorado.estela", true);
        if (y.contains("decorado.rumbo")) dc.heading = (float) y.getDouble("decorado.rumbo");
        dc.waterY = y.getDouble("decorado.altura-agua", 62);
        d.engineHealth = y.getDouble("motores.vida", d.engineHealth);
        for (Map<?, ?> m : y.getMapList("colocados")) {
            Spot s = Spot.load(m);
            String team = m.get("equipo") == null ? null : Teams.normalize(String.valueOf(m.get("equipo")));
            if (s == null || team == null || m.get("vehiculo") == null) continue;
            d.placed.add(new GameDef.Placed(String.valueOf(m.get("vehiculo")).toLowerCase(Locale.ROOT), team, s,
                    m.get("reaparece") == null ? -1 : (int) Spot.num(m.get("reaparece"))));
        }
        d.botBase = y.getInt("bots.base", d.botBase);
        d.botPerPlayer = y.getDouble("bots.por-jugador", d.botPerPlayer);
        d.botMax = y.getInt("bots.max", d.botMax);
        d.botRespawn = y.getInt("bots.reaparicion-segundos", d.botRespawn);
        d.botLevel = y.getString("bots.dificultad", d.botLevel);
        d.botSide = y.getString("bots.bando", d.botSide);
        d.botPointDamage = y.getDouble("bots.dano-puntos", d.botPointDamage);
        d.effects = y.getDouble("efectos", d.effects);
        return d;
    }

    // ------------------------------------------------------------------ guardar

    public void save(GameDef d) throws IOException {
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("no se pudo crear " + dir);
        YamlConfiguration y = new YamlConfiguration();
        y.set("tipo", d.type.key());
        y.set("nombre", d.display);
        y.set("jugadores-min", d.minPlayers);
        y.set("jugadores-max", d.maxPlayers);
        y.set("vidas", d.lives);
        y.set("reaparicion-segundos", d.respawnSeconds);
        y.set("tiempo-limite", d.timeLimit);
        if (d.registration >= 0) y.set("inscripcion-segundos", d.registration);
        y.set("set-guerra", d.warSet);
        if (d.exit != null) y.set("salida", d.exit.save());
        for (String t : d.playerTeams()) {
            String base = "equipos." + t + ".";
            y.set(base + "nombre", d.teamName(t));
            if (d.goals.containsKey(t)) y.set(base + "objetivo", d.goals.get(t));
            List<Map<String, Object>> spawns = new ArrayList<>();
            for (Spot s : d.spawns.get(t)) spawns.add(s.save());
            y.set(base + "spawns", spawns);
            ItemStack[] kit = d.kits.get(t);
            if (kit != null) {
                for (int k = 0; k < kit.length; k++) if (kit[k] != null && !kit[k].getType().isAir()) y.set(base + "kit." + k, kit[k]);
            }
            if (d.versus()) {
                List<Map<String, Object>> list = new ArrayList<>();
                for (GameDef.Engine e : d.engines.get(t)) {
                    Map<String, Object> m = new LinkedHashMap<>(e.center().save());
                    m.put("radio", e.radius());
                    list.add(m);
                }
                y.set(base + "motores", list);
            }
        }
        if (d.type == GameDef.Type.HELICARRIERS) {
            y.set("motores.vida", d.engineHealth);
            List<Map<String, Object>> placed = new ArrayList<>();
            for (GameDef.Placed p : d.placed) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("vehiculo", p.vehicle());
                m.put("equipo", p.team());
                m.putAll(p.at().save());
                if (p.respawn() >= 0) m.put("reaparece", p.respawn());
                placed.add(m);
            }
            y.set("colocados", placed);
            List<Map<String, Object>> sp = new ArrayList<>();
            for (Spot s : d.enemySpawns) sp.add(s.save());
            y.set("enemigos.apariciones", sp);
            y.set("enemigos.vehiculos", d.enemies);
            y.set("bots.base", d.botBase);
            y.set("bots.por-jugador", d.botPerPlayer);
            y.set("bots.max", d.botMax);
            y.set("bots.reaparicion-segundos", d.botRespawn);
            y.set("bots.dificultad", d.botLevel);
            y.set("bots.bando", d.botSide);
            y.set("bots.dano-puntos", d.botPointDamage);
            y.set("efectos", d.effects);
        } else if (d.type == GameDef.Type.CRUCEROS) {
            y.set("motores.vida", d.engineHealth);
        } else {
            if (d.shipA != null) y.set("barco.esquina1", d.shipA.save());
            if (d.shipB != null) y.set("barco.esquina2", d.shipB.save());
            y.set("barco.vida", d.shipHealth);
            List<Map<String, Object>> sp = new ArrayList<>();
            for (Spot s : d.enemySpawns) sp.add(s.save());
            y.set("enemigos.apariciones", sp);
            y.set("enemigos.vehiculos", d.enemies);
            y.set("enemigos.oleadas-auto", d.autoWaves);
            y.set("enemigos.max-vivos", d.maxAlive);
            y.set("enemigos.descanso-segundos", d.rest);
            y.set("enemigos.vida-extra-por-oleada", d.hpGrowth);
            List<Map<String, Object>> waves = new ArrayList<>();
            for (GameDef.Wave w : d.waves) {
                Map<String, Object> m = new LinkedHashMap<>();
                List<Map<String, Object>> groups = new ArrayList<>();
                for (GameDef.Group g : w.groups) {
                    Map<String, Object> gm = new LinkedHashMap<>();
                    gm.put("vehiculo", g.vehicle());
                    gm.put("cantidad", g.count());
                    if (g.pattern() != null) gm.put("patron", g.pattern().key());
                    if (g.aim() != null) gm.put("objetivo", g.aim().key());
                    if (g.health() > 0) gm.put("vida", g.health());
                    groups.add(gm);
                }
                m.put("enemigos", groups);
                if (w.rest >= 0) m.put("descanso", w.rest);
                waves.add(m);
            }
            y.set("oleadas", waves);
            GameDef.Decor dc = d.decor;
            y.set("decorado.modelos", dc.models);
            y.set("decorado.cantidad", dc.count);
            y.set("decorado.velocidad", dc.speed);
            y.set("decorado.largo", dc.length);
            y.set("decorado.lado-min", dc.sideMin);
            y.set("decorado.lado-max", dc.sideMax);
            y.set("decorado.estela", dc.wake);
            if (dc.heading != null) y.set("decorado.rumbo", (double) dc.heading);
            y.set("decorado.altura-agua", dc.waterY);
        }
        y.save(new File(dir, d.name + ".yml"));
    }
}
