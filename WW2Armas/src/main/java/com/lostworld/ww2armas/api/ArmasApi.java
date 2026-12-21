package com.lostworld.ww2armas.api;

import com.lostworld.ww2armas.Arma;
import com.lostworld.ww2armas.WW2ArmasPlugin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * API publica de WW2Armas para otros plugins (se usa por reflexion, p. ej. LostWorldBR).
 * Todos los metodos son estaticos y seguros si el plugin no esta listo (devuelven null / vacio).
 */
public final class ArmasApi {
    private static volatile WW2ArmasPlugin plugin;

    private ArmasApi() {}

    public static void init(WW2ArmasPlugin p) { plugin = p; }

    public static void cerrar() { plugin = null; }

    /** El arma lista para dar (con el cargador lleno), o null si el id no existe. */
    public static ItemStack arma(String id) {
        WW2ArmasPlugin p = plugin;
        if (p == null) return null;
        Arma a = p.registro().get(id);
        return a == null ? null : p.items().crear(a);
    }

    /** Municion de un tipo (rifle, pistola, ametralladora, cartucho, cohete, combustible). */
    public static ItemStack municion(String tipo, int cantidad) {
        WW2ArmasPlugin p = plugin;
        return p == null ? null : p.items().municion(tipo, cantidad);
    }

    public static ItemStack mira(String tipo) {
        WW2ArmasPlugin p = plugin;
        return p == null ? null : p.items().crearMira(tipo);
    }

    /** id -> tipo de municion que gasta ("" si no gasta). Orden de armas.yml. */
    public static Map<String, String> armas() {
        Map<String, String> out = new LinkedHashMap<>();
        WW2ArmasPlugin p = plugin;
        if (p == null) return out;
        for (Arma a : p.registro().todas().values()) out.put(a.id, a.municion == null ? "" : a.municion);
        return out;
    }

    /** id -> tipo del arma (fusil, sub, pistola, francotirador...). */
    public static Map<String, String> tipos() {
        Map<String, String> out = new LinkedHashMap<>();
        WW2ArmasPlugin p = plugin;
        if (p == null) return out;
        for (Arma a : p.registro().todas().values()) out.put(a.id, a.tipo);
        return out;
    }

    /** Si activo, las armas de ese jugador gastan municion del inventario (aunque la config global sea infinita). */
    public static void municionInventario(UUID jugador, boolean activo) {
        WW2ArmasPlugin p = plugin;
        if (p == null) return;
        if (activo) p.municionInventario().add(jugador); else p.municionInventario().remove(jugador);
    }
}
