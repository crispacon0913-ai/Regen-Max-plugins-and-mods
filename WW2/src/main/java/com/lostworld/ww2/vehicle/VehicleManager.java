package com.lostworld.ww2.vehicle;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.Teams;
import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.ballistics.Ballistics;
import com.lostworld.ww2.model.ModelRender;
import com.lostworld.ww2.util.Msg;
import com.lostworld.ww2.util.SeatMover;
import com.lostworld.ww2.vehicle.kinds.BoatVehicle;
import com.lostworld.ww2.vehicle.kinds.DecorVehicle;
import com.lostworld.ww2.vehicle.kinds.HeliVehicle;
import com.lostworld.ww2.vehicle.kinds.PlaneVehicle;
import com.lostworld.ww2.vehicle.kinds.ShipVehicle;
import com.lostworld.ww2.vehicle.ship.Hull;
import com.lostworld.ww2.vehicle.ship.ShipManager;
import com.lostworld.ww2.vehicle.kinds.TankVehicle;
import com.lostworld.ww2.vehicle.kinds.TurretVehicle;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Todos los vehiculos en juego: crearlos, subir y bajar, inventario, disparos, dano, explosion y el tick.
 * Lo propio de cada tipo (fisica, controles, armas) esta en vehicle/kinds.
 */
public final class VehicleManager implements Ballistics.Hooks {
    private record Saved(ItemStack[] storage, int held) {}

    private static final class Chute {
        final BlockDisplay canopy;
        int ticks;

        Chute(BlockDisplay canopy) {
            this.canopy = canopy;
        }
    }

    private final WW2Plugin plugin;
    private final List<Vehicle> vehicles = new ArrayList<>();
    private final Map<UUID, Vehicle> byHitbox = new HashMap<>();
    private final Map<UUID, Vehicle> seated = new HashMap<>();
    private final Map<UUID, Saved> saved = new HashMap<>();
    private final Map<UUID, Chute> chutes = new HashMap<>();
    private final Map<String, Long> nextShot = new HashMap<>();
    private final Map<UUID, Long> triggerUntil = new HashMap<>();
    private final Map<UUID, Vehicle> tests = new HashMap<>();
    private final Set<UUID> killing = new HashSet<>();
    private final Set<UUID> debug = new HashSet<>();
    private final Ballistics ballistics;
    private final ShipManager ships;
    private final NamespacedKey toolKey;
    private boolean internal;
    private long tick;
    /** Entidades que todavia se pueden crear este tick. */
    private int spawnBudget = 400;
    /** Flechas y tridentes en el aire (para no buscar entidades alrededor de cada vehiculo en cada tick). */
    private final Set<AbstractArrow> flying = new HashSet<>();
    private int nextId = 1;
    private BukkitTask task;
    private final List<Consumer<Vehicle>> onDestroyed = new ArrayList<>();
    /** Objetivos que no son vehiculos (motores de los cruceros): reciben balas y explosiones. */
    private final List<Objective> objectives = new ArrayList<>();
    /** Quien quiere enterarse de donde pegan las balas y explotan las bombas (el barco del modo defensa). */
    private final List<Impacts> impacts = new ArrayList<>();

    public VehicleManager(WW2Plugin plugin) {
        this.plugin = plugin;
        this.ballistics = new Ballistics(this);
        this.ships = new ShipManager(plugin);
        this.toolKey = new NamespacedKey(plugin, "herramienta");
    }

    private Rules r() {
        return plugin.rules();
    }

    private Teams teams() {
        return plugin.teams();
    }

    public void onDestroyed(Consumer<Vehicle> c) {
        onDestroyed.add(c);
    }

    public void offDestroyed(Consumer<Vehicle> c) {
        onDestroyed.remove(c);
    }

    public void addObjective(Objective o) {
        objectives.add(o);
    }

    public void removeObjective(Objective o) {
        objectives.remove(o);
    }

    public void addImpacts(Impacts i) {
        impacts.add(i);
    }

    public void removeImpacts(Impacts i) {
        impacts.remove(i);
    }

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public List<Vehicle> vehicles() {
        return vehicles;
    }

    public ShipManager ships() {
        return ships;
    }

    public boolean internalDismount() {
        return internal;
    }

    public boolean isSeated(Player p) {
        return seated.containsKey(p.getUniqueId());
    }

    public Vehicle vehicleOf(Player p) {
        return seated.get(p.getUniqueId());
    }

    public Vehicle byHitbox(Entity e) {
        return byHitbox.get(e.getUniqueId());
    }

    public boolean killing(Player p) {
        return killing.contains(p.getUniqueId());
    }

    public boolean isTool(ItemStack it) {
        return toolType(it) != null;
    }

    public String toolType(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(toolKey, PersistentDataType.STRING);
    }

    /** El asiento de alguien sentado. */
    public Vehicle.SeatSlot seatOf(Player p) {
        Vehicle v = vehicleOf(p);
        return v == null ? null : v.seatOf(p.getUniqueId());
    }

    /** true = el jugador va adentro y el dano se lo lleva el vehiculo. */
    public boolean shieldedSeat(Player p) {
        Vehicle v = vehicleOf(p);
        Vehicle.SeatSlot s = v == null ? null : v.seatOf(p.getUniqueId());
        return s != null && v.shields(s);
    }

    // ------------------------------------------------------------------ crear / quitar

    /** exact = el origen va justo en "at" (sin apoyar lo mas bajo del vehiculo en el suelo). */
    public Vehicle spawn(VehicleDef d, Location at, String team, boolean test, String setName, int slot, boolean exact) {
        if (d.missing() != null) return null;
        Rules r = r();
        Hull hull = d.kind == Kind.BARCO ? ships.hull(d) : null;
        if (hull != null && hull.empty()) {
            plugin.getLogger().warning("El barco " + d.name + " no tiene bloques por donde caminar (revisa su casco o su pieza colision).");
            return null;
        }
        Vehicle v = switch (d.kind) {
            case AVION -> new PlaneVehicle(nextId++, d, at, team, test, setName, slot, r);
            case HELICOPTERO -> new HeliVehicle(nextId++, d, at, team, test, setName, slot);
            case TANQUE -> new TankVehicle(nextId++, d, at, team, test, setName, slot);
            case TORRETA -> new TurretVehicle(nextId++, d, at, team, test, setName, slot, r);
            case LANCHA -> new BoatVehicle(nextId++, d, at, team, test, setName, slot);
            case DECORADO -> new DecorVehicle(nextId++, d, at, team, test, setName, slot);
            case BARCO -> new ShipVehicle(nextId++, d, at, team, test, setName, slot, hull, ships.newDeck(), r.ship.draft());
        };
        if (exact) v.placeExact(at);
        if (v instanceof ShipVehicle sh) ships.added(sh);
        v.health = v.maxHealth = d.health > 0 ? d.health : v.baseHealth(r);
        spawnEntities(v);
        v.bar = Bukkit.createBossBar(v.label(), BarColor.RED, BarStyle.SEGMENTED_10);
        vehicles.add(v);
        return v;
    }

    /** Prepara el modelo; las entidades se crean en buildEntities (cuando el chunk esta cargado, de a poco). */
    /** Rehace los modelos de los vehiculos en juego de ese tipo (despues de cambiar sus piezas o el pack). */
    public void refreshModels(VehicleDef d) {
        for (Vehicle v : vehicles) {
            if (v.def != d) continue;
            for (ModelRender mr : v.renders.values()) mr.remove();
            v.renders.clear();
            spawnEntities(v);
        }
    }

    private void spawnEntities(Vehicle v) {
        Rules r = r();
        for (VehicleDef.PartData p : v.def.parts.values()) {
            if (p.model.parts.isEmpty()) continue;
            if (v.def.kind == Kind.BARCO && p.role.equals("colision")) continue; // no se ve: solo dice por donde se camina
            boolean still = v.def.kind == Kind.TORRETA && p.role.equals("base");
            // helices y rotores giran mucho por tick: si se mandaran cada 2 ticks el cliente los haria girar al reves
            boolean spins = p.role.equals("helice") || p.role.equals("rotor") || p.role.equals("cola");
            v.renders.put(p.role, new ModelRender(p.model, still ? 0 : r.interpolation, spins ? 1 : r.rotateEvery, v.id));
        }
        v.needsEntities = true;
        buildEntities(v);
    }

