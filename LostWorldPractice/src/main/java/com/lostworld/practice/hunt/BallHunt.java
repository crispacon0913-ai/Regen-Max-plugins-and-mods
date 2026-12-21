package com.lostworld.practice.hunt;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.progress.PlayerProgress;
import com.lostworld.practice.util.SafeFiles;
import com.lostworld.practice.util.Text;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Skull;
import org.bukkit.block.data.Rotatable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Busqueda de balones (v2.2.5): cabezas escondidas por el lobby. Cada jugador encuentra cada una una sola vez,
 * gana su recompensa y, al encontrar todas, un premio extra. Las que aun no encontro sueltan unas pocas
 * particulas que solo ve el y solo de cerca.
 *
 * Config en retos.yml (seccion balones:), posiciones en balones.yml, progreso en progreso.yml (lista "balones").
 */
public class BallHunt implements CommandExecutor, TabCompleter, Listener {

    /** Textura por defecto: balon de futbol (skin del plugin BlockBall). */
    static final String DEFAULT_TEXTURE = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzhlNGE3MGI3YmJjZDdhOGMzMjJkNTIyNTIwNDkxYTI3ZWE2YjgzZDYwZWNmOTYxZDJiNGVmYmJmOWY2MDVkIn19fQ==";
    private static final UUID PROFILE_ID = UUID.fromString("6a1b0c11-7e57-4b0a-9a11-ba1100000001");

    private final PracticePlugin plugin;
    private final File file;
    final Map<String, Location> balls = new LinkedHashMap<>();
    private final Map<String, String> byBlock = new HashMap<>();   // "mundo:x:y:z" -> id
    private final Map<UUID, Long> hintAt = new HashMap<>();        // ultima pista en action bar
    private final Map<UUID, Long> seeAllUntil = new HashMap<>();   // /balon ver: admin ve todas
    private final Map<UUID, Long> clickAt = new HashMap<>();
    private int tick;

