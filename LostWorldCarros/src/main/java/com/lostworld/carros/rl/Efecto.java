package com.lostworld.carros.rl;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Efecto de gol: lo que explota en el balon cuando alguien anota. */
public final class Efecto {

    public final String id;
    public String nombre;
    public int precio = 500;
    public Particle particula = Particle.EXPLOSION;
    public int cantidad = 60;
    public double radio = 1.2;
    public Sound sonido = Sound.ENTITY_GENERIC_EXPLODE;
    public Color color;          // solo para particulas de color
    public String icono = "FIREWORK_STAR";

    public Efecto(String id) {
        this.id = id;
        this.nombre = id;
    }

    public void sonar(World w, Location l) {
        if (color != null && (particula == Particle.DUST)) {
            w.spawnParticle(particula, l, cantidad, radio, radio, radio, 0,
                    new Particle.DustOptions(color, 2.2f));
        } else {
            w.spawnParticle(particula, l, cantidad, radio, radio, radio, 0.12);
        }
        if (sonido != null) w.playSound(l, sonido, 1.4f, 1f);
    }

    /** Efectos por defecto, por si el config no trae ninguno. */
    public static Map<String, Efecto> porDefecto() {
        Map<String, Efecto> m = new LinkedHashMap<>();
        m.put("chispas", hacer("chispas", "Chispas", 0, Particle.CRIT, 80, Sound.ENTITY_FIREWORK_ROCKET_BLAST, null, "FIREWORK_STAR"));
        m.put("explosion", hacer("explosion", "Explosion", 400, Particle.EXPLOSION_EMITTER, 3, Sound.ENTITY_GENERIC_EXPLODE, null, "TNT"));
        m.put("fuego", hacer("fuego", "Llamarada", 600, Particle.FLAME, 140, Sound.ITEM_FIRECHARGE_USE, null, "BLAZE_POWDER"));
        m.put("hielo", hacer("hielo", "Congelado", 600, Particle.SNOWFLAKE, 160, Sound.BLOCK_GLASS_BREAK, null, "BLUE_ICE"));
        m.put("rayo", hacer("rayo", "Tormenta", 900, Particle.ELECTRIC_SPARK, 180, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, null, "LIGHTNING_ROD"));
        m.put("corazones", hacer("corazones", "Corazones", 350, Particle.HEART, 40, Sound.ENTITY_PLAYER_LEVELUP, null, "POPPY"));
        m.put("alma", hacer("alma", "Almas", 800, Particle.SOUL, 120, Sound.PARTICLE_SOUL_ESCAPE, null, "SOUL_LANTERN"));
        m.put("oro", hacer("oro", "Lluvia de oro", 1200, Particle.DUST, 200, Sound.BLOCK_AMETHYST_BLOCK_CHIME, Color.fromRGB(255, 200, 40), "GOLD_INGOT"));
        m.put("neon", hacer("neon", "Neon", 1500, Particle.DUST, 220, Sound.BLOCK_BEACON_POWER_SELECT, Color.fromRGB(0, 230, 255), "SEA_LANTERN"));
        m.put("dragon", hacer("dragon", "Aliento de dragon", 2500, Particle.DRAGON_BREATH, 220, Sound.ENTITY_ENDER_DRAGON_GROWL, null, "DRAGON_HEAD"));
        return m;
    }

    private static Efecto hacer(String id, String nombre, int precio, Particle part, int cant, Sound snd, Color col, String icono) {
        Efecto e = new Efecto(id);
        e.nombre = nombre;
        e.precio = precio;
        e.particula = part;
        e.cantidad = cant;
        e.sonido = snd;
        e.color = col;
        e.icono = icono;
        return e;
    }

    public static Map<String, Efecto> leer(ConfigurationSection s) {
        if (s == null) return porDefecto();
        Map<String, Efecto> m = new LinkedHashMap<>();
        for (String k : s.getKeys(false)) {
            ConfigurationSection one = s.getConfigurationSection(k);
            if (one == null) continue;
            Efecto e = new Efecto(k.toLowerCase(Locale.ROOT));
            e.nombre = one.getString("nombre", k);
            e.precio = one.getInt("precio", 500);
            e.cantidad = one.getInt("cantidad", 80);
            e.radio = one.getDouble("radio", 1.2);
            e.icono = one.getString("icono", "FIREWORK_STAR");
            try { e.particula = Particle.valueOf(one.getString("particula", "EXPLOSION").toUpperCase(Locale.ROOT)); } catch (Exception ignored) {}
            String snd = one.getString("sonido", "");
            if (!snd.isBlank()) try { e.sonido = Sound.valueOf(snd.toUpperCase(Locale.ROOT)); } catch (Exception ignored) {}
            List<Integer> rgb = new ArrayList<>(one.getIntegerList("color"));
            if (rgb.size() == 3) e.color = Color.fromRGB(rgb.get(0), rgb.get(1), rgb.get(2));
            m.put(e.id, e);
        }
        return m.isEmpty() ? porDefecto() : m;
    }
}
