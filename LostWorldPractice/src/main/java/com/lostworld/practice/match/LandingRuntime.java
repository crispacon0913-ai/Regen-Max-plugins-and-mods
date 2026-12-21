package com.lostworld.practice.match;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.event.EventDef;
import com.lostworld.practice.util.Text;
import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Lanchas de desembarco de un evento. Cada carril tiene un molde de bloques junto al barco:
 * los jugadores se sientan en sus escaleras, la lancha sale (llena o tras la espera), viaja en linea recta
 * convertida en entidades y queda varada en la playa como bloques reales. El boton del carril la devuelve al barco.
 */
public class LandingRuntime {

    enum LaneState { DOCKED, BOARDING, TRAVELING, BEACHED }

    private record Rel(int x, int y, int z) {}

    /** Lo que no es parte de la lancha aunque este dentro del cuboide del molde. */
    private static final Set<Material> BACKGROUND = EnumSet.of(Material.AIR, Material.CAVE_AIR, Material.VOID_AIR,
            Material.WATER, Material.BUBBLE_COLUMN, Material.SEAGRASS, Material.TALL_SEAGRASS, Material.KELP,
            Material.KELP_PLANT, Material.LAVA);

    private final class Lane {
        final int number;
        final EventDef.Lane def;
        final World world;
        final int minX, minY, minZ, maxX, maxY, maxZ;
        final int dx, dz;
        final Map<Rel, BlockData> mold = new LinkedHashMap<>();
        final List<Rel> seats = new ArrayList<>();
        int waterTop;

        LaneState state = LaneState.DOCKED;
        final Map<UUID, ItemDisplay> riders = new LinkedHashMap<>();
        final Map<UUID, Rel> riderSeat = new HashMap<>();
        long boardDeadline;
        ItemDisplay root;
        int tick;
        final Map<Block, BlockData> beachOriginal = new LinkedHashMap<>();

        Lane(int number, EventDef.Lane def, World world) {
            this.number = number;
            this.def = def;
            this.world = world;
            int x1 = (int) Math.floor(def.corner1.x()), y1 = (int) Math.floor(def.corner1.y()), z1 = (int) Math.floor(def.corner1.z());
            int x2 = (int) Math.floor(def.corner2.x()), y2 = (int) Math.floor(def.corner2.y()), z2 = (int) Math.floor(def.corner2.z());
            minX = Math.min(x1, x2); maxX = Math.max(x1, x2);
            minY = Math.min(y1, y2); maxY = Math.max(y1, y2);
            minZ = Math.min(z1, z2); maxZ = Math.max(z1, z2);
            dx = (int) Math.floor(def.landing.x()) - Math.floorDiv(minX + maxX, 2);
            dz = (int) Math.floor(def.landing.z()) - Math.floorDiv(minZ + maxZ, 2);
        }

        boolean inMold(Block b) {
            return b.getWorld().equals(world) && b.getX() >= minX && b.getX() <= maxX && b.getY() >= minY && b.getY() <= maxY
                    && b.getZ() >= minZ && b.getZ() <= maxZ;
        }

        Location seatLocation(Rel r, double offsetX, double offsetZ) {
            return new Location(world, minX + r.x() + 0.5 + offsetX, minY + r.y() + seatHeight, minZ + r.z() + 0.5 + offsetZ);
        }
    }

    private final PracticePlugin plugin;
    private final Match match;
    private final Map<Integer, Lane> lanes = new LinkedHashMap<>();
    private final Material seatBlock;
    private final double seatHeight;
    private final int travelTicks;
    private final long boardingMillis;
    private final long buttonDelayMillis;
    private final Map<UUID, Long> lastButton = new HashMap<>();
    private long firstLandingAt = 0L;
    private BukkitTask task;
    private boolean stopped = false;

    // ---- prueba de un admin solo (/event set lancha EVENTO N test), sin partida ----
    private static final Map<UUID, LandingRuntime> TESTS = new HashMap<>();
    private UUID tester;
    private final BlockTracker testTracker = new BlockTracker();
    private BukkitTask testTimeout;

