package com.lostworld.practice.progress;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.ffa.FfaMode;
import com.lostworld.practice.match.Match;
import com.lostworld.practice.match.MatchType;
import com.lostworld.practice.trim.TrimManager;
import com.lostworld.practice.util.SafeFiles;
import com.lostworld.practice.util.Text;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Almas (moneda), misiones que desbloquean los patrones de trim, y la tienda de efectos de kill
 * y estelas de flechas. Configuracion: retos.yml. Datos de cada jugador: progreso.yml.
 */
public class ProgressManager {

    public enum State { FREE, UNLOCKED, RANK, ACTIVE, LOCKED }

    private final PracticePlugin plugin;
    private final File configFile;
    private final File dataFile;
    private YamlConfiguration cfg = new YamlConfiguration();
    private final Map<String, Mission> missions = new LinkedHashMap<>();
    private final Map<String, Cosmetic> kills = new LinkedHashMap<>();
    private final Map<String, Cosmetic> trails = new LinkedHashMap<>();
    private final Map<String, Cosmetic> deaths = new LinkedHashMap<>();
    private final Effects effects;
    private final Map<UUID, PlayerProgress> data = new ConcurrentHashMap<>();
    private final Map<String, Long> lastFfaReward = new HashMap<>();
    private volatile boolean dirty = false;

    public ProgressManager(PracticePlugin plugin) {
        this.plugin = plugin;
        this.configFile = new File(plugin.getDataFolder(), "retos.yml");
        this.dataFile = new File(plugin.getDataFolder(), "progreso.yml");
        this.effects = new Effects(plugin);
    }

    // =====================================================================
    //  Carga
    // =====================================================================

    public void loadConfig() {
        if (!configFile.exists()) plugin.saveResource("retos.yml", false);
        cfg = SafeFiles.load(plugin, configFile);
        try (var in = plugin.getResource("retos.yml")) {
            if (in != null) cfg.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
        } catch (Exception ignored) {
        }
        missions.clear();
        ConfigurationSection ms = cfg.getConfigurationSection("misiones");
        for (String pattern : TrimManager.PATTERNS) {
            ConfigurationSection s = ms == null ? null : ms.getConfigurationSection(pattern);
            Rarity r = Rarity.parse(s == null ? "comun" : s.getString("rareza"));
            int price = s == null ? 0 : Math.max(0, s.getInt("precio", 0));
            Map<String, Integer> req = new LinkedHashMap<>();
            ConfigurationSection rs = s == null ? null : s.getConfigurationSection("requisitos");
            if (rs != null) {
                for (String k : rs.getKeys(false)) {
                    String key = k.toLowerCase(Locale.ROOT);
                    if (!Mission.CUMULATIVE.contains(key) && !Mission.LIVE.contains(key)) {
                        plugin.getLogger().warning("retos.yml: requisito desconocido '" + k + "' en la mision " + pattern);
                        continue;
                    }
                    req.put(key, Math.max(1, rs.getInt(k)));
                }
            }
            String text = s == null ? null : s.getString("texto");
            if (text == null) text = req.isEmpty() ? "Gratis" : describe(req);
            missions.put(pattern, new Mission(pattern, r, price, req, text));
        }
        dyes.clear();
        ConfigurationSection ts = cfg.getConfigurationSection("tintes");
        if (ts != null) for (String k : ts.getKeys(false)) dyes.put(k.toLowerCase(Locale.ROOT), Math.max(0, ts.getInt(k)));
        kills.clear();
        trails.clear();
        deaths.clear();
        loadCosmetics(Cosmetic.Kind.KILL, kills);
        loadCosmetics(Cosmetic.Kind.TRAIL, trails);
        loadCosmetics(Cosmetic.Kind.DEATH, deaths);
    }

