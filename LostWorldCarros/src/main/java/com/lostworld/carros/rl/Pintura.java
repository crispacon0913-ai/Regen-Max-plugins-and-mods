package com.lostworld.carros.rl;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Una pintura (color) de la tienda. Se compra por carro; el diseno original de cada carro es gratis. */
public final class Pintura {

    public final String id;
    public String nombre;
    public int precio = 600;
    public Material bloque = Material.WHITE_CONCRETE;
    public Material icono = Material.WHITE_DYE;

    public Pintura(String id) {
        this.id = id;
        this.nombre = id;
    }

    /** Clave que se guarda en el perfil: carro + pintura. */
    public static String clave(String carro, String pintura) { return carro + ":" + pintura; }

    private static Material mat(String s, Material def) {
        Material m = Material.matchMaterial(s == null ? "" : s.toUpperCase(Locale.ROOT));
        return m == null ? def : m;
    }

    public static Map<String, Pintura> leer(ConfigurationSection s) {
        Map<String, Pintura> out = new LinkedHashMap<>();
        if (s == null) return out;
        int def = s.getInt("precio-defecto", 600);
        ConfigurationSection mapa = s.getConfigurationSection("mapa");
        if (mapa == null) return out;
        for (String k : mapa.getKeys(false)) {
            ConfigurationSection one = mapa.getConfigurationSection(k);
            if (one == null) continue;
            Pintura p = new Pintura(k.toLowerCase(Locale.ROOT));
            p.nombre = one.getString("nombre", k);
            p.precio = one.getInt("precio", def);
            p.bloque = mat(one.getString("bloque"), Material.WHITE_CONCRETE);
            p.icono = mat(one.getString("icono"), Material.WHITE_DYE);
            out.put(p.id, p);
        }
        return out;
    }
}
