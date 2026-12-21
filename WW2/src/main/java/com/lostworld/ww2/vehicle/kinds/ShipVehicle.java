package com.lostworld.ww2.vehicle.kinds;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.vehicle.Vehicle;
import com.lostworld.ww2.vehicle.VehicleDef;
import com.lostworld.ww2.vehicle.VehicleManager;
import com.lostworld.ww2.vehicle.ship.Crew;
import com.lostworld.ww2.vehicle.ship.Deck;
import com.lostworld.ww2.vehicle.ship.Hull;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

import java.util.List;

/**
 * Barco caminable, con la logica de Movecraft: avanza de a un bloque entero y gira de 90 en 90 grados, y en cada
 * paso la gente parada encima se corre exactamente lo mismo. Lo que se ve es el casco (displays o modelo del pack);
 * lo que se pisa son bloques falsos invisibles que solo reciben los jugadores cerca (ver {@link Deck}).
 * <p>
 * Timon: W/S suben y bajan la velocidad (se queda en la que dejes), espacio frena, A/D giran 90 grados.
 */
public final class ShipVehicle extends Vehicle {
    public final Hull hull;
    public final Deck deck;
    /** Hacia donde mira: 0..3 (yaw = q * 90). */
    public int q;
    /** Punto de grilla: el barco esta en (g - shift de su direccion). */
    public int gx, gy, gz;
    /** Superficie del agua donde flota (y del primer bloque sin agua), o NaN en tierra. */
    public double waterTop = Double.NaN;
    public boolean aground;
    /** Cuanto avanzo hacia el proximo bloque (-1 a 1, con signo: negativo = reversa). */
    private double slide;
    /** El dibujo se desliza entre bloque y bloque (el piso y la gente igual saltan de a uno). */
    private boolean smoothDraw = true;
    private int turnWait;
    /** Piloto automatico (/ww2 piloto): velocidad a mantener sin nadie en el timon (NaN = apagado). */
    public double autoSpeed = Double.NaN;
    /** Piloto automatico: gira a la derecha cada tantos bloques (0 = solo al encallar). */
    public int autoTurnEvery;
    private int autoSteps;
    /** Ticks que le quedan al dibujo para terminar de girar. */
    public int turning;

    /**
     * Como navega: STEPS = de a un bloque (Movecraft). En modo libre: ALIGNED = quieto y derecho (bloques falsos,
     * se camina normal), FREE = andando a cualquier angulo (la gente va montada), ALIGNING = acomodandose a 90.
     */
    public enum Nav { STEPS, ALIGNED, FREE, ALIGNING }

    public Nav nav;
    /** La gente que va montada caminando sobre la forma del barco mientras navega (la pone ShipManager). */
    public Crew crew;
    private double turnVel;
    private int stillTicks;
    private int alignQ, alignGx, alignGz;
    private double alignX, alignZ;
    private double autoTurnLeft, autoDist;
    /** Centros de las celdas del borde (espacio de celdas, mirando a 0): con esto se ve si choca. */
    private double[] edge;

    // lo que paso este tick (Deck lo usa para llevar a la gente)
    public int prevQ, prevGx, prevGy, prevGz;
    public int stepX, stepZ, turned;
    public double pivotX, pivotZ, shiftX, shiftZ;

    public ShipVehicle(int id, VehicleDef def, Location at, String team, boolean test, String setName, int slot, Hull hull, Deck deck, double draft) {
        super(id, def, at, team, test, setName, slot, 0);
        this.hull = hull;
        this.deck = deck;
        addSeat("timon", Role.DRIVER, def.driverSeat(), null, 0);
        q = Math.floorMod(Math.round(at.getYaw() / 90f), 4);
        yaw = q * 90f;
        Hull.Facing f = hull.facings[q];
        double bottom = at.getY();
        double water = surface(at.getX(), at.getZ(), at.getY());
        if (!Double.isNaN(water)) {
            waterTop = water;
            bottom = water - draft;
        }
        gx = (int) Math.round(at.getX() + f.shift.x);
        gz = (int) Math.round(at.getZ() + f.shift.z);
        gy = (int) Math.round(bottom) - f.minY;
        place();
        remember();
    }

