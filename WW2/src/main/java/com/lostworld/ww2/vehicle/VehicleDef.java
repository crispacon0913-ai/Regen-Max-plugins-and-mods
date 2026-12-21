package com.lostworld.ww2.vehicle;

import com.lostworld.ww2.model.Bounds;
import com.lostworld.ww2.model.Model;
import org.bukkit.Location;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Un vehiculo creado con /ww2 crear: sus piezas (cada una con sus bloques, en el lugar exacto donde se
 * construyo), sus puntos (asientos, boca, ejes) y sus ajustes. Todo se mide desde el "ancla": el centro de
 * abajo de la primera pieza que se guardo, mirando hacia el frente que tenia quien la guardo.
 * <p>
 * Espacio "crudo" = medido desde el ancla. Espacio final = despues de mover, girar y escalar el vehiculo
 * entero; ese es el que usan la fisica y los dibujos.
 */
public final class VehicleDef {
    public static final class PartData {
        public final String role;
        /** Frente del vehiculo cuando se guardo (grados). */
        public float face;
        public List<String> blocks = new ArrayList<>();
        /** Archivo de BDEngine en vehiculos/ (en vez de bloques). */
        public String bdengine;
        /** Transformacion extra (modelos pasados de la version vieja). */
        public final Matrix4f extra = new Matrix4f();
        /** Mover solo esta pieza (en bloques, espacio crudo). */
        public final Vector3f move = new Vector3f();
        public Model model = new Model();
        /** Modelo propio del pack (ww2:item/ID) en vez de bloques: lo usan las plantillas. */
        public String itemModel;
        public float itemScale = 1;
        public final Vector3f itemCenter = new Vector3f(), itemMin = new Vector3f(), itemMax = new Vector3f();

        public PartData(String role) {
            this.role = role;
        }
    }

    public final String name;
    public final Kind kind;
    public String world;
    public double ax, ay, az;
    public float face;
    public boolean anchored;
    public final Map<String, PartData> parts = new LinkedHashMap<>();
    /** Puntos en espacio crudo. */
    public final Map<String, Vector3f> points = new LinkedHashMap<>();
    public final List<Vector3f> passengers = new ArrayList<>();
    public double scale = 1, turn = 0;
    public final Vector3f offset = new Vector3f();
    public double health, hitWidth, hitHeight;
    /** Torretas: "aa" (antiaerea) o "mg" (ametralladora), y cuanto gira a cada lado (0 = config). */
    public String turretClass = "aa";
    public double arc;
    /** Naves de ciencia ficcion: color del disparo laser (rojo, verde, azul, amarillo) o null = bala normal. */
    public String laser;
    /** Multiplica la velocidad (aviones y helicopteros) y el tiempo entre disparos. */
    public double speedFactor = 1, fireFactor = 1;
    /** Juntar bloques vecinos: todos, lisos, no; null = lo de config.yml. */
    public String merge;
    /** true = cada pieza se dibuja con su modelo del resource pack (/ww2 pack NOMBRE si). */
    public boolean pack;

    private Matrix4f base = new Matrix4f();
    public final Bounds bounds = new Bounds();

    public VehicleDef(String name, Kind kind) {
        this.name = name;
        this.kind = kind;
    }

    // ------------------------------------------------------------------ calculos

    public void bake() {
        base = new Matrix4f().translate(offset).rotateY((float) Math.toRadians(turn)).scale((float) scale);
        bounds.reset();
        for (PartData p : parts.values()) {
            Matrix4f pm = new Matrix4f(base).translate(p.move).mul(p.extra);
            p.model.bake(pm);
            bounds.add(p.model.bounds);
        }
    }

    public Matrix4f base() {
        return base;
    }

    public boolean has(String role) {
        PartData p = parts.get(role);
        return p != null && !p.model.parts.isEmpty();
    }

    public Model model(String role) {
        PartData p = parts.get(role);
        return p == null ? null : p.model;
    }

    private Bounds pb(String role) {
        return has(role) ? parts.get(role).model.bounds : null;
    }

    public Vector3f toFinal(Vector3f raw) {
        return base.transformPosition(new Vector3f(raw));
    }

    public Vector3f toRaw(Vector3f fin) {
        return new Matrix4f(base).invert().transformPosition(new Vector3f(fin));
    }

    /** Un punto del mundo (donde se construyo) en espacio crudo. */
    public Vector3f rawFromWorld(Location l) {
        Vector3f d = new Vector3f((float) (l.getX() - ax), (float) (l.getY() - ay), (float) (l.getZ() - az));
        return new Matrix4f().rotateY((float) Math.toRadians(face)).transformPosition(d);
    }

    /** Un punto en espacio crudo, en el mundo donde se construyo. */
    public Vector3f worldFromRaw(Vector3f raw) {
        Vector3f d = new Matrix4f().rotateY((float) Math.toRadians(-face)).transformPosition(new Vector3f(raw));
        return d.add((float) ax, (float) ay, (float) az);
    }

