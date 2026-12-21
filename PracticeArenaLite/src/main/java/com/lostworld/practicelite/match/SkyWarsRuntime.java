package com.lostworld.practicelite.match;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.arena.Arena;
import com.lostworld.practicelite.skywars.SkyWarsManager;
import com.lostworld.practicelite.util.LocRef;
import com.lostworld.practicelite.util.Text;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * Logica de una partida de SkyWars (individual). Se engancha a {@link Match} igual que {@link EventRuntime}:
 * Match pone la cuenta regresiva, los vivos, el "ultimo vivo gana", espectadores y la regeneracion;
 * aqui van las islas, las jaulas, los cofres (y su refill), el vacio, las kills y el tiempo limite.
 */
public class SkyWarsRuntime {

    private static final int[][] CAGE = {
            {0, -1, 0},
            {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1},
            {1, 1, 0}, {-1, 1, 0}, {0, 1, 1}, {0, 1, -1},
            {0, 2, 0}
    };
    private static final long LAST_HIT_MILLIS = 15_000L;

    private final PracticePlugin plugin;
    private final Match match;
    private final Arena arena;
    private final SkyWarsManager sw;

    private final Map<UUID, LocRef> islandOf = new HashMap<>();
    private final List<Block> cageBlocks = new ArrayList<>();
    private Material cageMaterial = Material.GLASS;

    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Map<UUID, UUID> lastHitBy = new HashMap<>();
    private final Map<UUID, Long> lastHitAt = new HashMap<>();

    private final List<Integer> refillTimes;
    private final int timeLimit;
    private final double voidY;

    private BukkitTask timer;
    private long fightStartedAt = 0L;
    private int nextRefill = 0;
    private int lastJournalSize = -1;
    private int ticks = 0;
    private boolean stopped = false;
    private boolean warnedMissingChests = false;

    // borde propio del mapa (cada jugador lo ve solo para el; el dano lo pone el plugin)
    private final boolean borderOn;
    private final double borderFrom;
    private final double borderTo;
    private final int borderDelay;
    private final int borderShrink;
    private final double borderDamage;
    private double borderCx;
    private double borderCz;
    private final Map<UUID, WorldBorder> borders = new HashMap<>();
    private boolean borderMoving = false;
    private boolean borderVisualBroken = false;

    SkyWarsRuntime(PracticePlugin plugin, Match match, Arena arena) {
        this.plugin = plugin;
        this.match = match;
        this.arena = arena;
        this.sw = plugin.skywars();
        this.refillTimes = new ArrayList<>(sw.refillSeconds());
        Collections.sort(this.refillTimes);
        this.timeLimit = sw.timeLimitSeconds();
        this.voidY = sw.voidY(arena);
        this.borderOn = sw.borderEnabled();
        this.borderFrom = sw.borderInitialSize(arena);
        this.borderTo = Math.min(borderFrom, sw.borderFinalSize());
        this.borderDelay = sw.borderStartSeconds();
        this.borderShrink = sw.borderShrinkSeconds();
        this.borderDamage = sw.borderDamage();
        LocRef c = arena.getPoint("center");
        if (c != null) {
            borderCx = c.x();
            borderCz = c.z();
        }

        List<LocRef> islands = new ArrayList<>(arena.islands());
        Collections.shuffle(islands);
        List<UUID> players = match.ffaPlayers();
        for (int i = 0; i < players.size() && i < islands.size(); i++) islandOf.put(players.get(i), islands.get(i));
    }

    // =====================================================================
    //  Inicio: cofres, jaulas, briefing
    // =====================================================================

