package com.lostworld.ww2.war;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.Teams;
import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.util.Msg;
import com.lostworld.ww2.vehicle.Kind;
import com.lostworld.ww2.vehicle.Vehicle;
import com.lostworld.ww2.vehicle.VehicleDef;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Sets de guerra (sets.yml): los vehiculos de un escenario. Cada equipo tiene sus lugares (cualquier
 * vehiculo); cada lugar puede tener un boton que lo trae de vuelta. Activo = estan puestos.
 */
public final class WarSets {
    /** vehicle = nombre del vehiculo; exact = va justo donde se construyo. */
    public record Slot(String vehicle, Location at, boolean exact) {}

    public record Button(String team, int index, Location block) {}

    public static final class WarSet {
        public final String name;
        public final Map<String, List<Slot>> slots = new LinkedHashMap<>();
        public final List<Button> buttons = new ArrayList<>();

        WarSet(String name) {
            this.name = name;
            for (String t : Teams.NAMES) slots.put(t, new ArrayList<>());
        }
    }

    private static final class Running {
        final Map<String, Vehicle> alive = new HashMap<>();     // "azul:0" -> vehiculo
        final Map<String, Long> goneAt = new HashMap<>();       // cuando se destruyo (ms)
        final List<BukkitTask> respawns = new ArrayList<>();
    }

    private final WW2Plugin plugin;
    private final File file;
    private final Map<String, WarSet> sets = new TreeMap<>();
    private final Map<String, Running> running = new HashMap<>();