    /** x, y, z a partir del punto de grilla. */
    private void place() {
        Vector3f s = hull.facings[q].shift;
        x = gx - s.x;
        y = gy - s.y;
        z = gz - s.z;
        if (smoothDraw && slide != 0) {
            int[] d = Hull.DIRS[q];
            x += d[0] * slide;
            z += d[1] * slide;
        }
    }

    /** Tick sin fisica (dormido o muestra): no se movio. */
    public void hold() {
        remember();
        stepX = stepZ = turned = 0;
    }

    private void remember() {
        prevQ = q;
        prevGx = gx;
        prevGy = gy;
        prevGz = gz;
    }

    @Override
    public void placeExact(Location at) {
        Vector3f s = hull.facings[q].shift;
        gx = (int) Math.round(at.getX() + s.x);
        gy = (int) Math.round(at.getY() + s.y);
        gz = (int) Math.round(at.getZ() + s.z);
        place();
        remember();
    }

    /** Superficie del agua bajo ese punto (y del primer bloque sin agua), o NaN. */
    private double surface(double px, double pz, double nearY) {
        int bx = (int) Math.floor(px), bz = (int) Math.floor(pz), top = (int) Math.floor(nearY) + 3;
        for (int yy = top; yy >= top - 12; yy--) {
            if (!world.isChunkLoaded(bx >> 4, bz >> 4)) return Double.NaN;
            Block b = world.getBlockAt(bx, yy, bz);
            if (isWater(b) && !isWater(world.getBlockAt(bx, yy + 1, bz))) return yy + 1;
        }
        return Double.NaN;
    }

    @Override
    public double baseHealth(Rules r) {
        return r.ship.health();
    }

    @Override
    public boolean shields(SeatSlot s) {
        return false;
    }

    @Override
    public boolean exposesOccupants() {
        return true;
    }

    @Override
    public boolean takesInventory(SeatSlot s) {
        return false;
    }

    @Override
    public boolean killsOccupants() {
        return false;
    }

    /** Nadie sentado y nadie caminando encima. */
    @Override
    public boolean empty() {
        return super.empty() && deck.aboard() == 0 && (crew == null || crew.size() == 0);
    }

    // ------------------------------------------------------------------ fisica

    @Override
    public Outcome tick(Rules r, Player driver, long tick) {
        if (nav == null) nav = r.shipFree.on() ? Nav.ALIGNED : Nav.STEPS;
        if (nav != Nav.STEPS) return tickFree(r, driver);
        return tickSteps(r, driver);
    }

