package com.lostworld.futbol.temprano;

import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.Location;
import org.bukkit.entity.Entity;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mueve una entidad como se mueve cualquier entidad de vanilla (setPos), sin teletransporte.
 * Asi el cliente interpola solo, los pasajeros la siguen y el jugador montado conserva su camara.
 * Los metodos se buscan por clase (un ItemDisplay y un maniqui no comparten getHandle):
 * en la 2.2.9 se usaba el del primero para todos, fallaba con el maniqui y todo pasaba a teletransporte
 * (y teletransportar el asiento bajaba al jugador del modo maniqui).
 */
final class Mover {
    private record Methods(Method handle, Method setPos, Method setYRot, Method setXRot) {}

    private static final Map<Class<?>, Methods> CACHE = new ConcurrentHashMap<>();
    private static final Methods NONE = new Methods(null, null, null, null);

    private Mover() {}

    private static Methods of(Entity e) {
        return CACHE.computeIfAbsent(e.getClass(), c -> {
            try {
                Method handle = c.getMethod("getHandle");
                Class<?> nms = handle.getReturnType();
                return new Methods(handle, nms.getMethod("setPos", double.class, double.class, double.class),
                        nms.getMethod("setYRot", float.class), nms.getMethod("setXRot", float.class));
            } catch (ReflectiveOperationException | RuntimeException ex) {
                return NONE;
            }
        });
    }

    static void move(Entity e, Location to) {
        Methods m = of(e);
        if (m != NONE) {
            try {
                Object h = m.handle().invoke(e);
                m.setPos().invoke(h, to.getX(), to.getY(), to.getZ());
                m.setYRot().invoke(h, to.getYaw());
                m.setXRot().invoke(h, to.getPitch());
                return;
            } catch (ReflectiveOperationException | RuntimeException ex) {
                CACHE.put(e.getClass(), NONE);
            }
        }
        // sin setPos: un vehiculo con jugador no se teletransporta (lo bajaria); el resto si
        for (Entity p : e.getPassengers()) if (p instanceof org.bukkit.entity.Player) return;
        e.teleport(to, TeleportFlag.EntityState.RETAIN_PASSENGERS);
    }
}