    /** asesinatos / flechas / muertes de retos.yml, ordenados por rareza. */
    private void loadCosmetics(Cosmetic.Kind kind, Map<String, Cosmetic> into) {
        ConfigurationSection root = section(kind.section);
        if (root == null) return;
        List<Cosmetic> list = new ArrayList<>();
        for (String raw : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(raw);
            if (s == null) continue;
            String id = raw.toLowerCase(Locale.ROOT);
            Material icon = Material.matchMaterial(s.getString("icono", "PAPER"));
            if (icon == null || !icon.isItem()) icon = Material.PAPER;
            Cosmetic.Tier tier = Cosmetic.Tier.parse(s.getString("rareza"));
            int price = s.contains("precio") ? Math.max(0, s.getInt("precio")) : Math.max(0, cfg.getInt("cosmeticos.precios." + tier.key()));
            String def = kind == Cosmetic.Kind.TRAIL ? "linea" : "estallido";
            list.add(new Cosmetic(id, kind, s.getString("nombre", id), icon, price, tier,
                    s.getString("forma", def).toLowerCase(Locale.ROOT), s.getString("particula", "flame"), s.getString("particula2"),
                    s.getString("color"), s.getString("color2"), s.getString("sonido"),
                    (float) s.getDouble("tono", 1.0), (float) s.getDouble("volumen", 0.8), s.getBoolean("exclusivo", false)));
        }
        list.sort(java.util.Comparator.comparingInt((Cosmetic c) -> c.tier().ordinal()));
        for (Cosmetic c : list) into.put(c.id(), c);
    }

    /** Seccion del retos.yml del servidor; si no la tiene (version vieja), la de fabrica del jar. */
    public ConfigurationSection section(String path) {
        if (cfg.contains(path, true)) return cfg.getConfigurationSection(path);
        return cfg.getDefaults() == null ? null : cfg.getDefaults().getConfigurationSection(path);
    }

