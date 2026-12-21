package com.lostworld.practicelite.arena;

import com.lostworld.practicelite.kit.DeathDrops;
import com.lostworld.practicelite.match.MatchType;
import com.lostworld.practicelite.util.LocRef;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class Arena {

    public static final List<String> POINTS =
            List.of("duel1", "duel2", "party1", "party2", "center", "region1", "region2");

    /** Nombres alternativos que aceptan los comandos para las esquinas del cuboide. */
    public static String normalizePoint(String key) {
        String k = key.toLowerCase(Locale.ROOT);
        return switch (k) {
            case "corner1", "pos1", "esquina1" -> "region1";
            case "corner2", "pos2", "esquina2" -> "region2";
            default -> k;
        };
    }

    private final String name;
    private boolean enabled = true;
    private boolean busy = false;
    private final List<String> groups = new ArrayList<>(); // modalidades de la arena (vacio = arena general)
    private DeathDrops deathDrops = null; // null = usa la regla del modo (kit)

    private LocRef duel1, duel2, party1, party2, center, region1, region2;

    // ---- SkyWars: una arena marcada como mapa de SkyWars solo la usa ese modo ----
    private boolean skywars = false;
    private final List<LocRef> islands = new ArrayList<>();
    private final List<LocRef> chests = new ArrayList<>();
    private Double voidY = null;       // null = automatico (isla mas baja - skywars.void-depth)
    private long lastUsedAt = 0L;      // para rotar los mapas (en memoria)

    public Arena(String name) {
        this.name = name;
    }

    public String name() { return name; }
    public boolean enabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean busy() { return busy; }
    public void setBusy(boolean busy) {
        this.busy = busy;
        if (busy) lastUsedAt = System.currentTimeMillis();
    }
    public long lastUsedAt() { return lastUsedAt; }
    public void setLastUsedAt(long t) { this.lastUsedAt = t; }

    // ---------- SkyWars ----------

    public boolean isSkyWars() { return skywars; }
    public void setSkyWars(boolean skywars) { this.skywars = skywars; }
    /** Spawns de las islas (uno por jugador). */
    public List<LocRef> islands() { return islands; }
    /** Cofres del mapa (de islas y del centro). */
    public List<LocRef> chests() { return chests; }
    public Double voidYSetting() { return voidY; }
    public void setVoidY(Double voidY) { this.voidY = voidY; }

    public DeathDrops deathDrops() { return deathDrops; }
    public void setDeathDrops(DeathDrops d) { this.deathDrops = d; }

    // ---------- grupos / modalidades ----------

    public List<String> groups() { return Collections.unmodifiableList(groups); }

    public boolean isGeneral() { return groups.isEmpty(); }

    public boolean hasGroup(String group) {
        return group != null && groups.contains(group.toLowerCase(Locale.ROOT));
    }

    public boolean addGroup(String group) {
        String g = group.toLowerCase(Locale.ROOT);
        if (groups.contains(g)) return false;
        groups.add(g);
        return true;
    }

    public boolean removeGroup(String group) { return groups.remove(group.toLowerCase(Locale.ROOT)); }

    public void clearGroups() { groups.clear(); }

    // ---------- puntos ----------

    public boolean setPoint(String key, LocRef ref) {
        switch (normalizePoint(key)) {
            case "duel1" -> duel1 = ref;
            case "duel2" -> duel2 = ref;
            case "party1" -> party1 = ref;
            case "party2" -> party2 = ref;
            case "center" -> center = ref;
            case "region1" -> region1 = ref;
            case "region2" -> region2 = ref;
            default -> { return false; }
        }
        return true;
    }

    public LocRef getPoint(String key) {
        return switch (normalizePoint(key)) {
            case "duel1" -> duel1;
            case "duel2" -> duel2;
            case "party1" -> party1;
            case "party2" -> party2;
            case "center" -> center;
            case "region1" -> region1;
            case "region2" -> region2;
            default -> null;
        };
    }

    // ---------- spawns ----------

    public Location duelA() { return resolve(duel1); }
    public Location duelB() { return resolve(duel2); }
    public Location partyA() { return resolve(party1 != null ? party1 : duel1); }
    public Location partyB() { return resolve(party2 != null ? party2 : duel2); }

    public Location centerLocation() { return resolve(centerRef()); }

    public World world() {
        LocRef c = centerRef();
        return c == null ? null : Bukkit.getWorld(c.world());
    }

    private static Location resolve(LocRef r) {
        return r == null ? null : r.toLocation();
    }

    /** Centro explicito, o el punto medio entre los dos spawns de duelo. */
    private LocRef centerRef() {
        if (center != null) return center;
        if (duel1 != null && duel2 != null && duel1.world().equals(duel2.world())) {
            return new LocRef(duel1.world(), (duel1.x() + duel2.x()) / 2, (duel1.y() + duel2.y()) / 2,
                    (duel1.z() + duel2.z()) / 2, 0f, 0f);
        }
        return duel1 != null ? duel1 : duel2;
    }

    /** Tiene definidos los puntos que necesita ese modo (sin mirar si el mundo esta cargado). */
    public boolean hasPoints(MatchType type) {
        // un mapa de SkyWars no se usa para los otros modos, ni al reves
        if (skywars != (type.positions() == MatchType.Positions.ISLANDS)) return false;
        return switch (type.positions()) {
            case DUEL -> duel1 != null && duel2 != null;
            case PARTY -> (party1 != null && party2 != null) || (duel1 != null && duel2 != null);
            case CENTER -> centerRef() != null;
            case ISLANDS -> center != null && islands.size() >= 2 && hasRegion();
        };
    }

    /**
     * Revisa que los spawns de ese modo esten en el mundo de la arena (no en el lobby ni en otro mundo)
     * y, si hay cuboide, dentro de el. Devuelve null si todo esta bien o el motivo del problema.
     */
    public String spawnProblem(MatchType type, String lobbyWorld) {
        LocRef c = centerRef();
        if (c == null) return null; // eso ya lo reporta hasPoints
        String world = hasRegion() ? region1.world() : c.world();
        List<String[]> check = new ArrayList<>();
        switch (type.positions()) {
            case DUEL -> {
                check.add(new String[]{"duel1"});
                check.add(new String[]{"duel2"});
            }
            case PARTY -> {
                check.add(new String[]{party1 != null ? "party1" : "duel1"});
                check.add(new String[]{party2 != null ? "party2" : "duel2"});
            }
            case CENTER -> check.add(new String[]{"center"});
            case ISLANDS -> { }
        }
        List<LocRef> refs = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (String[] k : check) {
            LocRef r = k[0].equals("center") ? c : getPoint(k[0]);
            if (r != null) {
                refs.add(r);
                labels.add(k[0]);
            }
        }
        if (type.positions() == MatchType.Positions.ISLANDS) {
            for (int i = 0; i < islands.size(); i++) {
                refs.add(islands.get(i));
                labels.add("isla " + (i + 1));
            }
        }
        for (int i = 0; i < refs.size(); i++) {
            LocRef r = refs.get(i);
            String label = labels.get(i);
            if (lobbyWorld != null && r.world().equalsIgnoreCase(lobbyWorld)) {
                return "el punto " + label + " de '" + name + "' esta en el mundo del lobby (" + r.world() + "): vuelve a ponerlo dentro de la arena";
            }
            if (!r.world().equals(world)) {
                return "el punto " + label + " de '" + name + "' esta en el mundo " + r.world() + " y la arena en " + world;
            }
            if (Bukkit.getWorld(r.world()) == null) {
                return "el mundo " + r.world() + " del punto " + label + " de '" + name + "' no esta cargado";
            }
            if (hasRegion() && !inRegion(r.world(), bx(r.x()), bx(r.y()), bx(r.z()))) {
                return "el punto " + label + " de '" + name + "' esta fuera de las esquinas (corner1/corner2) de la arena";
            }
        }
        return null;
    }

    /** Puntos definidos, mundo cargado y (si se exige) las dos esquinas del cuboide. */
    public boolean supports(MatchType type, boolean requireRegion) {
        return hasPoints(type) && centerLocation() != null && (!requireRegion || hasRegion());
    }

    // ---------- cuboide (dos esquinas) ----------

    public boolean hasRegion() {
        return region1 != null && region2 != null && region1.world().equals(region2.world());
    }

    /**
     * true si las esquinas tienen alturas distintas (cuboide 3D). Las regiones antiguas se marcaron
     * parado en el suelo (misma altura): esas se tratan como 2D (sin limite de altura).
     */
    public boolean is3D() {
        return hasRegion() && Math.abs(bx(region1.y()) - bx(region2.y())) >= 2;
    }

    private static int bx(double v) { return (int) Math.floor(v); }

    public int minX() { return Math.min(bx(region1.x()), bx(region2.x())); }
    public int maxX() { return Math.max(bx(region1.x()), bx(region2.x())); }
    public int minY() { return Math.min(bx(region1.y()), bx(region2.y())); }
    public int maxY() { return Math.max(bx(region1.y()), bx(region2.y())); }
    public int minZ() { return Math.min(bx(region1.z()), bx(region2.z())); }
    public int maxZ() { return Math.max(bx(region1.z()), bx(region2.z())); }

    public String regionWorld() { return hasRegion() ? region1.world() : null; }

    /** Ubicacion (de un jugador) dentro del cuboide. En regiones 2D se ignora la altura. */
    public boolean inRegion(Location l) {
        if (!hasRegion() || l == null || l.getWorld() == null) return false;
        return inRegion(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ());
    }

    public boolean inRegion(Block b) {
        if (!hasRegion() || b == null) return false;
        return inRegion(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
    }

    private boolean inRegion(String world, int x, int y, int z) {
        if (!world.equals(region1.world())) return false;
        if (x < minX() || x > maxX() || z < minZ() || z > maxZ()) return false;
        return !is3D() || (y >= minY() && y <= maxY());
    }

    /** Debajo del piso del cuboide (solo regiones 3D). */
    public boolean belowRegion(Location l) {
        return is3D() && l.getBlockY() < minY();
    }

    /** Fuera de los lados del cuboide o debajo del piso (no cuenta salir por arriba). */
    public boolean outOfBounds(Location l) {
        if (!hasRegion() || l.getWorld() == null || !l.getWorld().getName().equals(region1.world())) return hasRegion();
        int x = l.getBlockX();
        int z = l.getBlockZ();
        return x < minX() || x > maxX() || z < minZ() || z > maxZ() || belowRegion(l);
    }

    /**
     * Bloque del borde del cuboide: las paredes (x/z extremos) y, si es 3D, el piso y el techo.
     * thickness = cuantas capas cuentan como borde.
     */
    public boolean isBorder(Block b, int thickness) {
        if (!hasRegion()) return false;
        int t = Math.max(1, thickness);
        int x = b.getX();
        int y = b.getY();
        int z = b.getZ();
        if (x <= minX() + t - 1 || x >= maxX() - t + 1 || z <= minZ() + t - 1 || z >= maxZ() - t + 1) return true;
        return is3D() && (y <= minY() + t - 1 || y >= maxY() - t + 1);
    }

    /** Dentro de la region si existe; si no, dentro de un radio horizontal alrededor del centro. */
    public boolean contains(Location l, double fallbackRadius) {
        if (l == null || l.getWorld() == null) return false;
        if (hasRegion()) return inRegion(l);
        LocRef c = centerRef();
        if (c == null || !l.getWorld().getName().equals(c.world())) return false;
        double dx = l.getX() - c.x();
        double dz = l.getZ() - c.z();
        return dx * dx + dz * dz <= fallbackRadius * fallbackRadius;
    }

    /** Para limpiar entidades: el cuboide con un margen (los items y flechas pueden caer justo afuera). */
    public boolean containsLoose(Location l, double fallbackRadius) {
        if (l == null || l.getWorld() == null) return false;
        if (!hasRegion()) return contains(l, fallbackRadius);
        if (!l.getWorld().getName().equals(region1.world())) return false;
        double m = 3.0;
        return l.getX() >= minX() - m && l.getX() <= maxX() + 1 + m && l.getZ() >= minZ() - m && l.getZ() <= maxZ() + 1 + m;
    }

    // ---------- guardado ----------

    public void save(ConfigurationSection s) {
        s.set("enabled", enabled);
        s.set("groups", new ArrayList<>(groups));
        s.set("death-drops", deathDrops == null ? "DEFAULT" : deathDrops.name());
        for (String key : POINTS) {
            LocRef r = getPoint(key);
            if (r != null) r.save(s.createSection(key));
        }
        if (skywars) {
            ConfigurationSection sw = s.createSection("skywars");
            sw.set("enabled", true);
            if (voidY != null) sw.set("void-y", voidY);
            saveList(sw.createSection("islands"), islands);
            saveList(sw.createSection("chests"), chests);
        }
    }

    private static void saveList(ConfigurationSection s, List<LocRef> list) {
        for (int i = 0; i < list.size(); i++) list.get(i).save(s.createSection(String.valueOf(i)));
    }

    private static void loadList(ConfigurationSection s, List<LocRef> into) {
        into.clear();
        if (s == null) return;
        List<String> keys = new ArrayList<>(s.getKeys(false));
        keys.sort((a, b) -> {
            try {
                return Integer.compare(Integer.parseInt(a), Integer.parseInt(b));
            } catch (NumberFormatException ex) {
                return a.compareTo(b);
            }
        });
        for (String k : keys) {
            LocRef r = LocRef.load(s.getConfigurationSection(k));
            if (r != null) into.add(r);
        }
    }

    public static Arena load(String name, ConfigurationSection s) {
        Arena a = new Arena(name);
        a.enabled = s.getBoolean("enabled", true);
        a.deathDrops = DeathDrops.parse(s.getString("death-drops", "DEFAULT"));
        for (String g : s.getStringList("groups")) {
            if (g != null && !g.isBlank()) a.addGroup(g.trim());
        }
        for (String key : POINTS) {
            a.setPoint(key, LocRef.load(s.getConfigurationSection(key)));
        }
        ConfigurationSection sw = s.getConfigurationSection("skywars");
        if (sw != null && sw.getBoolean("enabled", true)) {
            a.skywars = true;
            a.voidY = sw.contains("void-y") ? sw.getDouble("void-y") : null;
            loadList(sw.getConfigurationSection("islands"), a.islands);
            loadList(sw.getConfigurationSection("chests"), a.chests);
        }
        return a;
    }
}