    private Outcome tickSteps(Rules r, Player driver) {
        Rules.Ship sr = r.ship;
        remember();
        stepX = stepZ = turned = 0;
        if (turning > 0) turning--;
        if (turnWait > 0) turnWait--;
        boolean fwd = false, back = false, left = false, right = false, stop = false;
        if (driver != null) {
            var in = driver.getCurrentInput();
            fwd = in.isForward();
            back = in.isBackward();
            left = in.isLeft();
            right = in.isRight();
            stop = in.isJump();
        }
        if (stop) speed = speed > 0 ? Math.max(0, speed - sr.accel() * 4) : Math.min(0, speed + sr.accel() * 4);
        else if (fwd) speed = Math.min(sr.maxSpeed(), speed + sr.accel());
        else if (back) speed = Math.max(-sr.reverse(), speed - sr.accel());
        else if (driver == null && !Double.isNaN(autoSpeed)) {
            speed = speed < autoSpeed ? Math.min(autoSpeed, speed + sr.accel()) : Math.max(autoSpeed, speed - sr.accel());
            // da vueltas solo: gira cada tantos bloques, o al chocar
            if (turnWait <= 0 && ((autoTurnEvery > 0 && autoSteps >= autoTurnEvery) || aground)) {
                turnWait = sr.turnCooldown();
                if (turn(1, sr) || turn(-1, sr)) {
                    autoSteps = 0;
                    aground = false;
                }
            }
        } else if (driver == null) speed = speed > 0 ? Math.max(0, speed - sr.accel()) : Math.min(0, speed + sr.accel());
        if (Double.isNaN(waterTop)) speed = 0; // en tierra no navega

        if ((left ^ right) && turnWait <= 0) {
            turnWait = sr.turnCooldown();
            if (!turn(right ? 1 : -1, sr)) aground = true;
        }

        aground = aground && Math.abs(speed) < 1e-3;
        smoothDraw = sr.smoothDraw();
        slide += speed;
        if (slide >= 1 || slide <= -1) {
            boolean ahead = slide > 0;
            if (!step(ahead ? q : (q + 2) % 4)) {
                aground = true;
                speed = 0;
                slide = 0;
            } else {
                slide += ahead ? -1 : 1;
                aground = false;
                autoSteps++;
            }
        } else if (Math.abs(speed) < 1e-3 && slide != 0) {
            // parado entre dos bloques: el dibujo vuelve despacio al bloque donde esta el piso
            slide = Math.abs(slide) < 0.05 ? 0 : slide * 0.85;
        }
        place();
        int[] d = Hull.DIRS[q];
        vx = d[0] * speed;
        vz = d[1] * speed;
        vy = 0;
        grounded = true;
        pitch = 0;
        roll = 0;

        if (Math.abs(speed) > 0.05 && life % 3 == 0 && !Double.isNaN(waterTop)) {
            Hull.Facing f = hull.facings[q];
            int back0 = speed > 0 ? -1 : 1;
            // espuma detras y a los costados de la popa
            double sx = gx + (d[0] != 0 ? (back0 * d[0] > 0 ? f.maxX + 1 : f.minX) : (f.minX + f.maxX + 1) / 2.0);
            double sz = gz + (d[1] != 0 ? (back0 * d[1] > 0 ? f.maxZ + 1 : f.minZ) : (f.minZ + f.maxZ + 1) / 2.0);
            Location stern = new Location(world, sx, waterTop, sz);
            world.spawnParticle(Particle.SPLASH, stern, 14, 1.2, 0.05, 1.2, 0);
            world.spawnParticle(Particle.BUBBLE_POP, stern, 4, 0.8, 0.05, 0.8, 0.02);
        }
        return Outcome.OK;
    }


    // ------------------------------------------------------------------ modo libre

    /** Seno y coseno del giro actual (para pasar entre el mundo y las coordenadas del barco). */
    private double sin, cos = 1;
    private float trigYaw = Float.NaN;

    private void trig() {
        if (trigYaw == yaw) return;
        trigYaw = yaw;
        double a = Math.toRadians(yaw);
        sin = Math.sin(a);
        cos = Math.cos(a);
    }

    /** Navegando a cualquier angulo (la gente va montada, no hay bloques falsos). */
    public boolean freeMoving() {
        return nav == Nav.FREE || nav == Nav.ALIGNING;
    }

    /** Un punto del mundo en espacio de celdas del barco (mirando a 0). */
    public double[] toCell(double wx, double wy, double wz) {
        trig();
        Vector3f s0 = hull.facings[0].shift;
        double dx = wx - x, dz = wz - z;
        return new double[]{dx * cos + dz * sin - s0.x, wy - y - s0.y, -dx * sin + dz * cos - s0.z};
    }

    /** Un punto en espacio de celdas del barco pasado al mundo. */
    public Location fromCell(double cx, double cy, double cz) {
        trig();
        Vector3f s0 = hull.facings[0].shift;
        double lx = cx + s0.x, lz = cz + s0.z;
        return new Location(world, x + lx * cos - lz * sin, y + cy + s0.y, z + lx * sin + lz * cos);
    }