    public WarSets(WW2Plugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "sets.yml");
        plugin.vehicles().onDestroyed(v -> gone(v.setName, v.team, v.slot, v));
    }

    public Map<String, WarSet> all() {
        return sets;
    }

    public WarSet get(String name) {
        return name == null ? null : sets.get(name.toLowerCase(Locale.ROOT));
    }

    public boolean running(String name) {
        return running.containsKey(name.toLowerCase(Locale.ROOT));
    }

    public WarSet create(String name) throws IOException {
        WarSet s = new WarSet(name.toLowerCase(Locale.ROOT));
        sets.put(s.name, s);
        save();
        return s;
    }

    public void delete(String name) throws IOException {
        stop(name);
        sets.remove(name.toLowerCase(Locale.ROOT));
        save();
    }

    // ------------------------------------------------------------------ archivo

    public void load() {
        sets.clear();
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = y.getConfigurationSection("sets");
        if (root == null) return;
        boolean old = false;
        for (String name : root.getKeys(false)) {
            WarSet s = new WarSet(name.toLowerCase(Locale.ROOT));
            Map<String, Integer> planesPerTeam = new HashMap<>();
            for (String team : Teams.NAMES) {
                for (Map<?, ?> m : root.getMapList(name + ".vehiculos." + team)) {
                    Location l = loc(m, name);
                    if (l != null) s.slots.get(team).add(new Slot(String.valueOf(m.get("vehiculo")), l, Boolean.TRUE.equals(m.get("origen"))));
                }
                // formato de la v0.2: aviones y torretas por separado
                for (Map<?, ?> m : root.getMapList(name + ".aviones." + team)) {
                    old = true;
                    Location l = loc(m, name);
                    if (l != null) s.slots.get(team).add(new Slot(String.valueOf(m.get("modelo")), l, false));
                }
                planesPerTeam.put(team, s.slots.get(team).size());
                for (Map<?, ?> m : root.getMapList(name + ".torretas." + team)) {
                    old = true;
                    Location l = loc(m, name);
                    if (l != null) s.slots.get(team).add(new Slot(oldTurret(String.valueOf(m.get("tipo"))), l, false));
                }
            }
            for (Map<?, ?> m : root.getMapList(name + ".botones")) {
                String team = Teams.normalize(String.valueOf(m.get("equipo")));
                Location l = loc(m, name);
                if (team == null || l == null) continue;
                int idx = (int) num(m.get("numero")) - 1;
                if ("torreta".equals(m.get("de"))) idx += planesPerTeam.getOrDefault(team, 0);
                s.buttons.add(new Button(team, idx, l));
            }
            sets.put(s.name, s);
        }
        if (old) {
            try {
                Files.copy(file.toPath(), new File(plugin.getDataFolder(), "sets-v02.yml").toPath(), StandardCopyOption.REPLACE_EXISTING);
                save();
                plugin.getLogger().info("sets.yml pasado al formato nuevo (copia del viejo en sets-v02.yml).");
            } catch (IOException e) {
                plugin.getLogger().warning("No se pudo guardar sets.yml: " + e.getMessage());
            }
        }
    }

    /** Las torretas viejas se pasaron con su nombre, o con "-torreta" si ya habia un avion con ese nombre. */
    private String oldTurret(String type) {
        VehicleDef d = plugin.defs().get(type);
        if (d != null && d.kind == Kind.TORRETA) return d.name;
        return type + "-torreta";
    }

    private Location loc(Map<?, ?> m, String set) {
        World w = Bukkit.getWorld(String.valueOf(m.get("mundo")));
        if (w == null) {
            plugin.getLogger().warning("Set " + set + ": el mundo " + m.get("mundo") + " no existe, se salta una entrada.");
            return null;
        }
        return new Location(w, num(m.get("x")), num(m.get("y")), num(m.get("z")), (float) num(m.get("yaw")), 0);
    }

    private static double num(Object o) {
        return o instanceof Number n ? n.doubleValue() : 0;
    }

    private static Map<String, Object> locMap(Location l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mundo", l.getWorld().getName());
        m.put("x", l.getX());
        m.put("y", l.getY());
        m.put("z", l.getZ());
        m.put("yaw", (double) l.getYaw());
        return m;
    }

    public void save() throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        for (WarSet s : sets.values()) {
            y.createSection("sets." + s.name);
            for (Map.Entry<String, List<Slot>> e : s.slots.entrySet()) {
                List<Map<String, Object>> list = new ArrayList<>();
                for (Slot sl : e.getValue()) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("vehiculo", sl.vehicle());
                    m.putAll(locMap(sl.at()));
                    if (sl.exact()) m.put("origen", true);
                    list.add(m);
                }
                y.set("sets." + s.name + ".vehiculos." + e.getKey(), list);
            }
            List<Map<String, Object>> buttons = new ArrayList<>();
            for (Button b : s.buttons) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("equipo", b.team());
                m.put("numero", b.index() + 1);
                m.putAll(locMap(b.block()));
                buttons.add(m);
            }
            y.set("sets." + s.name + ".botones", buttons);
        }
        y.save(file);
    }

    /** Cuantos lugares de ese tipo tiene el equipo. */
    public int count(WarSet s, String team, Kind kind) {
        int n = 0;
        for (Slot sl : s.slots.get(team)) {
            VehicleDef d = plugin.defs().get(sl.vehicle());
            if (d != null && d.kind == kind) n++;
        }
        return n;
    }

    public int maxPerTeam(Kind k) {
        Rules r = plugin.rules();
        return switch (k) {
            case AVION -> r.maxPerTeam;
            case HELICOPTERO -> r.heli.maxPerTeam();
            case TANQUE -> r.tank.maxPerTeam();
            case LANCHA -> r.boat.maxPerTeam();
            case BARCO -> r.ship.maxPerTeam();
            case TORRETA, DECORADO -> Integer.MAX_VALUE;
        };
    }

    /** Pone (o cambia) el boton de un lugar. Devuelve false si ese lugar no existe. */
    public boolean setButton(WarSet s, String team, int index, Block block) throws IOException {
        if (index < 0 || index >= s.slots.get(team).size()) return false;
        s.buttons.removeIf(b -> b.team().equals(team) && b.index() == index);
        s.buttons.removeIf(b -> same(b.block(), block));
        s.buttons.add(new Button(team, index, block.getLocation()));
        save();
        return true;
    }

    /** Al quitar un lugar, los botones de los lugares siguientes corren un numero. */
    public void slotRemoved(WarSet s, String team, int index) {
        List<Button> fixed = new ArrayList<>();
        for (Iterator<Button> it = s.buttons.iterator(); it.hasNext(); ) {
            Button b = it.next();
            if (!b.team().equals(team) || b.index() < index) continue;
            it.remove();
            if (b.index() > index) fixed.add(new Button(team, b.index() - 1, b.block()));
        }
        s.buttons.addAll(fixed);
    }

    private static boolean same(Location l, Block b) {
        return l.getWorld() == b.getWorld() && l.getBlockX() == b.getX() && l.getBlockY() == b.getY() && l.getBlockZ() == b.getZ();
    }

    // ------------------------------------------------------------------ en juego

    /** Activa el set. Devuelve cuantos vehiculos aparecieron (-1 = no existe). */
    public int start(String name) {
        WarSet s = get(name);
        if (s == null) return -1;
        stop(name);
        Running run = new Running();
        running.put(s.name, run);
        if (!plugin.rules().spawnOnStart) return 0;
        int n = 0;
        for (Map.Entry<String, List<Slot>> e : s.slots.entrySet()) {
            for (int i = 0; i < e.getValue().size(); i++) if (spawn(s, run, e.getKey(), i)) n++;
        }
        return n;
    }

    private static String key(String team, int i) {
        return team + ":" + i;
    }

    private boolean spawn(WarSet s, Running run, String team, int i) {
        List<Slot> slots = s.slots.get(team);
        if (i >= slots.size()) return false;
        Slot sl = slots.get(i);
        VehicleDef d = plugin.defs().get(sl.vehicle());
        if (d == null || d.missing() != null) {
            plugin.getLogger().warning("Set " + s.name + ": " + sl.vehicle() + (d == null ? " no existe" : ": " + d.missing()));
            return false;
        }
        Location at = sl.at();
        if (sl.exact() && d.anchored) {
            World w = Bukkit.getWorld(d.world);
            if (w != null) at = new Location(w, d.ax, d.ay, d.az, d.face, 0);
        }
        Vehicle v = plugin.vehicles().spawn(d, at, team, false, s.name, i, sl.exact() && d.anchored);
        if (v == null) return false;
        run.alive.put(key(team, i), v);
        run.goneAt.remove(key(team, i));
        return true;
    }

    public void stop(String name) {
        Running run = running.remove(name.toLowerCase(Locale.ROOT));
        if (run == null) return;
        for (BukkitTask t : run.respawns) t.cancel();
        for (Vehicle v : run.alive.values()) plugin.vehicles().remove(v);
    }

    public void stopAll() {
        for (String n : new ArrayList<>(running.keySet())) stop(n);
    }

    private String respawnMode(Kind k) {
        Rules r = plugin.rules();
        return switch (k) {
            case AVION -> r.planeRespawn;
            case HELICOPTERO -> r.heli.respawn();
            case TANQUE -> r.tank.respawn();
            case TORRETA -> r.turretRespawn;
            case LANCHA -> r.boat.respawn();
            case BARCO -> r.ship.respawn();
            case DECORADO -> "boton";
        };
    }

    private int respawnSeconds(Kind k) {
        Rules r = plugin.rules();
        return switch (k) {
            case AVION -> r.respawnSeconds;
            case HELICOPTERO -> r.heli.respawnSeconds();
            case TANQUE -> r.tank.respawnSeconds();
            case TORRETA -> r.turretRespawnSeconds;
            case LANCHA -> r.boat.respawnSeconds();
            case BARCO -> r.ship.respawnSeconds();
            case DECORADO -> 0;
        };
    }

    private void gone(String setName, String team, int slot, Vehicle vehicle) {
        if (setName == null) return;
        Running run = running.get(setName);
        WarSet s = sets.get(setName);
        if (run == null || s == null) return;
        String key = key(team, slot);
        if (run.alive.get(key) != vehicle) return;
        run.alive.remove(key);
        run.goneAt.put(key, System.currentTimeMillis());
        Kind k = vehicle.def.kind;
        if (respawnMode(k).equals("boton")) return;
        long delay = Math.max(1, respawnSeconds(k)) * 20L;
        run.respawns.add(Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (running.get(s.name) == run && !run.alive.containsKey(key)) spawn(s, run, team, slot);
        }, delay));
    }

    /** Clic en un bloque: si es el boton de un lugar vacio de un set activo, trae el vehiculo. */
    public boolean press(Player p, Block block) {
        for (Map.Entry<String, Running> e : running.entrySet()) {
            WarSet s = sets.get(e.getKey());
            if (s == null) continue;
            for (Button b : s.buttons) {
                if (!same(b.block(), block)) continue;
                pressed(p, s, e.getValue(), b);
                return true;
            }
        }
        return false;
    }

    private void pressed(Player p, WarSet s, Running run, Button b) {
        Rules r = plugin.rules();
        List<Slot> slots = s.slots.get(b.team());
        if (b.index() >= slots.size()) return;
        VehicleDef d = plugin.defs().get(slots.get(b.index()).vehicle());
        String what = d == null ? "vehiculo" : d.kind.label.toLowerCase(Locale.ROOT);
        if (d != null && respawnMode(d.kind).equals("auto")) {
            p.sendActionBar(Msg.mm("<gray>Este " + what + " vuelve solo (reaparicion automatica).</gray>"));
            return;
        }
        String team = plugin.teams().of(p);
        if (team != null ? !team.equals(b.team()) : !plugin.teams().noTeamCanBoard) {
            p.sendActionBar(Msg.mm("<red>Ese boton es del otro equipo.</red>"));
            return;
        }
        String key = key(b.team(), b.index());
        if (run.alive.containsKey(key)) {
            p.sendActionBar(Msg.mm("<yellow>Ese " + what + " todavia esta en juego.</yellow>"));
            return;
        }
        Long gone = run.goneAt.get(key);
        long wait = gone == null ? 0 : gone + r.buttonWaitSeconds * 1000L - System.currentTimeMillis();
        if (wait > 0) {
            p.sendActionBar(Msg.mm("<yellow>Espera " + (wait / 1000 + 1) + " s para traerlo.</yellow>"));
            return;
        }
        if (spawn(s, run, b.team(), b.index())) {
            p.sendActionBar(Msg.mm("<green>¡" + (d == null ? "Vehiculo" : d.kind.label) + " " + (b.index() + 1) + " listo!</green>"));
        } else {
            p.sendActionBar(Msg.mm("<red>No se pudo poner (revisa la consola).</red>"));
        }
    }
}
