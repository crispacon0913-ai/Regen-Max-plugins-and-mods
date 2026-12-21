package com.lostworld.br;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;

/** Puente por reflexion a com.lostworld.ww2armas.api.ArmasApi (WW2Armas 0.3.0+). Si no esta, todo devuelve null. */
public final class ArmasBridge {

    private Method arma, municion, mira, municionInv, armas;

    public ArmasBridge(LostWorldBR plugin) {
        Plugin p = Bukkit.getPluginManager().getPlugin("WW2Armas");
        if (p == null) return;
        try {
            Class<?> c = Class.forName("com.lostworld.ww2armas.api.ArmasApi", true, p.getClass().getClassLoader());
            arma = c.getMethod("arma", String.class);
            municion = c.getMethod("municion", String.class, int.class);
            mira = c.getMethod("mira", String.class);
            municionInv = c.getMethod("municionInventario", UUID.class, boolean.class);
            armas = c.getMethod("armas");
        } catch (Throwable t) {
            plugin.getLogger().warning("WW2Armas esta pero es muy viejo (hace falta 0.3.0+): " + t);
            arma = null;
        }
    }

    public boolean disponible() { return arma != null; }

    public ItemStack arma(String id) { return item(arma, id); }

    public ItemStack mira(String tipo) { return item(mira, tipo); }

    public ItemStack municion(String tipo, int n) {
        if (municion == null) return null;
        try {
            return (ItemStack) municion.invoke(null, tipo, n);
        } catch (Throwable t) {
            return null;
        }
    }

    /** id del arma -> tipo de municion que gasta. */
    @SuppressWarnings("unchecked")
    public Map<String, String> armas() {
        if (armas == null) return Map.of();
        try {
            return (Map<String, String>) armas.invoke(null);
        } catch (Throwable t) {
            return Map.of();
        }
    }

    public void municionInventario(Player p, boolean activo) {
        if (municionInv == null) return;
        try {
            municionInv.invoke(null, p.getUniqueId(), activo);
        } catch (Throwable ignored) {
        }
    }

    private ItemStack item(Method m, String arg) {
        if (m == null) return null;
        try {
            return (ItemStack) m.invoke(null, arg);
        } catch (Throwable t) {
            return null;
        }
    }
}