    private Outcome tickFree(Rules r, Player driver) {
        Rules.Ship sr = r.ship;
        Rules.ShipFree fr = r.shipFree;
        remember();
        stepX = stepZ = turned = 0;
        turning = 0;
        boolean fwd = false, back = false, left = false, right = false, stop = false;
        if (driver != null) {
            var in = driver.getCurrentInput();
            fwd = in.isForward();
            back = in.isBackward();
            left = in.isLeft();
            right = in.isRight();
            stop = in.isJump();
        }
        boolean auto = driver == null && !Double.isNaN(autoSpeed);
        if (stop) speed = speed > 0 ? Math.max(0, speed - sr.accel() * 4) : Math.min(0, speed + sr.accel() * 4);
        else if (fwd) speed = Math.min(sr.maxSpeed(), speed + sr.accel());
        else if (back) speed = Math.max(-sr.reverse(), speed - sr.accel());
        else if (auto) speed = speed < autoSpeed ? Math.min(autoSpeed, speed + sr.accel()) : Math.max(autoSpeed, speed - sr.accel());
        else if (driver == null) speed = speed > 0 ? Math.max(0, speed - sr.accel()) : Math.min(0, speed + sr.accel());

        double want = (right ? 1 : 0) - (left ? 1 : 0);
        if (auto) {
            if (autoTurnEvery > 0 && autoDist >= autoTurnEvery && autoTurnLeft <= 0) {
                autoTurnLeft = 90;
                autoDist = 0;
            }
            if (aground && autoTurnLeft <= 0) autoTurnLeft = 45;
            if (autoTurnLeft > 0) want = 1;
        }
        if (Double.isNaN(waterTop)) {
            speed = 0; // en tierra no navega
            want = 0;
        }
        double target = want * fr.turnRate();
        turnVel += Math.max(-fr.turnAccel(), Math.min(fr.turnAccel(), target - turnVel));
        if (want == 0 && Math.abs(turnVel) < 1e-3) turnVel = 0;
        boolean moving = Math.abs(speed) > 1e-3 || turnVel != 0;
        boolean asked = fwd || back || want != 0 || (auto && Math.abs(autoSpeed) > 1e-3);

        if (nav == Nav.ALIGNED && moving) {
            nav = Nav.FREE; // ShipManager saca los bloques falsos y monta a la gente
            stillTicks = 0;
        }
        if (nav == Nav.ALIGNING && asked) nav = Nav.FREE;

        if (nav == Nav.FREE) {
            float ny = (float) wrap(yaw + turnVel);
            double a = Math.toRadians(ny);
            double nx = x - Math.sin(a) * speed, nz = z + Math.cos(a) * speed;
            if (fits(nx, nz, ny)) {
                set(nx, nz, ny);
                aground = false;
            } else if (turnVel != 0 && fits(x, z, ny)) {
                set(x, z, ny);
                speed = 0;
                aground = true;
            } else {
                speed = 0;
                turnVel = 0;
                aground = true;
            }
            if (autoTurnLeft > 0) autoTurnLeft -= Math.abs(turnVel);
            autoDist += Math.abs(speed);
            stillTicks = moving ? 0 : stillTicks + 1;
            if (stillTicks >= fr.alignDelay()) startAlign();
        } else if (nav == Nav.ALIGNING) {
            alignStep(fr);
        }

        trig();
        vx = -sin * speed;
        vz = cos * speed;
        vy = 0;
        grounded = true;
        pitch = 0;
        roll = 0;
        if (Math.abs(speed) > 0.05 && life % 3 == 0 && !Double.isNaN(waterTop)) {
            Hull.Facing f = hull.facings[0];
            double back0 = speed > 0 ? f.minZ - 0.5 : f.maxZ + 1.5;
            Location stern = fromCell((f.minX + f.maxX + 1) / 2.0, 0, back0);
            stern.setY(waterTop);
            world.spawnParticle(Particle.SPLASH, stern, 14, 1.2, 0.05, 1.2, 0);
            world.spawnParticle(Particle.BUBBLE_POP, stern, 4, 0.8, 0.05, 0.8, 0.02);
        }
        return Outcome.OK;
    }

