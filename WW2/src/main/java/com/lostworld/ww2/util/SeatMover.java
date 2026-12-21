package com.lostworld.ww2.util;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;

import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Mueve un asiento (con el jugador encima) sin teletransportarlo.
 * <p>
 * Teletransportar el asiento tambien teletransporta al jugador montado: el servidor le manda su posicion y
 * su camara, y hasta que el cliente contesta, ignora los giros de camara que le llegan de ese jugador.
 * Con 20 teletransportes por segundo, un jugador con mas de ~50 ms de ping nunca termina de contestar:
 * el servidor no se entera de hacia donde mira y no puede manejar el avion (y la camara le salta).
 * Moviendo el asiento como se mueve cualquier vehiculo de vanilla, el cliente lo sigue solo y la camara es suya.
 */
public final class SeatMover {
    private static Method handle, setPos, setYRot;
    private static boolean ready, failed;

    private SeatMover() {}

    private static void init(Entity e) {
        ready = true;
        try {
            handle = e.getClass().getMethod("getHandle");
            Class<?> nms = handle.getReturnType();
            setPos = nms.getMethod("setPos", double.class, double.class, double.class);
            setYRot = nms.getMethod("setYRot", float.class);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            fail(ex);
        }
    }

    private static void fail(Throwable ex) {
        if (failed) return;
        failed = true;
        Logger log = Bukkit.getLogger();
        log.warning("[WW2] No se pudieron mover los asientos sin teletransporte (" + ex + "); se usa el teletransporte de antes.");
    }

    /** true = movido; false = no se pudo y hay que teletransportarlo. */
    public static boolean move(Entity seat, Location to) {
        if (!ready) init(seat);
        if (failed) return false;
        try {
            Object h = handle.invoke(seat);
            setPos.invoke(h, to.getX(), to.getY(), to.getZ());
            setYRot.invoke(h, to.getYaw());
            return true;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            fail(ex);
            return false;
        }
    }
}