    public Vector3f point(String name) {
        Vector3f r = points.get(name);
        return r == null ? null : toFinal(r);
    }

    public List<Vector3f> passengerSeats() {
        List<Vector3f> out = new ArrayList<>();
        for (Vector3f v : passengers) out.add(toFinal(v));
        return out;
    }

    public double width() {
        return hitWidth > 0 ? hitWidth : Math.max(1, bounds.width());
    }

    public double height() {
        return hitHeight > 0 ? hitHeight : Math.max(1, bounds.height());
    }

    /** Centro de la hitbox en espacio final. */
    public Vector3f center() {
        return new Vector3f(bounds.cx(), bounds.lowY() + (float) height() / 2f, bounds.cz());
    }

    public float noseLength() {
        return Math.max(0.5f, bounds.empty() ? 0.5f : bounds.maxZ);
    }

    /** Que falta para poder usarlo, o null. */
    public String missing() {
        if (!has(kind.required)) return "falta la pieza " + kind.partLabel(kind.required) + " (/ww2 set " + name + " " + kind.required + ")";
        return null;
    }

    // ------------------------------------------------------------------ puntos con valor por defecto (espacio final)

    private Bounds first(String... roles) {
        for (String r : roles) {
            Bounds b = pb(r);
            if (b != null) return b;
        }
        return bounds;
    }

    /** Donde el tubo sube y baja (torreta y tanque). */
    public Vector3f pitchPivot() {
        Vector3f p = point("pivote");
        if (p != null) return p;
        Bounds b = first("canon");
        return new Vector3f(b.cx(), b.cy(), b.empty() ? 0 : b.minZ);
    }

    /** Eje vertical de giro (torreta y tanque). Solo importan X y Z. */
    public Vector3f yawAxis() {
        Vector3f p = point("giro");
        if (p == null) {
            Bounds b = kind == Kind.TANQUE ? first("torreta", "canon") : first("cuerpo", "canon");
            p = new Vector3f(b.cx(), 0, b.cz());
        }
        return new Vector3f(p.x, pitchPivot().y, p.z);
    }

    public Vector3f muzzle() {
        Vector3f p = point("boca");
        if (p != null) return p;
        Bounds b = switch (kind) {
            case TORRETA, TANQUE -> first("canon", kind == Kind.TANQUE ? "casco" : "cuerpo");
            default -> first("cuerpo");
        };
        float y = kind == Kind.HELICOPTERO ? b.lowY() + 0.4f : kind == Kind.AVION ? center().y : b.cy();
        return new Vector3f(b.cx(), y, (b.empty() ? 0 : b.maxZ) + 0.4f);
    }

    /** Centro de giro de una pieza que da vueltas sola (rotor, cola, helice). */
    public Vector3f spinCenter(String part, String pointName) {
        Vector3f p = point(pointName);
        if (p != null) return p;
        Bounds b = first(part);
        return b.center();
    }

    /** Asiento principal (piloto, conductor o el de la torreta), pies del jugador. */
    public Vector3f driverSeat() {
        Bounds b = bounds;
        return switch (kind) {
            case AVION -> {
                Vector3f p = point("piloto");
                yield p != null ? p : new Vector3f(b.cx(), b.lowY() + b.height() * 0.3f, b.cz() + 0.5f);
            }
            case HELICOPTERO -> {
                Vector3f p = point("piloto");
                Bounds c = first("cuerpo");
                yield p != null ? p : new Vector3f(c.cx(), c.lowY() + 0.3f, c.cz() + c.length() * 0.2f);
            }
            case TANQUE -> {
                Vector3f p = point("conductor");
                Bounds c = first("casco");
                yield p != null ? p : new Vector3f(c.cx(), c.lowY() + 0.4f, c.cz());
            }
            case LANCHA -> {
                Vector3f p = point("conductor");
                Bounds c = first("casco");
                yield p != null ? p : new Vector3f(c.cx(), c.lowY() + 0.4f, c.empty() ? 0 : c.minZ + 1f);
            }
            case DECORADO -> new Vector3f(b.cx(), b.lowY(), b.cz());
            case BARCO -> {
                Vector3f p = point("timon");
                Bounds c = first("casco");
                yield p != null ? p : new Vector3f(c.cx(), c.topY(), c.cz());
            }
            case TORRETA -> {
                Vector3f p = point("asiento");
                if (p != null) yield p;
                Vector3f ax = yawAxis();
                Bounds c = first("cuerpo", "canon");
                float side = Math.max(1.2f, (c.empty() ? 1 : (c.maxX - c.minX) / 2f) + 0.6f);
                float y = has("base") ? pb("base").topY() : b.lowY();
                yield new Vector3f(ax.x + side, y, ax.z - 0.3f);
            }
        };
    }

    /** Artillero del avion (mira hacia atras). */
    public Vector3f gunnerSeat() {
        Vector3f p = point("artillero");
        Bounds b = bounds;
        return p != null ? p : new Vector3f(b.cx(), b.lowY() + b.height() * 0.3f, b.cz() - 1f);
    }
}
