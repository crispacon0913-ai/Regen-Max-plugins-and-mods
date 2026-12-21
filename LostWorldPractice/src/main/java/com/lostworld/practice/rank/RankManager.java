package com.lostworld.practice.rank;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.SafeFiles;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sistema de rangos y permisos propio (reemplaza a LuckPerms).
 * <ul>
 *   <li>rangos.yml: definicion de rangos (peso, prefijo, color, herencia, permisos).</li>
 *   <li>rangos-jugadores.yml: rangos de cada jugador (con fecha de vencimiento opcional) y permisos sueltos.</li>
 * </ul>
 * Un jugador puede tener varios rangos a la vez (ej: VIP comprado + Helper): recibe los permisos de todos y se
 * muestra el de mayor peso. Siempre tiene ademas el rango por defecto.
 */
public class RankManager implements Listener {

    /** Datos de un jugador. grants: rango -> vence (ms epoch, 0 = permanente). */
    public static class PlayerRanks {
        String name;
        final Map<String, Long> grants = new LinkedHashMap<>();
        final List<String> permissions = new ArrayList<>();

        public String name() { return name; }
        public Map<String, Long> grants() { return grants; }
        public List<String> permissions() { return permissions; }
    }

    private final PracticePlugin plugin;
    private final File ranksFile;
    private final File playersFile;
    private final Map<String, Rank> ranks = new LinkedHashMap<>();
    private final Map<UUID, PlayerRanks> players = new ConcurrentHashMap<>();
    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();
    private final Map<UUID, Rank> primaryCache = new ConcurrentHashMap<>();
    private boolean enabled = true;
    private Runnable onChange = () -> {};

    public RankManager(PracticePlugin plugin) {
        this.plugin = plugin;
        this.ranksFile = new File(plugin.getDataFolder(), "rangos.yml");
        this.playersFile = new File(plugin.getDataFolder(), "rangos-jugadores.yml");
    }

    public boolean enabled() { return enabled; }

    /** Se llama cuando cambia el rango de alguien (para refrescar tab, nametags...). */
    public void onChange(Runnable r) { this.onChange = r == null ? () -> {} : r; }

    // ------------------------------------------------------------------ carga / guardado