    /**
     * Crea lo que le falte al vehiculo (piezas del modelo, hitbox), solo si su chunk esta cargado y sin pasar
     * rendimiento.entidades-por-tick: si hay muchos vehiculos juntos se arman en varios ticks y no todos de golpe.
     */
    private void buildEntities(Vehicle v) {
        if (!entitiesLoaded(v.world, v.x, v.z)) return;
        float view = (float) r().viewRange;
        boolean done = true;
        for (Map.Entry<String, ModelRender> e : v.renders.entrySet()) {
            ModelRender mr = e.getValue();
            if (mr.valid()) continue;
            if (spawnBudget <= 0) {
                done = false;
                break;
            }
            mr.remove();
            mr.spawn(v.location(), v.partWorld(e.getKey()), view, (float) (view * r().smallPartView), r().smallPartSize);
            if (v.ghost != null) mr.glow(v.ghost);
            spawnBudget -= mr.size();
        }
        if (v.ghost == null && (v.hit == null || !v.hit.isValid())) {
            Location hb = v.hitboxBase();
            if (entitiesLoaded(v.world, hb.getX(), hb.getZ())) {
                if (v.hit != null) {
                    byHitbox.remove(v.hit.getUniqueId());
                    v.hit.remove();
                }
                v.hit = v.world.spawn(hb, Interaction.class, e -> {
                    e.setPersistent(false);
                    e.setInteractionWidth(v.interactionWidth());
                    e.setInteractionHeight(v.interactionHeight());
                    e.setResponsive(true);
                });
                byHitbox.put(v.hit.getUniqueId(), v);
                v.hx = hb.getX();
                v.hy = hb.getY();
                v.hz = hb.getZ();
            } else {
                done = false;
            }
        }
        v.needsEntities = !done;
    }

    /** Chunk cargado y con sus entidades listas (no se crean entidades en chunks a medio cargar). */
    private static boolean entitiesLoaded(World w, double x, double z) {
        int cx = (int) Math.floor(x) >> 4, cz = (int) Math.floor(z) >> 4;
        return w.isChunkLoaded(cx, cz) && w.getChunkAt(cx, cz).isEntitiesLoaded();
    }

    /** Siguen todas sus entidades (los displays no se guardan: se pierden si el chunk se descarga). */
    private static boolean entitiesValid(Vehicle v) {
        if (v.ghost == null && (v.hit == null || !v.hit.isValid())) return false;
        for (ModelRender mr : v.renders.values()) if (!mr.valid()) return false;
        return true;
    }

    private void removeModel(Vehicle v) {
        for (ModelRender mr : v.renders.values()) mr.remove();
        v.renders.clear();
        if (v.hit != null) {
            byHitbox.remove(v.hit.getUniqueId());
            v.hit.remove();
            v.hit = null;
        }
    }

    /** Quita el vehiculo sin explotar (fin del set, recarga, prueba abandonada). Los de adentro bajan. */
    public void remove(Vehicle v) {
        if (v.dead) return;
        v.dead = true;
        for (Player pl : occupants(v)) {
            detach(pl, Vehicle.Exit.DENIED, false);
            if (pl.getLocation().getY() - groundBelow(pl.getLocation()) > 4) startParachute(pl);
        }
        removeEntities(v);
        vehicles.remove(v);
        tests.values().remove(v);
    }

    public void removeAll() {
        for (Vehicle v : new ArrayList<>(vehicles)) remove(v);
        for (UUID id : new ArrayList<>(chutes.keySet())) endParachute(id);
        ballistics.clear();
    }

    public void shutdown() {
        if (task != null) task.cancel();
        removeAll();
        ships.shutdown();
    }

    private void removeEntities(Vehicle v) {
        if (v instanceof ShipVehicle sh) ships.removed(sh);
        removeModel(v);
        for (Vehicle.SeatSlot s : v.seats) {
            if (s.entity != null) s.entity.remove();
            s.entity = null;
        }
        if (v.bar != null) v.bar.removeAll();
    }

    public List<Player> occupants(Vehicle v) {
        List<Player> out = new ArrayList<>();
        for (Vehicle.SeatSlot s : v.seats) {
            Player p = s.occupant == null ? null : Bukkit.getPlayer(s.occupant);
            if (p != null) out.add(p);
        }
        return out;
    }

    public List<Vehicle> in(World w) {
        List<Vehicle> out = new ArrayList<>();
        for (Vehicle v : vehicles) if (v.world == w && !v.dead && !v.preview) out.add(v);
        return out;
    }

    // ------------------------------------------------------------------ pruebas

    /** /ww2 probar: aparece donde estas y te sienta para manejarlo. */
    public Vehicle test(Player p, VehicleDef d, boolean air) {
        Vehicle old = tests.remove(p.getUniqueId());
        if (old != null) remove(old);
        if (isSeated(p)) detach(p, Vehicle.Exit.DENIED, false);
        Location at = p.getLocation().clone();
        at.setPitch(0);
        if (air && (d.kind == Kind.AVION || d.kind == Kind.HELICOPTERO)) at.add(0, 40, 0);
        Vehicle v = spawn(d, at, null, true, null, 0, false);
        if (v == null) return null;
        if (air && v instanceof PlaneVehicle pl) {
            pl.grounded = false;
            pl.speed = r().cruise;
        } else if (air && v instanceof HeliVehicle h) {
            h.grounded = false;
            h.rotor = 1;
        }
        tests.put(p.getUniqueId(), v);
        seat(p, v, v.driverSeat());
        return v;
    }

    /** Blanco sin piloto que vuela en circulos 2 minutos (avion o helicoptero). */
    public Vehicle drone(Player p, VehicleDef d) {
        Location at = p.getLocation().clone();
        Vector f = at.getDirection().setY(0);
        if (f.lengthSquared() < 1e-4) f = new Vector(0, 0, 1);
        at.add(f.normalize().multiply(40)).add(0, 30, 0);
        at.setPitch(0);
        Vehicle v = spawn(d, at, null, true, null, 0, false);
        if (v == null) return null;
        v.grounded = false;
        v.drone = true;
        if (v instanceof PlaneVehicle) v.speed = r().cruise;
        if (v instanceof HeliVehicle h) h.rotor = 1;
        return v;
    }

