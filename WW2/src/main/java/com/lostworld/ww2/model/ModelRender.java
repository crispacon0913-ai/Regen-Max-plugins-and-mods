package com.lostworld.ww2.model;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Dibuja una pieza con displays montados en una raiz (como las lanchas de LostWorldPractice).
 * Mover = teletransportar la raiz; rotar = cambiar la matriz de cada pieza.
 * El giro manda un paquete por pieza, asi que se manda cada {@code every} ticks y el cliente lo suaviza entre medio.
 */
public final class ModelRender {
    private final Model model;
    private int interpolation;
    private final int every;
    /** Ticks que tarda la raiz en llegar a donde se la teletransporta (-1 = lo mismo que el giro). */
    private int moveTicks = -1;
    private int ticks;
    private ItemDisplay root;
    private final List<Display> parts = new ArrayList<>();
    private final Matrix4f last = new Matrix4f();
    private double lx, ly, lz;

    public ModelRender(Model model, int interpolation) {
        this(model, interpolation, 1, 0);
    }

    /** every = cada cuantos ticks se manda el giro; phase reparte los vehiculos para que no manden todos en el mismo tick. */
    public ModelRender(Model model, int interpolation, int every, int phase) {
        this.model = model;
        this.every = Math.max(1, every);
        this.interpolation = interpolation <= 0 ? 0 : Math.max(interpolation, this.every);
        this.ticks = Math.floorMod(phase, this.every);
    }

    /** xf = transformacion de la pieza en el mundo (giro del vehiculo y de la pieza), sin la posicion. */
    public void spawn(Location at, Matrix4f xf, float viewRange) {
        spawn(at, xf, viewRange, viewRange, 0);
    }

    /** Las piezas de a lo sumo smallSize bloques usan smallView (dejan de dibujarse antes de lejos). */
    public void spawn(Location at, Matrix4f xf, float viewRange, float smallView, double smallSize) {
        World w = at.getWorld();
        Location base = flat(at);
        root = w.spawn(base, ItemDisplay.class, e -> {
            e.setPersistent(false);
            e.setTeleportDuration(moveTicks >= 0 ? moveTicks : interpolation);
        });
        Display.Brightness light = new Display.Brightness(0, 15);
        List<Matrix4f> baked = model.bakedParts();
        for (int k = 0; k < model.parts.size(); k++) {
            Model.Part p = model.parts.get(k);
            Matrix4f m = new Matrix4f(xf).mul(baked.get(k));
            org.joml.Vector3f sc = baked.get(k).getScale(new org.joml.Vector3f());
            float view = Math.max(sc.x, Math.max(sc.y, sc.z)) <= smallSize ? smallView : viewRange;
            Display d;
            if (p instanceof Model.BlockPart bp) {
                d = w.spawn(base, BlockDisplay.class, e -> {
                    e.setBlock(bp.data());
                    setup(e, light, m, view);
                });
            } else {
                Model.ItemPart ip = (Model.ItemPart) p;
                d = w.spawn(base, ItemDisplay.class, e -> {
                    e.setItemStack(ip.item());
                    e.setItemDisplayTransform(ip.mode());
                    setup(e, light, m, view);
                });
            }
            root.addPassenger(d);
            parts.add(d);
        }
        last.set(xf);
        lx = base.getX();
        ly = base.getY();
        lz = base.getZ();
    }

    private static Location flat(Location at) {
        Location l = at.clone();
        l.setYaw(0);
        l.setPitch(0);
        return l;
    }

    private void setup(Display e, Display.Brightness light, Matrix4f m, float viewRange) {
        e.setPersistent(false);
        e.setBrightness(light);
        e.setViewRange(viewRange);
        e.setInterpolationDuration(interpolation);
        e.setTransformationMatrix(m);
    }

    /** Barcos: la raiz salta de a un bloque y debe llegar casi enseguida (la gente de arriba salta con ella). */
    public void moveTicks(int t) {
        if (t == moveTicks) return;
        moveTicks = t;
        if (root != null && root.isValid()) root.setTeleportDuration(t >= 0 ? t : interpolation);
    }

    /** Cuanto tarda en llegar el proximo giro (los barcos giran 90 grados de a poco). */
    public void turnTicks(int t) {
        interpolation = Math.max(0, t);
    }

    /** Cuantas entidades usa (la raiz y una por pieza). */
    public int size() {
        return model.parts.size() + 1;
    }

    /** true si todas sus entidades siguen en el mundo (se pierden si el chunk se descarga). */
    public boolean valid() {
        if (root == null || !root.isValid()) return false;
        for (Display d : parts) if (!d.isValid()) return false;
        return true;
    }

    public void update(Location at, Matrix4f xf) {
        if (root == null || !root.isValid()) return;
        if (Math.abs(at.getX() - lx) > 1e-4 || Math.abs(at.getY() - ly) > 1e-4 || Math.abs(at.getZ() - lz) > 1e-4) {
            root.teleport(flat(at));
            lx = at.getX();
            ly = at.getY();
            lz = at.getZ();
        }
        // solo se manda la rotacion si cambio algo que se note, y no mas de una vez cada `every` ticks
        boolean turn = ++ticks >= every;
        if (!turn) return;
        if (last.equals(xf, 0.0015f)) return;
        ticks = 0;
        last.set(xf);
        List<Matrix4f> baked = model.bakedParts();
        for (int k = 0; k < parts.size(); k++) {
            Display d = parts.get(k);
            if (!d.isValid()) continue;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(interpolation);
            d.setTransformationMatrix(new Matrix4f(xf).mul(baked.get(k)));
        }
    }

    /** Brillo de contorno con ese color en todas las piezas (hologramas para colocar). */
    public void glow(org.bukkit.Color c) {
        for (Display d : parts) {
            if (!d.isValid()) continue;
            d.setGlowing(true);
            d.setGlowColorOverride(c);
        }
    }

    public void remove() {
        for (Display d : parts) d.remove();
        parts.clear();
        if (root != null) root.remove();
        root = null;
    }
}
