package com.lostworld.ww2.vehicle.ship;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.model.Model;
import com.lostworld.ww2.vehicle.VehicleDef;
import com.lostworld.ww2.vehicle.kinds.ShipVehicle;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.entity.Player;
import org.joml.Matrix4f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Lo comun de todos los barcos caminables: la grilla de cada barco (se calcula una vez), los bloques falsos
 * que se usan, y a quien se le dejo "volar" por estar parado en un barco (el servidor no ve los bloques falsos y
 * creeria que flota).
 */
public final class ShipManager {
    private record Cached(int signature, Hull hull) {}

    /** Marca de los cuerpos que ven los demas mientras alguien va montado en la cubierta. */
    public static final String BODY_TAG = "ww2_cuerpo";

    private final WW2Plugin plugin;
    private final Map<VehicleDef, Cached> hulls = new IdentityHashMap<>();
    private final List<ShipVehicle> ships = new ArrayList<>();
    /** Jugadores a los que el plugin les prendio el vuelo, y el ultimo tick en que estaban en un barco. */
    private final Set<UUID> granted = new HashSet<>();
    private final Map<UUID, Long> lastAboard = new HashMap<>();
    private long tick;
    /** Quien va montado caminando en que barco (modo libre). */
    private final Map<UUID, Crew> riding = new HashMap<>();
    private boolean internal;
    private String warnedSlab, warnedStairs;