    private void set(double nx, double nz, float ny) {
        x = nx;
        z = nz;
        yaw = ny;
        trig();
    }

    /** El casco en esa posicion y giro no toca nada solido del mundo (mira las celdas del borde). */
    private boolean fits(double nx, double nz, float ny) {
        if (edge == null) edge = edgeCells(hull.facings[0]);
        Hull.Facing f = hull.facings[0];
        double a = Math.toRadians(ny), sn = Math.sin(a), cs = Math.cos(a);
        Vector3f s0 = f.shift;
        double reach = Math.max(Math.max(Math.abs(f.minX), Math.abs(f.maxX + 1)), Math.max(Math.abs(f.minZ), Math.abs(f.maxZ + 1))) * 1.5 + 2;
        int x1 = (int) Math.floor(nx - reach) >> 4, x2 = (int) Math.floor(nx + reach) >> 4;
        int z1 = (int) Math.floor(nz - reach) >> 4, z2 = (int) Math.floor(nz + reach) >> 4;
        for (int cx = x1; cx <= x2; cx++)
            for (int cz = z1; cz <= z2; cz++) if (!world.isChunkLoaded(cx, cz)) return false;
        for (int i = 0; i < edge.length; i += 3) {
            double lx = edge[i] + s0.x, lz = edge[i + 2] + s0.z;
            int wx = (int) Math.floor(nx + lx * cs - lz * sn), wz = (int) Math.floor(nz + lx * sn + lz * cs);
            int wy = (int) Math.floor(y + edge[i + 1] + s0.y);
            if (!world.getBlockAt(wx, wy, wz).isPassable()) return false;
        }
        return true;
    }

    private static double[] edgeCells(Hull.Facing f) {
        java.util.List<Long> out = new java.util.ArrayList<>();
        for (long k : f.cells.keySet()) {
            int cx = Hull.kx(k), cy = Hull.ky(k), cz = Hull.kz(k);
            if (!f.has(cx + 1, cy, cz) || !f.has(cx - 1, cy, cz) || !f.has(cx, cy, cz + 1) || !f.has(cx, cy, cz - 1)) out.add(k);
        }
        double[] e = new double[out.size() * 3];
        for (int i = 0; i < out.size(); i++) {
            long k = out.get(i);
            e[i * 3] = Hull.kx(k) + 0.5;
            e[i * 3 + 1] = Hull.ky(k) + 0.5;
            e[i * 3 + 2] = Hull.kz(k) + 0.5;
        }
        return e;
    }

    /** Quieto hace rato: busca el angulo recto mas cercano donde entre y empieza a acomodarse. */
    private void startAlign() {
        Integer[] order = {0, 1, 2, 3};
        java.util.Arrays.sort(order, (a, b) -> Double.compare(Math.abs(wrap(a * 90 - yaw)), Math.abs(wrap(b * 90 - yaw))));
        for (int nq : order) {
            Hull.Facing f = hull.facings[nq];
            int ngx = (int) Math.round(x + f.shift.x), ngz = (int) Math.round(z + f.shift.z);
            int ngy = (int) Math.round(y + f.shift.y);
            if (!loaded(ngx, ngz, f)) continue;
            boolean ok = true;
            for (long k : f.cells.keySet()) {
                if (!world.getBlockAt(ngx + Hull.kx(k), ngy + Hull.ky(k), ngz + Hull.kz(k)).isPassable()) {
                    ok = false;
                    break;
                }
            }
            if (!ok) continue;
            alignQ = nq;
            alignGx = ngx;
            alignGz = ngz;
            alignX = ngx - f.shift.x;
            alignZ = ngz - f.shift.z;
            nav = Nav.ALIGNING;
            return;
        }
        stillTicks -= 40; // no entra derecho en ningun lado: sigue asi (la gente montada) y prueba en un rato
    }