    private static String describe(Map<String, Integer> req) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> e : req.entrySet()) parts.add(label(e.getKey()) + " " + e.getValue());
        return String.join(" + ", parts);
    }

    public static String label(String key) {
        return switch (key) {
            case "ffa_kills" -> "kills FFA";
            case "nethpot_kills" -> "kills NethPot";
            case "crystal_kills" -> "kills Crystal";
            case "uhc_kills" -> "kills UHC";
            case "kills" -> "kills en partidas";
            case "partidas" -> "partidas";
            case "unranked_wins" -> "victorias unranked";
            case "ranked_wins" -> "victorias ranked";
            case "sw_wins" -> "victorias SkyWars";
            case "eventos_jugados" -> "eventos jugados";
            case "eventos_ganados" -> "eventos ganados";
            case "ffa_racha" -> "racha FFA";
            case "crystal_racha" -> "racha Crystal";
            case "uhc_racha" -> "racha UHC";
            case "nethpot_racha" -> "racha NethPot";
            case "elo" -> "ELO global";
            case "uhc_p4" -> "Prot IV completa";
            default -> key;
        };
    }

    public void load() {
        loadConfig();
        data.clear();
        YamlConfiguration y = SafeFiles.load(plugin, dataFile);
        ConfigurationSection root = y.getConfigurationSection("players");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                continue;
            }
            PlayerProgress pp = new PlayerProgress();
            pp.almas = s.getInt("almas");
            ConfigurationSection c = s.getConfigurationSection("contadores");
            if (c != null) for (String k : c.getKeys(false)) pp.counters.put(k, c.getInt(k));
            pp.unlocked.addAll(s.getStringList("desbloqueados"));
            ConfigurationSection a = s.getConfigurationSection("activas");
            if (a != null) {
                for (String m : a.getKeys(false)) {
                    ConfigurationSection ms = a.getConfigurationSection(m);
                    Map<String, Integer> vals = new HashMap<>();
                    if (ms != null) for (String k : ms.getKeys(false)) vals.put(k, ms.getInt(k));
                    pp.active.put(m, vals);
                }
            }
            pp.owned.addAll(s.getStringList("comprados"));
            pp.killEffect = s.getString("efecto-kill");
            pp.trail = s.getString("estela");
            pp.deathEffect = s.getString("efecto-muerte");
            pp.day = s.getString("almas-dia");
            pp.today = s.getInt("almas-hoy");
            pp.winDay = s.getString("primera-victoria");
            ConfigurationSection st = s.getConfigurationSection("ajustes");
            if (st != null) for (String k : st.getKeys(false)) pp.settings.put(k, st.getBoolean(k));
            ConfigurationSection inv = s.getConfigurationSection("inventario");
            if (inv != null) for (String k : inv.getKeys(false)) {
                int n = inv.getInt(k);
                if (n > 0) pp.items.put(k.replace('_', ':'), n);
            }
            pp.pieces.addAll(s.getStringList("piezas"));
            ConfigurationSection wr = s.getConfigurationSection("puesto");
            if (wr != null) for (String k : wr.getKeys(false)) pp.wearing.put(k, wr.getString(k));
            pp.welcomeClaimed = s.getBoolean("recompensa-bienvenida");
            pp.forgeMigrated = s.getBoolean("forja-migrado");
            pp.gamesForFragment = s.getInt("partidas-fragmento");
            pp.balls.addAll(s.getStringList("balones"));
            pp.ballsCompleted = s.getBoolean("balones-completo");
            data.put(id, pp);
        }
    }

    private String dump() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, PlayerProgress> e : data.entrySet()) {
            PlayerProgress pp = e.getValue();
            String b = "players." + e.getKey();
            y.set(b + ".almas", pp.almas);
            for (Map.Entry<String, Integer> c : pp.counters.entrySet()) y.set(b + ".contadores." + c.getKey(), c.getValue());
            y.set(b + ".desbloqueados", new ArrayList<>(pp.unlocked));
            for (Map.Entry<String, Map<String, Integer>> a : pp.active.entrySet()) {
                y.createSection(b + ".activas." + a.getKey());
                for (Map.Entry<String, Integer> v : a.getValue().entrySet()) y.set(b + ".activas." + a.getKey() + "." + v.getKey(), v.getValue());
            }
            y.set(b + ".comprados", new ArrayList<>(pp.owned));
            y.set(b + ".efecto-kill", pp.killEffect);
            y.set(b + ".estela", pp.trail);
            y.set(b + ".efecto-muerte", pp.deathEffect);
            y.set(b + ".almas-dia", pp.day);
            y.set(b + ".almas-hoy", pp.today);
            y.set(b + ".primera-victoria", pp.winDay);
            for (Map.Entry<String, Boolean> st : pp.settings.entrySet()) y.set(b + ".ajustes." + st.getKey(), st.getValue());
            // "trim:sentry" se guarda como trim_sentry (los ':' en claves de YAML confunden a algunos editores)
            for (Map.Entry<String, Integer> it : pp.items.entrySet()) if (it.getValue() > 0) y.set(b + ".inventario." + it.getKey().replace(':', '_'), it.getValue());
            if (!pp.pieces.isEmpty()) y.set(b + ".piezas", new ArrayList<>(pp.pieces));
            for (Map.Entry<String, String> w : pp.wearing.entrySet()) y.set(b + ".puesto." + w.getKey(), w.getValue());
            if (pp.welcomeClaimed) y.set(b + ".recompensa-bienvenida", true);
            if (pp.forgeMigrated) y.set(b + ".forja-migrado", true);
            if (pp.gamesForFragment > 0) y.set(b + ".partidas-fragmento", pp.gamesForFragment);
            if (!pp.balls.isEmpty()) y.set(b + ".balones", new ArrayList<>(pp.balls));
            if (pp.ballsCompleted) y.set(b + ".balones-completo", true);
        }
        return y.saveToString();
    }

    public void saveAsync() {
        if (!dirty) return;
        dirty = false;
        SafeFiles.writeAsync(plugin, dataFile, dump());
    }

    /** Borra el progreso de balones de un jugador (o de todos si id es null). Devuelve a cuantos. */
    public int resetBalls(UUID id) {
        int n = 0;
        for (Map.Entry<UUID, PlayerProgress> e : data.entrySet()) {
            if (id != null && !id.equals(e.getKey())) continue;
            PlayerProgress pp = e.getValue();
            if (!pp.balls.isEmpty() || pp.ballsCompleted) n++;
            pp.balls.clear();
            pp.ballsCompleted = false;
        }
        dirty = true;
        return n;
    }

    public void saveNow() { SafeFiles.write(plugin, dataFile, dump()); }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::saveAsync, 20L * 120, 20L * 120);
        Bukkit.getScheduler().runTaskTimer(plugin, this::checkUhcArmor, 40L, 40L);
    }

    // =====================================================================
    //  API
    // =====================================================================

    public boolean enabled() { return cfg.getBoolean("enabled", true); }

    public void markDirty() { dirty = true; }

    public YamlConfiguration config() { return cfg; }

    public PlayerProgress get(UUID id) {
        return data.computeIfAbsent(id, k -> {
            PlayerProgress pp = new PlayerProgress();
            pp.almas = Math.max(0, cfg.getInt("economia.inicial", cfg.getInt("almas.inicial", 0)));
            dirty = true;
            return pp;
        });
    }

    public Map<String, Mission> missions() { return missions; }
    public Mission mission(String pattern) { return pattern == null ? null : missions.get(pattern.toLowerCase(Locale.ROOT)); }
    public Map<String, Cosmetic> killEffects() { return kills; }

    // ---------------- tintes (materiales del trim) ----------------

    private final Map<String, Integer> dyes = new LinkedHashMap<>();

    /** Precio en almas de un tinte (material del trim); 0 = gratis. */
    public int dyePrice(String material) { return dyes.getOrDefault(material, 0); }

    public boolean ownsDye(Player p, String material) {
        return p.hasPermission("practice.admin") || dyePrice(material) <= 0 || get(p.getUniqueId()).owned.contains("tinte:" + material);
    }

    /** Compra un tinte; true si ya lo tenia o se compro. */
    public boolean buyDye(Player p, String material) {
        if (ownsDye(p, material)) return true;
        int price = dyePrice(material);
        if (!spend(p, price)) {
            Text.error(p, "Te faltan almas: el tinte cuesta <aqua>" + price + "</aqua>, tienes <aqua>" + get(p.getUniqueId()).almas + "</aqua>.");
            sound(p, Sound.ENTITY_VILLAGER_NO, 1f);
            return false;
        }
        get(p.getUniqueId()).owned.add("tinte:" + material);
        dirty = true;
        Text.ok(p, "Compraste el tinte <white>" + cap(material) + "</white>. Ya lo puedes usar con todos tus patrones.");
        sound(p, Sound.ENTITY_PLAYER_LEVELUP, 1.4f);
        return true;
    }
    public Map<String, Cosmetic> trails() { return trails; }
    public Map<String, Cosmetic> deathEffects() { return deaths; }

    public Map<String, Cosmetic> cosmetics(Cosmetic.Kind k) {
        return switch (k) {
            case KILL -> kills;
            case TRAIL -> trails;
            case DEATH -> deaths;
        };
    }

    /** Lo que tiene puesto de ese tipo (id) o null. */
    public String equipped(Player p, Cosmetic.Kind k) {
        PlayerProgress pp = get(p.getUniqueId());
        return switch (k) {
            case KILL -> pp.killEffect;
            case TRAIL -> pp.trail;
            case DEATH -> pp.deathEffect;
        };
    }

    public Effects effects() { return effects; }

    public boolean setting(Player p, String key) {
        boolean def = !key.equals("panel-publico") || cfg.getBoolean("panel.publico-por-defecto", true);
        return get(p.getUniqueId()).setting(key, def);
    }

    public void toggle(Player p, String key) {
        PlayerProgress pp = get(p.getUniqueId());
        pp.settings.put(key, !setting(p, key));
        dirty = true;
    }

    public void addAlmas(Player p, int n, String why) {
        if (n <= 0 || !enabled()) return;
        PlayerProgress pp = get(p.getUniqueId());
        pp.almas += n;
        dirty = true;
        if (why != null) p.sendActionBar(Text.mm("<aqua>+" + n + " almas</aqua> <gray>" + why));
    }

    // ---------------- ganar almas jugando (tope diario y multiplicadores) ----------------

    private static String todayKey() { return java.time.LocalDate.now().toString(); }

    private void rollDay(PlayerProgress pp) {
        String d = todayKey();
        if (!d.equals(pp.day)) {
            pp.day = d;
            pp.today = 0;
            pp.capWarned = false;
        }
    }

    /** Mayor multiplicador de economia.multiplicadores que tenga por permiso (1 si ninguno). */
    public double multiplier(Player p) {
        double m = 1.0;
        ConfigurationSection s = section("economia.multiplicadores");
        if (s != null) for (String k : s.getKeys(false)) {
            ConfigurationSection r = s.getConfigurationSection(k);
            String perm = r == null ? null : r.getString("permiso");
            if (perm != null && !perm.isBlank() && p.hasPermission(perm)) m = Math.max(m, r.getDouble("valor", 1.0));
        }
        return m;
    }

    public int dailyCap(Player p) {
        int base = cfg.getInt("economia.max-diarias");
        return base <= 0 ? Integer.MAX_VALUE : (int) Math.round(base * multiplier(p));
    }

    public int earnedToday(Player p) {
        PlayerProgress pp = get(p.getUniqueId());
        rollDay(pp);
        return pp.today;
    }

    /** Almas por jugar: multiplica por rango y respeta el tope diario. */
    public void earn(Player p, int base, String why) {
        if (base <= 0 || !enabled()) return;
        PlayerProgress pp = get(p.getUniqueId());
        rollDay(pp);
        int cap = dailyCap(p);
        int n = (int) Math.round(base * multiplier(p));
        n = Math.min(n, Math.max(0, cap - pp.today));
        if (n <= 0) {
            if (!pp.capWarned) {
                pp.capWarned = true;
                String msg = cfg.getString("economia.mensaje-tope",
                        "<gray>Llegaste al tope de <aqua>{tope} almas</aqua> de hoy. Mañana ganas más, o con rango ganas hasta el doble.");
                Text.info(p, msg.replace("{tope}", String.valueOf(cap)));
            }
            return;
        }
        pp.today += n;
        addAlmas(p, n, why);
    }

    public boolean spend(Player p, int n) {
        PlayerProgress pp = get(p.getUniqueId());
        if (pp.almas < n) return false;
        pp.almas -= n;
        dirty = true;
        return true;
    }

    // ---------------- trims ----------------

    /** Rango que alcanza esta rareza (los rangos incluyen las rarezas de abajo; los legendarios nunca). */
    public boolean rankAllows(Player p, Rarity r) {
        if (r == Rarity.LEGENDARIO) return false;
        for (Rarity cand : Rarity.values()) {
            if (cand.ordinal() < r.ordinal() || cand == Rarity.LEGENDARIO) continue;
            String perm = cfg.getString("rangos." + cand.key());
            if (perm != null && !perm.isBlank() && p.hasPermission(perm)) return true;
        }
        return false;
    }

    public State state(Player p, String pattern) {
        Mission m = mission(pattern);
        if (m == null) return State.LOCKED;
        PlayerProgress pp = get(p.getUniqueId());
        if (m.free()) return State.FREE;
        if (pp.unlocked.contains(m.pattern())) return State.UNLOCKED;
        if (rankAllows(p, m.rarity())) return State.RANK;
        if (pp.active.containsKey(m.pattern())) return State.ACTIVE;
        return State.LOCKED;
    }

    public boolean patternAllowed(Player p, String pattern) {
        if (p.hasPermission("practice.admin")) return true;
        State s = state(p, pattern);
        return s == State.FREE || s == State.UNLOCKED || s == State.RANK;
    }

    public int unlockedCount(Player p) {
        int n = 0;
        for (String pat : missions.keySet()) if (patternAllowed(p, pat)) n++;
        return n;
    }

    public void buyMission(Player p, String pattern) {
        Mission m = mission(pattern);
        if (m == null) return;
        State s = state(p, pattern);
        if (s != State.LOCKED) {
            Text.info(p, s == State.ACTIVE ? "Ya tienes esa mision activa." : "Ya tienes ese patron.");
            return;
        }
        if (!spend(p, m.price())) {
            Text.error(p, "Te faltan almas: cuesta <aqua>" + m.price() + "</aqua>, tienes <aqua>" + get(p.getUniqueId()).almas + "</aqua>.");
            sound(p, Sound.ENTITY_VILLAGER_NO, 1f);
            return;
        }
        PlayerProgress pp = get(p.getUniqueId());
        Map<String, Integer> vals = new HashMap<>();
        for (String key : m.requirements().keySet()) vals.put(key, Mission.CUMULATIVE.contains(key) ? pp.counter(key) : 0);
        pp.active.put(m.pattern(), vals);
        dirty = true;
        Text.ok(p, "Mision comprada: " + m.rarity().color() + cap(m.pattern()) + "</gray> <gray>- " + m.text());
        sound(p, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.2f);
        refreshLive(p);
    }

    /** Progreso de un requisito de una mision activa. */
    public int progress(Player p, Mission m, String key) {
        PlayerProgress pp = get(p.getUniqueId());
        Map<String, Integer> vals = pp.active.get(m.pattern());
        if (vals == null) return 0;
        int v = vals.getOrDefault(key, 0);
        return Mission.CUMULATIVE.contains(key) ? Math.max(0, pp.counter(key) - v) : v;
    }

    private void checkMissions(Player p) {
        PlayerProgress pp = get(p.getUniqueId());
        for (String pat : new ArrayList<>(pp.active.keySet())) {
            Mission m = mission(pat);
            if (m == null) continue;
            boolean done = true;
            for (Map.Entry<String, Integer> r : m.requirements().entrySet()) {
                if (progress(p, m, r.getKey()) < r.getValue()) {
                    done = false;
                    break;
                }
            }
            if (!done) continue;
            pp.active.remove(pat);
            pp.unlocked.add(pat);
            dirty = true;
            p.showTitle(Title.title(Text.mm(m.rarity().color() + "<bold>¡Patron desbloqueado!"), Text.mm("<white>" + cap(pat) + " <gray>(" + m.rarity().display() + ")"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2500), Duration.ofMillis(500))));
            sound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f);
            Text.ok(p, "Completaste la mision " + m.rarity().color() + cap(pat) + "</gray>. Ya puedes usar el patron en <white>Mi panel > Trims</white>.");
            if (m.rarity().ordinal() >= Rarity.EPICO.ordinal()) {
                Bukkit.broadcast(Text.mm(Text.PREFIX + "<white>" + p.getName() + " <gray>desbloqueo el patron " + m.rarity().color()
                        + m.rarity().display() + " " + cap(pat) + "</gray><gray>!"));
            }
        }
    }

    /** Suma a un contador y revisa misiones. */
    public void count(Player p, String key, int n) {
        if (!enabled()) return;
        get(p.getUniqueId()).add(key, n);
        dirty = true;
        checkMissions(p);
    }

    /** Valor del momento (racha, ELO, armadura): guarda el mejor para cada mision activa que lo pide. */
    public void live(Player p, String key, int value) {
        if (!enabled()) return;
        PlayerProgress pp = get(p.getUniqueId());
        boolean any = false;
        for (Map.Entry<String, Map<String, Integer>> e : pp.active.entrySet()) {
            Mission m = mission(e.getKey());
            if (m == null || !m.requirements().containsKey(key)) continue;
            Map<String, Integer> vals = e.getValue();
            if (value > vals.getOrDefault(key, 0)) {
                vals.put(key, value);
                any = true;
            }
        }
        if (any) {
            dirty = true;
            checkMissions(p);
        }
    }

    public void refreshLive(Player p) {
        live(p, "elo", plugin.stats().globalElo(p.getUniqueId()));
        checkMissions(p);
    }

    // =====================================================================
    //  Ganchos de partidas y FFA
    // =====================================================================

    public void onMatchEnd(Match m, List<UUID> winners) {
        if (!enabled()) return;
        int played = cfg.getInt("economia.por-partida");
        int won = cfg.getInt("economia.por-victoria");
        int bonus = cfg.getInt("economia.primera-victoria");
        boolean pays = System.currentTimeMillis() - m.startedAt() >= cfg.getLong("economia.partida-minima-segundos") * 1000L;
        for (UUID id : m.participants()) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            boolean win = winners.contains(id);
            count(p, "partidas", 1);
            if (m.isEvent()) count(p, "eventos_jugados", 1);
            if (win) {
                if (m.type() == MatchType.UNRANKED_1V1) count(p, "unranked_wins", 1);
                else if (m.type() == MatchType.RANKED_1V1) count(p, "ranked_wins", 1);
                if (m.isSkyWars()) count(p, "sw_wins", 1);
                if (m.isEvent()) count(p, "eventos_ganados", 1);
            }
            if (pays) earn(p, played + (win ? won : 0), win ? "por ganar la partida" : "por jugar la partida");
            if (pays && plugin.forge() != null) plugin.forge().countGame(p);
            if (pays && win && bonus > 0) {
                PlayerProgress pp = get(id);
                String d = todayKey();
                if (!d.equals(pp.winDay)) {
                    pp.winDay = d;
                    addAlmas(p, bonus, "primera victoria del dia");
                    Text.ok(p, "<gold>Primera victoria del día:</gold> <aqua>+" + bonus + " almas</aqua>.");
                }
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) refreshLive(p); }, 5L);
        }
    }

    public void onMatchKill(Player killer, Player victim) {
        if (!enabled() || killer == null || killer.equals(victim)) return;
        count(killer, "kills", 1);
        earn(killer, cfg.getInt("economia.por-kill"), "por la kill");
        killEffect(killer, victim.getLocation());
    }

    public void onFfaKill(Player killer, Player victim, FfaMode mode, int streak) {
        if (!enabled()) return;
        String mk = mode.name().toLowerCase(Locale.ROOT);
        count(killer, "ffa_kills", 1);
        count(killer, mk + "_kills", 1);
        live(killer, "ffa_racha", streak);
        live(killer, mk + "_racha", streak);
        String pair = killer.getUniqueId() + ">" + victim.getUniqueId();
        long now = System.currentTimeMillis();
        Long last = lastFfaReward.get(pair);
        long cd = cfg.getLong("economia.ffa-mismo-rival-segundos") * 1000L;
        if (last == null || now - last >= cd) {
            lastFfaReward.put(pair, now);
            earn(killer, cfg.getInt("economia.por-kill-ffa"), "por la kill");
        }
        killEffect(killer, victim.getLocation());
    }

    /** Mision Bolt: armadura completa con Proteccion IV dentro de un FFA UHC. */
    private void checkUhcArmor() {
        if (!enabled()) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            var a = plugin.ffa().arenaOf(p.getUniqueId());
            if (a == null || a.mode() != FfaMode.UHC) continue;
            PlayerProgress pp = data.get(p.getUniqueId());
            if (pp == null || pp.active.isEmpty()) continue;
            boolean full = true;
            for (ItemStack it : p.getInventory().getArmorContents()) {
                if (it == null || it.getEnchantmentLevel(Enchantment.PROTECTION) < 4) {
                    full = false;
                    break;
                }
            }
            if (full) live(p, "uhc_p4", 1);
        }
    }

    // =====================================================================
    //  Tienda
    // =====================================================================

    public boolean owns(Player p, Cosmetic c) {
        return (c.price() <= 0 && !c.exclusive()) || get(p.getUniqueId()).owned.contains(c.ownedKey());
    }

    /** Clic en un cosmetico: si no lo tiene lo compra; si lo tiene lo pone o lo quita. */
    public void clickCosmetic(Player p, Cosmetic c) {
        PlayerProgress pp = get(p.getUniqueId());
        if (!owns(p, c)) {
            if (c.exclusive()) {
                Text.info(p, cfg.getString("cosmeticos.mensaje-exclusivo", "<gold>Este efecto es exclusivo de la tienda del servidor.</gold>"));
                sound(p, Sound.ENTITY_VILLAGER_NO, 1f);
                return;
            }
            if (!spend(p, c.price())) {
                Text.error(p, "Te faltan almas: cuesta <aqua>" + c.price() + "</aqua>, tienes <aqua>" + pp.almas + "</aqua>.");
                sound(p, Sound.ENTITY_VILLAGER_NO, 1f);
                return;
            }
            pp.owned.add(c.ownedKey());
            Text.ok(p, "Compraste " + c.name() + "<green>.");
            sound(p, Sound.ENTITY_PLAYER_LEVELUP, 1.4f);
        }
        boolean on = !c.id().equals(equipped(p, c.kind()));
        switch (c.kind()) {
            case KILL -> pp.killEffect = on ? c.id() : null;
            case TRAIL -> pp.trail = on ? c.id() : null;
            case DEATH -> pp.deathEffect = on ? c.id() : null;
        }
        dirty = true;
        Text.info(p, (on ? "<green>Puesto: " : "<gray>Quitado: ") + c.name());
    }

    /** Juega el efecto delante del jugador, solo para el (vista previa fuera del menu). */
    public void previewFor(Player p, Cosmetic c, Location at) {
        if (c.kind() == Cosmetic.Kind.TRAIL) {
            Vector side = at.getDirection().crossProduct(new Vector(0, 1, 0));
            if (side.lengthSquared() < 1e-6) side = new Vector(1, 0, 0);
            side.normalize();
            Location from = at.clone().add(side.clone().multiply(-2.2)).add(0, 1.2, 0);
            effects.previewTrail(c, from, side.multiply(0.22).add(new Vector(0, 0.015, 0)), List.of(p));
        } else effects.burst(c, at, List.of(p));
    }

    private List<Player> viewersNear(Location at, String setting) {
        List<Player> viewers = new ArrayList<>();
        for (Player v : at.getWorld().getPlayers()) {
            if (v.getLocation().distanceSquared(at) < 64 * 64 && setting(v, setting)) viewers.add(v);
        }
        return viewers;
    }

    public void killEffect(Player killer, Location at) {
        PlayerProgress pp = get(killer.getUniqueId());
        if (pp.killEffect == null || !setting(killer, "mi-efecto")) return;
        Cosmetic c = kills.get(pp.killEffect);
        if (c == null || !owns(killer, c)) return;
        effects.burst(c, at, viewersNear(at, "ver-efectos"));
    }

    /** Efecto de muerte del que murio, donde murio (partidas y FFA). */
    public void onDeath(Player victim) {
        if (!enabled() || victim == null) return;
        PlayerProgress pp = get(victim.getUniqueId());
        if (pp.deathEffect == null || !setting(victim, "mi-muerte")) return;
        Cosmetic c = deaths.get(pp.deathEffect);
        if (c == null || !owns(victim, c)) return;
        Location at = victim.getLocation().clone();
        effects.burst(c, at, viewersNear(at, "ver-efectos"));
    }

    /** Rastro de una flecha (o tridente) tirada en una partida o FFA. */
    public void trail(Player shooter, Projectile proj) {
        if (!enabled() || !setting(shooter, "mi-estela")) return;
        PlayerProgress pp = get(shooter.getUniqueId());
        if (pp.trail == null) return;
        Cosmetic c = trails.get(pp.trail);
        if (c == null || !owns(shooter, c)) return;
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!proj.isValid() || ticks > 200 || (proj instanceof AbstractArrow ar && ar.isInBlock())) {
                    cancel();
                    return;
                }
                Location l = proj.getLocation();
                List<Player> v = new ArrayList<>();
                for (Player p : l.getWorld().getPlayers()) {
                    if (p.getLocation().distanceSquared(l) > 64 * 64) continue;
                    if (p != shooter && !setting(p, "ver-estelas")) continue;
                    v.add(p);
                }
                effects.trailTick(c, l, proj.getVelocity(), ticks++, v);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    // ---------------- admin ----------------

    /** /practice almas ver|dar|quitar|poner JUGADOR [N] | /practice almas mision JUGADOR PATRON desbloquear|quitar */
    public void admin(org.bukkit.command.CommandSender s, String[] args) {
        if (args.length < 3) {
            Text.info(s, "<white>/practice almas ver|dar|quitar|poner JUGADOR [N]</white>");
            Text.info(s, "<white>/practice almas mision JUGADOR PATRON desbloquear|quitar</white>");
            Text.info(s, "<white>/practice almas cosmetico JUGADOR kill|flecha|muerte:ID [dar|quitar]</white>");
            return;
        }
        org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(args[2]);
        if (op == null) {
            Text.error(s, "No conozco a ese jugador.");
            return;
        }
        PlayerProgress pp = get(op.getUniqueId());
        String sub = args[1].toLowerCase(Locale.ROOT);
        if (sub.equals("cosmetico") || sub.equals("cosmetic")) {
            String[] tid = args.length < 4 ? new String[0] : args[3].split(":", 2);
            Cosmetic.Kind kind = tid.length == 2 ? Cosmetic.Kind.parse(tid[0]) : null;
            Cosmetic c = kind == null ? null : cosmetics(kind).get(tid[1].toLowerCase(Locale.ROOT));
            if (c == null) {
                Text.error(s, "Uso: /practice almas cosmetico JUGADOR kill|flecha|muerte:ID [dar|quitar]");
                return;
            }
            boolean take = args.length > 4 && args[4].equalsIgnoreCase("quitar");
            if (take) {
                pp.owned.remove(c.ownedKey());
                if (c.id().equals(pp.killEffect) && kind == Cosmetic.Kind.KILL) pp.killEffect = null;
                if (c.id().equals(pp.trail) && kind == Cosmetic.Kind.TRAIL) pp.trail = null;
                if (c.id().equals(pp.deathEffect) && kind == Cosmetic.Kind.DEATH) pp.deathEffect = null;
            } else pp.owned.add(c.ownedKey());
            dirty = true;
            Text.ok(s, "Listo: " + kind.alias + ":" + c.id() + (take ? " quitado a " : " dado a ") + op.getName() + ".");
            Player online = op.getPlayer();
            if (!take && online != null) Text.ok(online, "Recibiste " + c.name() + "<green>. Póntelo en el menú principal > Efectos.");
            return;
        }
        if (sub.equals("mision") || sub.equals("mission")) {
            if (args.length < 5 || mission(args[3]) == null) {
                Text.error(s, "Uso: /practice almas mision JUGADOR PATRON desbloquear|quitar");
                return;
            }
            String pat = mission(args[3]).pattern();
            if (args[4].equalsIgnoreCase("quitar")) {
                pp.unlocked.remove(pat);
                pp.active.remove(pat);
            } else {
                pp.active.remove(pat);
                pp.unlocked.add(pat);
            }
            dirty = true;
            Text.ok(s, "Listo: " + pat + " " + (args[4].equalsIgnoreCase("quitar") ? "quitado" : "desbloqueado") + " para " + op.getName() + ".");
            return;
        }
        int n = 0;
        if (!sub.equals("ver")) {
            try {
                n = Integer.parseInt(args[3]);
            } catch (Exception e) {
                Text.error(s, "Falta la cantidad.");
                return;
            }
        }
        switch (sub) {
            case "dar", "give" -> pp.almas += Math.max(0, n);
            case "quitar", "take" -> pp.almas = Math.max(0, pp.almas - Math.max(0, n));
            case "poner", "set" -> pp.almas = Math.max(0, n);
            default -> { }
        }
        dirty = true;
        Text.ok(s, op.getName() + " tiene " + pp.almas + " almas.");
    }

    // ---------------- utilidades ----------------

    public void sound(Player p, Sound s, float pitch) {
        if (setting(p, "sonidos")) p.playSound(p.getLocation(), s, 0.7f, pitch);
    }

    public static String cap(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
