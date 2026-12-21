package com.lostworld.ww2.util;

import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.EnumSet;
import java.util.Set;

/**
 * Mueve a un jugador "relativo": le dice al cliente "correte tanto" en vez de "anda a tal punto".
 * <p>
 * Con un teletransporte comun, lo que el jugador camino mientras viajaba el paquete se pierde y lo tira para atras
 * (y con ping alto se nota mucho). Con uno relativo el cliente suma el corrimiento a donde esta el ahora, conserva
 * su velocidad y su camara. Es lo que hace falta para llevar a la gente parada en un barco que avanza de a un bloque.
 * Paper no lo ofrece en su API (sus banderas "relativas" solo conservan la velocidad), asi que se usa el metodo
 * de Minecraft por reflexion; si falla se usa el teletransporte de Paper que conserva la velocidad (como Movecraft).
 */
public final class RelTeleport {
    private static Method handle, teleport;
    private static Field connection;
    private static Constructor<?> pmr, vec3;
    private static Set<Object> relatives;
    private static Object zero;
    private static boolean ready, failed;

    private RelTeleport() {}

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void init(Player p) {
        ready = true;
        try {
            handle = p.getClass().getMethod("getHandle");
            Class<?> sp = handle.getReturnType();
            connection = sp.getField("connection");
            Class<?> conn = connection.getType();
            Class<?> vec = Class.forName("net.minecraft.world.phys.Vec3");
            Class<?> pos = Class.forName("net.minecraft.world.entity.PositionMoveRotation");
            Class rel = Class.forName("net.minecraft.world.entity.Relative");
            vec3 = vec.getConstructor(double.class, double.class, double.class);
            pmr = pos.getConstructor(vec, vec, float.class, float.class);
            zero = vec3.newInstance(0.0, 0.0, 0.0);
            Set s = EnumSet.noneOf(rel);
            for (String n : new String[]{"X", "Y", "Z", "Y_ROT", "X_ROT", "DELTA_X", "DELTA_Y", "DELTA_Z"}) s.add(Enum.valueOf(rel, n));
            relatives = s;
            teleport = conn.getMethod("teleport", pos, Set.class);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            fail(ex);
        }
    }

    private static void fail(Throwable ex) {
        if (failed) return;
        failed = true;
        Bukkit.getLogger().warning("[WW2] No se pudo mover a los jugadores con teletransporte relativo (" + ex
                + "); se usa el de Paper (puede dar un tironcito con ping alto).");
    }

    /** Corre al jugador (dx, dy, dz) y le gira la vista dyaw grados. relative = false fuerza el teletransporte de Paper. */
    public static void move(Player p, double dx, double dy, double dz, float dyaw, boolean relative) {
        if (relative) {
            if (!ready) init(p);
            if (!failed) {
                try {
                    Object conn = connection.get(handle.invoke(p));
                    teleport.invoke(conn, pmr.newInstance(vec3.newInstance(dx, dy, dz), zero, dyaw, 0f), relatives);
                    return;
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    fail(ex);
                }
            }
        }
        Location to = p.getLocation().add(dx, dy, dz);
        to.setYaw(to.getYaw() + dyaw);
        p.teleport(to, PlayerTeleportEvent.TeleportCause.PLUGIN,
                TeleportFlag.Relative.VELOCITY_X, TeleportFlag.Relative.VELOCITY_Y, TeleportFlag.Relative.VELOCITY_Z,
                TeleportFlag.Relative.VELOCITY_ROTATION, TeleportFlag.EntityState.RETAIN_OPEN_INVENTORY);
    }
}
