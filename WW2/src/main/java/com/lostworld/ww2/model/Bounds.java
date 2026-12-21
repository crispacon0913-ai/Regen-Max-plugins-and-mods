package com.lostworld.ww2.model;

import org.joml.Vector3f;

/** Caja alineada a los ejes del vehiculo. */
public final class Bounds {
    public float minX, minY, minZ, maxX, maxY, maxZ;
    private boolean empty = true;

    public Bounds() {
        reset();
    }

    public void reset() {
        minX = minY = minZ = Float.MAX_VALUE;
        maxX = maxY = maxZ = -Float.MAX_VALUE;
        empty = true;
    }

    public boolean empty() {
        return empty;
    }

    public void add(Vector3f v) {
        minX = Math.min(minX, v.x); maxX = Math.max(maxX, v.x);
        minY = Math.min(minY, v.y); maxY = Math.max(maxY, v.y);
        minZ = Math.min(minZ, v.z); maxZ = Math.max(maxZ, v.z);
        empty = false;
    }

    public void add(Bounds o) {
        if (o == null || o.empty) return;
        add(new Vector3f(o.minX, o.minY, o.minZ));
        add(new Vector3f(o.maxX, o.maxY, o.maxZ));
    }

    public float cx() {
        return empty ? 0 : (minX + maxX) / 2f;
    }

    public float cy() {
        return empty ? 0 : (minY + maxY) / 2f;
    }

    public float cz() {
        return empty ? 0 : (minZ + maxZ) / 2f;
    }

    public float lowY() {
        return empty ? 0 : minY;
    }

    public float topY() {
        return empty ? 0 : maxY;
    }

    /** Lo mas ancho entre X y Z. */
    public float width() {
        return empty ? 1 : Math.max(maxX - minX, maxZ - minZ);
    }

    public float height() {
        return empty ? 1 : maxY - minY;
    }

    public float length() {
        return empty ? 1 : maxZ - minZ;
    }

    public Vector3f center() {
        return new Vector3f(cx(), cy(), cz());
    }
}