    /** Antes de la cuenta regresiva: llena los cofres y arranca el reloj (diario de recuperacion incluido). */
    void prepareMap() {
        cageMaterial = sw.cageMaterial();
        sw.saveRotation();
        fillAllChests();
        timer = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSafe, 5L, 5L);
    }

    void announceBriefing() {
        match.broadcast("<aqua><bold>SkyWars</bold></aqua> <gray>| Mapa:</gray> <white>" + Text.escape(arena.name())
                + "</white> <gray>| Jugadores:</gray> <white>" + islandOf.size());
        StringBuilder sb = new StringBuilder();
        for (int t : refillTimes) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(fmt(t));
        }
        match.broadcast("<gray>Saquea los cofres, construye puentes y se el ultimo en pie."
                + (refillTimes.isEmpty() ? "" : " Los cofres se rellenan en <white>" + sb + "</white>."));
        if (borderOn) {
            match.broadcast("<gray>El borde empieza a cerrarse a los <white>" + fmt(borderDelay) + "</white> y llega a <white>"
                    + (int) borderTo + "</white> bloques a los <white>" + fmt(borderDelay + borderShrink) + "</white>."
                    + (timeLimit > 0 ? " Tiempo maximo: <white>" + fmt(timeLimit) + "</white>." : ""));
        }
    }

    int cageSeconds() { return sw.cageSeconds(); }

    /** Isla del jugador (centrada en el bloque) con su jaula ya construida. */
    Location spawnFor(UUID id) {
        LocRef ref = islandOf.get(id);
        Location l = ref == null ? arena.centerLocation() : ref.toLocation();
        if (l == null) return null;
        l = new Location(l.getWorld(), l.getBlockX() + 0.5, l.getBlockY(), l.getBlockZ() + 0.5, l.getYaw(), 0f);
        if (ref != null && sw.cagesEnabled()) buildCage(l);
        return l;
    }

    private void buildCage(Location l) {
        Block base = l.getBlock();
        for (int[] o : CAGE) {
            Block b = base.getRelative(o[0], o[1], o[2]);
            if (!b.getType().isAir()) continue;
            match.tracker().recordBefore(b);
            b.setType(cageMaterial, false);
            cageBlocks.add(b);
        }
        // espacio libre para el jugador (por si el spawn quedo dentro de un bloque)
        for (int dy = 0; dy <= 1; dy++) {
            Block b = base.getRelative(0, dy, 0);
            if (!b.getType().isAir() && !b.isPassable()) {
                match.tracker().recordBefore(b);
                b.setType(Material.AIR, false);
            }
        }
    }

    private void openCages() {
        for (Block b : cageBlocks) {
            if (b.getType() == cageMaterial) b.setType(Material.AIR, false);
        }
        cageBlocks.clear();
    }

    /** Se abren las jaulas. */
    void onFightStart() {
        fightStartedAt = System.currentTimeMillis();
        nextRefill = 0;
        openCages();
        for (UUID id : match.aliveSet()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.setFallDistance(0f);
        }
    }

    // =====================================================================
    //  Cofres
    // =====================================================================

    private void fillAllChests() {
        int missing = 0;
        Location center = arena.centerLocation();
        double middleRadius = sw.middleRadius();
        for (LocRef ref : arena.chests()) {
            Location l = ref.toLocation();
            if (l == null) {
                missing++;
                continue;
            }
            boolean middle = center != null && center.getWorld() == l.getWorld()
                    && horizontalDistanceSq(center, l) <= middleRadius * middleRadius;
            if (!fillChest(l.getBlock(), middle)) missing++;
        }
        if (missing > 0 && !warnedMissingChests) {
            warnedMissingChests = true;
            plugin.getLogger().warning("SkyWars '" + arena.name() + "': " + missing
                    + " cofres guardados ya no son cofres (revisa con /practice skywars scanchests " + arena.name() + ").");
        }
    }

    private boolean fillChest(Block b, boolean middle) {
        BlockState st = b.getState(false);
        if (!(st instanceof Container container)) return false;
        Inventory inv = st instanceof Chest chest ? chest.getBlockInventory() : container.getInventory();
        // cofre guardado a mano (/practice skywars savechests): exactamente esos items; si no, botin de loot.yml
        if (!sw.chests().apply(arena.name(), b.getLocation(), inv)) sw.loot().fill(inv, middle);
        return true;
    }

    private static double horizontalDistanceSq(Location a, Location b) {
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    // =====================================================================
    //  Reloj: refill, tiempo limite, vacio, diario de recuperacion
    // =====================================================================

    private void tickSafe() {
        if (stopped) return;
        try {
            tick();
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Error en el reloj de SkyWars de '" + arena.name() + "'", t);
        }
    }

    private void tick() {
        ticks++;
        // vacio: cada 5 ticks
        if (match.state() == Match.State.ACTIVE) {
            for (UUID id : new ArrayList<>(match.aliveSet())) {
                Player p = Bukkit.getPlayer(id);
                if (p != null && !p.isDead() && p.getLocation().getY() < voidY) {
                    p.setFallDistance(0f);
                    p.setHealth(0.0);
                }
            }
        }
        // diario de recuperacion: al empezar (jaulas ya puestas) y luego cada 10 s si cambio algo
        if (ticks == 2 || ticks % 40 == 0) saveJournal(false);
        if (ticks % 4 != 0) return; // lo demas, cada segundo

        if (borderOn) tickBorder();
        if (fightStartedAt == 0L || match.state() != Match.State.ACTIVE) return;
        long elapsed = (System.currentTimeMillis() - fightStartedAt) / 1000L;

        if (nextRefill < refillTimes.size() && elapsed >= refillTimes.get(nextRefill)) {
            nextRefill++;
            fillAllChests();
            match.broadcast("<gold><bold>¡Cofres rellenados!</bold></gold>");
            for (Player p : match.recipients()) p.playSound(p.getLocation(), Sound.BLOCK_CHEST_OPEN, 1f, 1f);
        }
        if (timeLimit > 0) {
            long left = timeLimit - elapsed;
            if (left == 60 || left == 30 || left == 10) {
                match.broadcast("<yellow>Quedan <white>" + left + "</white> segundos de partida.</yellow>");
            }
            if (left <= 0) {
                UUID winner = sw.timeLimitPicksWinner() ? timeLimitWinner() : null;
                if (winner != null) {
                    match.broadcast("<yellow>Se acabo el tiempo. Gana <white>" + Text.escape(match.nameOf(winner))
                            + "</white> por tener mas kills (" + killsOf(winner) + ").</yellow>");
                } else {
                    match.broadcast("<red>Se acabo el tiempo. La partida termina sin ganador.</red>");
                }
                match.endMatch(Match.Side.NONE, winner);
            }
        }
    }

    /** Vivo con mas kills; si empatan, el que tiene mas vida. */
    private UUID timeLimitWinner() {
        UUID best = null;
        int bestKills = -1;
        double bestHealth = -1;
        for (UUID id : match.aliveSet()) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            int k = killsOf(id);
            double h = p.getHealth() + p.getAbsorptionAmount();
            if (k > bestKills || (k == bestKills && h > bestHealth)) {
                best = id;
                bestKills = k;
                bestHealth = h;
            }
        }
        return best;
    }

    // =====================================================================
    //  Borde que se cierra
    // =====================================================================

    /** Lado actual del cuadrado del borde, en bloques. */
    double borderSize() {
        if (fightStartedAt == 0L) return borderFrom;
        double el = (System.currentTimeMillis() - fightStartedAt) / 1000.0;
        if (el <= borderDelay) return borderFrom;
        double t = Math.min(1.0, (el - borderDelay) / borderShrink);
        return borderFrom + (borderTo - borderFrom) * t;
    }

    /** Fuera del borde (con medio bloque de margen para que no duela pegado a la pared). */
    boolean outsideBorder(Location l) {
        if (!borderOn || l == null) return false;
        double half = borderSize() / 2.0 + 0.5;
        return Math.abs(l.getX() - borderCx) > half || Math.abs(l.getZ() - borderCz) > half;
    }

    private void tickBorder() {
        // todos los que miran esta partida ven el borde; al que ya no esta se le quita
        List<Player> viewers = match.recipients();
        java.util.Set<UUID> now = new java.util.HashSet<>();
        for (Player p : viewers) {
            now.add(p.getUniqueId());
            if (!borders.containsKey(p.getUniqueId()) && p.getWorld().getName().equalsIgnoreCase(arenaWorldName())) showBorder(p);
        }
        for (UUID id : new ArrayList<>(borders.keySet())) {
            if (!now.contains(id)) hideBorder(id);
        }
        if (fightStartedAt == 0L || match.state() != Match.State.ACTIVE) return;
        long el = (System.currentTimeMillis() - fightStartedAt) / 1000L;
        if (!borderMoving && el == borderDelay - 10L && borderDelay >= 15) {
            match.broadcast("<yellow>El borde empieza a cerrarse en <white>10</white> segundos.</yellow>");
        }
        if (!borderMoving && el >= borderDelay) {
            borderMoving = true;
            match.broadcast("<red><bold>¡El borde se esta cerrando!</bold></red> <gray>Quedate dentro o te hara dano.</gray>");
            for (Player p : viewers) p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1.2f);
            for (UUID id : new ArrayList<>(borders.keySet())) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) showBorder(p); // con el movimiento ya en marcha
            }
        }
        if (borderDamage <= 0) return;
        for (UUID id : new ArrayList<>(match.aliveSet())) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || p.isDead() || !outsideBorder(p.getLocation())) continue;
            p.damage(borderDamage);
            p.sendActionBar(Text.mm("<red><bold>¡Estas fuera del borde!</bold></red> <gray>Vuelve hacia el centro."));
        }
    }

    private String arenaWorldName() {
        Location c = arena.centerLocation();
        return c == null || c.getWorld() == null ? "" : c.getWorld().getName();
    }

    private void showBorder(Player p) {
        if (borderVisualBroken) {
            borders.put(p.getUniqueId(), null);
            return;
        }
        try {
            WorldBorder wb = Bukkit.createWorldBorder();
            wb.setCenter(borderCx, borderCz);
            wb.setSize(borderSize());
            wb.setDamageAmount(0.0);
            wb.setDamageBuffer(0.0);
            wb.setWarningDistance(4);
            wb.setWarningTime(0);
            if (fightStartedAt != 0L) {
                double el = (System.currentTimeMillis() - fightStartedAt) / 1000.0;
                long leftMs = (long) ((borderDelay + borderShrink - el) * 1000.0);
                if (el >= borderDelay && leftMs > 0) wb.setSize(borderTo, TimeUnit.MILLISECONDS, leftMs);
            }
            p.setWorldBorder(wb);
            borders.put(p.getUniqueId(), wb);
        } catch (Throwable t) {
            // servidor sin bordes por jugador: el dano igual funciona, solo no se ve la pared
            borderVisualBroken = true;
            borders.put(p.getUniqueId(), null);
            plugin.getLogger().warning("SkyWars: no se pudo mostrar el borde a los jugadores (" + t + "). El dano del borde sigue activo.");
        }
    }

    private void hideBorder(UUID id) {
        WorldBorder wb = borders.remove(id);
        if (wb == null) return;
        Player p = Bukkit.getPlayer(id);
        if (p == null) return;
        try {
            p.setWorldBorder(null); // vuelve a ver el borde normal del mundo
        } catch (Throwable ignored) {
        }
    }

    private void saveJournal(boolean sync) {
        Map<com.lostworld.practicelite.match.BlockTracker.Key, org.bukkit.block.data.BlockData> data = match.tracker().originals();
        if (!sync && data.size() == lastJournalSize) return;
        lastJournalSize = data.size();
        sw.journal().save(arena.name(), data, sync);
    }

    /** Fin de la partida (normal, cancelada o apagado): se para el reloj y se guarda el diario por ultima vez. */
    void stop() {
        if (stopped) return;
        stopped = true;
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
        try {
            openCages();
        } catch (Throwable ignored) {
        }
        for (UUID id : new ArrayList<>(borders.keySet())) hideBorder(id);
        saveJournal(true);
        sw.stats().saveAsync();
    }

    /** El mapa ya quedo como estaba: se borra el diario de recuperacion. */
    void restored() {
        sw.journal().delete(arena.name());
    }

    // =====================================================================
    //  Muertes y kills
    // =====================================================================

    /** Golpe valido entre dos jugadores (para dar la kill si el otro cae al vacio). */
    public void onHit(Player attacker, Player victim) {
        if (attacker.equals(victim)) return;
        lastHitBy.put(victim.getUniqueId(), attacker.getUniqueId());
        lastHitAt.put(victim.getUniqueId(), System.currentTimeMillis());
    }

    void onDeath(Player victim, Player killer, boolean boundary) {
        UUID id = victim.getUniqueId();
        UUID credited = null;
        if (killer != null && !killer.equals(victim)) {
            credited = killer.getUniqueId();
        } else {
            UUID last = lastHitBy.get(id);
            Long at = lastHitAt.get(id);
            if (last != null && at != null && System.currentTimeMillis() - at <= LAST_HIT_MILLIS) credited = last;
        }
        if (credited != null && !match.isParticipant(credited)) credited = null;
        boolean fell = victim.getLocation().getY() < voidY + 2;
        String vName = "<white>" + Text.escape(victim.getName()) + "</white>";
        String kName = credited == null ? null : "<white>" + Text.escape(match.nameOf(credited)) + "</white>";

        String msg;
        if (boundary) msg = vName + " <gray>murio por salirse del limite del mapa</gray>";
        else if (!fell && outsideBorder(victim.getLocation())) msg = kName != null ? vName + " <gray>fue consumido por el borde huyendo de</gray> " + kName : vName + " <gray>fue consumido por el borde</gray>";
        else if (fell) msg = kName != null ? vName + " <gray>fue lanzado al vacio por</gray> " + kName : vName + " <gray>cayo al vacio</gray>";
        else msg = kName != null ? vName + " <gray>fue eliminado por</gray> " + kName : vName + " <gray>murio</gray>";

        if (credited != null) {
            kills.merge(credited, 1, Integer::sum);
            sw.stats().addKill(credited, match.nameOf(credited));
            Player kp = Bukkit.getPlayer(credited);
            if (kp != null) kp.playSound(kp.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
        }
        sw.stats().addDeath(id, victim.getName());
        lastHitBy.remove(id);
        lastHitAt.remove(id);

        int left = match.aliveSet().size();
        match.broadcast("<red>☠</red> " + msg + " <dark_gray>|</dark_gray> <gray>quedan</gray> <white>" + left + "</white>");
        victim.showTitle(Title.title(Text.mm("<red><bold>ELIMINADO"), Text.mm("<gray>Ahora estas espectando"),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(2000), Duration.ofMillis(300))));
    }

    /** Se desconecto o uso /pvplobby estando vivo: cuenta como muerte, y la kill es del ultimo que lo golpeo. */
    void onAbandon(Player p) {
        UUID id = p.getUniqueId();
        UUID last = lastHitBy.remove(id);
        Long at = lastHitAt.remove(id);
        if (last != null && at != null && System.currentTimeMillis() - at <= LAST_HIT_MILLIS && match.isParticipant(last)) {
            kills.merge(last, 1, Integer::sum);
            sw.stats().addKill(last, match.nameOf(last));
        }
        sw.stats().addDeath(id, p.getName());
    }

    /** Victorias y partidas jugadas (los que abandonaron tambien suman partida). */
    void recordResult(UUID winner) {
        for (UUID id : match.participants()) sw.stats().addGame(id, match.nameOf(id));
        if (winner != null) {
            sw.stats().addWin(winner, match.nameOf(winner));
            int k = kills.getOrDefault(winner, 0);
            match.broadcast("<gray>Kills del ganador:</gray> <white>" + k + "</white>");
        }
        sw.stats().saveAsync();
    }

    // =====================================================================
    //  Informacion (scoreboard, espectar, vigilante)
    // =====================================================================

    long maxMillis() {
        long limit = timeLimit > 0 ? timeLimit + cageSeconds() + 120L
                : plugin.getConfig().getLong("match.max-duration-seconds", 1200L);
        return limit * 1000L;
    }

    String statusLine() {
        if (fightStartedAt == 0L) return "En las jaulas";
        return match.aliveSet().size() + " vivos, " + fmt(elapsed());
    }

    private long elapsed() {
        return fightStartedAt == 0L ? 0L : (System.currentTimeMillis() - fightStartedAt) / 1000L;
    }

    public int killsOf(UUID id) { return kills.getOrDefault(id, 0); }

    /** "se cierra en 0:20", "cerrandose (85)" o "84 bloques". */
    private String borderText() {
        if (!borderOn) return "<gray>sin borde";
        if (fightStartedAt == 0L) return "<white>" + (int) borderFrom + " bloques";
        long el = elapsed();
        if (el < borderDelay) return "<yellow>se cierra en " + fmt(borderDelay - el);
        if (el < borderDelay + borderShrink) return "<red>cerrandose <white>(" + (int) Math.round(borderSize()) + ")";
        return "<red>" + (int) Math.round(borderSize()) + " bloques";
    }

    /** Variables del scoreboard (seccion skywars). */
    public Map<String, String> vars(UUID id) {
        Map<String, String> v = new HashMap<>();
        long el = elapsed();
        v.put("%sw_map%", Text.escape(arena.name()));
        v.put("%sw_alive%", String.valueOf(match.aliveSet().size()));
        v.put("%sw_kills%", String.valueOf(killsOf(id)));
        v.put("%sw_time%", fmt(el));
        String refill = "-";
        if (fightStartedAt != 0L && nextRefill < refillTimes.size()) refill = fmt(Math.max(0, refillTimes.get(nextRefill) - el));
        else if (fightStartedAt == 0L && !refillTimes.isEmpty()) refill = fmt(refillTimes.get(0));
        v.put("%sw_refill%", refill);
        v.put("%sw_timeleft%", timeLimit > 0 ? fmt(Math.max(0, timeLimit - el)) : "-");
        v.put("%sw_players%", String.valueOf(islandOf.size()));
        v.put("%sw_border%", borderText());
        v.put("%sw_border_size%", borderOn ? String.valueOf((int) Math.round(borderSize())) : "-");
        boolean alive = match.aliveSet().contains(id);
        v.put("%sw_status%", fightStartedAt == 0L ? "<yellow>En la jaula" : alive ? "<green>Vivo" : "<red>Eliminado");
        return v;
    }

    static String fmt(long seconds) {
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }
}