    /** Prueba en curso de ese jugador (null si no tiene). */
    public static LandingRuntime testOf(UUID id) { return TESTS.get(id); }

    /** Prueba de una lancha: el admin se sienta solo, viaja, queda varada y despues todo vuelve a su lugar. */
    public static String startTest(PracticePlugin plugin, EventDef def, int number, Player p) {
        EventDef.Lane l = def.lanes.get(number);
        if (l == null || !l.complete()) return "A esa lancha le falta el molde (esquina1 y esquina2) o la llegada.";
        if (TESTS.containsKey(p.getUniqueId())) return "Ya estas probando una lancha.";
        for (LandingRuntime t : TESTS.values()) {
            if (t.lanes.containsKey(number) && t.def == def) return "Otro admin esta probando esa lancha.";
        }
        EventDef only = new EventDef(def.id);
        only.lanes.put(number, l);
        LandingRuntime rt = new LandingRuntime(plugin, null, only);
        rt.def = def;
        if (!rt.hasLanes()) return "El mundo de esa lancha no esta cargado.";
        rt.tester = p.getUniqueId();
        rt.start();
        if (rt.lanes.isEmpty()) {
            rt.stop();
            return "El molde de esa lancha esta vacio (revisa las esquinas).";
        }
        TESTS.put(p.getUniqueId(), rt);
        Lane lane = rt.lanes.get(number);
        if (!lane.seats.isEmpty()) rt.sit(p, lane, lane.seats.get(0));
        rt.testTimeout = Bukkit.getScheduler().runTaskLater(plugin, rt::endTest, 20L * 120);
        return null;
    }

    /** Termina la prueba: baja al admin, devuelve los bloques a como estaban y lo deja donde empezo. */
    public void endTest() {
        if (tester == null) return;
        UUID id = tester;
        tester = null;
        TESTS.remove(id);
        if (testTimeout != null) testTimeout.cancel();
        stop();
        testTracker.restoreNow();
        Player p = Bukkit.getPlayer(id);
        if (p != null) Text.info(p, "Prueba de la lancha terminada: todo volvio a su lugar.");
    }

    private EventDef def;

    LandingRuntime(PracticePlugin plugin, Match match, EventDef def) {
        this.plugin = plugin;
        this.match = match;
        this.def = def;
        Material seat = Material.matchMaterial(plugin.getConfig().getString("events.landing.seat-block", "POLISHED_ANDESITE_STAIRS"));
        this.seatBlock = seat != null ? seat : Material.POLISHED_ANDESITE_STAIRS;
        this.seatHeight = plugin.getConfig().getDouble("events.landing.seat-height", 0.3);
        this.travelTicks = Math.max(20, plugin.getConfig().getInt("events.landing.travel-seconds", 13) * 20);
        this.boardingMillis = Math.max(1, plugin.getConfig().getInt("events.landing.boarding-seconds", 10)) * 1000L;
        this.buttonDelayMillis = match == null ? 0L // en la prueba el boton funciona apenas llega
                : Math.max(0, plugin.getConfig().getInt("events.landing.button-delay-seconds", 30)) * 1000L;
        for (Map.Entry<Integer, EventDef.Lane> e : def.lanes.entrySet()) {
            EventDef.Lane l = e.getValue();
            if (!l.complete()) continue;
            World w = Bukkit.getWorld(l.corner1.world());
            if (w == null) continue;
            lanes.put(e.getKey(), new Lane(e.getKey(), l, w));
        }
    }

    boolean hasLanes() { return !lanes.isEmpty(); }

    // =====================================================================
    //  inicio / fin
    // =====================================================================