    public ShipManager(WW2Plugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ grilla

    /** Por donde se camina en ese barco: la pieza "colision" si la tiene, si no el casco. */
    public Hull hull(VehicleDef d) {
        int sig = signature(d);
        Cached c = hulls.get(d);
        if (c != null && c.signature == sig) return c.hull;
        String role = d.has("colision") ? "colision" : "casco";
        List<Hull.Box> boxes = new ArrayList<>();
        VehicleDef.PartData p = d.parts.get(role);
        if (p != null) {
            try {
                List<Model.Part> raw = plugin.defs().rawParts(p);
                Matrix4f base = new Matrix4f(d.base()).translate(p.move).mul(p.extra);
                boxes.addAll(Hull.boxes(raw, base));
            } catch (IOException e) {
                plugin.getLogger().log(Level.WARNING, "Barco " + d.name + ": no se pudo leer la pieza " + role + ": " + e.getMessage());
            }
        }
        Hull h = Hull.build(boxes);
        hulls.put(d, new Cached(sig, h));
        return h;
    }

    private static int signature(VehicleDef d) {
        int h = Objects.hash(d.scale, d.turn, d.offset.x, d.offset.y, d.offset.z);
        for (VehicleDef.PartData p : d.parts.values()) {
            h = 31 * h + Objects.hash(p.role, p.face, p.bdengine, p.blocks.size(), p.blocks.hashCode(), p.move.x, p.move.y, p.move.z, p.extra.hashCode());
        }
        return h;
    }

    public Deck newDeck() {
        return new Deck(this);
    }

    public void added(ShipVehicle s) {
        s.deck.attach(s);
        s.crew = new Crew(this, s);
        ships.add(s);
    }

    public void removed(ShipVehicle s) {
        if (s.crew != null) s.crew.dropAll(true);
        s.deck.clear();
        ships.remove(s);
    }

    private final Set<String> warned = new HashSet<>();

    void warnOnce(String msg) {
        if (warned.add(msg)) plugin.getLogger().warning(msg);
    }

    void riding(Player p, Crew c) {
        riding.put(p.getUniqueId(), c);
    }

    void notRiding(Player p, Crew c) {
        riding.remove(p.getUniqueId(), c);
    }

    void internal(boolean on) {
        internal = on;
    }

    /** true = se esta bajando porque lo baja el plugin (no hay que impedirlo). */
    public boolean internalDismount() {
        return internal || plugin.vehicles().internalDismount();
    }

    /** Va montado caminando en la cubierta de un barco que navega. */
    public boolean isRiding(Player p) {
        return riding.containsKey(p.getUniqueId());
    }

    /** Navega con cuerpo: lo que le pegue a su lugar real (arriba y atras) no cuenta; cuenta lo que le pegue al cuerpo. */
    public boolean ridingWithBody(Player p) {
        Crew c = riding.get(p.getUniqueId());
        return c != null && c.hasBody(p);
    }

    /** Ese asiento es el que lleva a ese jugador por la cubierta. */
    public boolean ridingSeat(Player p, org.bukkit.entity.Entity seat) {
        Crew c = riding.get(p.getUniqueId());
        return c != null && c.ownsSeat(p, seat);
    }

    /** El jugador dueno de ese cuerpo (para pasarle los golpes), o null. */
    public Player bodyOwner(org.bukkit.entity.Entity body) {
        if (!body.getScoreboardTags().contains(BODY_TAG)) return null;
        for (Crew c : new java.util.HashSet<>(riding.values())) {
            Player p = c.ownerOf(body);
            if (p != null) return p;
        }
        return null;
    }

    public List<ShipVehicle> ships() {
        return ships;
    }

    // ------------------------------------------------------------------ bloques falsos

    /** Celdas de esa direccion pasadas a bloques invisibles: barrera (entero), losa y escalera del pack. */
    Map<Long, BlockData> blocks(Hull.Facing f, Rules.Ship sr) {
        BlockData full = Material.BARRIER.createBlockData();
        Material slab = material(sr.slab(), true);
        Material stairs = sr.stairMode().equals("bloque") ? null : material(sr.stairs(), false);
        Map<Long, BlockData> out = new HashMap<>(f.cells.size() * 2);
        for (Map.Entry<Long, Hull.Cell> e : f.cells.entrySet()) {
            Hull.Cell c = e.getValue();
            BlockData d = full;
            switch (c.shape()) {
                case BOTTOM, TOP -> {
                    if (slab != null && slab.createBlockData() instanceof Slab sd) {
                        sd.setType(c.shape() == Hull.Shape.TOP ? Slab.Type.TOP : Slab.Type.BOTTOM);
                        sd.setWaterlogged(false);
                        d = sd;
                    }
                }
                case STAIRS -> {
                    if (stairs != null && stairs.createBlockData() instanceof Stairs st) {
                        st.setFacing(c.facing());
                        st.setHalf(c.half());
                        st.setShape(c.stair());
                        st.setWaterlogged(false);
                        d = st;
                    }
                }
                default -> {
                }
            }
            out.put(e.getKey(), d);
        }
        return out;
    }

    private Material material(String name, boolean slab) {
        Material m = name == null ? null : Material.matchMaterial(name);
        boolean ok = m != null && m.isBlock() && (slab ? m.createBlockData() instanceof Slab : m.createBlockData() instanceof Stairs);
        if (!ok) {
            String key = String.valueOf(name);
            if (!key.equals(slab ? warnedSlab : warnedStairs)) {
                plugin.getLogger().warning("barco.colision." + (slab ? "material-losa" : "material-escalera") + ": " + name
                        + " no es una " + (slab ? "losa" : "escalera") + "; se usan barreras (bloque entero).");
                if (slab) warnedSlab = key;
                else warnedStairs = key;
            }
            return null;
        }
        return m;
    }

    BlockData air() {
        return Material.AIR.createBlockData();
    }

    /** Los bloques que el pack tiene que volver invisibles (losa y escalera de la colision). */
    public List<Material> invisibleBlocks() {
        Rules.Ship sr = plugin.rules().ship;
        List<Material> out = new ArrayList<>();
        Material s = material(sr.slab(), true);
        if (s != null) out.add(s);
        if (!sr.stairMode().equals("bloque")) {
            Material st = material(sr.stairs(), false);
            if (st != null) out.add(st);
        }
        return out;
    }

    // ------------------------------------------------------------------ tick y jugadores a bordo

    public void tickShip(ShipVehicle s, Rules r, long now) {
        tick = now;
        if (s.freeMoving()) {
            // primero se monta a la gente (sigue parada en los bloques falsos) y despues se sacan los bloques
            s.crew.tick(r, now);
            s.deck.hide();
            return;
        }
        s.deck.tick(r, now);
        if (s.crew != null) s.crew.tick(r, now);
    }

    /** Fin del tick: a quien bajo del barco hace rato se le apaga el vuelo que le prendimos. */
    public void tickEnd(Rules r, long now) {
        tick = now;
        if (granted.isEmpty()) return;
        int grace = r.ship.graceTicks();
        for (UUID id : new ArrayList<>(granted)) {
            long last = lastAboard.getOrDefault(id, 0L);
            if (now - last <= grace) continue;
            granted.remove(id);
            lastAboard.remove(id);
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            GameMode gm = p.getGameMode();
            if (gm == GameMode.SURVIVAL || gm == GameMode.ADVENTURE) {
                p.setFlying(false);
                p.setAllowFlight(false);
            }
        }
    }

    void onBoard(Player p, long now, boolean dry) {
        UUID id = p.getUniqueId();
        lastAboard.put(id, now);
        if (!p.getAllowFlight()) {
            p.setAllowFlight(true);
            granted.add(id);
        }
        if (granted.contains(id) && p.isFlying()) p.setFlying(false);
        p.setFallDistance(0);
        if (dry && p.getRemainingAir() < p.getMaximumAir()) p.setRemainingAir(p.getMaximumAir());
    }

    /** Estuvo en un barco hace poco (para no hacerle dano de caida ni dejarlo ahogarse al saltar o bajar). */
    public boolean recentlyAboard(Player p) {
        Long last = lastAboard.get(p.getUniqueId());
        return last != null && tick - last <= plugin.rules().ship.graceTicks();
    }

    /** El plugin le prendio el vuelo (no puede activarlo con doble salto). */
    public boolean grantedFlight(Player p) {
        return granted.contains(p.getUniqueId());
    }

    /** Hizo clic o golpeo cerca de un barco: se le vuelven a mandar los bloques falsos de alrededor. */
    public void clicked(Player p) {
        for (ShipVehicle s : ships) if (s.world == p.getWorld()) s.deck.refreshSoon(p, tick + 1);
    }

    public void chunkSent(Player p, int cx, int cz) {
        for (ShipVehicle s : ships) {
            if (s.world != p.getWorld()) continue;
            org.bukkit.util.BoundingBox b = s.hitbox();
            if (cx < ((int) Math.floor(b.getMinX()) >> 4) || cx > ((int) Math.floor(b.getMaxX()) >> 4)
                    || cz < ((int) Math.floor(b.getMinZ()) >> 4) || cz > ((int) Math.floor(b.getMaxZ()) >> 4)) continue;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline() && !s.dead) s.deck.chunkSent(p, cx, cz);
            });
        }
    }

    /** true = ese bloque esta ocupado por un barco (no se puede poner un bloque ahi). */
    public boolean covered(World w, int x, int y, int z) {
        for (ShipVehicle s : ships) if (s.deck.covers(w, x, y, z)) return true;
        return false;
    }

    public void quit(Player p) {
        UUID id = p.getUniqueId();
        Crew c = riding.get(id);
        if (c != null) c.forget(id);
        for (ShipVehicle s : ships) s.deck.forget(id);
        if (granted.remove(id)) {
            GameMode gm = p.getGameMode();
            if (gm == GameMode.SURVIVAL || gm == GameMode.ADVENTURE) {
                p.setFlying(false);
                p.setAllowFlight(false);
            }
        }
        lastAboard.remove(id);
    }

    /** Apagado: a todos se les apaga el vuelo que les prendimos. */
    public void shutdown() {
        for (ShipVehicle s : new ArrayList<>(ships)) if (s.crew != null) s.crew.dropAll(true);
        for (UUID id : granted) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            GameMode gm = p.getGameMode();
            if (gm == GameMode.SURVIVAL || gm == GameMode.ADVENTURE) {
                p.setFlying(false);
                p.setAllowFlight(false);
            }
        }
        granted.clear();
        lastAboard.clear();
    }
}
