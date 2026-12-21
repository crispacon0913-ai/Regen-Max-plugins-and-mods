package com.lostworld.ww2.vehicle;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.ballistics.Ballistics;
import com.lostworld.ww2.model.ModelRender;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Un vehiculo en el mundo. Esta clase tiene lo comun (posicion, giro, piezas, asientos, vida);
 * cada tipo (avion, helicoptero, tanque, torreta) pone su fisica, sus controles y sus armas.
 * Las entidades las crea y mueve VehicleManager.
 */
public abstract class Vehicle implements Ballistics.Target {
    public enum Role { DRIVER, GUNNER, PASSENGER }

    public enum Outcome { OK, CRASH, WATER }

    /** Como se baja alguien: a un costado, en paracaidas, o no puede. */
    public enum Exit { SIDE, PARACHUTE, DENIED }

    public record Tool(String type, String material, String name, int amount) {}

    public static final class SeatSlot {
        public final String name;
        public final Role role;
        final Vector3f point;
        /** Pieza sobre la que va (gira con ella), o null = el vehiculo. */
        final String part;
        final float yawOffset;
        UUID occupant;
        ItemDisplay entity;
        /** Giro del asiento la ultima vez que se movio (para saber si hay que girar la camara). */
        float lastYaw = Float.NaN;

        SeatSlot(String name, Role role, Vector3f point, String part, float yawOffset) {
            this.name = name;
            this.role = role;
            this.point = point;
            this.part = part;
            this.yawOffset = yawOffset;
        }

        public UUID occupant() {
            return occupant;
        }
    }

    public final int id;
    public final VehicleDef def;
    public final World world;
    public final String team, setName;
    public final int slot;
    public final boolean test;
    /** Muestra quieta de /ww2 ver: no se mueve ni se puede usar. */
    public boolean preview;
    /** Holograma de la herramienta de colocar: brilla con este color y no tiene hitbox (null = vehiculo normal). */
    public org.bukkit.Color ghost;
    /** Blanco sin piloto de /ww2 probar blanco. */
    public boolean drone;
    /** Enemigo de la IA (modo defensa): lo maneja un piloto automatico en vez de un jugador. */
    public com.lostworld.ww2.ai.Control ai;

    public double x, y, z;
    public float yaw, pitch, roll;          // pitch como en Minecraft: positivo = nariz abajo
    public double vx, vy, vz;
    public double speed;
    public boolean grounded = true;
    public double health, maxHealth;
    public boolean dead;
    public int emptyTicks;
    public long life;
    public UUID lastDamager;
    public long lastHitTick, lastCrashTick = -100;
    /** Sacado con /ww2 spawn: se queda hasta /ww2 limpiar o hasta que lo destruyan. */
    public boolean spawned;

    final Map<String, ModelRender> renders = new LinkedHashMap<>();
    Interaction hit;
    /** Falta crear parte del modelo o la hitbox (recien aparecido, o su chunk se descargo y volvio). */
    boolean needsEntities = true;
    /** Ticks seguidos vacio y quieto (para dormirlo). */
    int still;
    /** Donde se puso la hitbox la ultima vez (para no teletransportarla si no se movio). */
    double hx = Double.NaN, hy, hz;
    BossBar bar;
    public final List<SeatSlot> seats = new ArrayList<>();

    protected Vehicle(int id, VehicleDef def, Location at, String team, boolean test, String setName, int slot, double hp) {
        this.id = id;
        this.def = def;
        this.world = at.getWorld();
        this.team = team;
        this.test = test;
        this.setName = setName;
        this.slot = slot;
        this.x = at.getX();
        this.y = at.getY() - def.bounds.lowY();
        this.z = at.getZ();
        this.yaw = at.getYaw();
        this.health = this.maxHealth = hp;
    }

    protected SeatSlot addSeat(String name, Role role, Vector3f point, String part, float yawOffset) {
        SeatSlot s = new SeatSlot(name, role, point, part, yawOffset);
        seats.add(s);
        return s;
    }

    // ------------------------------------------------------------------ lo que pone cada tipo

    /** Fisica y punteria de un tick. driver = quien maneja (o null). */
    public abstract Outcome tick(Rules r, Player driver, long tick);

    /** Herramientas (armas) que recibe quien se sienta en ese asiento. */
    public abstract List<Tool> tools(SeatSlot s, Rules r);

    /** Dispara el arma que tiene en la mano. */
    public abstract void fire(VehicleManager m, Player p, SeatSlot s, String tool, Rules r);

