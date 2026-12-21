package com.lostworld.ww2.vehicle.ship;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.util.SeatMover;
import com.lostworld.ww2.vehicle.kinds.ShipVehicle;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * La gente de la cubierta mientras el barco navega en modo libre. Ningun piso del juego se mueve suave, asi que
 * cada uno va montado en un asiento invisible que el plugin mueve: lo que avanza el barco mas lo que camina con
 * sus teclas, chocando contra la forma guardada del barco ({@link Walk}). Los demas ven un cuerpo con su skin
 * caminando (si esta activado). Cuando el barco queda quieto y derecho, todos se bajan sobre los bloques falsos.
 */
public final class Crew {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.HAND, EquipmentSlot.OFF_HAND};

    static final class Rider {
        final Player p;
        final ItemDisplay seat;
        Mannequin body;
        double x, y, z, hx, hz, vy;
        boolean ground = true, hidInvisible;

        Rider(Player p, ItemDisplay seat) {
            this.p = p;
            this.seat = seat;
        }
    }

    private final ShipManager m;
    private final ShipVehicle ship;
    private final Map<UUID, Rider> riders = new LinkedHashMap<>();
    private int stillTicks;

    Crew(ShipManager m, ShipVehicle ship) {
        this.m = m;
        this.ship = ship;
    }

    public int size() {
        return riders.size();
    }

    public boolean has(Player p) {
        return riders.containsKey(p.getUniqueId());
    }

    boolean ownsSeat(Player p, org.bukkit.entity.Entity seat) {
        Rider r = riders.get(p.getUniqueId());
        return r != null && r.seat.equals(seat);
    }

    /** Va con cuerpo (y con la camara atras): los golpes y balas van al cuerpo, no a donde esta de verdad. */
    boolean hasBody(Player p) {
        Rider r = riders.get(p.getUniqueId());
        return r != null && r.body != null && r.body.isValid();
    }

    /** El jugador al que pertenece ese cuerpo (para pasarle los golpes). */
    Player ownerOf(org.bukkit.entity.Entity body) {
        for (Rider r : riders.values()) if (r.body != null && r.body.equals(body)) return r.p;
        return null;
    }

    // ------------------------------------------------------------------ tick

    void tick(Rules r, long now) {
        Rules.ShipFree fr = r.shipFree;
        if (ship.freeMoving()) {
            stillTicks = 0;
            board(fr);
        } else {
            stillTicks++;
        }
        if (riders.isEmpty()) return;
        Hull.Facing f = ship.hull.facings[0];
        for (Rider rd : new ArrayList<>(riders.values())) {
            Player p = rd.p;
            if (!p.isOnline() || p.isDead() || p.getVehicle() == null || !p.getVehicle().equals(rd.seat)) {
                drop(rd, false);
                continue;
            }
            walk(rd, f, fr);
            if (rd.y < f.minY - 3) {
                drop(rd, true); // se cayo del barco
                continue;
            }
            place(rd, fr, now);
            boolean dry = r.ship.dryInside() && !Double.isNaN(ship.waterTop) && p.getEyeLocation().getY() < ship.waterTop;
            m.onBoard(p, now, dry);
        }
        // quieto y derecho: los bloques falsos ya llegaron, todos a pie
        if (!ship.freeMoving() && stillTicks >= 3) dropAll(true);
    }

    /** Sube a quien esta parado (o cae) sobre el barco: al arrancar, o al saltar a la cubierta mientras navega. */
    private void board(Rules.ShipFree fr) {
        Hull.Facing f = ship.hull.facings[0];
        Location c = ship.center();
        double rad = Math.max(f.maxX - f.minX, f.maxZ - f.minZ) + 4;
        double rad2 = rad * rad;
        for (Player p : ship.world.getPlayers()) {
            if (riders.containsKey(p.getUniqueId()) || p.isInsideVehicle() || p.isDead() || p.isFlying()
                    || p.getGameMode() == GameMode.SPECTATOR) continue;
            Location l = p.getLocation();
            if (l.distanceSquared(c) > rad2) continue;
            double[] cell = ship.toCell(l.getX(), l.getY(), l.getZ());
            if (cell[0] < f.minX - 1 || cell[0] > f.maxX + 2 || cell[2] < f.minZ - 1 || cell[2] > f.maxZ + 2
                    || cell[1] < f.minY - 2 || cell[1] > f.maxY + 4) continue;
            double floor = Walk.support(f, cell[0], cell[1], cell[2], 1.5);
            if (Double.isNaN(floor)) continue;
            mount(p, cell[0], floor, cell[2], fr);
        }
    }

    private void mount(Player p, double cx, double cy, double cz, Rules.ShipFree fr) {
        Location at = ship.fromCell(cx, cy, cz).add(0, fr.seatY(), 0);
        ItemDisplay seat = ship.world.spawn(at, ItemDisplay.class, e -> {
            e.setPersistent(false);
            e.setTeleportDuration(1);
            if (fr.showCarpet()) {
                e.setItemStack(new ItemStack(Material.RED_CARPET));
                e.setTransformation(new Transformation(new Vector3f(0, (float) -fr.seatY() + 0.03f, 0), new Quaternionf(),
                        new Vector3f(1, 1, 1), new Quaternionf()));
            }
        });
        Velocity keep = new Velocity(p);
        if (!seat.addPassenger(p)) {
            seat.remove();
            return;
        }
        Rider rd = new Rider(p, seat);
        rd.x = cx;
        rd.y = cy;
        rd.z = cz;
        keep.into(rd, ship);
        riders.put(p.getUniqueId(), rd);
        m.riding(p, this);
        if (fr.dummy()) showBody(rd);
    }

    /** Lo que venia caminando el jugador, para que al montarse no frene de golpe. */
    private record Velocity(double vx, double vz) {
        Velocity(Player p) {
            this(p.getVelocity().getX(), p.getVelocity().getZ());
        }

        void into(Rider rd, ShipVehicle s) {
            double[] o = s.toCell(s.x, 0, s.z), v = s.toCell(s.x + vx, 0, s.z + vz);
            rd.hx = v[0] - o[0];
            rd.hz = v[2] - o[2];
        }
    }

    /** Un paso de caminar: las teclas del jugador, en la direccion que mira, pasadas a coordenadas del barco. */
    private void walk(Rider rd, Hull.Facing f, Rules.ShipFree fr) {
        Player p = rd.p;
        var in = p.getCurrentInput();
        double fw = (in.isForward() ? 1 : 0) - (in.isBackward() ? 1 : 0);
        double st = (in.isLeft() ? 1 : 0) - (in.isRight() ? 1 : 0);
        double len = Math.sqrt(fw * fw + st * st);
        double spd = in.isSneak() ? fr.sneak() : in.isSprint() && fw > 0 ? fr.sprint() : fr.walk();
        double wx = 0, wz = 0;
        if (len > 0) {
            fw /= len;
            st /= len;
            double a = Math.toRadians(p.getLocation().getYaw());
            wx = (st * Math.cos(a) - fw * Math.sin(a)) * spd;
            wz = (fw * Math.cos(a) + st * Math.sin(a)) * spd;
        }
        // del mundo al barco (solo el giro)
        double[] o = ship.toCell(ship.x, 0, ship.z), v = ship.toCell(ship.x + wx, 0, ship.z + wz);
        double lx = v[0] - o[0], lz = v[2] - o[2];
        double k = rd.ground ? 0.6 : 0.1;
        rd.hx += (lx - rd.hx) * k;
        rd.hz += (lz - rd.hz) * k;
        if (in.isJump() && rd.ground) rd.vy = fr.jump();
        Walk.Result res = Walk.move(f, rd.x, rd.y, rd.z, rd.hx, rd.vy, rd.hz, rd.ground);
        rd.x = res.x;
        rd.y = res.y;
        rd.z = res.z;
        rd.ground = res.ground;
        if (res.hitX) rd.hx = 0;
        if (res.hitZ) rd.hz = 0;
        rd.vy = res.hitY ? 0 : (rd.vy - 0.08) * 0.98;
        if (rd.ground) rd.vy = -0.08;
    }

    private void place(Rider rd, Rules.ShipFree fr, long now) {
        Location feet = ship.fromCell(rd.x, rd.y, rd.z);
        Location seat = feet.clone().add(0, fr.seatY(), 0);
        Location look = rd.p.getLocation();
        if (rd.body != null && rd.body.isValid() && (fr.camBack() > 0 || fr.camUp() > 0)) {
            // camara en tercera persona: el jugador (invisible) va arriba y atras de su cuerpo, segun hacia donde mira
            double a = Math.toRadians(look.getYaw());
            seat.add(Math.sin(a) * fr.camBack(), fr.camUp(), -Math.cos(a) * fr.camBack());
        }
        if (!SeatMover.move(rd.seat, seat)) rd.seat.teleport(seat);
        if (rd.body != null && !rd.body.isValid()) {
            rd.body = null;
            if (rd.hidInvisible) rd.p.removePotionEffect(PotionEffectType.INVISIBILITY);
            rd.hidInvisible = false;
            showEquipment(rd.p);
        }
        if (rd.body != null) {
            feet.setYaw(look.getYaw());
            feet.setPitch(look.getPitch());
            // se mueve como cualquier entidad que camina (sin teletransporte ni eventos): el cliente anima las piernas
            if (!SeatMover.move(rd.body, feet)) rd.body.teleport(feet);
            rd.body.setRotation(look.getYaw(), look.getPitch());
            if (now % 4 == ship.id % 4) {
                copyEquipment(rd.p, rd.body);
                hideEquipment(rd.p);
            }
        }
    }

    // ------------------------------------------------------------------ el cuerpo que ven los demas

    private void showBody(Rider rd) {
        Player p = rd.p;
        Location feet = ship.fromCell(rd.x, rd.y, rd.z);
        feet.setYaw(p.getLocation().getYaw());
        try {
            rd.body = ship.world.spawn(feet, Mannequin.class, b -> {
                b.setPersistent(false);
                b.addScoreboardTag(ShipManager.BODY_TAG);
                b.setGravity(false);
                b.setSilent(true);
                // lo opcional va aparte: si algo falla, igual queda el cuerpo
                safe(() -> b.setProfile(ResolvableProfile.resolvableProfile(p.getPlayerProfile())), "skin");
                safe(() -> b.setImmovable(true), "inamovible");
                safe(() -> b.setCollidable(false), "colision");
                safe(() -> b.setDescription(null), "descripcion");
                safe(() -> b.customName(p.displayName()), "nombre");
                safe(() -> b.setCustomNameVisible(true), "nombre visible");
                safe(() -> b.setMainHand(p.getMainHand()), "mano");
                safe(() -> copyEquipment(p, b), "equipo");
            });
        } catch (RuntimeException ex) {
            m.warnOnce("No se pudo crear el cuerpo que ven los demas al navegar (" + ex + "); la gente se ve sentada.");
            rd.body = null;
        }
        if (rd.body == null || !rd.body.isValid()) {
            rd.body = null;
            return; // sin cuerpo no se esconde al jugador: los demas lo ven sentado
        }
        if (!p.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false, false));
            rd.hidInvisible = true;
        }
        hideEquipment(p);
    }

    private void safe(Runnable r, String what) {
        try {
            r.run();
        } catch (RuntimeException ex) {
            m.warnOnce("Cuerpo al navegar: no se pudo poner " + what + " (" + ex + ").");
        }
    }

    private static void copyEquipment(Player p, Mannequin b) {
        EntityEquipment from = p.getEquipment(), to = b.getEquipment();
        for (EquipmentSlot s : SLOTS) {
            ItemStack it = from.getItem(s);
            if (!it.equals(to.getItem(s))) to.setItem(s, it.clone(), true);
        }
    }

    /** Los demas no ven la armadura ni lo que tiene en la mano el jugador invisible (lo lleva el cuerpo). */
    private static void hideEquipment(Player p) {
        Map<EquipmentSlot, ItemStack> none = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot s : SLOTS) none.put(s, new ItemStack(Material.AIR));
        for (Player v : p.getTrackedBy()) v.sendEquipmentChange(p, none);
    }

    private static void showEquipment(Player p) {
        Map<EquipmentSlot, ItemStack> real = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot s : SLOTS) real.put(s, p.getEquipment().getItem(s));
        for (Player v : p.getTrackedBy()) v.sendEquipmentChange(p, real);
    }

    // ------------------------------------------------------------------ bajarse

    /** Se baja: teleport = queda parado donde iba (sobre los bloques falsos, o cae al agua). */
    void drop(Rider rd, boolean teleport) {
        riders.remove(rd.p.getUniqueId());
        m.notRiding(rd.p, this);
        Player p = rd.p;
        Location feet = ship.fromCell(rd.x, rd.y + 0.02, rd.z);
        m.internal(true);
        try {
            if (p.getVehicle() != null && p.getVehicle().equals(rd.seat)) rd.seat.removePassenger(p);
        } finally {
            m.internal(false);
        }
        rd.seat.remove();
        if (rd.body != null) rd.body.remove();
        if (rd.hidInvisible) p.removePotionEffect(PotionEffectType.INVISIBILITY);
        if (rd.body != null && p.isOnline()) showEquipment(p);
        if (teleport && p.isOnline() && !p.isDead()) {
            Location look = p.getLocation();
            feet.setYaw(look.getYaw());
            feet.setPitch(look.getPitch());
            p.teleport(feet);
            p.setFallDistance(0);
        }
    }

    void dropAll(boolean teleport) {
        for (Rider rd : new ArrayList<>(riders.values())) drop(rd, teleport);
    }

    void forget(UUID id) {
        Rider rd = riders.get(id);
        if (rd != null) drop(rd, false);
    }

    List<Player> players() {
        List<Player> out = new ArrayList<>();
        for (Rider r : riders.values()) out.add(r.p);
        return out;
    }
}
