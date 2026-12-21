package com.lostworld.practicelite.ffa;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.kit.Kit;
import com.lostworld.practicelite.util.LocRef;
import com.lostworld.practicelite.util.PlayerUtil;
import com.lostworld.practicelite.util.SafeFiles;
import com.lostworld.practicelite.util.Text;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Arenas FFA siempre abiertas (Crystal, NethPot, UHC...). Nada de colas ni partidas: cada jugador entra,
 * pelea, reaparece y se va cuando quiere. Los bloques que cambian se regeneran con el reset del mapa.
 */
public class FfaManager {

    private record Tag(UUID attacker, long at) {}

    private final PracticePlugin plugin;
    private final File file;
    private final Map<String, FfaArena> arenas = new LinkedHashMap<>();
    private final Map<UUID, FfaArena> byPlayer = new HashMap<>();
    private final Map<UUID, Long> protectedUntil = new HashMap<>();
    private final Map<UUID, Tag> lastHit = new HashMap<>();   // ultimo que le pego a cada jugador
    private final Map<UUID, Long> combatAt = new HashMap<>();  // ultimo golpe dado o recibido
    private final FfaStats stats;
    private BukkitTask task;

    public FfaManager(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "ffa.yml");
        this.stats = new FfaStats(plugin);
    }

    public FfaStats stats() { return stats; }

    // =====================================================================
    //  Guardar / cargar
    // =====================================================================

    public void load() {
        arenas.clear();
        YamlConfiguration y = SafeFiles.load(plugin, file);
        ConfigurationSection root = y.getConfigurationSection("arenas");
        if (root != null) {
            for (String name : root.getKeys(false)) {
                ConfigurationSection s = root.getConfigurationSection(name);
                if (s == null) continue;
                if (arenas.size() >= com.lostworld.practicelite.lite.Limits.MAX_FFA_ARENAS
                        || plugin.arenas().all().size() + arenas.size() >= com.lostworld.practicelite.lite.Limits.MAX_ARENAS_TOTAL) {
                    plugin.getLogger().warning("Arena FFA '" + name + "' ignorada: la version Lite tiene 6 arenas en total y como mucho 1 FFA (la Pro no tiene limite).");
                    continue;
                }
                try {
                    arenas.put(name.toLowerCase(Locale.ROOT), FfaArena.load(name, s));
                } catch (Exception ex) {
                    plugin.getLogger().warning("No se pudo cargar la arena FFA '" + name + "': " + ex.getMessage());
                }
            }
        }
        stats.load();
        plugin.refreshArenaWorlds();
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        ConfigurationSection root = y.createSection("arenas");
        for (FfaArena a : arenas.values()) a.save(root.createSection(a.name()));
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("No se pudo guardar ffa.yml: " + e.getMessage());
        }
        plugin.refreshArenaWorlds();
    }

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(plugin, stats::saveAsync, 20L * 300, 20L * 300);
    }

    public void shutdown() {
        if (task != null) task.cancel();
        for (FfaArena a : arenas.values()) {
            for (UUID id : new ArrayList<>(a.players)) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    remove(p);
                    plugin.lobby().sendToLobby(p);
                }
            }
            a.blocks.restoreNow();
        }
        stats.saveNow();
    }

    /** /practice ffa recargar: saca a todos, regenera los mapas y vuelve a leer ffa.yml. */
    public void reload() {
        for (FfaArena a : arenas.values()) {
            for (UUID id : new ArrayList<>(a.players)) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    remove(p);
                    plugin.lobby().sendToLobby(p);
                    Text.info(p, "Las arenas FFA se recargaron: entra de nuevo con <white>/ffa</white>.");
                }
            }
            a.blocks.restoreNow();
        }
        stats.saveNow();
        load();
    }

    // =====================================================================
    //  Arenas
    // =====================================================================

    public FfaArena get(String name) { return name == null ? null : arenas.get(name.toLowerCase(Locale.ROOT)); }

    public Collection<FfaArena> all() { return arenas.values(); }

    /** Version Lite: true si ya existe la arena FFA permitida. */
    public boolean atLimit() {
        return arenas.size() >= com.lostworld.practicelite.lite.Limits.MAX_FFA_ARENAS || com.lostworld.practicelite.lite.Limits.arenasFull(plugin);
    }

    /** null si se llego al limite de la version Lite. */
    public FfaArena create(String name, FfaMode mode) {
        if (atLimit()) return null;
        FfaArena a = new FfaArena(name, mode);
        arenas.put(name.toLowerCase(Locale.ROOT), a);
        save();
        return a;
    }

    public boolean delete(String name) {
        FfaArena a = get(name);
        if (a == null) return false;
        kickAll(a, "<red>Esta arena FFA fue borrada.");
        a.blocks.restoreNow();
        arenas.remove(name.toLowerCase(Locale.ROOT));
        save();
        return true;
    }

    /** Saca a todos de la arena al lobby (se borro, se desactivo...). */
    public void kickAll(FfaArena a, String msg) {
        for (UUID id : new ArrayList<>(a.players)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            remove(p);
            plugin.lobby().sendToLobby(p);
            if (msg != null) Text.info(p, msg);
        }
    }

    /** Arena FFA cuyo cuboide contiene esta ubicacion. */
    public FfaArena arenaAt(Location l) {
        for (FfaArena a : arenas.values()) if (a.inRegion(l)) return a;
        return null;
    }

    public FfaArena arenaAt(Block b) {
        for (FfaArena a : arenas.values()) if (a.inRegion(b)) return a;
        return null;
    }

    public Kit kitOf(FfaArena a) {
        if (a.ownKit != null && a.ownKit.hasItems()) return a.ownKit;
        return plugin.kits().get(a.kitName);
    }

    /** La arena se puede jugar (activa, con kit y con donde aparecer). */
    public boolean playable(FfaArena a) {
        return a.enabled && a.problem(kitOf(a)) == null;
    }

    // =====================================================================
    //  Jugadores
    // =====================================================================

    public boolean isIn(UUID id) { return byPlayer.containsKey(id); }

    public FfaArena arenaOf(UUID id) { return byPlayer.get(id); }

    public int playing() { return byPlayer.size(); }

    public void join(Player p, FfaArena a) {
        UUID id = p.getUniqueId();
        if (!plugin.getConfig().getBoolean("ffa.enabled", true)) {
            Text.error(p, "Las arenas FFA estan desactivadas.");
            return;
        }
        if (plugin.matches().isInMatch(id)) {
            Text.error(p, "Ya estas en una partida.");
            return;
        }
        if (plugin.parties().get(id) != null) {
            Text.error(p, "Sal de tu party para entrar al FFA (<white>/party leave</white>).");
            return;
        }
        plugin.queues().leave(p, false);
        FfaArena current = byPlayer.get(id);
        if (current == a) {
            Text.error(p, "Ya estas en esta arena.");
            return;
        }
        if (current != null && inCombat(id)) {
            Text.error(p, "Estas en combate: espera <white>" + combatLeft(id) + "s</white> para cambiar de arena.");
            return;
        }
        if (!a.enabled) {
            Text.error(p, "Esa arena FFA esta cerrada.");
            return;
        }
        Kit kit = kitOf(a);
        String problem = a.problem(kit);
        if (problem != null) {
            Text.error(p, "Esa arena FFA no esta lista (" + problem + "). Avisa a un admin.");
            return;
        }
        if (a.maxPlayers > 0 && a.players.size() >= a.maxPlayers) {
            Text.error(p, "Esa arena esta llena (" + a.maxPlayers + " jugadores).");
            return;
        }
        Location spawn = spawnPoint(a);
        if (spawn == null) {
            Text.error(p, "El mundo de esa arena no esta cargado.");
            return;
        }
        plugin.queues().leave(p, false);
        if (current != null) remove(p);
        p.closeInventory();
        // primero se registra: asi el cambio de mundo no lo manda de vuelta al lobby
        byPlayer.put(id, a);
        a.players.add(id);
        if (!p.teleport(spawn)) {
            remove(p);
            Text.error(p, "No se pudo teletransportarte a la arena.");
            plugin.lobby().giveItems(p);
            return;
        }
        equip(p, a);
        if (a.resetSeconds > 0 && a.nextResetAt == 0L) a.nextResetAt = System.currentTimeMillis() + a.resetSeconds * 1000L;
        Text.ok(p, "Entraste a " + a.display + "<gray>. Sal con <white>/salir</white>.");
        broadcast(a, "<green>+ <white>" + p.getName() + " <gray>entro (" + a.players.size() + ")", p);
        plugin.boards().refresh(p);
    }

    /** Sale por su cuenta (/salir, /pvplobby, /ffa salir). */
    public boolean leave(Player p, boolean toLobby) {
        UUID id = p.getUniqueId();
        FfaArena a = byPlayer.get(id);
        if (a == null) return false;
        if (inCombat(id) && plugin.getConfig().getBoolean("ffa.combat-blocks-leave", true) && !p.hasPermission("practice.admin")) {
            Text.error(p, "Estas en combate: espera <white>" + combatLeft(id) + "s</white> para salir.");
            return true;
        }
        remove(p);
        broadcast(a, "<red>- <white>" + p.getName() + " <gray>salio (" + a.players.size() + ")", null);
        if (toLobby) {
            plugin.lobby().sendToLobby(p);
            Text.info(p, "Saliste del FFA. Estas en el lobby PvP.");
        }
        plugin.boards().refresh(p);
        return true;
    }

    /** Se desconecto: si estaba en combate cuenta como muerte (el rival se lleva la kill y el botin). */
    public void handleQuit(Player p) {
        UUID id = p.getUniqueId();
        FfaArena a = byPlayer.get(id);
        if (a == null) return;
        if (inCombat(id)) {
            Player killer = killerOf(p, null);
            processDeath(p, a, killer, true);
        }
        remove(p);
        p.getInventory().clear();
        broadcast(a, "<red>- <white>" + p.getName() + " <gray>se desconecto (" + a.players.size() + ")", null);
    }

    /** Lo saca de la arena sin mensajes ni teletransporte (cambio de mundo, kick...). */
    public void remove(Player p) {
        UUID id = p.getUniqueId();
        FfaArena a = byPlayer.remove(id);
        if (a != null) a.players.remove(id);
        protectedUntil.remove(id);
        lastHit.remove(id);
        combatAt.remove(id);
        stats.get(id).streak = 0;
    }

    /** Lo saca sin llevarse el kit: lo movieron a otro mundo o un admin lo teletransporto fuera. */
    public void removeAndStrip(Player p) {
        FfaArena a = byPlayer.get(p.getUniqueId());
        if (a == null) return;
        remove(p);
        if (!plugin.isBypass(p)) {
            p.getInventory().clear();
            p.setItemOnCursor(null);
            PlayerUtil.reset(p);
        }
        broadcast(a, "<red>- <white>" + p.getName() + " <gray>salio (" + a.players.size() + ")", null);
    }

    /** Vida, comida, efectos y kit. */
    public void equip(Player p, FfaArena a) {
        Kit kit = kitOf(a);
        p.setGameMode(kit != null ? kit.gamemode() : GameMode.SURVIVAL);
        PlayerUtil.reset(p, (float) plugin.getConfig().getDouble("match.start-saturation", 0.0));
        if (kit != null) {
            if (kit == a.ownKit) {
                kit.apply(p, null);
                plugin.trims().applyWorn(p);
            } else {
                plugin.kits().applyKit(p, kit);
            }
        }
        protect(p.getUniqueId(), a.spawnProtection);
    }

    /** Solo el kit (sin tocar vida ni efectos): recompensa por kill en NethPot. */
    private void refillKit(Player p, FfaArena a) {
        Kit kit = kitOf(a);
        if (kit == null) return;
        if (kit == a.ownKit) {
            kit.apply(p, null);
            plugin.trims().applyWorn(p);
        } else {
            plugin.kits().applyKit(p, kit);
        }
    }

    /** Spawn mas alejado de los demas jugadores (si no hay spawns, el centro). */
    public Location spawnPoint(FfaArena a) {
        List<Location> options = new ArrayList<>();
        for (LocRef r : a.spawns) {
            Location l = r.toLocation();
            if (l != null) options.add(l);
        }
        if (options.isEmpty()) {
            return a.center == null ? null : a.center.toLocation();
        }
        List<Location> others = new ArrayList<>();
        for (UUID id : a.players) {
            Player o = Bukkit.getPlayer(id);
            if (o != null && !o.isDead()) others.add(o.getLocation());
        }
        if (others.isEmpty()) return options.get(ThreadLocalRandom.current().nextInt(options.size())).clone();
        Location best = null;
        double bestScore = -1;
        for (Location l : options) {
            double nearest = Double.MAX_VALUE;
            for (Location o : others) {
                if (o.getWorld() != l.getWorld()) continue;
                nearest = Math.min(nearest, o.distanceSquared(l));
            }
            double score = nearest + ThreadLocalRandom.current().nextDouble(4.0); // empates al azar
            if (score > bestScore) {
                bestScore = score;
                best = l;
            }
        }
        return best.clone();
    }

    // ---------------- proteccion y combate ----------------

    public void protect(UUID id, int seconds) {
        if (seconds <= 0) protectedUntil.remove(id);
        else protectedUntil.put(id, System.currentTimeMillis() + seconds * 1000L);
    }

    public boolean isProtected(UUID id) {
        FfaArena a = byPlayer.get(id);
        if (a != null && a.resetting) return true;
        Long until = protectedUntil.get(id);
        return until != null && until > System.currentTimeMillis();
    }

    public void clearProtection(UUID id) { protectedUntil.remove(id); }

    /** El atacante golpeo a la victima (o la dano con un cristal, flecha, ancla...). */
    public void tag(UUID victim, UUID attacker) {
        if (victim.equals(attacker)) return;
        long now = System.currentTimeMillis();
        lastHit.put(victim, new Tag(attacker, now));
        combatAt.put(victim, now);
        combatAt.put(attacker, now);
    }

    private long combatMillis(UUID id) {
        FfaArena a = byPlayer.get(id);
        int s = a == null ? 15 : a.combatSeconds;
        return s * 1000L;
    }

    public boolean inCombat(UUID id) {
        Long t = combatAt.get(id);
        return t != null && System.currentTimeMillis() - t < combatMillis(id);
    }

    public int combatLeft(UUID id) {
        Long t = combatAt.get(id);
        if (t == null) return 0;
        long left = combatMillis(id) - (System.currentTimeMillis() - t);
        return (int) Math.max(0, (left + 999) / 1000);
    }

    /** Quien se lleva la kill: el que lo mato directamente, o el ultimo que le pego (si fue hace poco). */
    public Player killerOf(Player victim, Player direct) {
        FfaArena a = byPlayer.get(victim.getUniqueId());
        if (direct != null && !direct.equals(victim) && a != null && a == byPlayer.get(direct.getUniqueId())) return direct;
        Tag t = lastHit.get(victim.getUniqueId());
        if (t == null) return null;
        long window = Math.max(combatMillis(victim.getUniqueId()), 10_000L);
        if (System.currentTimeMillis() - t.at() > window) return null;
        Player k = Bukkit.getPlayer(t.attacker());
        if (k == null || !k.isOnline() || k.equals(victim) || a == null || byPlayer.get(k.getUniqueId()) != a) return null;
        return k;
    }

    // =====================================================================
    //  Muerte
    // =====================================================================

    /**
     * Botin, estadisticas, recompensa del asesino y mensaje. El inventario de la victima queda vacio.
     * quit = se desconecto en combate.
     */
    public void processDeath(Player victim, FfaArena a, Player killer, boolean quit) {
        UUID vid = victim.getUniqueId();
        handleLoot(victim, a, killer);
        stats.death(vid);
        lastHit.remove(vid);
        combatAt.remove(vid);
        String hearts = "";
        if (killer != null) {
            UUID kid = killer.getUniqueId();
            stats.kill(kid);
            hearts = String.format(Locale.ROOT, " <gray>(<red>%.1f❤<gray>)", Math.max(0, killer.getHealth()) / 2.0);
            if (a.refillOnKill) refillKit(killer, a);
            if (a.healOnKill || a.refillOnKill) {
                PlayerUtil.vitals(killer, killer.getSaturation());
                killer.setFireTicks(0);
            }
            combatAt.remove(kid); // la pelea termino: puede salir al momento
            killer.playSound(killer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
            int streak = stats.get(kid).streak;
            int every = Math.max(0, plugin.getConfig().getInt("ffa.streak-broadcast-every", 5));
            if (every > 0 && streak > 0 && streak % every == 0) {
                broadcast(a, "<gold>🔥 <white>" + killer.getName() + " <gold>lleva una racha de <white>" + streak + "</white> kills!", null);
            }
            if (a.refillOnKill) killer.sendActionBar(Text.mm("<green>+1 kill <gray>· kit renovado"));
            else if (a.loot == FfaArena.Loot.ASESINO) killer.sendActionBar(Text.mm("<green>+1 kill <gray>· te quedaste con su botin"));
            else killer.sendActionBar(Text.mm("<green>+1 kill"));
        }
        String msg = quit
                ? "<red>☠ <white>" + victim.getName() + " <gray>se desconecto en combate" + (killer != null ? " <gray>(kill para <white>" + killer.getName() + "<gray>)" : "")
                : killer != null
                ? "<red>☠ <white>" + victim.getName() + " <gray>murio a manos de <white>" + killer.getName() + hearts
                : "<red>☠ <white>" + victim.getName() + " <gray>murio";
        broadcast(a, msg, null);
    }

    private void handleLoot(Player victim, FfaArena a, Player killer) {
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack it : victim.getInventory().getContents()) {
            if (it != null && !it.getType().isAir()) items.add(it.clone());
        }
        victim.getInventory().clear();
        victim.setItemOnCursor(null);
        if (items.isEmpty() || a.loot == FfaArena.Loot.NADA) return;
        if (a.loot == FfaArena.Loot.ASESINO && killer != null && !killer.isDead()) {
            Map<Integer, ItemStack> left = killer.getInventory().addItem(items.toArray(new ItemStack[0]));
            Location at = killer.getLocation();
            for (ItemStack it : left.values()) at.getWorld().dropItemNaturally(at, it);
            return;
        }
        Location at = victim.getLocation();
        if (a.hasRegion() && !a.inRegion(at)) {
            Location c = a.center != null ? a.center.toLocation() : spawnPoint(a);
            if (c != null) at = c;
        }
        if (at.getWorld() == null) return;
        for (ItemStack it : items) at.getWorld().dropItemNaturally(at, it);
    }

    // =====================================================================
    //  Reloj: reset del mapa y bloques que desaparecen
    // =====================================================================

    private void tick() {
        long now = System.currentTimeMillis();
        List<Integer> warnings = plugin.getConfig().getIntegerList("ffa.reset-warnings");
        if (warnings.isEmpty()) warnings = List.of(60, 30, 10, 5, 4, 3, 2, 1);
        for (FfaArena a : arenas.values()) {
            if (a.decaySeconds > 0) a.blocks.decay(a.decaySeconds);
            if (a.resetSeconds <= 0 || a.resetting) continue;
            if (a.nextResetAt == 0L) {
                a.nextResetAt = now + a.resetSeconds * 1000L;
                continue;
            }
            long left = (a.nextResetAt - now + 999) / 1000;
            if (left <= 0) {
                resetMap(a, false);
            } else if (!a.players.isEmpty() && warnings.contains((int) left)) {
                String t = left >= 60 ? (left / 60) + " min" : left + "s";
                broadcast(a, "<yellow>⚠ El mapa se reinicia en <white>" + t + "</white>.", null);
                if (left <= 5) {
                    for (UUID id : a.players) {
                        Player p = Bukkit.getPlayer(id);
                        if (p != null) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.5f);
                    }
                }
            }
        }
    }

    /** Segundos para el proximo reset, o -1 si la arena no se resetea sola. */
    public long secondsToReset(FfaArena a) {
        if (a.resetSeconds <= 0 || a.nextResetAt == 0L) return -1;
        return Math.max(0, (a.nextResetAt - System.currentTimeMillis() + 999) / 1000);
    }

    /** Regenera los bloques, limpia items/cristales del suelo y devuelve a todos a la superficie, al centro o a un spawn. */
    public void resetMap(FfaArena a, boolean manual) {
        if (a.resetting) return;
        a.nextResetAt = a.resetSeconds > 0 ? System.currentTimeMillis() + a.resetSeconds * 1000L : 0L;
        if (a.players.isEmpty() && a.blocks.size() == 0) {
            clearEntities(a);
            return;
        }
        a.resetting = true;
        clearEntities(a);
        a.blocks.restore(plugin, () -> {
            for (UUID id : new ArrayList<>(a.players)) {
                Player p = Bukkit.getPlayer(id);
                if (p == null || p.isDead()) continue;
                Location to = resetLocation(a, p);
                if (to != null) {
                    p.setFallDistance(0f);
                    p.teleport(to);
                }
                if (a.refillOnReset) equip(p, a);
                else protect(id, Math.max(2, a.spawnProtection));
                p.showTitle(Title.title(Text.mm("<green>Mapa reiniciado"), Text.mm(""),
                        Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1200), Duration.ofMillis(300))));
            }
            clearEntities(a);
            a.resetting = false;
            broadcast(a, "<green>✔ El mapa se reinicio" + (manual ? " (por un admin)" : "") + ".", null);
        });
    }

    private Location resetLocation(FfaArena a, Player p) {
        switch (a.resetTarget) {
            case NINGUNO -> {
                return null;
            }
            case CENTRO -> {
                Location c = a.center == null ? null : a.center.toLocation();
                return c != null ? c : spawnPoint(a);
            }
            case SPAWNS -> {
                return spawnPoint(a);
            }
            default -> {
                Location s = surface(a, p.getLocation());
                return s != null ? s : spawnPoint(a);
            }
        }
    }

    /** Primer piso firme bajando desde el techo del cuboide, en la columna donde esta el jugador. */
    private Location surface(FfaArena a, Location at) {
        if (!a.hasRegion() || !a.inColumn(at)) return null;
        World w = at.getWorld();
        int top = a.maxY() - (a.protectBorder ? 1 : 0);
        for (int y = top - 2; y >= a.minY(); y--) {
            Block floor = w.getBlockAt(at.getBlockX(), y, at.getBlockZ());
            if (!floor.getType().isSolid()) continue;
            Block feet = floor.getRelative(0, 1, 0);
            Block head = floor.getRelative(0, 2, 0);
            if (feet.isPassable() && head.isPassable() && !feet.isLiquid() && !head.isLiquid()) {
                return new Location(w, at.getBlockX() + 0.5, y + 1, at.getBlockZ() + 0.5, at.getYaw(), at.getPitch());
            }
        }
        return null;
    }

    /** Items tirados, cristales, flechas, TNT y bloques cayendo dentro del cuboide. */
    private void clearEntities(FfaArena a) {
        if (!a.hasRegion()) return;
        World w = Bukkit.getWorld(a.world());
        if (w == null) return;
        BoundingBox box = new BoundingBox(a.minX(), a.minY(), a.minZ(), a.maxX() + 1, a.maxY() + 1, a.maxZ() + 1);
        for (Entity e : w.getNearbyEntities(box)) {
            if (e instanceof Item || e instanceof EnderCrystal || e instanceof AbstractArrow || e instanceof TNTPrimed
                    || e instanceof FallingBlock) {
                e.remove();
            }
        }
    }

    // =====================================================================
    //  Utilidades
    // =====================================================================

    public void broadcast(FfaArena a, String msg, Player except) {
        for (UUID id : a.players) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p != except) p.sendMessage(Text.mm(msg));
        }
    }

    /** Variables del scoreboard (seccion ffa). */
    public Map<String, String> vars(UUID id) {
        Map<String, String> v = new HashMap<>();
        FfaArena a = byPlayer.get(id);
        FfaStats.Row r = stats.peek(id);
        int kills = r == null ? 0 : r.kills;
        int deaths = r == null ? 0 : r.deaths;
        v.put("%ffa_arena%", a == null ? "-" : a.display);
        v.put("%ffa_mode%", a == null ? "-" : a.mode.display());
        v.put("%ffa_players%", a == null ? "0" : String.valueOf(a.players.size()));
        v.put("%ffa_kills%", String.valueOf(kills));
        v.put("%ffa_deaths%", String.valueOf(deaths));
        v.put("%ffa_kdr%", String.format(Locale.ROOT, "%.2f", deaths == 0 ? kills : kills / (double) deaths));
        v.put("%ffa_streak%", String.valueOf(r == null ? 0 : r.streak));
        v.put("%ffa_best_streak%", String.valueOf(r == null ? 0 : r.bestStreak));
        long s = a == null ? -1 : secondsToReset(a);
        v.put("%ffa_reset%", s < 0 ? "-" : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60));
        v.put("%ffa_combat%", inCombat(id) ? combatLeft(id) + "s" : "-");
        return v;
    }

    /** Material del icono de la arena para los menus (el del modo si no se cambio). */
    public static Material iconOf(FfaArena a) {
        return a.icon == null || !a.icon.isItem() ? a.mode.icon() : a.icon;
    }
}