    /** Si alguien sentado ahi puede bajarse ahora. */
    public abstract Exit exit(SeatSlot s, Rules r);

    /** Mensaje cuando no se puede bajar. */
    public String exitDenied(SeatSlot s) {
        return "No puedes bajarte ahora.";
    }

    /** Texto de la barra de accion. */
    public abstract String hud(SeatSlot s, Rules r, long tick, long reload);

    /** Instrucciones al sentarse. */
    public abstract String help(SeatSlot s, Rules r);

    /** Se puede subir ahora (por ejemplo el avion quieto en tierra). */
    public String canBoard() {
        return null;
    }

    /** Vuela: choca con otros que vuelan. */
    public boolean airborne() {
        return false;
    }

    /** true = quien va en ese asiento no recibe balas (va adentro); su dano lo recibe el vehiculo. */
    public boolean shields(SeatSlot s) {
        return true;
    }

    /** true = a quien va en ese asiento se le guardan sus cosas y recibe las armas del vehiculo. */
    public boolean takesInventory(SeatSlot s) {
        return s.role != Role.PASSENGER;
    }

    /** true = si explota con gente adentro, mueren (la lancha no: caen al agua). */
    public boolean killsOccupants() {
        return true;
    }

    /** Donde queda quien se baja (null = al costado, en el suelo). */
    public Location exitPoint(SeatSlot s) {
        return null;
    }

    /** Las balas comunes le hacen esta parte del dano (los tanques casi no las sienten). */
    public double bulletFactor(Rules r) {
        return 1;
    }

    /** Las herramientas cambiaron (por ejemplo se recargo una bomba): hay que volver a darlas. */
    public boolean toolsDirty;

    /** Quieto en el suelo, sin nada girando: si esta vacio se puede dormir. */
    public boolean resting() {
        return grounded && Math.abs(speed) < 1e-3 && Math.abs(vx) < 1e-3 && Math.abs(vy) < 1e-3 && Math.abs(vz) < 1e-3;
    }

    /**
     * Los chunks alrededor de (px, pz) que toca el vehiculo estan cargados. La fisica lee bloques un poco mas alla
     * del centro; si uno de esos chunks no estuviera cargado, leerlo lo cargaria de golpe (y eso traba el servidor).
     */
    protected boolean areaLoaded(double px, double pz) {
        double r = 3 + Math.max(Math.max(Math.abs(def.bounds.minX), Math.abs(def.bounds.maxX)),
                Math.max(Math.abs(def.bounds.minZ), Math.abs(def.bounds.maxZ)));
        int x1 = (int) Math.floor(px - r) >> 4, x2 = (int) Math.floor(px + r) >> 4;
        int z1 = (int) Math.floor(pz - r) >> 4, z2 = (int) Math.floor(pz + r) >> 4;
        for (int cx = x1; cx <= x2; cx++)
            for (int cz = z1; cz <= z2; cz++) if (!world.isChunkLoaded(cx, cz)) return false;
        return true;
    }

    /** Despues de un choque que no explota: queda quieto. */
    public void stopAfterCrash() {
        speed = 0;
        vx = vy = vz = 0;
    }

    /** Vida por defecto de este tipo. */
    public abstract double baseHealth(Rules r);

    /** Transformacion de una pieza dentro del vehiculo (las que giran solas o apuntan). */
    protected Matrix4f partLocal(String role) {
        return new Matrix4f();
    }

    /** Hacia donde mira una pieza (para los asientos que giran con ella). */
    protected float partYaw(String role) {
        return 0;
    }

    // ------------------------------------------------------------------ geometria

    public Quaternionf rotation() {
        return new Quaternionf()
                .rotationY((float) Math.toRadians(-yaw))
                .rotateX((float) Math.toRadians(pitch))
                .rotateZ((float) Math.toRadians(roll));
    }

    /** Matriz de una pieza en el mundo (sin la posicion). */
    public Matrix4f partWorld(String role) {
        return new Matrix4f().rotation(rotation()).mul(partLocal(role));
    }

    /** Un punto del mundo pasado a coordenadas del modelo guardado (para marcar puntos sobre la muestra). */
    public Vector3f rawFrom(Location l) {
        Vector3f local = new Vector3f((float) (l.getX() - x), (float) (l.getY() - y), (float) (l.getZ() - z));
        rotation().conjugate().transform(local);
        return def.toRaw(local);
    }

