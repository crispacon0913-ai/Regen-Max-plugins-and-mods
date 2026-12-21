package com.lostworld.constructor;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/** Items-herramienta del plugin (marcados con una etiqueta invisible). */
public final class Tools {
    private static NamespacedKey key;

    private Tools() {}

    static void init(ConstructorPlugin p) {
        key = new NamespacedKey(p, "herramienta");
    }

    public static ItemStack make(String id, Material mat, String name, String... lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();
        m.displayName(Text.mm("<!italic>" + name));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) l.add(Text.mm("<!italic><gray>" + s));
        m.lore(l);
        m.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        m.setEnchantmentGlintOverride(true);
        it.setItemMeta(m);
        return it;
    }

    public static String id(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    /** Contorno de una caja de bloques (esquinas incluidas) con particulas, solo para ese jugador. */
    public static void outline(Player p, int x1, int y1, int z1, int x2, int y2, int z2, Particle.DustOptions color, int maxPoints) {
        double ax = Math.min(x1, x2), ay = Math.min(y1, y2), az = Math.min(z1, z2);
        double bx = Math.max(x1, x2) + 1, by = Math.max(y1, y2) + 1, bz = Math.max(z1, z2) + 1;
        double per = 4 * ((bx - ax) + (by - ay) + (bz - az));
        double step = Math.max(0.5, per / Math.max(16, maxPoints));
        Location base = p.getLocation();
        double[][] edges = {
                {ax, ay, az, bx, ay, az}, {ax, ay, bz, bx, ay, bz}, {ax, by, az, bx, by, az}, {ax, by, bz, bx, by, bz},
                {ax, ay, az, ax, by, az}, {bx, ay, az, bx, by, az}, {ax, ay, bz, ax, by, bz}, {bx, ay, bz, bx, by, bz},
                {ax, ay, az, ax, ay, bz}, {bx, ay, az, bx, ay, bz}, {ax, by, az, ax, by, bz}, {bx, by, az, bx, by, bz}};
        for (double[] e : edges) {
            double len = Math.abs(e[3] - e[0]) + Math.abs(e[4] - e[1]) + Math.abs(e[5] - e[2]);
            int n = Math.max(1, (int) Math.ceil(len / step));
            for (int i = 0; i <= n; i++) {
                double t = (double) i / n;
                double x = e[0] + (e[3] - e[0]) * t, y = e[1] + (e[4] - e[1]) * t, z = e[2] + (e[5] - e[2]) * t;
                if (base.getWorld() == null || (x - base.getX()) * (x - base.getX()) + (z - base.getZ()) * (z - base.getZ()) > 160 * 160) continue;
                p.spawnParticle(Particle.DUST, x, y, z, 1, 0, 0, 0, 0, color, true);
            }
        }
    }

    public static Particle.DustOptions dust(int rgb, float size) {
        return new Particle.DustOptions(org.bukkit.Color.fromRGB(rgb), size);
    }
}
