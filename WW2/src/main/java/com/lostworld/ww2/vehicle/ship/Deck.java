package com.lostworld.ww2.vehicle.ship;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.util.RelTeleport;
import com.lostworld.ww2.vehicle.kinds.ShipVehicle;
import io.papermc.paper.math.Position;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * La cubierta de un barco: los bloques falsos que se mandan a los jugadores cerca y la gente que va parada encima.
 * <ul>
 *   <li>Cada vez que el barco da un paso, a quien esta encima se lo corre lo mismo (relativo: no pierde lo que camino).</li>
 *   <li>Despues se mandan solo los bloques que cambiaron: los que quedaron atras vuelven a ser lo que hay en el
 *       mundo (agua, aire) y los nuevos son barreras, losas y escaleras invisibles.</li>
 *   <li>El mundo no se toca: si el servidor se apaga, los bloques falsos desaparecen solos.</li>
 * </ul>
 */
public final class Deck {
    /** Cuantos cambios de bloque por paquete (Paper arma cada paquete con una lista que se recorre entera). */
    private static final int BATCH = 256;

    private final ShipManager m;
    private ShipVehicle ship;
    /** Lo que ve ahora cada jugador cerca: bloque del mundo -> bloque falso. */
    private Map<Long, BlockData> shown = new HashMap<>();
    private final Set<UUID> viewers = new HashSet<>();
    private final Set<UUID> aboard = new HashSet<>();
    private final Map<UUID, Long> refreshAt = new HashMap<>();
    @SuppressWarnings("unchecked")
    private final Map<Long, BlockData>[] relData = new Map[4];
    private boolean built;

    Deck(ShipManager m) {
        this.m = m;
    }

    void attach(ShipVehicle s) {
        this.ship = s;
    }

    public int aboard() {
        return aboard.size();
    }

    public boolean isAboard(Player p) {
        return aboard.contains(p.getUniqueId());
    }

    public boolean viewing(Player p) {
        return viewers.contains(p.getUniqueId());
    }

    // ------------------------------------------------------------------ claves de bloques del mundo