    public void load() {
        if (!ranksFile.exists()) plugin.saveResource("rangos.yml", false);
        YamlConfiguration rc = SafeFiles.load(plugin, ranksFile);
        enabled = rc.getBoolean("activo", true);
        ranks.clear();
        ConfigurationSection sec = rc.getConfigurationSection("rangos");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection s = sec.getConfigurationSection(key);
                if (s == null) continue;
                Rank r = new Rank(key);
                r.display = s.getString("nombre", key);
                r.weight = s.getInt("peso", 0);
                r.prefix = s.getString("prefijo", "");
                r.suffix = s.getString("sufijo", "");
                r.nameColor = s.getString("color-nombre", "white");
                r.chatColor = s.getString("color-chat", "");
                r.isDefault = s.getBoolean("por-defecto", false);
                for (String h : s.getStringList("hereda")) r.inherits.add(h.toLowerCase(Locale.ROOT));
                r.permissions.addAll(s.getStringList("permisos"));
                ranks.put(r.id, r);
            }
        }
        if (defaultRank() == null) {
            Rank d = ranks.computeIfAbsent("default", Rank::new);
            d.isDefault = true;
            d.nameColor = "gray";
        }

        players.clear();
        YamlConfiguration pc = SafeFiles.load(plugin, playersFile);
        ConfigurationSection ps = pc.getConfigurationSection("jugadores");
        if (ps != null) {
            for (String key : ps.getKeys(false)) {
                UUID id;
                try {
                    id = UUID.fromString(key);
                } catch (IllegalArgumentException ex) {
                    continue;
                }
                ConfigurationSection s = ps.getConfigurationSection(key);
                if (s == null) continue;
                PlayerRanks pr = new PlayerRanks();
                pr.name = s.getString("nombre");
                ConfigurationSection g = s.getConfigurationSection("rangos");
                if (g != null) for (String r : g.getKeys(false)) pr.grants.put(r.toLowerCase(Locale.ROOT), g.getLong(r, 0L));
                pr.permissions.addAll(s.getStringList("permisos"));
                players.put(id, pr);
            }
        }
        primaryCache.clear();
    }

    public void saveRanks() {
        YamlConfiguration rc = SafeFiles.load(plugin, ranksFile); // conserva comentarios y otras claves
        rc.set("rangos", null);
        for (Rank r : sortedRanks()) {
            String b = "rangos." + r.id + ".";
            rc.set(b + "nombre", r.display);
            rc.set(b + "peso", r.weight);
            rc.set(b + "prefijo", r.prefix);
            rc.set(b + "sufijo", r.suffix);
            rc.set(b + "color-nombre", r.nameColor);
            if (r.chatColor != null && !r.chatColor.isEmpty()) rc.set(b + "color-chat", r.chatColor);
            if (r.isDefault) rc.set(b + "por-defecto", true);
            if (!r.inherits.isEmpty()) rc.set(b + "hereda", new ArrayList<>(r.inherits));
            rc.set(b + "permisos", new ArrayList<>(r.permissions));
        }
        SafeFiles.writeAsync(plugin, ranksFile, rc.saveToString());
    }

    public void savePlayers() {
        SafeFiles.writeAsync(plugin, playersFile, playersYaml());
    }

    public void savePlayersNow() {
        SafeFiles.write(plugin, playersFile, playersYaml());
    }

    private String playersYaml() {
        YamlConfiguration pc = new YamlConfiguration();
        pc.options().setHeader(List.of("Rangos de cada jugador. vence: 0 = permanente, si no fecha en milisegundos.",
                "Mejor no lo edites a mano con el servidor prendido: usa /rango."));
        for (Map.Entry<UUID, PlayerRanks> e : players.entrySet()) {
            PlayerRanks pr = e.getValue();
            if (pr.grants.isEmpty() && pr.permissions.isEmpty()) continue;
            String b = "jugadores." + e.getKey() + ".";
            pc.set(b + "nombre", pr.name);
            for (Map.Entry<String, Long> g : pr.grants.entrySet()) pc.set(b + "rangos." + g.getKey(), g.getValue());
            if (!pr.permissions.isEmpty()) pc.set(b + "permisos", new ArrayList<>(pr.permissions));
        }
        return pc.saveToString();
    }

    // ------------------------------------------------------------------ consultas

    public Rank rank(String id) { return id == null ? null : ranks.get(id.toLowerCase(Locale.ROOT)); }

    public java.util.Collection<Rank> ranks() { return ranks.values(); }

    public List<Rank> sortedRanks() {
        List<Rank> l = new ArrayList<>(ranks.values());
        l.sort(Comparator.comparingInt(Rank::weight).reversed().thenComparing(Rank::id));
        return l;
    }

    public Rank defaultRank() {
        for (Rank r : ranks.values()) if (r.isDefault) return r;
        return ranks.get("default");
    }

    public PlayerRanks data(UUID id) { return players.get(id); }

    public PlayerRanks dataOrCreate(UUID id, String name) {
        PlayerRanks pr = players.computeIfAbsent(id, k -> new PlayerRanks());
        if (name != null) pr.name = name;
        return pr;
    }

    public Map<UUID, PlayerRanks> allPlayers() { return players; }

    /** Rangos vigentes del jugador (sin el default), del mas alto al mas bajo. */
    public List<Rank> activeRanks(UUID id) {
        List<Rank> out = new ArrayList<>();
        PlayerRanks pr = players.get(id);
        if (pr != null) {
            long now = System.currentTimeMillis();
            for (Map.Entry<String, Long> g : pr.grants.entrySet()) {
                if (g.getValue() != 0L && g.getValue() <= now) continue;
                Rank r = ranks.get(g.getKey());
                if (r != null) out.add(r);
            }
        }
        out.sort(Comparator.comparingInt(Rank::weight).reversed());
        return out;
    }

    /** El rango que se muestra (el de mayor peso, o el default). Nunca null. */
    public Rank primary(UUID id) {
        Rank c = primaryCache.get(id);
        if (c != null) return c;
        List<Rank> act = activeRanks(id);
        Rank d = defaultRank();
        Rank best = act.isEmpty() ? d : act.get(0);
        if (d != null && best.weight < d.weight) best = d;
        primaryCache.put(id, best);
        return best;
    }

    // ------------------------------------------------------------------ cambios

    /** Da un rango. durationMs <= 0 = permanente. Si ya lo tenia temporal, se SUMA el tiempo. */
    public long grant(UUID id, String name, Rank rank, long durationMs) {
        PlayerRanks pr = dataOrCreate(id, name);
        long now = System.currentTimeMillis();
        long expires;
        if (durationMs <= 0) {
            expires = 0L;
        } else {
            Long prev = pr.grants.get(rank.id);
            if (prev != null && prev == 0L) expires = 0L; // ya era permanente
            else expires = Math.max(now, prev == null ? now : prev) + durationMs;
        }
        pr.grants.put(rank.id, expires);
        changed(id);
        return expires;
    }

    public boolean revoke(UUID id, Rank rank) {
        PlayerRanks pr = players.get(id);
        if (pr == null || pr.grants.remove(rank.id) == null) return false;
        changed(id);
        return true;
    }

    /** Deja al jugador solo con ese rango (permanente). */
    public void set(UUID id, String name, Rank rank) {
        PlayerRanks pr = dataOrCreate(id, name);
        pr.grants.clear();
        if (!rank.isDefault) pr.grants.put(rank.id, 0L);
        changed(id);
    }

    public void addPlayerPermission(UUID id, String name, String perm) {
        PlayerRanks pr = dataOrCreate(id, name);
        pr.permissions.remove(perm);
        pr.permissions.add(perm);
        changed(id);
    }

    public boolean removePlayerPermission(UUID id, String perm) {
        PlayerRanks pr = players.get(id);
        if (pr == null || !pr.permissions.remove(perm)) return false;
        changed(id);
        return true;
    }

    public Rank createRank(String id, int weight) {
        Rank r = new Rank(id);
        r.weight = weight;
        ranks.put(r.id, r);
        saveRanks();
        return r;
    }

    public void deleteRank(Rank r) {
        ranks.remove(r.id);
        for (Rank o : ranks.values()) o.inherits.remove(r.id);
        for (PlayerRanks pr : players.values()) pr.grants.remove(r.id);
        saveRanks();
        savePlayers();
        refreshAll();
    }

    /** Despues de editar un rango (prefijo, permisos...). */
    public void rankEdited() {
        saveRanks();
        refreshAll();
    }

    private void changed(UUID id) {
        primaryCache.remove(id);
        savePlayers();
        Player p = Bukkit.getPlayer(id);
        if (p != null) apply(p);
        onChange.run();
    }

    public void refreshAll() {
        primaryCache.clear();
        for (Player p : Bukkit.getOnlinePlayers()) apply(p);
        onChange.run();
    }

    // ------------------------------------------------------------------ permisos

    /** Permisos efectivos (nodo -> valor) ya con herencia y comodines expandidos. */
    public Map<String, Boolean> effectivePermissions(UUID id) {
        Map<String, Boolean> raw = new LinkedHashMap<>();
        List<Rank> chain = new ArrayList<>();
        Rank d = defaultRank();
        if (d != null) chain.add(d);
        List<Rank> act = activeRanks(id);
        java.util.Collections.reverse(act); // de menor a mayor peso: el mayor pisa al menor
        chain.addAll(act);
        Set<String> visited = new HashSet<>();
        for (Rank r : chain) collect(r, raw, visited);
        PlayerRanks pr = players.get(id);
        if (pr != null) for (String perm : pr.permissions) put(raw, perm);
        return expand(raw);
    }

    private void collect(Rank r, Map<String, Boolean> out, Set<String> visited) {
        if (r == null || !visited.add(r.id)) return;
        for (String h : r.inherits) collect(ranks.get(h), out, visited); // primero los padres, el hijo los pisa
        for (String perm : r.permissions) put(out, perm);
    }

    private static void put(Map<String, Boolean> out, String perm) {
        if (perm == null || perm.isBlank()) return;
        perm = perm.trim().toLowerCase(Locale.ROOT);
        boolean value = !perm.startsWith("-");
        if (!value) perm = perm.substring(1);
        out.remove(perm); // que el orden refleje quien lo puso al final
        out.put(perm, value);
    }

    /** "*" y "algo.*" se expanden a los permisos registrados por los plugins y por Minecraft. */
    private Map<String, Boolean> expand(Map<String, Boolean> raw) {
        boolean hasWildcard = false;
        for (String k : raw.keySet()) if (k.equals("*") || k.endsWith(".*")) { hasWildcard = true; break; }
        if (!hasWildcard) return raw;
        Map<String, Boolean> out = new LinkedHashMap<>();
        Set<Permission> registered = Bukkit.getPluginManager().getPermissions();
        for (Map.Entry<String, Boolean> e : raw.entrySet()) {
            String k = e.getKey();
            if (k.equals("*") || k.endsWith(".*")) {
                String base = k.equals("*") ? "" : k.substring(0, k.length() - 1); // "practice."
                for (Permission p : registered) {
                    String n = p.getName().toLowerCase(Locale.ROOT);
                    if (base.isEmpty() || n.startsWith(base)) out.put(n, e.getValue());
                }
            }
            out.put(k, e.getValue()); // el nodo literal tambien (algunos plugins registran "x.*")
        }
        // los nodos exactos pisan a los comodines
        for (Map.Entry<String, Boolean> e : raw.entrySet()) {
            String k = e.getKey();
            if (!k.equals("*") && !k.endsWith(".*")) out.put(k, e.getValue());
        }
        return out;
    }

    public void apply(Player p) {
        primaryCache.remove(p.getUniqueId());
        if (!enabled) return;
        PermissionAttachment old = attachments.remove(p.getUniqueId());
        if (old != null) {
            try {
                p.removeAttachment(old);
            } catch (IllegalArgumentException ignored) {
            }
        }
        PermissionAttachment att = p.addAttachment(plugin);
        for (Map.Entry<String, Boolean> e : effectivePermissions(p.getUniqueId()).entrySet()) {
            att.setPermission(e.getKey(), e.getValue());
        }
        attachments.put(p.getUniqueId(), att);
        p.updateCommands(); // para que el autocompletado muestre los comandos nuevos
    }

    // ------------------------------------------------------------------ eventos

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        // LOWEST: los permisos quedan puestos antes de que los demas listeners del join los miren
        PlayerRanks pr = players.get(e.getPlayer().getUniqueId());
        if (pr != null && !e.getPlayer().getName().equals(pr.name)) {
            pr.name = e.getPlayer().getName();
            savePlayers();
        }
        apply(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        attachments.remove(e.getPlayer().getUniqueId());
        primaryCache.remove(e.getPlayer().getUniqueId());
    }

    /** Cada 30 s: quita rangos vencidos de los jugadores conectados y les avisa. */
    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::expireTick, 20L * 30, 20L * 30);
    }

    private void expireTick() {
        long now = System.currentTimeMillis();
        boolean any = false;
        for (Map.Entry<UUID, PlayerRanks> e : players.entrySet()) {
            var it = e.getValue().grants.entrySet().iterator();
            boolean changedThis = false;
            while (it.hasNext()) {
                Map.Entry<String, Long> g = it.next();
                if (g.getValue() != 0L && g.getValue() <= now) {
                    it.remove();
                    changedThis = true;
                    Player p = Bukkit.getPlayer(e.getKey());
                    Rank r = ranks.get(g.getKey());
                    if (p != null) Text.info(p, "Tu rango " + (r == null ? g.getKey() : r.display) + " <gray>vencio.");
                }
            }
            if (changedThis) {
                any = true;
                primaryCache.remove(e.getKey());
                Player p = Bukkit.getPlayer(e.getKey());
                if (p != null) apply(p);
            }
        }
        if (any) {
            savePlayers();
            onChange.run();
        }
    }

    public void shutdown() {
        savePlayersNow();
        for (Map.Entry<UUID, PermissionAttachment> e : attachments.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) {
                try {
                    p.removeAttachment(e.getValue());
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        attachments.clear();
    }

    // ------------------------------------------------------------------ utilidades

    /** "30d", "12h", "1w2d", "45m", "perm" -> milisegundos (0 = permanente, -1 = invalido). */
    public static long parseDuration(String s) {
        if (s == null) return -1;
        s = s.trim().toLowerCase(Locale.ROOT);
        if (s.equals("perm") || s.equals("permanente") || s.equals("siempre") || s.equals("0")) return 0;
        long total = 0;
        long num = 0;
        boolean digits = false;
        for (char c : s.toCharArray()) {
            if (Character.isDigit(c)) {
                num = num * 10 + (c - '0');
                digits = true;
                continue;
            }
            if (!digits) return -1;
            long mult = switch (c) {
                case 's' -> 1000L;
                case 'm' -> 60_000L;
                case 'h' -> 3_600_000L;
                case 'd' -> 86_400_000L;
                case 'w' -> 7 * 86_400_000L;
                case 'y' -> 365 * 86_400_000L;
                default -> -1L;
            };
            if (mult < 0) return -1;
            total += num * mult;
            num = 0;
            digits = false;
        }
        if (digits) total += num * 86_400_000L; // "30" = 30 dias
        return total <= 0 ? -1 : total;
    }

    /** Tiempo restante legible: "29d 4h", "3h 10m", "permanente". */
    public static String remaining(long expires) {
        if (expires == 0L) return "permanente";
        long ms = expires - System.currentTimeMillis();
        if (ms <= 0) return "vencido";
        long m = ms / 60_000L;
        long d = m / 1440;
        long h = (m % 1440) / 60;
        long mm = m % 60;
        if (d > 0) return d + "d " + h + "h";
        if (h > 0) return h + "h " + mm + "m";
        return Math.max(1, mm) + "m";
    }
}