    void start() {
        for (Lane lane : new ArrayList<>(lanes.values())) {
            snapshot(lane);
            if (lane.mold.isEmpty()) {
                plugin.getLogger().warning("La lancha " + lane.number + " no tiene bloques en su molde: se ignora.");
                lanes.remove(lane.number);
            } else if (lane.seats.isEmpty()) {
                plugin.getLogger().warning("La lancha " + lane.number + " no tiene asientos (" + seatBlock + ") en su molde.");
            }
        }
        if (lanes.isEmpty()) return;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSafe, 1L, 1L);
    }

    void stop() {
        if (stopped) return;
        stopped = true;
        if (task != null) task.cancel();
        for (Lane lane : lanes.values()) {
            for (ItemDisplay seat : lane.riders.values()) removeSeat(seat);
            lane.riders.clear();
            lane.riderSeat.clear();
            removeBoat(lane);
        }
        // los bloques (molde quitado, lancha varada) los restaura el BlockTracker de la partida
    }

    /** Copia del molde tal como esta en el mundo al empezar. */
    private void snapshot(Lane lane) {
        lane.mold.clear();
        lane.seats.clear();
        for (int x = lane.minX; x <= lane.maxX; x++) {
            for (int y = lane.minY; y <= lane.maxY; y++) {
                for (int z = lane.minZ; z <= lane.maxZ; z++) {
                    Block b = lane.world.getBlockAt(x, y, z);
                    if (BACKGROUND.contains(b.getType())) continue;
                    Rel r = new Rel(x - lane.minX, y - lane.minY, z - lane.minZ);
                    lane.mold.put(r, b.getBlockData().clone());
                    if (b.getType() == seatBlock) lane.seats.add(r);
                }
            }
        }
        // nivel del agua alrededor del molde: al salir la lancha, su hueco se llena de agua hasta ahi
        lane.waterTop = lane.minY - 1;
        for (int y = lane.maxY; y >= lane.minY && lane.waterTop < lane.minY; y--) {
            for (int x = lane.minX - 1; x <= lane.maxX + 1 && lane.waterTop < lane.minY; x++) {
                if (isWater(lane.world.getBlockAt(x, y, lane.minZ - 1)) || isWater(lane.world.getBlockAt(x, y, lane.maxZ + 1))) lane.waterTop = y;
            }
            for (int z = lane.minZ; z <= lane.maxZ && lane.waterTop < lane.minY; z++) {
                if (isWater(lane.world.getBlockAt(lane.minX - 1, y, z)) || isWater(lane.world.getBlockAt(lane.maxX + 1, y, z))) lane.waterTop = y;
            }
        }
    }

    private static boolean isWater(Block b) {
        return b.getType() == Material.WATER || b.getType() == Material.BUBBLE_COLUMN;
    }

    // =====================================================================
    //  jugadores: sentarse, bajarse, boton
    // =====================================================================

    boolean isSeated(UUID id) {
        for (Lane lane : lanes.values()) if (lane.riders.containsKey(id)) return true;
        return false;
    }

    private Lane laneOf(UUID id) {
        for (Lane lane : lanes.values()) if (lane.riders.containsKey(id)) return lane;
        return null;
    }

    private String teamKey(UUID id) {
        if (match == null) return null; // prueba: cualquier equipo
        return match.sideOf(id) == Match.Side.A ? "blue" : "red";
    }

    private boolean teamOk(EventDef.Lane l, UUID id) {
        return match == null || l.team.equalsIgnoreCase(teamKey(id));
    }

    private boolean active() { return match == null || match.state() == Match.State.ACTIVE; }

    private boolean playing(UUID id) { return match == null ? tester != null && tester.equals(id) : match.isCombatant(id); }

    private BlockTracker tracker() { return match == null ? testTracker : match.tracker(); }

    private void announce(String mm) {
        if (match != null) {
            match.broadcast(mm);
            return;
        }
        Player p = tester == null ? null : Bukkit.getPlayer(tester);
        if (p != null) p.sendMessage(Text.mm(Text.PREFIX + mm));
    }

    /** Clic sobre un bloque: asiento de una lancha o boton de un carril. true = era nuestro (se cancela el clic). */
    public boolean handleClick(Player p, Block b, boolean right) {
        if (stopped || b == null || !active() || !playing(p.getUniqueId())) return false;
        for (Lane lane : lanes.values()) {
            if (lane.def.button != null && sameBlock(lane, b, lane.def.button)) {
                pressButton(p, lane);
                return false; // el boton se presiona normal (animacion / sonido)
            }
        }
        if (!right) return false;
        for (Lane lane : lanes.values()) {
            if (b.getType() != seatBlock || !lane.inMold(b)) continue;
            Rel r = new Rel(b.getX() - lane.minX, b.getY() - lane.minY, b.getZ() - lane.minZ);
            if (!lane.seats.contains(r)) continue;
            sit(p, lane, r);
            return true;
        }
        return false;
    }

    private static boolean sameBlock(Lane lane, Block b, com.lostworld.practice.util.LocRef r) {
        return b.getWorld().getName().equals(r.world()) && b.getX() == (int) Math.floor(r.x())
                && b.getY() == (int) Math.floor(r.y()) && b.getZ() == (int) Math.floor(r.z());
    }

    private void sit(Player p, Lane lane, Rel seatRel) {
        UUID id = p.getUniqueId();
        if (lane.state != LaneState.DOCKED && lane.state != LaneState.BOARDING) return;
        if (!teamOk(lane.def, id)) {
            p.sendActionBar(Text.mm("<red>Esa lancha es del otro equipo.</red>"));
            return;
        }
        if (isSeated(id) || p.isInsideVehicle()) return;
        if (lane.riderSeat.containsValue(seatRel)) {
            p.sendActionBar(Text.mm("<red>Ese asiento esta ocupado.</red>"));
            return;
        }
        Location at = lane.seatLocation(seatRel, 0, 0);
        at.setYaw(p.getLocation().getYaw());
        ItemDisplay seat = lane.world.spawn(at, ItemDisplay.class, e -> {
            e.setPersistent(false);
            e.setTeleportDuration(2);
        });
        if (!seat.addPassenger(p)) {
            seat.remove();
            return;
        }
        lane.riders.put(id, seat);
        lane.riderSeat.put(id, seatRel);
        lane.state = LaneState.BOARDING;
        lane.boardDeadline = System.currentTimeMillis() + boardingMillis;
        int total = lane.seats.size();
        for (UUID r : lane.riders.keySet()) {
            Player rp = Bukkit.getPlayer(r);
            if (rp != null) rp.sendMessage(Text.mm(Text.PREFIX + "<white>" + Text.escape(p.getName()) + "</white> <gray>subio a la lancha "
                    + lane.number + " (" + lane.riders.size() + "/" + total + ").</gray>"));
        }
        if (lane.riders.size() >= total) depart(lane);
    }

    /** Un jugador intenta bajarse (shift). true = no se le deja (en pleno viaje). */
    public boolean handleDismount(Player p, boolean cancellable) {
        if (stopped) return false;
        Lane lane = laneOf(p.getUniqueId());
        if (lane == null) return false;
        if (lane.state == LaneState.TRAVELING && cancellable) {
            p.sendActionBar(Text.mm("<yellow>Espera a llegar a la playa.</yellow>"));
            return true;
        }
        UUID id = p.getUniqueId();
        ItemDisplay seat = lane.riders.remove(id);
        lane.riderSeat.remove(id);
        if (seat != null) Bukkit.getScheduler().runTask(plugin, () -> removeSeat(seat));
        if (lane.state == LaneState.BOARDING && lane.riders.isEmpty()) lane.state = LaneState.DOCKED;
        return false;
    }

    void handleLeave(Player p) {
        Lane lane = laneOf(p.getUniqueId());
        if (lane == null) return;
        UUID id = p.getUniqueId();
        ItemDisplay seat = lane.riders.remove(id);
        lane.riderSeat.remove(id);
        if (seat != null) removeSeat(seat);
        if (lane.state == LaneState.BOARDING && lane.riders.isEmpty()) lane.state = LaneState.DOCKED;
    }

    private void pressButton(Player p, Lane lane) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        Long last = lastButton.get(id);
        if (last != null && now - last < 1000L) return;
        lastButton.put(id, now);
        if (!teamOk(lane.def, id)) {
            p.sendActionBar(Text.mm("<red>Ese boton es del otro equipo.</red>"));
            return;
        }
        if (firstLandingAt == 0L) {
            p.sendActionBar(Text.mm("<yellow>Los botones se activan " + (buttonDelayMillis / 1000) + "s despues del primer desembarco.</yellow>"));
            return;
        }
        long left = firstLandingAt + buttonDelayMillis - now;
        if (left > 0) {
            p.sendActionBar(Text.mm("<yellow>Este boton se activa en <white>" + ((left + 999) / 1000) + "s</white>.</yellow>"));
            return;
        }
        switch (lane.state) {
            case DOCKED, BOARDING -> p.sendActionBar(Text.mm("<green>La lancha " + lane.number + " ya esta lista en el barco.</green>"));
            case TRAVELING -> p.sendActionBar(Text.mm("<yellow>La lancha " + lane.number + " va en camino.</yellow>"));
            case BEACHED -> {
                restoreBeach(lane);
                placeMold(lane);
                lane.state = LaneState.DOCKED;
                lane.world.playSound(p.getLocation(), Sound.BLOCK_PISTON_EXTEND, 1f, 0.8f);
                if (match == null) {
                    announce("<green>Boton OK: la lancha " + lane.number + " volvio al barco.</green> <gray>Fin de la prueba.</gray>");
                    Bukkit.getScheduler().runTask(plugin, this::endTest);
                }
                for (Player rp : match == null ? List.<Player>of() : match.recipients()) {
                    if (match.isParticipant(rp.getUniqueId()) && lane.def.team.equalsIgnoreCase(teamKey(rp.getUniqueId()))) {
                        rp.sendMessage(Text.mm(Text.PREFIX + "<green>¡Lancha " + lane.number + " lista en el barco!</green> <gray>(la pidio "
                                + Text.escape(p.getName()) + ")</gray>"));
                    }
                }
            }
        }
    }

    // =====================================================================
    //  ciclo de cada lancha
    // =====================================================================

    private void tickSafe() {
        try {
            tick();
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Error en las lanchas del evento", t);
            stop();
        }
    }

    private void tick() {
        if (stopped) return;
        if (match != null && match.state() == Match.State.ENDING) {
            stop();
            return;
        }
        long now = System.currentTimeMillis();
        for (Lane lane : lanes.values()) {
            if (lane.state == LaneState.BOARDING) {
                validateRiders(lane);
                if (lane.riders.isEmpty()) {
                    lane.state = LaneState.DOCKED;
                    continue;
                }
                long left = lane.boardDeadline - now;
                if (left <= 0) {
                    depart(lane);
                    continue;
                }
                if (lane.tick++ % 10 == 0) {
                    for (UUID r : lane.riders.keySet()) {
                        Player rp = Bukkit.getPlayer(r);
                        if (rp != null) rp.sendActionBar(Text.mm("<aqua>Lancha " + lane.number + "</aqua> <gray>| <white>" + lane.riders.size() + "/"
                                + lane.seats.size() + "</white> | sale en <white>" + ((left + 999) / 1000) + "s</white> si nadie mas sube"));
                    }
                }
            } else if (lane.state == LaneState.TRAVELING) {
                move(lane);
            }
        }
    }

    private void validateRiders(Lane lane) {
        for (UUID id : new ArrayList<>(lane.riders.keySet())) {
            Player p = Bukkit.getPlayer(id);
            ItemDisplay seat = lane.riders.get(id);
            boolean ok = p != null && p.isOnline() && seat.isValid() && seat.getPassengers().contains(p)
                    && playing(id);
            if (!ok) {
                lane.riders.remove(id);
                lane.riderSeat.remove(id);
                removeSeat(seat);
            }
        }
    }

    private void depart(Lane lane) {
        validateRiders(lane);
        lane.state = LaneState.TRAVELING;
        lane.tick = 0;
        // el molde se vuelve entidades: se quitan los bloques del costado del barco
        BlockData water = Material.WATER.createBlockData();
        BlockData air = Material.AIR.createBlockData();
        for (Rel r : lane.mold.keySet()) {
            Block b = lane.world.getBlockAt(lane.minX + r.x(), lane.minY + r.y(), lane.minZ + r.z());
            tracker().recordBefore(b);
            b.setBlockData(lane.minY + r.y() <= lane.waterTop ? water : air, false);
        }
        Location origin = new Location(lane.world, lane.minX, lane.minY, lane.minZ);
        lane.root = lane.world.spawn(origin, ItemDisplay.class, e -> {
            e.setPersistent(false);
            e.setTeleportDuration(2);
        });
        Display.Brightness light = new Display.Brightness(0, 15);
        for (Map.Entry<Rel, BlockData> e : lane.mold.entrySet()) {
            Rel r = e.getKey();
            if (hidden(lane, r)) continue; // bloques del interior que no se ven: no hace falta moverlos
            BlockData data = e.getValue();
            BlockDisplay bd = lane.world.spawn(origin, BlockDisplay.class, d -> {
                d.setPersistent(false);
                d.setBlock(data);
                d.setBrightness(light);
                d.setTransformation(new Transformation(new Vector3f(r.x(), r.y(), r.z()), new AxisAngle4f(),
                        new Vector3f(1f, 1f, 1f), new AxisAngle4f()));
            });
            lane.root.addPassenger(bd);
        }
        for (UUID id : lane.riders.keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.sendMessage(Text.mm(Text.PREFIX + "<aqua><bold>¡La lancha " + lane.number + " zarpa!</bold></aqua> <gray>Eres inmortal hasta bajar en la playa.</gray>"));
        }
    }

    private boolean hidden(Lane lane, Rel r) {
        int[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] o : n) {
            BlockData d = lane.mold.get(new Rel(r.x() + o[0], r.y() + o[1], r.z() + o[2]));
            if (d == null || !d.getMaterial().isOccluding()) return false;
        }
        return true;
    }

    private void move(Lane lane) {
        lane.tick++;
        double f = Math.min(1.0, (double) lane.tick / travelTicks);
        double ox = lane.dx * f;
        double oz = lane.dz * f;
        if (lane.root != null && lane.root.isValid()) {
            lane.root.teleport(new Location(lane.world, lane.minX + ox, lane.minY, lane.minZ + oz), TeleportFlag.EntityState.RETAIN_PASSENGERS);
        }
        for (Map.Entry<UUID, ItemDisplay> e : lane.riders.entrySet()) {
            Rel seatRel = lane.riderSeat.get(e.getKey());
            ItemDisplay seat = e.getValue();
            if (seatRel == null || !seat.isValid()) continue;
            Location to = lane.seatLocation(seatRel, ox, oz);
            to.setYaw(seat.getLocation().getYaw());
            seat.teleport(to, TeleportFlag.EntityState.RETAIN_PASSENGERS);
        }
        if (lane.tick % 20 == 0 && lane.root != null) {
            lane.world.playSound(lane.root.getLocation(), Sound.ENTITY_BOAT_PADDLE_WATER, 0.8f, 0.7f);
        }
        if (lane.tick >= travelTicks) arrive(lane);
    }

    private void arrive(Lane lane) {
        lane.state = LaneState.BEACHED; // antes de bajar a nadie (para no bloquear el bajarse)
        // la lancha queda varada como bloques reales (sirve de cobertura)
        int topY = lane.minY;
        for (Map.Entry<Rel, BlockData> e : lane.mold.entrySet()) {
            Rel r = e.getKey();
            Block t = lane.world.getBlockAt(lane.minX + r.x() + lane.dx, lane.minY + r.y(), lane.minZ + r.z() + lane.dz);
            lane.beachOriginal.putIfAbsent(t, t.getBlockData());
            tracker().recordBefore(t);
            t.setBlockData(e.getValue(), false);
            topY = Math.max(topY, t.getY());
        }
        // quien estaba parado justo ahi (p. ej. un rojo) sube encima de la lancha en vez de quedar dentro de los bloques
        for (Player p : lane.world.getPlayers()) {
            if (lane.riders.containsKey(p.getUniqueId())) continue;
            Location l = p.getLocation();
            if (l.getBlockX() >= lane.minX + lane.dx && l.getBlockX() <= lane.maxX + lane.dx && l.getBlockZ() >= lane.minZ + lane.dz
                    && l.getBlockZ() <= lane.maxZ + lane.dz && l.getBlockY() >= lane.minY - 1 && l.getBlockY() <= topY
                    && (!l.getBlock().isPassable() || !l.clone().add(0, 1, 0).getBlock().isPassable())) {
                Location up = l.clone();
                up.setY(topY + 1);
                p.teleport(up);
            }
        }
        // los pasajeros quedan de pie sobre su asiento
        for (Map.Entry<UUID, ItemDisplay> e : new ArrayList<>(lane.riders.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            Rel seatRel = lane.riderSeat.get(e.getKey());
            removeSeat(e.getValue());
            if (p == null || seatRel == null) continue;
            Location stand = new Location(lane.world, lane.minX + seatRel.x() + lane.dx + 0.5, lane.minY + seatRel.y() + 1.0,
                    lane.minZ + seatRel.z() + lane.dz + 0.5, p.getLocation().getYaw(), p.getLocation().getPitch());
            p.teleport(stand);
            p.setFallDistance(0f);
            p.showTitle(net.kyori.adventure.title.Title.title(Text.mm("<gold><bold>¡DESEMBARCO!"),
                    Text.mm("<gray>Bajate por un costado y cubrete")));
        }
        lane.riders.clear();
        lane.riderSeat.clear();
        removeBoat(lane);
        Location c = new Location(lane.world, (lane.minX + lane.maxX) / 2.0 + lane.dx, lane.minY + 1, (lane.minZ + lane.maxZ) / 2.0 + lane.dz);
        lane.world.playSound(c, Sound.BLOCK_WOOD_BREAK, 1.5f, 0.6f);
        if (match == null) {
            announce("<gold>Llego.</gold> <gray>Bajate y mirala; presiona su boton para probarlo"
                    + " (o espera 30 s y la prueba termina sola).</gray>");
            if (testTimeout != null) testTimeout.cancel();
            testTimeout = Bukkit.getScheduler().runTaskLater(plugin, this::endTest, 20L * 30);
            firstLandingAt = System.currentTimeMillis();
            return;
        }
        if (firstLandingAt == 0L) {
            firstLandingAt = System.currentTimeMillis();
            if (buttonDelayMillis > 0) {
                announce("<gold>¡Primer desembarco!</gold> <gray>Los botones de lanchas se activan en <white>"
                        + (buttonDelayMillis / 1000) + "s</white>.</gray>");
            }
        }
    }

    // =====================================================================
    //  bloques y entidades
    // =====================================================================

    private void restoreBeach(Lane lane) {
        for (Map.Entry<Block, BlockData> e : lane.beachOriginal.entrySet()) e.getKey().setBlockData(e.getValue(), false);
        lane.beachOriginal.clear();
    }

    private void placeMold(Lane lane) {
        for (Map.Entry<Rel, BlockData> e : lane.mold.entrySet()) {
            Rel r = e.getKey();
            lane.world.getBlockAt(lane.minX + r.x(), lane.minY + r.y(), lane.minZ + r.z()).setBlockData(e.getValue(), false);
        }
    }

    private void removeBoat(Lane lane) {
        if (lane.root == null) return;
        for (Entity passenger : new ArrayList<>(lane.root.getPassengers())) passenger.remove();
        lane.root.remove();
        lane.root = null;
    }

    private static void removeSeat(ItemDisplay seat) {
        if (seat == null) return;
        seat.eject();
        seat.remove();
    }
}