    private void alignStep(Rules.ShipFree fr) {
        double dyaw = wrap(alignQ * 90.0 - yaw);
        double turn = Math.max(-fr.alignRate(), Math.min(fr.alignRate(), dyaw));
        int left = (int) Math.max(1, Math.ceil(Math.abs(dyaw) / fr.alignRate()));
        double nx = x + (alignX - x) / left, nz = z + (alignZ - z) / left;
        float ny = (float) wrap(yaw + turn);
        if (Math.abs(dyaw) <= fr.alignRate()) {
            ny = alignQ * 90f;
            nx = alignX;
            nz = alignZ;
        }
        if (!fits(nx, nz, ny)) {
            nav = Nav.FREE;
            stillTicks = 0;
            return;
        }
        set(nx, nz, ny);
        if (ny == alignQ * 90f && nx == alignX && nz == alignZ) {
            q = alignQ;
            gx = alignGx;
            gz = alignGz;
            gy = (int) Math.round(y + hull.facings[q].shift.y);
            yaw = q * 90f;
            slide = 0;
            place();
            remember();
            speed = 0;
            turnVel = 0;
            nav = Nav.ALIGNED;
        }
    }

    /** Un bloque hacia esa direccion (0..3). false = hay algo solido adelante. */
    private boolean step(int dir) {
        int dx = Hull.DIRS[dir][0], dz = Hull.DIRS[dir][1];
        Hull.Facing f = hull.facings[q];
        if (!loaded(gx + dx, gz + dz, f)) return false;
        for (long k : f.leading[dir]) {
            Block b = world.getBlockAt(gx + Hull.kx(k), gy + Hull.ky(k), gz + Hull.kz(k));
            if (!b.isPassable()) return false;
        }
        gx += dx;
        gz += dz;
        stepX = dx;
        stepZ = dz;
        place();
        return true;
    }

    /** Gira 90 grados (dir +1 = derecha) alrededor de donde esta. false = chocaria con algo. */
    private boolean turn(int dir, Rules.Ship sr) {
        // gira desde el bloque donde esta el piso, no desde donde va el dibujo deslizandose
        double keep = slide;
        slide = 0;
        place();
        if (!turnFromGrid(dir, sr)) {
            slide = keep;
            place();
            return false;
        }
        return true;
    }

    private boolean turnFromGrid(int dir, Rules.Ship sr) {
        int nq = Math.floorMod(q + dir, 4);
        Hull.Facing now = hull.facings[q], next = hull.facings[nq];
        int ngx = (int) Math.round(x + next.shift.x), ngz = (int) Math.round(z + next.shift.z);
        int ngy = (int) Math.round(y + next.shift.y);
        if (!loaded(ngx, ngz, next)) return false;
        for (long k : next.cells.keySet()) {
            int wx = ngx + Hull.kx(k), wy = ngy + Hull.ky(k), wz = ngz + Hull.kz(k);
            if (now.has(wx - gx, wy - gy, wz - gz)) continue; // ya era del barco
            if (!world.getBlockAt(wx, wy, wz).isPassable()) return false;
        }
        pivotX = x;
        pivotZ = z;
        q = nq;
        gx = ngx;
        gy = ngy;
        gz = ngz;
        yaw = q * 90f;
        place();
        shiftX = x - pivotX;
        shiftZ = z - pivotZ;
        turned = dir;
        turning = sr.turnTicks();
        return true;
    }

    private boolean loaded(int ngx, int ngz, Hull.Facing f) {
        int x1 = (ngx + f.minX - 1) >> 4, x2 = (ngx + f.maxX + 1) >> 4, z1 = (ngz + f.minZ - 1) >> 4, z2 = (ngz + f.maxZ + 1) >> 4;
        for (int cx = x1; cx <= x2; cx++)
            for (int cz = z1; cz <= z2; cz++) if (!world.isChunkLoaded(cx, cz)) return false;
        return true;
    }