    public BallHunt(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "balones.yml");
    }

    // ---------------- config ----------------

    private ConfigurationSection cfg() {
        ConfigurationSection s = plugin.progress().section("balones");
        return s != null ? s : new YamlConfiguration();
    }

    public boolean enabled() { return cfg().getBoolean("enabled", true); }

    private String msg(String key, String def) { return cfg().getString("mensajes." + key, def); }

    // ---------------- datos ----------------

    public void load() {
        balls.clear();
        byBlock.clear();
        YamlConfiguration y = SafeFiles.load(plugin, file);
        ConfigurationSection s = y.getConfigurationSection("balones");
        if (s == null) return;
        for (String id : s.getKeys(false)) {
            ConfigurationSection b = s.getConfigurationSection(id);
            if (b == null) continue;
            World w = Bukkit.getWorld(b.getString("mundo", ""));
            if (w == null) {
                plugin.getLogger().warning("Balon '" + id + "': el mundo '" + b.getString("mundo") + "' no esta cargado, se ignora.");
                continue;
            }
            put(id.toLowerCase(Locale.ROOT), new Location(w, b.getInt("x"), b.getInt("y"), b.getInt("z")));
        }
    }

    private void save() {
        YamlConfiguration y = SafeFiles.load(plugin, file);   // conserva recompensas propias de cada balon
        ConfigurationSection old = y.getConfigurationSection("balones");
        Map<String, Object> extras = new HashMap<>();
        if (old != null) for (String id : old.getKeys(false)) {
            Object r = old.get(id + ".recompensa");
            if (r != null) extras.put(id.toLowerCase(Locale.ROOT), r);
        }
        y.set("balones", null);
        for (Map.Entry<String, Location> e : balls.entrySet()) {
            String b = "balones." + e.getKey();
            Location l = e.getValue();
            y.set(b + ".mundo", l.getWorld().getName());
            y.set(b + ".x", l.getBlockX());
            y.set(b + ".y", l.getBlockY());
            y.set(b + ".z", l.getBlockZ());
            Object r = extras.get(e.getKey());
            if (r != null) y.set(b + ".recompensa", r);
        }
        SafeFiles.write(plugin, file, y.saveToString());
    }

    private static String key(Block b) { return b.getWorld().getName() + ":" + b.getX() + ":" + b.getY() + ":" + b.getZ(); }
    private static String key(Location l) { return l.getWorld().getName() + ":" + l.getBlockX() + ":" + l.getBlockY() + ":" + l.getBlockZ(); }

    private void put(String id, Location l) {
        balls.put(id, l);
        byBlock.put(key(l), id);
    }

    private void remove(String id) {
        Location l = balls.remove(id);
        if (l != null) byBlock.remove(key(l));
    }

    public int total() { return balls.size(); }

    /** Cuantos de los balones que existen ahora encontro (los borrados no cuentan). */
    public int found(UUID id) {
        PlayerProgress pp = plugin.progress().get(id);
        int n = 0;
        for (String b : balls.keySet()) if (pp.balls.contains(b)) n++;
        return n;
    }

    // ---------------- ciclo ----------------

    public void start() {
        load();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickParticles, 40L, 1L);
    }

    private void tickParticles() {
        if (!enabled() || balls.isEmpty()) return;
        int every = Math.max(1, cfg().getInt("particulas.cada-ticks", 10));
        if (++tick % every != 0) return;
        ConfigurationSection ps = cfg().getConfigurationSection("particulas");
        Particle type = particle(ps == null ? null : ps.getString("tipo"), Particle.HAPPY_VILLAGER);
        int count = Math.max(1, cfg().getInt("particulas.cantidad", 2));
        double radius = cfg().getDouble("particulas.radio", 10);
        double r2 = radius * radius;
        boolean hint = cfg().getBoolean("pista.enabled", true);
        double hr = cfg().getDouble("pista.radio", 5);
        double hr2 = hr * hr;
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            if (plugin.matches().isInMatch(id) || plugin.ffa().isIn(id)) continue;
            PlayerProgress pp = plugin.progress().get(id);
            boolean all = seeAllUntil.getOrDefault(id, 0L) > now;
            Location pl = p.getLocation();
            boolean near = false;
            for (Map.Entry<String, Location> e : balls.entrySet()) {
                Location l = e.getValue();
                if (l.getWorld() != pl.getWorld()) continue;
                boolean got = pp.balls.contains(e.getKey());
                if (got && !all) continue;
                Location c = l.clone().add(0.5, 0.35, 0.5);
                double d2 = c.distanceSquared(pl);
                if (!all && d2 > r2) continue;
                if (all && d2 > 64 * 64) continue;
                if (all && got) p.spawnParticle(Particle.WAX_OFF, c, 1, 0.2, 0.2, 0.2, 0);
                else p.spawnParticle(type, c, count, 0.3, 0.3, 0.3, 0.01);
                if (!got && d2 <= hr2) near = true;
            }
            if (hint && near && now - hintAt.getOrDefault(id, 0L) > cfg().getLong("pista.cada-segundos", 20) * 1000L) {
                hintAt.put(id, now);
                p.sendActionBar(Text.mm(msg("pista", "<yellow>⚽ Hay un balón escondido muy cerca...")));
            }
        }
    }

    private static Particle particle(String name, Particle def) {
        if (name == null || name.isBlank()) return def;
        try {
            Particle p = Particle.valueOf(name.trim().toUpperCase(Locale.ROOT));
            // solo particulas que no piden datos extra (color, bloque...)
            return p.getDataType() == Void.class ? p : def;
        } catch (IllegalArgumentException e) {
            return def;
        }
    }

    // ---------------- encontrar ----------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null || balls.isEmpty()) return;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK && e.getAction() != Action.LEFT_CLICK_BLOCK) return;
        String id = byBlock.get(key(b));
        if (id == null) return;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.OFF_HAND) return;
        Player p = e.getPlayer();
        long now = System.currentTimeMillis();
        if (now - clickAt.getOrDefault(p.getUniqueId(), 0L) < 400) return;   // izq + der en el mismo clic
        clickAt.put(p.getUniqueId(), now);
        find(p, id);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) {
        String id = byBlock.get(key(e.getBlock()));
        if (id == null) return;
        e.setCancelled(true);
        if (e.getPlayer().hasPermission("practice.admin"))
            Text.info(e.getPlayer(), "Ese es el balon <white>" + id + "</white>. Para borrarlo: <white>/balon quitar " + id);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        hintAt.remove(id);
        seeAllUntil.remove(id);
        clickAt.remove(id);
    }

    private void find(Player p, String id) {
        if (!enabled()) return;
        UUID uid = p.getUniqueId();
        PlayerProgress pp = plugin.progress().get(uid);
        int total = total();
        if (pp.balls.contains(id)) {
            p.sendActionBar(Text.mm(msg("ya-encontrado", "<gray>Este balón ya lo encontraste <dark_gray>(<white>{n}<dark_gray>/<white>{total}<dark_gray>)")
                    .replace("{n}", String.valueOf(found(uid))).replace("{total}", String.valueOf(total))));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f);
            return;
        }
        pp.balls.add(id);
        plugin.progress().markDirty();
        int n = found(uid);
        Location c = balls.get(id).clone().add(0.5, 0.4, 0.5);
        p.spawnParticle(Particle.TOTEM_OF_UNDYING, c, 25, 0.25, 0.25, 0.25, 0.25);
        p.spawnParticle(Particle.FIREWORK, c, 12, 0.2, 0.2, 0.2, 0.08);
        p.playSound(c, Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.6f);
        p.playSound(c, Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 1.2f);

        ConfigurationSection reward = rewardFor(id);
        String got = give(p, reward);
        p.showTitle(Title.title(
                Text.mm(msg("titulo", "<gold><bold>¡Balón encontrado!")),
                Text.mm(msg("subtitulo", "<white>{n}<gray>/<white>{total}").replace("{n}", String.valueOf(n)).replace("{total}", String.valueOf(total))),
                Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(1800), Duration.ofMillis(500))));
        Text.info(p, msg("encontrado", "<gold>⚽ Encontraste un balón</gold> <gray>({n}/{total})</gray> <dark_gray>·</dark_gray> {premio}")
                .replace("{n}", String.valueOf(n)).replace("{total}", String.valueOf(total)).replace("{premio}", got));

        if (n >= total && total > 0 && !pp.ballsCompleted) {
            pp.ballsCompleted = true;
            plugin.progress().markDirty();
            ConfigurationSection bonus = cfg().getConfigurationSection("completar");
            String extra = give(p, bonus);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline()) return;
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                p.showTitle(Title.title(
                        Text.mm(msg("titulo-completo", "<gradient:#ffd23f:#ff8c00><bold>¡Todos los balones!")),
                        Text.mm(msg("subtitulo-completo", "<white>Encontraste los {total}").replace("{total}", String.valueOf(total))),
                        Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2500), Duration.ofMillis(700))));
                Text.ok(p, msg("completo", "<gold>Encontraste todos los balones.</gold> <gray>Premio extra:</gray> {premio}").replace("{premio}", extra));
                if (bonus != null && bonus.getBoolean("anunciar", true)) {
                    String a = msg("anuncio", "<gold>⚽ {jugador}</gold> <yellow>encontró los {total} balones del lobby.")
                            .replace("{jugador}", p.getName()).replace("{total}", String.valueOf(total));
                    Bukkit.broadcast(Text.mm(a));
                }
            }, 45L);
        }
    }

    /** Recompensa propia del balon en balones.yml, o la general de retos.yml. */
    private ConfigurationSection rewardFor(String id) {
        YamlConfiguration y = SafeFiles.load(plugin, file);
        ConfigurationSection own = y.getConfigurationSection("balones." + id + ".recompensa");
        return own != null ? own : cfg().getConfigurationSection("recompensa");
    }

    /** Da almas, fragmentos, trims, tintes y corre comandos. Devuelve el texto de lo que gano. */
    private String give(Player p, ConfigurationSection r) {
        if (r == null) return "<gray>nada";
        List<String> parts = new ArrayList<>();
        UUID id = p.getUniqueId();
        int almas = r.getInt("almas", 0);
        if (almas > 0) {
            int before = plugin.progress().get(id).almas;
            if (cfg().getBoolean("cuenta-tope", false)) plugin.progress().earn(p, almas, null);
            else plugin.progress().addAlmas(p, almas, null);
            int gained = plugin.progress().get(id).almas - before;
            if (gained > 0) parts.add("<aqua>+" + gained + " almas");
        }
        int frags = r.getInt("fragmentos", 0);
        if (frags > 0 && plugin.forge() != null) {
            plugin.forge().give(id, "fragmento", frags);
            parts.add("<light_purple>+" + frags + " fragmento" + (frags == 1 ? "" : "s"));
        }
        for (String t : r.getStringList("trims")) {
            String pat = t.trim().toLowerCase(Locale.ROOT);
            if (pat.isEmpty() || plugin.forge() == null) continue;
            plugin.forge().give(id, "trim:" + pat, 1);
            parts.add("<gold>trim " + pat);
        }
        for (String t : r.getStringList("tintes")) {
            String mat = t.trim().toLowerCase(Locale.ROOT);
            if (mat.isEmpty() || plugin.forge() == null) continue;
            plugin.forge().give(id, "tinte:" + mat, 1);
            parts.add("<yellow>tinte " + mat);
        }
        for (String c : r.getStringList("comandos")) {
            if (c == null || c.isBlank()) continue;
            String cmd = c.replace("{jugador}", p.getName()).replace("{uuid}", id.toString());
            if (cmd.startsWith("/")) cmd = cmd.substring(1);
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        }
        String extra = r.getString("texto", "");
        if (extra != null && !extra.isBlank()) parts.add(extra);
        return parts.isEmpty() ? "<gray>¡bien hecho!" : String.join("<dark_gray>, ", parts);
    }

    // ---------------- cabeza ----------------

    private PlayerProfile profile() {
        String t = cfg().getString("textura", DEFAULT_TEXTURE);
        if (t == null || t.isBlank()) t = DEFAULT_TEXTURE;
        t = t.trim();
        if (t.startsWith("http")) {
            if (t.startsWith("http://")) t = "https://" + t.substring(7);
            String json = "{\"textures\":{\"SKIN\":{\"url\":\"" + t + "\"}}}";
            t = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        } else if (t.matches("[0-9a-fA-F]{40,}")) {
            String json = "{\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net/texture/" + t + "\"}}}";
            t = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        }
        PlayerProfile prof = Bukkit.createProfile(PROFILE_ID, "balon");
        prof.setProperty(new ProfileProperty("textures", t));
        return prof;
    }

    private static boolean isHead(Material m) {
        if (m == Material.PISTON_HEAD) return false;
        return m == Material.PLAYER_HEAD || m == Material.PLAYER_WALL_HEAD || m.name().endsWith("_HEAD") || m.name().endsWith("_SKULL");
    }

    /** Pone la cabeza con la textura configurada encima del bloque mirado (o sobre la cara mirada). */
    private Block placeHead(Player p, Block target, BlockFace face) {
        Block at = target.getRelative(face == null ? BlockFace.UP : face);
        if (!at.getType().isAir() && !at.isReplaceable()) at = target.getRelative(BlockFace.UP);
        if (!at.getType().isAir() && !at.isReplaceable()) return null;
        at.setType(Material.PLAYER_HEAD, false);
        if (at.getBlockData() instanceof Rotatable rot) {
            rot.setRotation(yawFace(p.getLocation().getYaw()));
            at.setBlockData(rot, false);
        }
        if (at.getState() instanceof Skull s) {
            s.setPlayerProfile(profile());
            s.update(true, false);
        }
        return at;
    }

    private static BlockFace yawFace(float yaw) {
        BlockFace[] f = {BlockFace.NORTH, BlockFace.NORTH_NORTH_EAST, BlockFace.NORTH_EAST, BlockFace.EAST_NORTH_EAST, BlockFace.EAST,
                BlockFace.EAST_SOUTH_EAST, BlockFace.SOUTH_EAST, BlockFace.SOUTH_SOUTH_EAST, BlockFace.SOUTH, BlockFace.SOUTH_SOUTH_WEST,
                BlockFace.SOUTH_WEST, BlockFace.WEST_SOUTH_WEST, BlockFace.WEST, BlockFace.WEST_NORTH_WEST, BlockFace.NORTH_WEST, BlockFace.NORTH_NORTH_WEST};
        // la cara de la cabeza mira hacia el jugador
        int i = Math.round(((yaw + 180f) % 360f + 360f) % 360f / 22.5f) & 15;
        return f[(i + 8) & 15];
    }

    // ---------------- comandos ----------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        boolean admin = sender.hasPermission("practice.admin");
        if (command.getName().equalsIgnoreCase("balones") || args.length == 0 || !admin) {
            if (args.length > 0 && args[0].equalsIgnoreCase("ayuda") && admin) { help(sender); return true; }
            if (!(sender instanceof Player p)) { help(sender); return true; }
            int total = total();
            if (total == 0) { Text.info(p, "Todavía no hay balones escondidos."); return true; }
            int n = found(p.getUniqueId());
            String bar = "<green>" + "■".repeat(Math.min(n, 30)) + "<dark_gray>" + "■".repeat(Math.max(0, Math.min(total, 30) - Math.min(n, 30)));
            Text.info(p, msg("progreso", "<gold>⚽ Balones encontrados: <white>{n}<gray>/<white>{total}").replace("{n}", String.valueOf(n)).replace("{total}", String.valueOf(total)));
            p.sendMessage(Text.mm(bar));
            if (n < total) p.sendMessage(Text.mm(msg("consejo", "<gray>Explora el lobby: los que te faltan sueltan unas partículas cuando estás cerca.")));
            if (admin) p.sendMessage(Text.mm("<dark_gray>Admin: /balon ayuda"));
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "crear", "poner" -> {
                if (!(sender instanceof Player p)) { Text.error(sender, "Solo en el juego."); return true; }
                Block target = p.getTargetBlockExact(6);
                if (target == null) { Text.error(p, "Mira un bloque (a 6 bloques o menos)."); return true; }
                String id = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : nextId();
                if (!id.matches("[a-z0-9_-]{1,32}")) { Text.error(p, "Nombre invalido: usa letras, numeros, - o _."); return true; }
                if (balls.containsKey(id)) { Text.error(p, "Ya existe el balon '" + id + "'. Usa otro nombre o /balon quitar " + id); return true; }
                Block head;
                boolean placed = false;
                if (isHead(target.getType())) head = target;   // registra una cabeza que ya pusiste tu
                else {
                    head = placeHead(p, target, p.getTargetBlockFace(6));
                    placed = true;
                    if (head == null) { Text.error(p, "No hay espacio libre encima de ese bloque."); return true; }
                }
                if (byBlock.containsKey(key(head))) { Text.error(p, "Ese bloque ya es el balon '" + byBlock.get(key(head)) + "'."); return true; }
                put(id, head.getLocation());
                save();
                Text.ok(p, "Balon <white>" + id + "</white> " + (placed ? "colocado" : "registrado (cabeza existente)") + " en "
                        + head.getX() + " " + head.getY() + " " + head.getZ() + ". Total: <white>" + total());
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.6f);
            }
            case "quitar", "borrar" -> {
                String id = null;
                if (args.length > 1) id = args[1].toLowerCase(Locale.ROOT);
                else if (sender instanceof Player p) {
                    Block t = p.getTargetBlockExact(6);
                    if (t != null) id = byBlock.get(key(t));
                }
                if (id == null || !balls.containsKey(id)) { Text.error(sender, "Mira un balon o escribe /balon quitar NOMBRE (ver /balon lista)."); return true; }
                Location l = balls.get(id);
                boolean keep = args.length > 2 && args[2].equalsIgnoreCase("dejar");
                remove(id);
                save();
                if (!keep && isHead(l.getBlock().getType())) l.getBlock().setType(Material.AIR, false);
                Text.ok(sender, "Balon <white>" + id + "</white> borrado" + (keep ? " (la cabeza se quedo puesta)" : "") + ". Quedan <white>" + total());
            }
            case "lista" -> {
                if (balls.isEmpty()) { Text.info(sender, "No hay balones. Pon uno con /balon crear mirando un bloque."); return true; }
                Text.info(sender, "<gold>Balones (" + total() + "):");
                for (Map.Entry<String, Location> e : balls.entrySet()) {
                    Location l = e.getValue();
                    String line = "<gray>- <white>" + e.getKey() + "</white> <dark_gray>" + l.getWorld().getName() + " " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ()
                            + " <click:run_command:'/balon tp " + e.getKey() + "'><aqua>[ir]</aqua></click>";
                    sender.sendMessage(Text.mm(line));
                }
            }
            case "tp", "ir" -> {
                if (!(sender instanceof Player p) || args.length < 2) { Text.error(sender, "/balon tp NOMBRE"); return true; }
                Location l = balls.get(args[1].toLowerCase(Locale.ROOT));
                if (l == null) { Text.error(p, "No existe ese balon."); return true; }
                p.teleport(l.clone().add(0.5, 1, 0.5));
            }
            case "ver" -> {
                if (!(sender instanceof Player p)) return true;
                seeAllUntil.put(p.getUniqueId(), System.currentTimeMillis() + 60_000L);
                Text.ok(p, "Durante 60 s ves las particulas de todos los balones (hasta 64 bloques). Los que ya encontraste salen distintos.");
            }
            case "reiniciar" -> {
                if (args.length < 2) { Text.info(sender, "/balon reiniciar JUGADOR|todos"); return true; }
                if (args[1].equalsIgnoreCase("todos")) {
                    int n = plugin.progress().resetBalls(null);
                    Text.ok(sender, "Progreso de balones reiniciado para " + n + " jugadores.");
                } else {
                    org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(args[1]);
                    if (op == null) { Text.error(sender, "No conozco a ese jugador."); return true; }
                    plugin.progress().resetBalls(op.getUniqueId());
                    Text.ok(sender, "Progreso de balones de " + op.getName() + " reiniciado.");
                }
            }
            case "progreso" -> {
                if (args.length < 2) { Text.info(sender, "/balon progreso JUGADOR"); return true; }
                org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(args[1]);
                if (op == null) { Text.error(sender, "No conozco a ese jugador."); return true; }
                PlayerProgress pp = plugin.progress().get(op.getUniqueId());
                List<String> missing = new ArrayList<>();
                for (String b : balls.keySet()) if (!pp.balls.contains(b)) missing.add(b);
                Text.info(sender, op.getName() + ": <white>" + found(op.getUniqueId()) + "/" + total() + "</white>" + (missing.isEmpty() ? "" : " <gray>faltan: " + String.join(", ", missing)));
            }
            case "recargar" -> {
                load();
                Text.ok(sender, "balones.yml recargado: " + total() + " balones.");
            }
            default -> help(sender);
        }
        return true;
    }

    private String nextId() {
        int i = 1;
        while (balls.containsKey("b" + i)) i++;
        return "b" + i;
    }

    private void help(CommandSender s) {
        Text.info(s, "<gold>Busqueda de balones");
        for (String l : new String[]{
                "<white>/balon crear [nombre]</white> <gray>- mirando un bloque: pone una cabeza encima (o registra la cabeza que miras)",
                "<white>/balon quitar [nombre] [dejar]</white> <gray>- borra el que miras o por nombre (dejar = no quita la cabeza)",
                "<white>/balon lista</white> <gray>- todos, con [ir]",
                "<white>/balon tp NOMBRE</white> <gray>- ir a uno",
                "<white>/balon ver</white> <gray>- 60 s viendo las particulas de todos",
                "<white>/balon progreso JUGADOR</white> <gray>- cuantos tiene y cuales le faltan",
                "<white>/balon reiniciar JUGADOR|todos</white> <gray>- borra el progreso (pueden volver a ganar los premios)",
                "<white>/balon recargar</white> <gray>- relee balones.yml",
                "<white>/balones</white> <gray>- (jugadores) su progreso"})
            s.sendMessage(Text.mm(l));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (command.getName().equalsIgnoreCase("balones") || !sender.hasPermission("practice.admin")) return out;
        if (args.length == 1) {
            for (String s : List.of("crear", "quitar", "lista", "tp", "ver", "progreso", "reiniciar", "recargar", "ayuda"))
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        } else if (args.length == 2) {
            String a = args[0].toLowerCase(Locale.ROOT);
            if (a.equals("quitar") || a.equals("tp")) {
                for (String id : balls.keySet()) if (id.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(id);
            } else if (a.equals("reiniciar") || a.equals("progreso")) {
                if (a.equals("reiniciar")) out.add("todos");
                for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
            }
        }
        return out;
    }
}