    public Location location() {
        return new Location(world, x, y, z);
    }

    /** Un punto del vehiculo (espacio final) en el mundo. */
    public Location worldPoint(Vector3f local) {
        Vector3f v = rotation().transform(new Vector3f(local));
        return new Location(world, x + v.x, y + v.y, z + v.z);
    }

    /** Un punto que se mueve con una pieza (por ejemplo la boca del canon). */
    public Location worldPoint(Vector3f local, String part) {
        Vector3f v = partWorld(part).transformPosition(new Vector3f(local));
        return new Location(world, x + v.x, y + v.y, z + v.z);
    }

    public Location seatLocation(SeatSlot s, double offsetY) {
        Location l = s.part == null ? worldPoint(s.point) : worldPoint(s.point, s.part);
        l.add(0, offsetY, 0);
        l.setYaw((float) wrap(yaw + s.yawOffset + (s.part == null ? 0 : partYaw(s.part))));
        return l;
    }

    public Vector forward() {
        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
        return new Vector(-Math.sin(yr) * Math.cos(pr), -Math.sin(pr), Math.cos(yr) * Math.cos(pr));
    }

    public Vector velocity() {
        return new Vector(vx, vy, vz);
    }

    public Location center() {
        return worldPoint(def.center());
    }

    @Override
    public BoundingBox hitbox() {
        Location c = center();
        double hw = def.width() / 2, hh = def.height() / 2;
        return new BoundingBox(c.getX() - hw, c.getY() - hh, c.getZ() - hw, c.getX() + hw, c.getY() + hh, c.getZ() + hw);
    }

    /** Tamano de la entidad Interaction (clic derecho para subirse). */
    public float interactionWidth() {
        return (float) Math.min(def.width(), 8);
    }

    public float interactionHeight() {
        return (float) Math.min(def.height(), 6);
    }

    /** true = ese punto esta adentro del vehiculo (flechas). Los barcos miran sus bloques, no la caja entera. */
    public boolean solidAt(Vector p) {
        return hitbox().contains(p);
    }

    /** Lo pone en otro lugar como si apareciera ahi (lo mas bajo del vehiculo en "at"), mirando a at.getYaw(). */
    public void moveTo(Location at) {
        x = at.getX();
        y = at.getY() - def.bounds.lowY();
        z = at.getZ();
        yaw = at.getYaw();
    }

    /** /ww2 ver en el lugar donde se construyo: el origen va justo en "at". */
    public void placeExact(Location at) {
        y = at.getY();
    }

    public Location hitboxBase() {
        Location c = center();
        return new Location(world, c.getX(), c.getY() - def.height() / 2, c.getZ());
    }

    @Override
    public boolean alive() {
        return !dead;
    }

    public SeatSlot seatOf(UUID id) {
        for (SeatSlot s : seats) if (id.equals(s.occupant)) return s;
        return null;
    }

    public SeatSlot driverSeat() {
        for (SeatSlot s : seats) if (s.role == Role.DRIVER) return s;
        return null;
    }

    public boolean empty() {
        for (SeatSlot s : seats) if (s.occupant != null) return false;
        return true;
    }

    public String label() {
        return def.kind.label + " " + def.name;
    }

    /** Altura sobre el suelo de lo mas bajo del vehiculo. */
    public double altitudeOverGround() {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        double bottom = y + def.bounds.lowY();
        for (int d = 0; d < 64; d++) {
            Block b = world.getBlockAt(bx, (int) Math.floor(bottom) - d, bz);
            if (!b.isPassable() || b.getType() == Material.WATER) return bottom - (b.getY() + 1);
        }
        return 64;
    }

    // ------------------------------------------------------------------ utiles para la fisica

    protected static boolean isWater(Block b) {
        return b.getType() == Material.WATER || b.getType() == Material.BUBBLE_COLUMN
                || (b.getBlockData() instanceof org.bukkit.block.data.Waterlogged wl && wl.isWaterlogged() && b.isPassable());
    }

    protected static boolean inside(Block b, double px, double py, double pz) {
        if (b.isPassable()) return false;
        return b.getBoundingBox().contains(px, py, pz);
    }

    protected Block block(double px, double py, double pz) {
        return world.getBlockAt((int) Math.floor(px), (int) Math.floor(py), (int) Math.floor(pz));
    }

    public static double wrap(double a) {
        a %= 360;
        if (a >= 180) a -= 360;
        if (a < -180) a += 360;
        return a;
    }

    public static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
