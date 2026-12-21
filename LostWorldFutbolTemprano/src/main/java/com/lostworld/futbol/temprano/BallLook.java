package com.lostworld.futbol.temprano;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

/**
 * Lo que se ve del balon. La entidad "raiz" esta en el punto mas bajo del balon (donde toca el piso):
 * asi la hitbox (Interaction) montada encima queda justo del tamano del balon.
 */
abstract class BallLook {

    static final String TAG = "lwf_temprano";
    static final String DEFAULT_TEXTURE = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHBzOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzhlNGE3MGI3YmJjZDdhOGMzMjJkNTIyNTIwNDkxYTI3ZWE2YjgzZDYwZWNmOTYxZDJiNGVmYmJmOWY2MDVkIn19fQ==";
    private static final UUID PROFILE_ID = UUID.fromString("6f1b3c1e-6a43-4b8e-9a51-f0fb01a11a00");

    protected final double r;
    protected ItemDisplay root;

    BallLook(double radius) { this.r = radius; }

    /** La entidad que se mueve (los demas van montados en ella). */
    Entity root() { return root; }

    abstract void spawn(Location bottom);

    /** Dibuja el giro. tick = tick del servidor (para mandar menos paquetes si hace falta). */
    abstract void rotate(Quaternionf q, long tick);

    abstract void remove();

    abstract int entityCount();

    protected static void tag(Entity e) {
        e.setPersistent(false);
        e.addScoreboardTag(TAG);
    }

    static BallLook create(Ajustes s) {
        return new Head(s);
    }

    // =====================================================================
    //  Metodo 1: una cabeza con textura de balon en un ItemDisplay
    // =====================================================================

    static final class Head extends BallLook {
        private final float scale;
        private final float adjustY;
        private final String texture;

        Head(Ajustes s) {
            super(s.radius);
            // la cabeza mide 0.5 bloques: para un balon de diametro 2r se escala 4r
            this.scale = (float) (4 * s.radius);
            this.adjustY = (float) s.headAdjustY;
            this.texture = s.texture;
        }

        @Override
        void spawn(Location bottom) {
            World w = bottom.getWorld();
            root = w.spawn(bottom, ItemDisplay.class, d -> {
                tag(d);
                d.setItemStack(head(texture));
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                d.setTeleportDuration(2);
                d.setInterpolationDuration(2);
                d.setBrightness(null);
                d.setViewRange(1.5f);
                d.setShadowRadius((float) r);
                d.setShadowStrength(0.8f);
                d.setTransformation(transform(new Quaternionf()));
            });
        }

        private Transformation transform(Quaternionf q) {
            // centro del modelo de la cabeza -> origen, escala, giro y luego subir r (la raiz esta en el piso)
            Vector3f c = new Vector3f(0, adjustY * scale, 0);
            q.transform(c);
            c.add(0, (float) r, 0);
            return new Transformation(c, new Quaternionf(q), new Vector3f(scale, scale, scale), new Quaternionf());
        }

        @Override
        void rotate(Quaternionf q, long tick) {
            if (root == null || !root.isValid()) return;
            root.setInterpolationDelay(0);
            root.setInterpolationDuration(2);
            root.setTransformation(transform(q));
        }

        @Override
        void remove() {
            if (root != null) root.remove();
        }

        @Override
        int entityCount() { return 1; }
    }

    static ItemStack head(String texture) {
        ItemStack it = new ItemStack(Material.PLAYER_HEAD);
        if (it.getItemMeta() instanceof SkullMeta meta) {
            meta.setPlayerProfile(profile(texture));
            it.setItemMeta(meta);
        }
        return it;
    }

    static PlayerProfile profile(String t) {
        if (t == null || t.isBlank()) t = DEFAULT_TEXTURE;
        t = t.trim();
        if (t.startsWith("http")) {
            if (t.startsWith("http://")) t = "https://" + t.substring(7);
            t = b64("{\"textures\":{\"SKIN\":{\"url\":\"" + t + "\"}}}");
        } else if (t.matches("[0-9a-fA-F]{40,}")) {
            t = b64("{\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net/texture/" + t + "\"}}}");
        }
        PlayerProfile prof = Bukkit.createProfile(PROFILE_ID, "balon");
        prof.setProperty(new ProfileProperty("textures", t));
        return prof;
    }

    private static String b64(String s) { return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8)); }
}
