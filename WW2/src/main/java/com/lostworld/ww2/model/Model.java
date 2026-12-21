package com.lostworld.ww2.model;

import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Los bloques e items de una pieza de un vehiculo, hechos con displays. Las piezas guardan su matriz
 * "cruda"; bake() les aplica la transformacion del vehiculo (escala, giro, mover) y calcula los limites.
 * Espacio del vehiculo: +Z = frente, +Y = arriba.
 */
public final class Model {
    public sealed interface Part permits BlockPart, ItemPart {
        Matrix4f matrix();
    }

    public record BlockPart(BlockData data, Matrix4f matrix) implements Part {}

    public record ItemPart(ItemStack item, ItemDisplay.ItemDisplayTransform mode, Matrix4f matrix) implements Part {}

    public final List<Part> parts = new ArrayList<>();
    /** Cuantas piezas tenia antes de juntar bloques vecinos. */
    public int sourceParts;
    /** Modelo de resource pack: la pieza que lo dibuja y sus limites reales (en vez del cubo del item). */
    public Part packPart;
    public Vector3f packMin, packMax;
    /** Como quedo con /ww2 pack (null = usa displays porque el pack esta apagado). */
    public String packStatus;
    public final Bounds bounds = new Bounds();
    private final List<Matrix4f> baked = new ArrayList<>();

    /** Matriz final de cada pieza en el espacio del vehiculo. */
    public List<Matrix4f> bakedParts() {
        return baked;
    }

    public void bake(Matrix4f base) {
        baked.clear();
        bounds.reset();
        Vector3f v = new Vector3f();
        for (Part p : parts) {
            Matrix4f m = new Matrix4f(base).mul(p.matrix());
            baked.add(m);
            if (p == packPart && packMin != null) {
                Matrix4f bm = new Matrix4f(base);
                for (int c = 0; c < 8; c++) {
                    v.set((c & 1) == 0 ? packMin.x : packMax.x, (c & 2) == 0 ? packMin.y : packMax.y, (c & 4) == 0 ? packMin.z : packMax.z);
                    bm.transformPosition(v);
                    bounds.add(v);
                }
                continue;
            }
            float lo = p instanceof BlockPart ? 0f : -0.5f;
            float hi = lo + 1f;
            for (int c = 0; c < 8; c++) {
                v.set((c & 1) == 0 ? lo : hi, (c & 2) == 0 ? lo : hi, (c & 4) == 0 ? lo : hi);
                m.transformPosition(v);
                bounds.add(v);
            }
        }
    }
}