    @Override
    public boolean resting() {
        if (nav == Nav.FREE || nav == Nav.ALIGNING) return false;
        return Math.abs(speed) < 1e-3 && turning == 0 && slide == 0;
    }

    // ------------------------------------------------------------------ dano: los bloques del casco, no la caja entera

    @Override
    public BoundingBox hitbox() {
        if (freeMoving()) {
            Hull.Facing f = hull.facings[0];
            Vector3f s0 = f.shift;
            double minX = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
            for (int c = 0; c < 4; c++) {
                double lx = ((c & 1) == 0 ? f.minX : f.maxX + 1) + s0.x, lz = ((c & 2) == 0 ? f.minZ : f.maxZ + 1) + s0.z;
                double wx = x + lx * cos - lz * sin, wz = z + lx * sin + lz * cos;
                minX = Math.min(minX, wx);
                maxX = Math.max(maxX, wx);
                minZ = Math.min(minZ, wz);
                maxZ = Math.max(maxZ, wz);
            }
            return new BoundingBox(minX, y + f.minY + s0.y, minZ, maxX, y + f.maxY + 1 + s0.y, maxZ);
        }
        Hull.Facing f = hull.facings[q];
        return new BoundingBox(gx + f.minX, gy + f.minY, gz + f.minZ, gx + f.maxX + 1, gy + f.maxY + 1, gz + f.maxZ + 1);
    }

    @Override
    public boolean solidAt(Vector p) {
        if (freeMoving()) {
            double[] c = toCell(p.getX(), p.getY(), p.getZ());
            return hull.facings[0].has((int) Math.floor(c[0]), (int) Math.floor(c[1]), (int) Math.floor(c[2]));
        }
        Hull.Facing f = hull.facings[q];
        return f.has((int) Math.floor(p.getX()) - gx, (int) Math.floor(p.getY()) - gy, (int) Math.floor(p.getZ()) - gz);
    }

    /** Recorre los bloques que cruza la bala (los de adentro del barco estan vacios: les pega a los jugadores). */
    @Override
    public double trace(Vector pos, Vector dir, double max) {
        if (freeMoving()) {
            // la bala pasada a coordenadas del barco: ahi las celdas son bloques derechos
            Hull.Facing f = hull.facings[0];
            double[] c = toCell(pos.getX(), pos.getY(), pos.getZ());
            Vector lp = new Vector(c[0], c[1], c[2]);
            Vector ld = new Vector(dir.getX() * cos + dir.getZ() * sin, dir.getY(), -dir.getX() * sin + dir.getZ() * cos);
            BoundingBox lb = new BoundingBox(f.minX, f.minY, f.minZ, f.maxX + 1, f.maxY + 1, f.maxZ + 1);
            return traceGrid(f, 0, 0, 0, lb, lp, ld, max);
        }
        return traceGrid(hull.facings[q], gx, gy, gz, hitbox(), pos, dir, max);
    }