    static long wk(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    static int wx(long k) {
        return (int) (k >> 38);
    }

    static int wz(long k) {
        return (int) (k << 26 >> 38);
    }

    static int wy(long k) {
        return (int) (k << 52 >> 52);
    }

    // ------------------------------------------------------------------ tick

    void tick(Rules r, long tick) {
        ShipVehicle s = ship;
        World w = s.world;
        Rules.Ship sr = r.ship;
        boolean moved = s.stepX != 0 || s.stepZ != 0 || s.turned != 0;

        // 1. quien va encima (mirando donde estaba el barco antes de moverse)
        List<Player> riders = new ArrayList<>();
        aboard.clear();
        Hull.Facing pf = s.hull.facings[s.prevQ];
        BoundingBox box = new BoundingBox(s.prevGx + pf.minX - 0.5, s.prevGy + pf.minY - 0.5, s.prevGz + pf.minZ - 0.5,
                s.prevGx + pf.maxX + 1.5, s.prevGy + pf.maxY + 4, s.prevGz + pf.maxZ + 1.5);
        for (Player p : w.getPlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR || p.isDead() || p.isInsideVehicle()) continue;
            Location l = p.getLocation();
            if (!box.contains(l.getX(), l.getY(), l.getZ())) continue;
            if (!standing(pf, s.prevGx, s.prevGy, s.prevGz, l)) continue;
            aboard.add(p.getUniqueId());
            riders.add(p);
        }

        // 2. llevarlos con el barco
        if (moved) {
            for (Player p : riders) carry(p, s, sr);
        }

        // 3. que no los patee el servidor por "volar", sin dano de caida, y sin ahogarse en el barco seco
        for (Player p : riders) {
            boolean dry = sr.dryInside() && !Double.isNaN(s.waterTop) && p.getEyeLocation().getY() < s.waterTop;
            m.onBoard(p, tick, dry);
        }

        // 4. bloques falsos
        Map<Long, BlockData> changes = null;
        if (!built || moved) {
            Map<Long, BlockData> desired = desired(s, sr);
            changes = new HashMap<>();
            for (Map.Entry<Long, BlockData> e : shown.entrySet()) {
                if (!desired.containsKey(e.getKey())) changes.put(e.getKey(), real(w, e.getKey()));
            }
            for (Map.Entry<Long, BlockData> e : desired.entrySet()) {
                if (!e.getValue().equals(shown.get(e.getKey()))) changes.put(e.getKey(), e.getValue());
            }
            shown = desired;
            built = true;
        }
        Location c = s.center();
        double reach = sr.viewRange() + Math.max(s.hull.facings[s.q].maxX - s.hull.facings[s.q].minX,
                s.hull.facings[s.q].maxZ - s.hull.facings[s.q].minZ) / 2.0;
        double reach2 = reach * reach;
        Set<UUID> seen = new HashSet<>();
        for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(c) > reach2) continue;
            UUID id = p.getUniqueId();
            seen.add(id);
            if (viewers.add(id)) send(p, shown);
            else if (changes != null && !changes.isEmpty()) send(p, changes);
        }
        for (UUID id : new ArrayList<>(viewers)) {
            if (seen.contains(id)) continue;
            viewers.remove(id);
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.getWorld() == w) restore(p);
        }

        // 5. si el cliente perdio algun bloque falso (hizo clic, se le recargo el chunk), se lo vuelve a mandar
        if (tick % 10 == ship.id % 10) {
            for (Player p : riders) refreshAround(p, 3);
        }
        if (!refreshAt.isEmpty()) {
            for (Map.Entry<UUID, Long> e : new ArrayList<>(refreshAt.entrySet())) {
                if (e.getValue() > tick) continue;
                refreshAt.remove(e.getKey());
                Player p = Bukkit.getPlayer(e.getKey());
                if (p != null && viewers.contains(e.getKey())) refreshAround(p, 6);
            }
        }
    }

    /** Parado (o saltando) sobre una celda del barco: hasta 3 bloques por debajo de los pies. */
    private static boolean standing(Hull.Facing f, int gx, int gy, int gz, Location l) {
        int bx = (int) Math.floor(l.getX()) - gx, bz = (int) Math.floor(l.getZ()) - gz;
        int by = (int) Math.floor(l.getY() + 0.01) - gy;
        for (int k = 0; k <= 3; k++) if (f.has(bx, by - k, bz)) return true;
        return false;
    }

    /** Corre al jugador lo mismo que el barco: un bloque al avanzar, o girando alrededor del barco. */
    private static void carry(Player p, ShipVehicle s, Rules.Ship sr) {
        if (s.turned == 0) {
            RelTeleport.move(p, s.stepX, 0, s.stepZ, 0, sr.carryTeleport());
            return;
        }
        Location l = p.getLocation();
        Vector3f rel = new Vector3f((float) (l.getX() - s.pivotX), 0, (float) (l.getZ() - s.pivotZ));
        new Matrix4f().rotationY((float) Math.toRadians(-90.0 * s.turned)).transformPosition(rel);
        double nx = s.pivotX + rel.x + s.shiftX, nz = s.pivotZ + rel.z + s.shiftZ;
        RelTeleport.move(p, nx - l.getX(), 0, nz - l.getZ(), 90f * s.turned, sr.carryTeleport());
    }

    /** Lo que deberian ver los jugadores ahora: las celdas del casco y, abajo del agua, el interior seco. */
    private Map<Long, BlockData> desired(ShipVehicle s, Rules.Ship sr) {
        Map<Long, BlockData> rel = relData[s.q];
        if (rel == null) rel = relData[s.q] = m.blocks(s.hull.facings[s.q], sr);
        Map<Long, BlockData> out = new HashMap<>(rel.size() * 2);
        for (Map.Entry<Long, BlockData> e : rel.entrySet()) {
            long k = e.getKey();
            out.put(wk(s.gx + Hull.kx(k), s.gy + Hull.ky(k), s.gz + Hull.kz(k)), e.getValue());
        }
        if (sr.dryInside() && !Double.isNaN(s.waterTop)) {
            BlockData air = m.air();
            for (long k : s.hull.facings[s.q].interior) {
                int y = s.gy + Hull.ky(k);
                if (y >= s.waterTop) continue;
                out.put(wk(s.gx + Hull.kx(k), y, s.gz + Hull.kz(k)), air);
            }
        }
        return out;
    }

    private static BlockData real(World w, long k) {
        int x = wx(k), z = wz(k);
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return null;
        return w.getBlockData(x, wy(k), z);
    }

    /** Manda esos bloques al jugador, agrupados por seccion de chunk y de a {@link #BATCH}. */
    private static void send(Player p, Map<Long, BlockData> blocks) {
        Map<Long, Map<Position, BlockData>> bySection = new HashMap<>();
        for (Map.Entry<Long, BlockData> e : blocks.entrySet()) {
            if (e.getValue() == null) continue;
            long k = e.getKey();
            int x = wx(k), y = wy(k), z = wz(k);
            long sec = wk(x >> 4, y >> 4, z >> 4);
            Map<Position, BlockData> batch = bySection.computeIfAbsent(sec, kk -> new HashMap<>());
            batch.put(Position.block(x, y, z), e.getValue());
            if (batch.size() >= BATCH) {
                p.sendMultiBlockChange(batch);
                bySection.remove(sec);
            }
        }
        for (Map<Position, BlockData> batch : bySection.values()) p.sendMultiBlockChange(batch);
    }

    /** Al jugador que se aleja: le vuelve a mostrar lo que de verdad hay en el mundo. */
    private void restore(Player p) {
        Map<Long, BlockData> back = new HashMap<>();
        for (long k : shown.keySet()) back.put(k, real(p.getWorld(), k));
        send(p, back);
    }

    private void refreshAround(Player p, int rad) {
        Location l = p.getLocation();
        int bx = l.getBlockX(), by = l.getBlockY(), bz = l.getBlockZ();
        Map<Long, BlockData> out = new HashMap<>();
        for (int x = bx - rad; x <= bx + rad; x++)
            for (int y = by - rad; y <= by + rad + 1; y++)
                for (int z = bz - rad; z <= bz + rad; z++) {
                    long k = wk(x, y, z);
                    BlockData d = shown.get(k);
                    if (d != null) out.put(k, d);
                }
        if (!out.isEmpty()) send(p, out);
    }

    /** Hizo clic o le llego un chunk: en un ratito se le vuelven a mandar los bloques de cerca. */
    void refreshSoon(Player p, long at) {
        if (viewers.contains(p.getUniqueId())) refreshAt.put(p.getUniqueId(), at);
    }

    /** Le llego de nuevo ese chunk (lo pisa con los bloques de verdad): se le mandan los falsos de ese chunk. */
    void chunkSent(Player p, int cx, int cz) {
        if (!viewers.contains(p.getUniqueId())) return;
        Map<Long, BlockData> out = new HashMap<>();
        for (Map.Entry<Long, BlockData> e : shown.entrySet()) {
            long k = e.getKey();
            if (wx(k) >> 4 == cx && wz(k) >> 4 == cz) out.put(k, e.getValue());
        }
        if (!out.isEmpty()) send(p, out);
    }

    /** true = ese bloque del mundo es parte del barco ahora (para no dejar poner bloques ahi). */
    boolean covers(World w, int x, int y, int z) {
        return ship.world == w && shown.containsKey(wk(x, y, z));
    }

    /** El barco empezo a navegar libre: se sacan los bloques falsos (se vuelven a armar al quedar derecho). */
    void hide() {
        if (!built && shown.isEmpty()) return;
        clear();
        built = false;
    }

    /** El barco se quito o exploto: todos vuelven a ver el mundo como es. */
    void clear() {
        for (UUID id : viewers) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.getWorld() == ship.world) restore(p);
        }
        viewers.clear();
        aboard.clear();
        shown.clear();
        refreshAt.clear();
    }

    void forget(UUID id) {
        viewers.remove(id);
        aboard.remove(id);
        refreshAt.remove(id);
    }
}