    /**
     * /ww2 spawn: n copias en fila delante del jugador, separadas para que no choquen entre ellas.
     * Nadie se sube solo; se quedan hasta /ww2 limpiar o hasta que las destruyan.
     */
    public List<Vehicle> spawnCopies(Player p, VehicleDef d, int n, String team) {
        Location base = p.getLocation().clone();
        base.setPitch(0);
        Vector f = base.getDirection().setY(0);
        if (f.lengthSquared() < 1e-4) f = new Vector(0, 0, 1);
        f.normalize();
        Vector right = new Vector(-f.getZ(), 0, f.getX());
        double gap = Math.max(d.width(), d.bounds.length()) + 3;
        double ahead = d.bounds.length() / 2 + 3;
        List<Vehicle> out = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            double side = (k - (n - 1) / 2.0) * gap;
            Location at = base.clone().add(f.clone().multiply(ahead)).add(right.clone().multiply(side));
            at.setY(floorAt(at));
            Vehicle v = spawn(d, at, team, true, null, 0, false);
            if (v == null) break;
            v.spawned = true;
            out.add(v);
        }
        return out;
    }

    /** El piso cerca de esa altura: sube si esta metido en un bloque, baja si esta en el aire. */
    private static double floorAt(Location l) {
        World w = l.getWorld();
        int x = l.getBlockX(), z = l.getBlockZ(), y = l.getBlockY();
        for (int k = 0; k < 12 && !w.getBlockAt(x, y, z).isPassable(); k++) y++;
        for (int k = 0; k < 24 && y > w.getMinHeight() && w.getBlockAt(x, y - 1, z).isPassable(); k++) y--;
        return y;
    }

    /** Muestra quieta por 3 minutos con los puntos marcados. exact = en el lugar donde se construyo. */
    public Vehicle preview(Player p, VehicleDef d, Location at, boolean exact) {
        Vehicle old = tests.remove(p.getUniqueId());
        if (old != null) remove(old);
        if (d.kind == Kind.BARCO && !exact) {
            // el barco sale adelante del jugador (si sale encima, quedaria metido adentro de sus bloques)
            Vector f = at.getDirection().setY(0);
            if (f.lengthSquared() < 1e-4) f = new Vector(0, 0, 1);
            at = at.clone().add(f.normalize().multiply(Math.max(d.bounds.length(), d.bounds.maxX - d.bounds.minX) / 2 + 3));
        }
        Vehicle v = spawn(d, at, null, true, null, 0, exact);
        if (v == null) return null;
        v.preview = true;
        tests.put(p.getUniqueId(), v);
        return v;
    }

    /**
     * Holograma de un vehiculo para colocarlo (herramienta de los modos): el modelo brillando con el color del equipo,
     * sin hitbox, que no se puede usar. Se mueve con {@link #ghostMove}.
     */
    public Vehicle ghost(VehicleDef d, Location at, org.bukkit.Color glow) {
        if (d.kind == Kind.BARCO) return null;
        Vehicle v = spawn(d, at, null, true, null, 0, false);
        if (v == null) return null;
        v.preview = true;
        v.ghost = glow;
        for (ModelRender mr : v.renders.values()) mr.glow(glow);
        if (v.hit != null) {
            byHitbox.remove(v.hit.getUniqueId());
            v.hit.remove();
            v.hit = null;
        }
        return v;
    }

    public void ghostMove(Vehicle v, Location at) {
        if (v.dead) return;
        v.moveTo(at);
        v.life = 0;
        for (Map.Entry<String, ModelRender> e : v.renders.entrySet()) e.getValue().update(v.location(), v.partWorld(e.getKey()));
    }

    public Vehicle testOf(Player p) {
        return tests.get(p.getUniqueId());
    }

    // ------------------------------------------------------------------ subir / bajar

    public void board(Player p, Vehicle v, boolean preferBack) {
        if (v.dead || v.preview || v.ai != null || isSeated(p)) return; // a los de la IA no se sube nadie
        String no = v.canBoard();
        if (no != null) {
            actionBar(p, "<red>" + no + "</red>");
            return;
        }
        if (v.team != null) {
            String t = teams().of(p);
            if (t == null ? !teams().noTeamCanBoard : !t.equals(v.team)) {
                actionBar(p, "<red>Ese vehiculo es del otro equipo.</red>");
                return;
            }
        }
        Vehicle.SeatSlot pick = null;
        for (Vehicle.SeatSlot s : v.seats) {
            if (s.occupant != null) continue;
            if (pick == null) pick = s;
            if (preferBack && s.role != Vehicle.Role.DRIVER) {
                pick = s;
                break;
            }
        }
        if (pick == null) {
            actionBar(p, "<red>Ya esta lleno.</red>");
            return;
        }
        seat(p, v, pick);
    }

    private boolean seat(Player p, Vehicle v, Vehicle.SeatSlot s) {
        if (s == null) return false;
        if (p.isInsideVehicle()) {
            internal = true;
            p.leaveVehicle();
            internal = false;
        }
        Location sl = v.seatLocation(s, r().seatOffsetY);
        ItemDisplay seat = v.world.spawn(sl, ItemDisplay.class, e -> {
            e.setPersistent(false);
            e.setTeleportDuration(r().interpolation);
        });
        if (!seat.addPassenger(p)) {
            seat.remove();
            actionBar(p, "<red>No se pudo subir.</red>");
            return false;
        }
        UUID id = p.getUniqueId();
        s.occupant = id;
        s.entity = seat;
        seated.put(id, v);
        if (v.takesInventory(s)) {
            saved.computeIfAbsent(id, k -> new Saved(p.getInventory().getStorageContents().clone(), p.getInventory().getHeldItemSlot()));
            giveTools(p, v, s);
        }
        v.bar.addPlayer(p);
        p.sendMessage(Msg.mm(Msg.PREFIX + v.help(s, r()) + (v.test && v.seats.size() > 1 ? " <gray><white>F</white> cambia de asiento.</gray>" : "")));
        return true;
    }

    /**
     * Saca al jugador: le devuelve su inventario y quita su asiento.
     * fromEvent = lo llama el evento de bajarse (el jugador ya se esta bajando solo).
     */
    public void detach(Player p, Vehicle.Exit mode, boolean fromEvent) {
        UUID id = p.getUniqueId();
        Vehicle v = seated.remove(id);
        if (v == null) return;
        Vehicle.SeatSlot s = v.seatOf(id);
        ItemDisplay seat = s == null ? null : s.entity;
        if (s != null) {
            s.occupant = null;
            s.entity = null;
        }
        restoreInventory(p);
        v.bar.removePlayer(p);
        triggerUntil.remove(id);
        nextShot.keySet().removeIf(k -> k.startsWith(id + ":"));
        Vector push = v.velocity().multiply(0.4);
        Location exitAt = s == null ? null : v.exitPoint(s);
        Location side = exitAt != null ? exitAt : sideOf(v);
        if (!fromEvent) {
            internal = true;
            if (seat != null && p.getVehicle() == seat) seat.removePassenger(p);
            internal = false;
            if (seat != null) seat.remove();
            after(p, mode, push, side);
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (seat != null) seat.remove();
                if (p.isOnline()) after(p, mode, push, side);
            });
        }
    }

    private void after(Player p, Vehicle.Exit mode, Vector push, Location side) {
        if (mode == Vehicle.Exit.SIDE) {
            side.setYaw(p.getLocation().getYaw());
            side.setPitch(p.getLocation().getPitch());
            p.teleport(side);
        } else if (mode == Vehicle.Exit.PARACHUTE) {
            p.setVelocity(push);
            startParachute(p);
        }
    }

    /** Un punto en el suelo al costado del vehiculo para bajarse. */
    private Location sideOf(Vehicle v) {
        double yr = Math.toRadians(v.yaw);
        double dist = v.def.width() / 2 + 1;
        Location l = new Location(v.world, v.x - Math.cos(yr) * dist, v.y + v.def.bounds.lowY() + 0.1, v.z - Math.sin(yr) * dist);
        for (int k = 0; k < 6 && !l.getBlock().isPassable(); k++) l.add(0, 1, 0);
        return l;
    }

    /** F en un vehiculo de prueba: pasa al siguiente asiento libre. */
    public boolean swapSeat(Player p) {
        Vehicle v = vehicleOf(p);
        if (v == null || !v.test) return false;
        Vehicle.SeatSlot now = v.seatOf(p.getUniqueId());
        int start = v.seats.indexOf(now);
        Vehicle.SeatSlot next = null;
        for (int k = 1; k < v.seats.size(); k++) {
            Vehicle.SeatSlot s = v.seats.get((start + k) % v.seats.size());
            if (s.occupant == null) {
                next = s;
                break;
            }
        }
        if (next == null) {
            actionBar(p, "<red>No hay otro asiento libre.</red>");
            return true;
        }
        ItemDisplay old = now.entity;
        now.occupant = null;
        now.entity = null;
        seated.remove(p.getUniqueId());
        restoreInventory(p);
        v.bar.removePlayer(p);
        internal = true;
        if (old != null) {
            old.removePassenger(p);
            old.remove();
        }
        internal = false;
        seat(p, v, next);
        return true;
    }

    // ------------------------------------------------------------------ inventario

    private void giveTools(Player p, Vehicle v, Vehicle.SeatSlot s) {
        p.getInventory().setStorageContents(new ItemStack[36]);
        List<Vehicle.Tool> tools = v.tools(s, r());
        for (int k = 0; k < tools.size() && k < 9; k++) {
            Vehicle.Tool t = tools.get(k);
            if (t != null) p.getInventory().setItem(k, tool(t));
        }
        p.getInventory().setHeldItemSlot(0);
    }

    private void refreshTools(Vehicle v) {
        for (Vehicle.SeatSlot s : v.seats) {
            Player p = s.occupant == null ? null : Bukkit.getPlayer(s.occupant);
            if (p == null || !v.takesInventory(s)) continue;
            List<Vehicle.Tool> tools = v.tools(s, r());
            for (int k = 0; k < tools.size() && k < 9; k++) {
                Vehicle.Tool t = tools.get(k);
                p.getInventory().setItem(k, t == null ? null : tool(t));
            }
        }
    }

    private ItemStack tool(Vehicle.Tool t) {
        Material m = Material.matchMaterial(t.material());
        if (m == null || !m.isItem()) m = Material.STICK;
        ItemStack it = new ItemStack(m, Math.max(1, Math.min(64, t.amount())));
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Msg.mm(t.name()).decoration(TextDecoration.ITALIC, false));
        meta.getPersistentDataContainer().set(toolKey, PersistentDataType.STRING, t.type());
        it.setItemMeta(meta);
        return it;
    }

    private void restoreInventory(Player p) {
        Saved s = saved.remove(p.getUniqueId());
        if (s == null) return;
        p.getInventory().setStorageContents(s.storage());
        p.getInventory().setHeldItemSlot(s.held());
    }

    /** Para PlayerDeathEvent: los objetos guardados del jugador (y deja de guardarlos). */
    public ItemStack[] takeSaved(Player p) {
        Saved s = saved.remove(p.getUniqueId());
        return s == null ? null : s.storage();
    }

    // ------------------------------------------------------------------ paracaidas

    private void startParachute(Player p) {
        endParachute(p.getUniqueId());
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, PotionEffect.INFINITE_DURATION, 0, false, false, true));
        BlockDisplay canopy = p.getWorld().spawn(p.getLocation().add(0, 2.6, 0), BlockDisplay.class, d -> {
            d.setPersistent(false);
            d.setBlock(Material.WHITE_WOOL.createBlockData());
            d.setTeleportDuration(2);
            d.setBrightness(new Display.Brightness(0, 15));
            d.setTransformation(new Transformation(new Vector3f(-1.5f, 0, -1.5f), new AxisAngle4f(),
                    new Vector3f(3f, 0.35f, 3f), new AxisAngle4f()));
        });
        chutes.put(p.getUniqueId(), new Chute(canopy));
        actionBar(p, "<white>Paracaidas abierto</white>");
    }

    private void endParachute(UUID id) {
        Chute c = chutes.remove(id);
        if (c == null) return;
        c.canopy.remove();
        Player p = Bukkit.getPlayer(id);
        if (p != null) p.removePotionEffect(PotionEffectType.SLOW_FALLING);
    }

    public void playerGone(Player p) {
        if (isSeated(p)) detach(p, Vehicle.Exit.DENIED, false);
        endParachute(p.getUniqueId());
        Vehicle t = tests.remove(p.getUniqueId());
        if (t != null) remove(t);
    }

    private void tickChutes() {
        for (Map.Entry<UUID, Chute> e : new ArrayList<>(chutes.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            Chute c = e.getValue();
            c.ticks++;
            if (p == null || p.isDead() || p.isInsideVehicle() || (c.ticks > 10 && (standing(p) || p.isInWater()))) {
                endParachute(e.getKey());
                continue;
            }
            c.canopy.teleport(p.getLocation().add(0, 2.6, 0));
        }
    }

    private static boolean standing(Player p) {
        Location l = p.getLocation();
        return !l.clone().subtract(0, 0.08, 0).getBlock().isPassable();
    }

    private static double groundBelow(Location l) {
        World w = l.getWorld();
        for (int y = l.getBlockY(); y > w.getMinHeight(); y--) {
            if (!w.getBlockAt(l.getBlockX(), y, l.getBlockZ()).isPassable()) return y + 1;
        }
        return w.getMinHeight();
    }

    // ------------------------------------------------------------------ armas

    /** Clic derecho de alguien sentado. Devuelve true si hay que cancelar el clic. */
    public boolean trigger(Player p) {
        Vehicle v = vehicleOf(p);
        if (v == null) return false;
        Vehicle.SeatSlot s = v.seatOf(p.getUniqueId());
        if (s == null || !v.takesInventory(s)) return false;
        triggerUntil.put(p.getUniqueId(), tick + 5);
        tryShoot(p, v);
        return true;
    }

    private void tryShoot(Player p, Vehicle v) {
        if (v == null || v.dead) return;
        String type = toolType(p.getInventory().getItemInMainHand());
        Vehicle.SeatSlot s = v.seatOf(p.getUniqueId());
        if (type == null && debug.contains(p.getUniqueId()) && tick % 20 == 0)
            debug(p.getUniqueId(), "Clic derecho, pero en la mano no tienes un arma del vehiculo.");
        if (type == null || s == null) return;
        v.fire(this, p, s, type, r());
    }

    public boolean ready(Player p, String tool) {
        return nextShot.getOrDefault(p.getUniqueId() + ":" + tool, 0L) <= tick;
    }

    public void cooldown(Player p, String tool, int ticks) {
        nextShot.put(p.getUniqueId() + ":" + tool, tick + ticks);
    }

    private long reloadLeft(Player p) {
        String held = toolType(p.getInventory().getItemInMainHand());
        if (held == null) return 0;
        return Math.max(0, nextShot.getOrDefault(p.getUniqueId() + ":" + held, 0L) - tick);
    }

    public String teamFor(Vehicle v, Player p) {
        return v.team != null ? v.team : p == null ? null : teams().of(p);
    }

    /** Bala comun. inherit = suma la velocidad del vehiculo. */
    /** Naves de ciencia ficcion: pone el rastro de laser de color al disparo. false si el vehiculo no tiene laser. */
    private static boolean applyLaser(Vehicle v, Ballistics.Shot s) {
        String laser = v.def.laser;
        if (laser == null) return false;
        org.bukkit.Color col = switch (laser) {
            case "verde" -> org.bukkit.Color.fromRGB(40, 255, 70);
            case "azul" -> org.bukkit.Color.fromRGB(60, 140, 255);
            case "amarillo" -> org.bukkit.Color.fromRGB(255, 220, 50);
            default -> org.bukkit.Color.fromRGB(255, 35, 35);
        };
        s.trail = org.bukkit.Particle.DUST;
        s.trailData = new org.bukkit.Particle.DustOptions(col, 1.8f);
        s.trailStep = 0.5;
        return true;
    }

    public void gun(Player p, Vehicle v, Rules.Gun g, Vector from, Vector dir, boolean inherit) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        double spread = Math.tan(Math.toRadians(g.spread()));
        Vector d = dir.clone().normalize().add(new Vector(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).multiply(spread * 0.5)).normalize();
        Ballistics.Shot s = new Ballistics.Shot();
        s.world = v.world;
        s.pos = from.clone();
        s.vel = d.multiply(g.speed());
        if (inherit) s.vel.add(v.velocity());
        s.gravity = g.gravity();
        s.life = g.life();
        s.playerDamage = g.playerDamage();
        s.targetDamage = g.planeDamage();
        s.shooter = p == null ? null : p.getUniqueId();
        s.team = teamFor(v, p);
        s.source = v;
        if (applyLaser(v, s)) {
            ballistics.fire(s);
            sound(from.toLocation(v.world), "minecraft:entity.blaze.shoot", 1.0f, 1.9f + (float) rnd.nextDouble() * 0.3f);
            return;
        }
        ballistics.fire(s);
        sound(from.toLocation(v.world), r().soundGun, 1.2f, 1.6f + (float) rnd.nextDouble() * 0.3f);
    }

    public void bomb(Player p, Vehicle v, Location drop, Vector vel, Material look) {
        Ballistics.Shot s = new Ballistics.Shot();
        s.world = v.world;
        s.pos = drop.toVector();
        s.vel = vel;
        s.gravity = r().bombGravity;
        s.drag = 0.99;
        s.life = 400;
        s.explosive = true;
        s.power = r().bombPower;
        s.blastRadius = r().bombRadius;
        s.blastDamage = r().bombPlaneDamage;
        s.shooter = p == null ? null : p.getUniqueId();
        s.team = teamFor(v, p);
        s.source = v;
        s.trail = null;
        ballistics.fireVisible(s, look, 0.6f);
        sound(drop, r().soundBomb, 1.5f, 1f);
    }

    /** Proyectil del canon del tanque: cae un poco y explota al chocar. */
    public void shell(Player p, Vehicle v, Location from, Vector dir) {
        Rules.Tank t = r().tank;
        Rules.Gun g = t.shell();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        double spread = Math.tan(Math.toRadians(g.spread()));
        Vector d = dir.clone().normalize().add(new Vector(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).multiply(spread * 0.5)).normalize();
        Ballistics.Shot s = new Ballistics.Shot();
        s.world = v.world;
        s.pos = from.toVector();
        s.vel = d.multiply(g.speed());
        s.gravity = g.gravity();
        s.life = g.life();
        s.explosive = true;
        s.power = t.shellPower();
        s.blastRadius = t.shellRadius();
        s.blastDamage = t.shellVehicleDamage();
        s.playerDamage = g.playerDamage();
        s.targetDamage = g.planeDamage();
        s.shooter = p == null ? null : p.getUniqueId();
        s.team = teamFor(v, p);
        s.source = v;
        s.trail = Particle.SMOKE;
        ballistics.fireVisible(s, Material.COAL_BLOCK, 0.25f);
        v.world.spawnParticle(Particle.LARGE_SMOKE, from, 10, 0.2, 0.2, 0.2, 0.04);
        v.world.spawnParticle(Particle.FLAME, from, 6, 0.15, 0.15, 0.15, 0.03);
        sound(from, r().soundExplosion, 3f, 1.4f);
    }

    /** Disparo de torreta: antiaerea (estalla cerca de los aviones) o ametralladora. */
    public void turretShot(Player p, Vehicle v, Rules.TurretKind k, Location muzzle, Vector dir) {
        Rules.Gun g = k.gun();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        double spread = Math.tan(Math.toRadians(g.spread()));
        Vector d = dir.clone().add(new Vector(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).multiply(spread * 0.5)).normalize();
        Ballistics.Shot s = new Ballistics.Shot();
        s.world = v.world;
        s.pos = muzzle.toVector();
        s.vel = d.multiply(g.speed());
        s.gravity = g.gravity();
        s.life = g.life();
        s.playerDamage = g.playerDamage();
        s.targetDamage = g.planeDamage();
        s.shooter = p == null ? null : p.getUniqueId();
        s.team = teamFor(v, p);
        s.source = v;
        if (k.proximity() > 0) {
            s.proximity = k.proximity();
            s.armTicks = k.armTicks();
            s.burstAtEnd = true;
            s.burstRadius = k.radius();
            s.burstTargetDamage = g.planeDamage();
            s.burstPlayerDamage = g.playerDamage();
            s.trail = Particle.SMOKE;
            v.world.spawnParticle(Particle.LARGE_SMOKE, muzzle, 6, 0.15, 0.15, 0.15, 0.03);
            v.world.spawnParticle(Particle.FLAME, muzzle, 4, 0.1, 0.1, 0.1, 0.02);
        }
        if (k.proximity() <= 0 && applyLaser(v, s)) {
            ballistics.fire(s);
            sound(muzzle, "minecraft:entity.blaze.shoot", 1.6f, 0.8f + (float) rnd.nextDouble() * 0.3f);
            return;
        }
        ballistics.fire(s);
        sound(muzzle, k.sound(), k.proximity() > 0 ? 2.5f : 1.2f, k.proximity() > 0 ? 1.4f : 1.7f + (float) rnd.nextDouble() * 0.3f);
    }

    public void actionBar(Player p, String mm) {
        p.sendActionBar(Msg.mm(mm));
    }

    // ------------------------------------------------------------------ /ww2 debug

    /** Prende o apaga los mensajes de /ww2 debug. Devuelve si quedo prendido. */
    public boolean toggleDebug(Player p) {
        if (debug.remove(p.getUniqueId())) return false;
        debug.add(p.getUniqueId());
        return true;
    }

    private void debug(UUID shooter, String msg) {
        if (shooter == null || !debug.contains(shooter)) return;
        Player p = Bukkit.getPlayer(shooter);
        if (p != null) p.sendMessage(Msg.mm("<dark_gray>[debug]</dark_gray> <gray>" + msg + "</gray>"));
    }

    private final Map<UUID, Long> debugMissAt = new HashMap<>();

    @Override
    public void debug(Ballistics.Shot shot, String msg) {
        if (shot.shooter == null) return;
        if (msg.startsWith("La bala")) {
            // las que no pegan: una cada medio segundo para no llenar el chat
            if (debugMissAt.getOrDefault(shot.shooter, 0L) > tick) return;
            debugMissAt.put(shot.shooter, tick + 10);
        }
        debug(shot.shooter, msg);
    }

    @Override
    public boolean debugging(Ballistics.Shot shot) {
        return shot.shooter != null && debug.contains(shot.shooter);
    }

    /**
     * Bala contra un jugador. Por defecto cuenta como disparo del jugador (como una flecha: causa PROJECTILE),
     * asi otros plugins (anti reach, combate, kills) lo ven como un disparo a distancia y no como un golpe.
     */
    private void bulletDamage(Ballistics.Shot shot, org.bukkit.entity.LivingEntity victim, Player shooter) {
        hurt(victim, shot.playerDamage, shooter);
    }

    /**
     * Dano de un arma de vehiculo a un jugador o mob, segun armas.dano-como:
     * directo = dano comun (como las bombas de los eventos de LostWorldPractice) y la kill se le anota al que disparo;
     * proyectil = como una flecha del jugador; golpe = como un golpe del jugador.
     */
    public void hurt(org.bukkit.entity.LivingEntity victim, double dmg, Player shooter) {
        if (shooter == null || shooter == victim) {
            victim.damage(dmg);
            return;
        }
        switch (r().damageMode) {
            case "golpe" -> victim.damage(dmg, shooter);
            case "proyectil" -> victim.damage(dmg, org.bukkit.damage.DamageSource.builder(org.bukkit.damage.DamageType.ARROW)
                    .withCausingEntity(shooter).withDirectEntity(shooter).withDamageLocation(shooter.getLocation()).build());
            default -> {
                victim.setKiller(shooter);
                victim.damage(dmg);
            }
        }
    }

    /** Tag de las entidades invisibles que reciben el dano de las armas del datapack en los puntos clave. */
    public static final String TARGET_TAG = "ww2_blanco";
    private boolean exploding;

    /** true mientras ocurre una explosion de un arma de vehiculo (su dano a los objetivos ya se cuenta aparte). */
    public boolean exploding() {
        return exploding;
    }

    /** Equipo de la explosion que esta ocurriendo ahora (para que no lastime a los propios en modo directo). */
    private String blastTeam;

    /** true = esta explosion es de un arma del equipo del jugador: no le hace dano. */
    public boolean blastFriendly(Player victim) {
        return blastTeam != null && !r().friendlyFire && blastTeam.equals(teams().of(victim));
    }

    private void explosion(Location at, double power, boolean fire, Player shooter, String team) {
        blastTeam = team;
        exploding = true;
        try {
            at.getWorld().createExplosion(at.getX(), at.getY(), at.getZ(), (float) power, fire, false, blame(at, power * 2 + 1, shooter));
        } finally {
            blastTeam = null;
            exploding = false;
        }
    }

    /** Antes de una explosion: en modo directo la kill de los que mueran por ella es del que disparo. */
    private Player blame(Location at, double radius, Player shooter) {
        if (shooter == null || !r().damageMode.equals("directo")) return shooter;
        for (Entity e : at.getWorld().getNearbyEntities(at, radius, radius, radius, e -> e instanceof Player && e != shooter)) {
            ((Player) e).setKiller(shooter);
        }
        return null;
    }

    @Override
    public void hitLiving(Ballistics.Shot shot, org.bukkit.entity.LivingEntity victim, Player shooter) {
        if (shot.shooter == null || !debug.contains(shot.shooter)) {
            bulletDamage(shot, victim, shooter);
            return;
        }
        double before = victim.getHealth() + victim.getAbsorptionAmount();
        bulletDamage(shot, victim, shooter);
        double after = victim.isDead() ? 0 : victim.getHealth() + victim.getAbsorptionAmount();
        var last = victim.getLastDamageCause();
        String name = victim.getName();
        if (before - after > 1e-3) {
            debug(shot.shooter, "Le pegaste a <white>" + name + "</white>: dano " + Msg.num(shot.playerDamage) + ", le bajo "
                    + Msg.num(Math.round((before - after) * 10) / 10.0) + " de vida (la armadura absorbe el resto).");
        } else {
            debug(shot.shooter, "Le pegaste a <white>" + name + "</white> pero <red>no le bajo vida</red>: "
                    + (last != null && last.isCancelled() ? "otro plugin cancelo el dano" : "el dano fue 0 o se cancelo")
                    + " (tipo " + r().damageMode + ")"
                    + ". Plugins que escuchan el dano: <white>" + damageListeners() + "</white>.");
        }
    }

    /** Plugins con listeners de dano (para saber quien puede estar cancelando). */
    public static String damageListeners() {
        java.util.TreeSet<String> names = new java.util.TreeSet<>();
        for (var l : org.bukkit.event.entity.EntityDamageEvent.getHandlerList().getRegisteredListeners()) names.add(l.getPlugin().getName());
        for (var l : org.bukkit.event.entity.EntityDamageByEntityEvent.getHandlerList().getRegisteredListeners()) names.add(l.getPlugin().getName());
        return String.join(", ", names);
    }

    // ------------------------------------------------------------------ Ballistics.Hooks

    @Override
    public Iterable<? extends Ballistics.Target> targets(World w) {
        List<Ballistics.Target> out = new ArrayList<>(in(w));
        for (Objective o : objectives) if (o.world() == w && o.alive()) out.add(o);
        return out;
    }

    @Override
    public void hitBlock(Ballistics.Shot shot, Location at) {
        for (Impacts i : new ArrayList<>(impacts)) i.blockHit(shot, at);
    }

    @Override
    public boolean shielded(Entity e) {
        return e instanceof Player p && (shieldedSeat(p) || ships.ridingWithBody(p));
    }

    @Override
    public Entity standIn(Entity e) {
        if (e.getScoreboardTags().contains(TARGET_TAG)) return null; // blanco de un punto clave: las balas de vehiculos pegan en su caja
        if (!e.getScoreboardTags().contains(com.lostworld.ww2.vehicle.ship.ShipManager.BODY_TAG)) return e;
        return ships.bodyOwner(e); // null = cuerpo suelto: no recibe nada
    }

    @Override
    public boolean friendly(UUID shooter, String team, Player victim) {
        if (r().friendlyFire || team == null) return false;
        return team.equals(teams().of(victim));
    }

    @Override
    public void hitTarget(Ballistics.Target t, Ballistics.Shot shot, Location at) {
        if (t instanceof Objective o && shot.targetDamage > 0) {
            at.getWorld().spawnParticle(Particle.CRIT, at, 6, 0.2, 0.2, 0.2, 0.2);
            if (shot.explosive) shot.directHit = o;
            o.hit(shot, shot.targetDamage, at);
            return;
        }
        if (shot.targetDamage <= 0 || !(t instanceof Vehicle v)) return;
        at.getWorld().spawnParticle(Particle.CRIT, at, 6, 0.2, 0.2, 0.2, 0.2);
        Player shooter = shot.shooter == null ? null : Bukkit.getPlayer(shot.shooter);
        double dmg = shot.explosive ? shot.targetDamage : shot.targetDamage * v.bulletFactor(r());
        if (shot.explosive) shot.directHit = v;
        double hp = v.health;
        damage(v, dmg, shooter);
        if (shot.shooter != null && debug.contains(shot.shooter)) {
            if (v.health < hp || v.dead) debug(shot.shooter, "Le pegaste a <white>" + v.label() + "</white>: -" + Msg.num(Math.round(dmg * 10) / 10.0)
                    + (shot.explosive ? "" : v.bulletFactor(r()) < 1 ? " (blindado: las balas le hacen " + Math.round(v.bulletFactor(r()) * 100) + "%)" : "")
                    + ", le quedan " + (int) Math.ceil(Math.max(0, v.health)) + ".");
            else debug(shot.shooter, "Le pegaste a <white>" + v.label() + "</white> pero <red>no le bajo vida</red>: "
                    + (v.team != null && v.team.equals(shooter == null ? null : teams().of(shooter)) && !r().friendlyFire
                    ? "es de tu equipo (" + v.team + ")" : dmg <= 0 ? "esta arma no le hace dano a vehiculos" : "vas sentado en ese vehiculo") + ".");
        }
    }

    @Override
    public void explode(Ballistics.Shot shot, Location at) {
        Player shooter = shot.shooter == null ? null : Bukkit.getPlayer(shot.shooter);
        explosion(at, shot.power, false, shooter, shot.team);
        sound(at, r().soundExplosion, 3f, 1f);
        double rad = Math.max(0.5, shot.blastRadius);
        for (Vehicle v : in(at.getWorld())) {
            if (v == shot.source || v == shot.directHit) continue;
            double d = distance(v.hitbox(), at);
            if (d < rad) damage(v, shot.blastDamage * (1 - d / rad), shooter);
        }
        for (Objective o : new ArrayList<>(objectives)) {
            if (o == shot.directHit || o.world() != at.getWorld() || !o.alive() || !o.accepts(shot)) continue;
            double d = distance(o.hitbox(), at);
            if (d < rad) o.hit(shot, shot.blastDamage * (1 - d / rad), at);
        }
        for (Impacts i : new ArrayList<>(impacts)) i.blast(shot, at, rad);
    }

    @Override
    public void burst(Ballistics.Shot shot, Location at) {
        World w = at.getWorld();
        Player shooter = shot.shooter == null ? null : Bukkit.getPlayer(shot.shooter);
        w.spawnParticle(Particle.EXPLOSION, at, 1, 0, 0, 0, 0, null, true);
        w.spawnParticle(Particle.LARGE_SMOKE, at, 14, 0.6, 0.6, 0.6, 0.02, null, true);
        w.spawnParticle(Particle.FLAME, at, 6, 0.4, 0.4, 0.4, 0.02);
        sound(at, r().soundExplosion, 2.5f, 1.6f);
        double rad = Math.max(0.5, shot.burstRadius);
        for (Vehicle v : in(w)) {
            if (v == shot.source) continue;
            double d = distance(v.hitbox(), at);
            if (d < rad) damage(v, shot.burstTargetDamage * (1 - 0.6 * d / rad), shooter);
        }
        for (Objective o : new ArrayList<>(objectives)) {
            if (o.world() != w || !o.alive() || !o.accepts(shot)) continue;
            double d = distance(o.hitbox(), at);
            if (d < rad) o.hit(shot, shot.burstTargetDamage * (1 - 0.6 * d / rad), at);
        }
        for (Impacts i : new ArrayList<>(impacts)) i.blast(shot, at, rad);
        if (shot.burstPlayerDamage <= 0) return;
        for (Entity e : w.getNearbyEntities(at, rad, rad, rad, e -> e instanceof Player)) {
            Player v = (Player) e;
            if (v.getUniqueId().equals(shot.shooter) || shielded(v) || v.isDead() || friendly(shot.shooter, shot.team, v)) continue;
            double d = v.getLocation().add(0, 1, 0).distance(at);
            if (d >= rad) continue;
            v.setNoDamageTicks(0);
            double dmg = shot.burstPlayerDamage * (1 - d / rad);
            hurt(v, dmg, shooter);
        }
    }

    /** Distancia de un punto a la caja (0 si esta adentro). */
    public static double distance(BoundingBox b, Location at) {
        double dx = Math.max(0, Math.max(b.getMinX() - at.getX(), at.getX() - b.getMaxX()));
        double dy = Math.max(0, Math.max(b.getMinY() - at.getY(), at.getY() - b.getMaxY()));
        double dz = Math.max(0, Math.max(b.getMinZ() - at.getZ(), at.getZ() - b.getMaxZ()));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // ------------------------------------------------------------------ dano

    public void damage(Vehicle v, double amount, Player source) {
        if (v.dead || v.preview || amount <= 0) return;
        Rules r = r();
        if (source != null) {
            if (seated.get(source.getUniqueId()) == v) return;
            if (!r.friendlyFire && v.team != null && v.team.equals(teams().of(source))) return;
            v.lastDamager = source.getUniqueId();
            v.lastHitTick = tick;
        }
        v.health -= amount;
        sound(v.center(), r.soundHit, 0.6f, 1.8f);
        if (v.health <= 0) destroy(v, source);
    }

    private Player recentDamager(Vehicle v) {
        if (v.lastDamager == null || tick - v.lastHitTick > 200) return null;
        return Bukkit.getPlayer(v.lastDamager);
    }

    /** Explota: no rompe bloques, mata a los de adentro y avisa al set para que reaparezca. */
    public void destroy(Vehicle v, Player killer) {
        if (v.dead) return;
        Rules r = r();
        Location c = v.center();
        List<Player> inside = occupants(v);
        boolean turret = v instanceof TurretVehicle;
        v.dead = true;
        for (Player pl : inside) {
            detach(pl, Vehicle.Exit.DENIED, false);
            if (v.killsOccupants() && (!turret || r.turretGunnerDies)) kill(pl, killer);
        }
        removeEntities(v);
        vehicles.remove(v);
        tests.values().remove(v);
        World w = c.getWorld();
        double power = turret ? 3 : r.explosionPower;
        explosion(c, power, r.explosionFire, killer, killer == null ? null : teams().of(killer));
        w.spawnParticle(Particle.EXPLOSION_EMITTER, c, 2, 0.5, 0.5, 0.5, 0);
        w.spawnParticle(Particle.LARGE_SMOKE, c, 40, 1.2, 1, 1.2, 0.05);
        w.spawnParticle(Particle.FLAME, c, 30, 1, 0.8, 1, 0.05);
        sound(c, r.soundExplosion, 4f, 0.7f);
        for (Consumer<Vehicle> listener : new ArrayList<>(onDestroyed)) listener.accept(v);
    }

    private void kill(Player p, Player killer) {
        killing.add(p.getUniqueId());
        try {
            p.setNoDamageTicks(0);
            hurt(p, 100000, killer);
            if (!p.isDead() && p.getHealth() > 0) p.setHealth(0);
        } finally {
            killing.remove(p.getUniqueId());
        }
    }

    /** Golpe cuerpo a cuerpo contra la hitbox (solo les hace dano a las torretas). */
    public void melee(Player attacker, Vehicle v) {
        if (!(v instanceof TurretVehicle)) return;
        double dmg = 1;
        var attr = attacker.getAttribute(org.bukkit.attribute.Attribute.ATTACK_DAMAGE);
        if (attr != null) dmg = attr.getValue();
        dmg *= Math.max(0.1, attacker.getAttackCooldown()) * r().meleeFactor;
        v.world.spawnParticle(Particle.CRIT, attacker.getEyeLocation().add(attacker.getLocation().getDirection().multiply(1.5)), 5, 0.2, 0.2, 0.2, 0.1);
        damage(v, dmg, attacker);
    }

    // ------------------------------------------------------------------ tick

    /** /ww2 rendimiento: cuantas entidades usa cada vehiculo en juego y cuales estan dormidos. */
    public List<String> perfLines() {
        List<String> out = new ArrayList<>();
        int total = 0, asleep = 0, waiting = 0;
        for (Vehicle v : vehicles) {
            if (v.dead) continue;
            int n = 1;
            for (ModelRender mr : v.renders.values()) n += mr.size();
            total += n;
            boolean sleep = v.still > 20 || !v.world.isChunkLoaded((int) Math.floor(v.x) >> 4, (int) Math.floor(v.z) >> 4);
            if (sleep) asleep++;
            if (v.needsEntities) waiting++;
            out.add(" <yellow>#" + v.id + "</yellow> " + v.label() + " <gray>" + n + " entidades"
                    + (v.needsEntities ? ", <gold>esperando su chunk</gold>" : "") + (sleep ? ", dormido" : "") + "</gray>");
        }
        out.add(0, "<gold>" + vehicles.size() + " vehiculos</gold> <gray>- " + total + " entidades de modelo, " + asleep + " dormidos, "
                + waiting + " sin armar (chunk sin cargar)</gray>");
        return out;
    }

    /** Flechas o tridentes recien tirados: se revisan contra los vehiculos hasta que se claven o desaparezcan. */
    public void trackArrow(AbstractArrow a) {
        flying.add(a);
    }

    private void tick() {
        tick++;
        Rules r = r();
        spawnBudget = r.spawnPerTick;
        if (!flying.isEmpty()) flying.removeIf(a -> !a.isValid() || a.isInBlock());
        for (Vehicle v : new ArrayList<>(vehicles)) {
            if (v.dead) continue;
            v.life++;
            // revisa cada 20 ticks (repartido entre vehiculos) si se perdio algo porque el chunk se descargo
            if (!v.needsEntities && tick % 20 == v.id % 20 && !entitiesValid(v)) v.needsEntities = true;
            if (v.needsEntities) buildEntities(v);
            if (v.preview) {
                previewTick(v);
                if (v instanceof ShipVehicle sh) {
                    sh.hold();
                    ships.tickShip(sh, r, tick);
                }
                continue;
            }
            Player driver = null;
            boolean occupied = false;
            for (Vehicle.SeatSlot s : v.seats) {
                Player pl = rider(v, s);
                if (pl != null) occupied = true;
                if (pl != null && s.role == Vehicle.Role.DRIVER) driver = pl;
            }
            if (!occupied && !v.drone && sleeping(v, r)) {
                idle(v);
                if (v instanceof ShipVehicle sh) {
                    sh.hold();
                    ships.tickShip(sh, r, tick);
                }
                continue;
            }
            Vehicle.Outcome o = v.tick(r, driver, tick);
            if (o == Vehicle.Outcome.WATER || (o == Vehicle.Outcome.CRASH && r.crashExplodes)) {
                destroy(v, recentDamager(v));
                continue;
            }
            if (o == Vehicle.Outcome.CRASH) {
                v.stopAfterCrash();
                // un choque sin explotar hace dano una vez, no en cada tick que sigue tocando el bloque
                if (tick - v.lastCrashTick > 20) damage(v, r.crashDamage, null);
                v.lastCrashTick = tick;
                if (v.dead) continue;
            }
            v.still = !occupied && !v.drone && v.resting() ? v.still + 1 : 0;
            moveEntities(v);
            if (v instanceof ShipVehicle sh) ships.tickShip(sh, r, tick);
            arrows(v);
            if (v.toolsDirty) {
                v.toolsDirty = false;
                refreshTools(v);
            }
            engineSound(v, driver, r);
            if (tick % 2 == 0) hud(v, r);
            emptyTimer(v);
            for (Player pl : occupants(v)) {
                if (triggerUntil.getOrDefault(pl.getUniqueId(), 0L) >= tick) tryShoot(pl, v);
            }
        }
        ships.tickEnd(r, tick);
        if (r.planeCollision) collisions();
        ballistics.trail(r().trailRange, r().trailSpacing);
        ballistics.tick();
        tickChutes();
    }

    /**
     * Vacio y quieto hace mas de un segundo: la fisica corre solo una vez por segundo (por si le sacan el piso),
     * y nada mientras su chunk no este cargado (asi no carga chunks ni gasta en vehiculos lejos de todos).
     */
    private boolean sleeping(Vehicle v, Rules r) {
        if (!r.sleepIdle) return false;
        if (!v.world.isChunkLoaded((int) Math.floor(v.x) >> 4, (int) Math.floor(v.z) >> 4)) return true;
        return v.still > 20 && tick % 20 != v.id % 20;
    }

    /** Lo poco que hace un vehiculo dormido. */
    private void idle(Vehicle v) {
        arrows(v);
        if (tick % 20 == v.id % 20) hud(v, r());
        emptyTimer(v);
    }

    private void emptyTimer(Vehicle v) {
        if (v.drone && v.ai == null) {
            if (++v.emptyTicks > 20 * 120) remove(v);
        } else if (v.ai != null) {
            v.emptyTicks = 0;
        } else if (v.test && !v.spawned && v.empty()) {
            if (++v.emptyTicks > (v instanceof TurretVehicle ? 20 * 180 : 200)) remove(v);
        } else {
            v.emptyTicks = 0;
        }
    }

    private void previewTick(Vehicle v) {
        if (v.life > 20 * 180) {
            remove(v);
            return;
        }
        if (tick % 10 != 0) return;
        World w = v.world;
        for (Vehicle.SeatSlot s : v.seats) {
            Location l = v.seatLocation(s, 0).add(0, 0.2, 0);
            w.spawnParticle(s.role == Vehicle.Role.PASSENGER ? Particle.WAX_ON : Particle.HAPPY_VILLAGER, l, 3, 0.1, 0.1, 0.1, 0);
        }
        VehicleDef d = v.def;
        String gunPart = d.has("canon") ? "canon" : d.kind == Kind.TANQUE && d.has("torreta") ? "torreta" : null;
        w.spawnParticle(Particle.FLAME, gunPart != null ? v.worldPoint(d.muzzle(), gunPart) : v.worldPoint(d.muzzle()), 2, 0.03, 0.03, 0.03, 0);
        if (d.kind == Kind.TORRETA || d.kind == Kind.TANQUE) {
            w.spawnParticle(Particle.END_ROD, v.worldPoint(d.pitchPivot()), 1, 0, 0, 0, 0);
            Vector3f ax = d.yawAxis();
            for (int k = 0; k < 4; k++) w.spawnParticle(Particle.ELECTRIC_SPARK, v.worldPoint(new Vector3f(ax.x, ax.y - k * 0.5f, ax.z)), 1, 0, 0, 0, 0);
        }
        if (d.kind == Kind.HELICOPTERO) {
            w.spawnParticle(Particle.END_ROD, v.worldPoint(d.spinCenter("rotor", "rotor-eje")), 1, 0, 0, 0, 0);
            if (d.has("cola")) w.spawnParticle(Particle.END_ROD, v.worldPoint(d.spinCenter("cola", "cola-eje")), 1, 0, 0, 0, 0);
        }
        if (d.kind == Kind.AVION && d.has("helice")) {
            w.spawnParticle(Particle.END_ROD, v.worldPoint(d.spinCenter("helice", "helice-eje")), 1, 0, 0, 0, 0);
        }
        if (v instanceof ShipVehicle sh) shipPreview(sh);
        BoundingBox b = v.hitbox();
        for (int i = 0; i < 8; i++) {
            w.spawnParticle(Particle.ELECTRIC_SPARK, (i & 1) == 0 ? b.getMinX() : b.getMaxX(), (i & 2) == 0 ? b.getMinY() : b.getMaxY(),
                    (i & 4) == 0 ? b.getMinZ() : b.getMaxZ(), 1, 0, 0, 0, 0);
        }
    }

    /** /ww2 ver de un barco: chispitas arriba de cada bloque por donde se camina (los de arriba de todo). */
    private void shipPreview(ShipVehicle s) {
        Hull.Facing f = s.hull.facings[s.q];
        int shown = 0;
        for (Map.Entry<Long, Hull.Cell> e : f.cells.entrySet()) {
            long k = e.getKey();
            int x = Hull.kx(k), y = Hull.ky(k), z = Hull.kz(k);
            if (f.has(x, y + 1, z)) continue;
            double top = e.getValue().shape() == Hull.Shape.BOTTOM ? 0.5 : 1.0;
            s.world.spawnParticle(Particle.WAX_OFF, s.gx + x + 0.5, s.gy + y + top + 0.05, s.gz + z + 0.5, 1, 0, 0, 0, 0);
            if (++shown >= 1500) break;
        }
    }

    /** El jugador sentado si sigue montado; si no (se teletransporto, murio), lo saca. */
    private Player rider(Vehicle v, Vehicle.SeatSlot s) {
        if (s.occupant == null) return null;
        Player pl = Bukkit.getPlayer(s.occupant);
        if (pl == null) {
            seated.remove(s.occupant);
            s.occupant = null;
            if (s.entity != null) s.entity.remove();
            s.entity = null;
            return null;
        }
        if (s.entity == null || !s.entity.isValid() || pl.getVehicle() != s.entity) {
            detach(pl, Vehicle.Exit.DENIED, false);
            return null;
        }
        return pl;
    }

    private void moveEntities(Vehicle v) {
        Location at = v.location();
        if (v instanceof ShipVehicle sh) {
            // el barco salta de a un bloque con la gente encima: el dibujo llega casi enseguida; al girar, gira de a poco
            Rules.Ship sr = r().ship;
            boolean free = sh.nav != null && sh.nav != ShipVehicle.Nav.STEPS;
            for (ModelRender mr : v.renders.values()) {
                mr.moveTicks(free ? r().interpolation : sr.smoothTicks());
                mr.turnTicks(!free && sh.turning > 0 ? Math.max(sr.turnTicks(), r().interpolation) : r().interpolation);
            }
        }
        for (Map.Entry<String, ModelRender> e : v.renders.entrySet()) e.getValue().update(at, v.partWorld(e.getKey()));
        Rules r = r();
        // la torreta con teclas gira la camara del tirador con el arma: ese asiento se teletransporta cuando gira
        boolean carryCamera = v instanceof TurretVehicle && r.turretKeys;
        for (Vehicle.SeatSlot s : v.seats) {
            if (s.entity == null || !s.entity.isValid()) continue;
            Location to = v.seatLocation(s, r.seatOffsetY);
            boolean turned = !Float.isNaN(s.lastYaw) && Math.abs(Vehicle.wrap(to.getYaw() - s.lastYaw)) > 0.01;
            s.lastYaw = to.getYaw();
            if ((carryCamera && turned) || s.occupant == null || !r.smoothSeats || !SeatMover.move(s.entity, to)) s.entity.teleport(to);
        }
        if (v.hit != null && v.hit.isValid() && !(v instanceof TurretVehicle)) {
            Location hb = v.hitboxBase();
            if (Math.abs(hb.getX() - v.hx) > 1e-3 || Math.abs(hb.getY() - v.hy) > 1e-3 || Math.abs(hb.getZ() - v.hz) > 1e-3) {
                v.hit.teleport(hb);
                v.hx = hb.getX();
                v.hy = hb.getY();
                v.hz = hb.getZ();
            }
        }
    }

    private void arrows(Vehicle v) {
        double dmg = v instanceof TurretVehicle ? r().turretArrowDamage : r().arrowDamage;
        if (dmg <= 0) return;
        if (flying.isEmpty()) return;
        BoundingBox box = v.hitbox().expand(0.3);
        for (AbstractArrow a : new ArrayList<>(flying)) {
            if (a.getWorld() != v.world || !a.isValid() || a.isInBlock() || !box.contains(a.getLocation().toVector())) continue;
            if (!v.solidAt(a.getLocation().toVector())) continue;
            Player shooter = a.getShooter() instanceof Player sp ? sp : null;
            if (shooter != null && seated.get(shooter.getUniqueId()) == v) continue;
            boolean toOccupant = false;
            for (Vehicle.SeatSlot s : v.seats) {
                Player pl = s.occupant == null ? null : Bukkit.getPlayer(s.occupant);
                if (pl != null && !v.shields(s) && a.getLocation().distanceSquared(pl.getLocation().add(0, 1, 0)) < 1.5) toOccupant = true;
            }
            if (toOccupant) continue; // va al que esta al descubierto
            a.remove();
            flying.remove(a);
            damage(v, dmg, shooter);
            if (v.dead) return;
        }
    }

    private void collisions() {
        List<Vehicle> air = new ArrayList<>();
        for (Vehicle v : vehicles) if (!v.dead && !v.preview && (v instanceof PlaneVehicle || v instanceof HeliVehicle)) air.add(v);
        for (int a = 0; a < air.size(); a++) {
            Vehicle p = air.get(a);
            for (int b = a + 1; b < air.size(); b++) {
                Vehicle o = air.get(b);
                if (o.world != p.world || (!p.airborne() && !o.airborne()) || (p.ai != null && o.ai != null)) continue;
                if (p.hitbox().overlaps(o.hitbox())) {
                    destroy(p, recentDamager(p));
                    destroy(o, recentDamager(o));
                    return; // la lista cambio; el resto se revisa el proximo tick
                }
            }
        }
    }

    private void engineSound(Vehicle v, Player driver, Rules r) {
        if (v instanceof TurretVehicle || tick % 20 != v.id % 20) return;
        if (driver == null && Math.abs(v.speed) < 0.05 && !v.drone) return;
        float pitch = switch (v.def.kind) {
            case HELICOPTERO -> 1.2f;
            case TANQUE -> 0.35f + (float) Math.abs(v.speed);
            default -> 0.5f + (float) v.speed * 0.6f;
        };
        sound(v.location(), r.soundEngine, 1.5f, pitch);
    }

    private void hud(Vehicle v, Rules r) {
        double frac = Math.max(0, Math.min(1, v.health / v.maxHealth));
        v.bar.setProgress(frac);
        v.bar.setColor(frac > 0.5 ? BarColor.GREEN : frac > 0.25 ? BarColor.YELLOW : BarColor.RED);
        v.bar.setTitle(v.label() + "  -  vida " + (int) Math.ceil(v.health) + "/" + (int) v.maxHealth);
        for (Vehicle.SeatSlot s : v.seats) {
            Player p = s.occupant == null ? null : Bukkit.getPlayer(s.occupant);
            if (p == null) continue;
            p.sendActionBar(Msg.mm(v.hud(s, r, tick, reloadLeft(p))));
        }
    }

    private static final Map<String, org.bukkit.Sound> SOUNDS = new HashMap<>();

    /**
     * Los sonidos de Minecraft se mandan como sonido del juego (los entienden Java y Bedrock por Geyser);
     * los de un resource pack, por su nombre.
     */
    /** /ww2 sonidos: toca cada sonido del config al lado del jugador y dice si es de Minecraft o de un pack. */
    public List<String> testSounds(Player p) {
        Rules r = r();
        String[][] list = {{"ametralladora", r.soundGun}, {"bomba-cae", r.soundBomb}, {"motor", r.soundEngine},
                {"explosion", r.soundExplosion}, {"impacto-avion", r.soundHit}, {"torreta antiaerea", r.aa.sound()}, {"torreta ametralladora", r.mg.sound()}};
        List<String> out = new ArrayList<>();
        for (int k = 0; k < list.length; k++) {
            String name = list[k][0], key = list[k][1];
            String what;
            if (key == null || key.isBlank()) what = "<red>vacio (no suena)</red>";
            else {
                NamespacedKey nk = NamespacedKey.fromString(key.trim().toLowerCase(java.util.Locale.ROOT));
                what = "<white>" + Msg.esc(key) + "</white> " + (nk != null && org.bukkit.Registry.SOUND_EVENT.get(nk) != null
                        ? "<green>(de Minecraft)</green>" : "<yellow>(no es de Minecraft: solo suena con un resource pack que lo tenga)</yellow>");
            }
            out.add(" <gray>" + name + ":</gray> " + what);
            final String fk = key;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) sound(p.getLocation(), fk, 1f, 1f);
            }, 1L + k * 20L);
        }
        return out;
    }

    private static void sound(Location at, String key, float volume, float pitch) {
        if (key == null || key.isBlank() || at.getWorld() == null) return;
        String k = key.trim().toLowerCase(java.util.Locale.ROOT);
        org.bukkit.Sound vanilla = SOUNDS.computeIfAbsent(k, n -> {
            NamespacedKey nk = NamespacedKey.fromString(n);
            return nk == null ? null : org.bukkit.Registry.SOUND_EVENT.get(nk);
        });
        if (vanilla != null) at.getWorld().playSound(at, vanilla, org.bukkit.SoundCategory.MASTER, volume, pitch);
        else at.getWorld().playSound(at, key.trim(), org.bukkit.SoundCategory.MASTER, volume, pitch);
    }
}