    private static double traceGrid(Hull.Facing f, int gx, int gy, int gz, BoundingBox box, Vector pos, Vector dir, double max) {
        double t0 = 0;
        if (!box.contains(pos)) {
            var enter = box.rayTrace(pos, dir, max);
            if (enter == null) return -1;
            t0 = enter.getHitPosition().distance(pos);
        }
        double px = pos.getX() + dir.getX() * (t0 + 1e-4), py = pos.getY() + dir.getY() * (t0 + 1e-4), pz = pos.getZ() + dir.getZ() * (t0 + 1e-4);
        int ix = (int) Math.floor(px), iy = (int) Math.floor(py), iz = (int) Math.floor(pz);
        int sx = dir.getX() > 0 ? 1 : -1, sy = dir.getY() > 0 ? 1 : -1, sz = dir.getZ() > 0 ? 1 : -1;
        double dX = Math.abs(1 / dir.getX()), dY = Math.abs(1 / dir.getY()), dZ = Math.abs(1 / dir.getZ());
        double tX = dir.getX() == 0 ? Double.POSITIVE_INFINITY : t0 + (sx > 0 ? (ix + 1 - px) : (px - ix)) * dX;
        double tY = dir.getY() == 0 ? Double.POSITIVE_INFINITY : t0 + (sy > 0 ? (iy + 1 - py) : (py - iy)) * dY;
        double tZ = dir.getZ() == 0 ? Double.POSITIVE_INFINITY : t0 + (sz > 0 ? (iz + 1 - pz) : (pz - iz)) * dZ;
        double t = t0;
        for (int n = 0; n < 512 && t <= max; n++) {
            if (f.has(ix - gx, iy - gy, iz - gz)) return t;
            if (tX < tY && tX < tZ) {
                ix += sx;
                t = tX;
                tX += dX;
            } else if (tY < tZ) {
                iy += sy;
                t = tY;
                tY += dY;
            } else {
                iz += sz;
                t = tZ;
                tZ += dZ;
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------ timon

    @Override
    public float interactionWidth() {
        return 1.2f;
    }

    @Override
    public float interactionHeight() {
        return 2f;
    }

    /** La entidad para tomar el timon va parada en el timon. */
    @Override
    public Location hitboxBase() {
        return worldPoint(def.driverSeat());
    }

    @Override
    public Location exitPoint(SeatSlot s) {
        Location l = worldPoint(def.driverSeat()).add(0, 0.05, 0);
        l.setYaw(yaw);
        return l;
    }

    @Override
    public List<Tool> tools(SeatSlot s, Rules r) {
        return List.of();
    }

    @Override
    public void fire(VehicleManager m, Player p, SeatSlot s, String tool, Rules r) {
    }

    @Override
    public Exit exit(SeatSlot s, Rules r) {
        return Exit.SIDE;
    }

    private String heading() {
        if (freeMoving()) {
            String[] n = {"Sur", "Suroeste", "Oeste", "Noroeste", "Norte", "Noreste", "Este", "Sureste"};
            return n[Math.floorMod(Math.round(yaw / 45f), 8)];
        }
        return switch (q) {
            case 0 -> "Sur";
            case 1 -> "Oeste";
            case 2 -> "Norte";
            default -> "Este";
        };
    }

    @Override
    public String help(SeatSlot s, Rules r) {
        if (nav != Nav.STEPS && nav != null)
            return "<gold>Timon del barco.</gold> <gray><white>W/S</white> sube y baja la velocidad (se queda en la que dejes), "
                    + "<white>espacio</white> frena, <white>A/D</white> gira (mantenlo apretado). Al quedar quieto se acomoda derecho solo. "
                    + "<white>Shift</white> para soltar el timon.</gray>";
        return "<gold>Timon del barco.</gold> <gray><white>W/S</white> sube y baja la velocidad (se queda en la que dejes), "
                + "<white>espacio</white> frena, <white>A/D</white> gira 90 grados. <white>Shift</white> para soltar el timon.</gray>";
    }

    @Override
    public String hud(SeatSlot s, Rules r, long tick, long reload) {
        String hp = "<red>❤ " + (int) Math.ceil(health) + "</red>";
        String auto = Double.isNaN(autoSpeed) ? "" : " <dark_gray>|</dark_gray> <green>piloto automatico</green>";
        String state = auto + (Double.isNaN(waterTop) ? " <dark_gray>|</dark_gray> <gray>En tierra</gray>"
                : aground ? " <dark_gray>|</dark_gray> <yellow>Encallado: gira o ve en reversa</yellow>" : "");
        return "<white>" + Math.round(speed * 72) + " km/h</white> <dark_gray>|</dark_gray> <aqua>" + heading() + "</aqua> "
                + "<dark_gray>|</dark_gray> <gray>a bordo " + (deck.aboard() + (crew == null ? 0 : crew.size())) + "</gray> <dark_gray>|</dark_gray> " + hp + state;
    }
}
