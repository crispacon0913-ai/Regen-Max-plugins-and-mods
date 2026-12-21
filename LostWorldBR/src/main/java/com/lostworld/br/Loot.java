package com.lostworld.br;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Tablas de loot por rareza (config.yml: loot.*). */
public final class Loot {

    private final LostWorldBR plugin;

    public Loot(LostWorldBR plugin) { this.plugin = plugin; }

    /** Llena el inventario del cofre segun la tabla (nombre = cofre_comun, suministro...). */
    public void llenar(Inventory inv, String tabla, Random r) {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("loot." + tabla);
        if (s == null) return;
        List<Map<?, ?>> filas = s.getMapList("tabla");
        if (filas.isEmpty()) return;
        List<Integer> slots = s.getIntegerList("slots");
        int min = slots.size() > 0 ? slots.get(0) : 1, max = slots.size() > 1 ? slots.get(1) : min;
        int cuantos = min + (max > min ? r.nextInt(max - min + 1) : 0);
        int total = 0;
        for (Map<?, ?> f : filas) total += peso(f);
        List<Integer> libres = new ArrayList<>();
        for (int i = 0; i < inv.getSize(); i++) libres.add(i);
        java.util.Collections.shuffle(libres, r);
        for (int k = 0; k < cuantos && total > 0 && !libres.isEmpty(); k++) {
            int tiro = r.nextInt(total), acum = 0;
            for (Map<?, ?> f : filas) {
                acum += peso(f);
                if (tiro < acum) {
                    for (ItemStack it : crear(f, r)) {
                        if (it == null || libres.isEmpty()) continue;
                        inv.setItem(libres.remove(0), it);
                    }
                    break;
                }
            }
        }
    }

    private static int peso(Map<?, ?> f) {
        Object p = f.get("p");
        return p instanceof Number n ? Math.max(0, n.intValue()) : 1;
    }

    private static int cantidad(Map<?, ?> f, Random r) {
        Object n = f.get("n");
        if (n instanceof Number x) return Math.max(1, x.intValue());
        if (n instanceof List<?> l && l.size() >= 2 && l.get(0) instanceof Number a && l.get(1) instanceof Number b) {
            int lo = a.intValue(), hi = Math.max(lo, b.intValue());
            return lo + r.nextInt(hi - lo + 1);
        }
        return 1;
    }

    /** Un arma sale con algo de municion de su tipo (si el modo es inventario) para no dejarla muerta. */
    private List<ItemStack> crear(Map<?, ?> f, Random r) {
        String t = String.valueOf(f.get("t"));
        List<ItemStack> out = new ArrayList<>();
        int n = cantidad(f, r);
        Items it = plugin.items();
        switch (t) {
            case "arma" -> {
                String id = String.valueOf(f.get("id"));
                ItemStack a = plugin.armas().arma(id);
                if (a == null) return out;
                out.add(a);
                String tipo = plugin.armas().armas().getOrDefault(id, "");
                if (!tipo.isEmpty()) out.add(plugin.armas().municion(tipo, 8 + r.nextInt(17)));
            }
            case "municion" -> out.add(plugin.armas().municion(String.valueOf(f.get("tipo")), n));
            case "mira" -> out.add(plugin.armas().mira(String.valueOf(f.get("id"))));
            case "venda" -> out.add(it.venda(n));
            case "botiquin" -> out.add(it.botiquin(n));
            case "chaleco" -> out.add(it.chaleco(n));
            case "barricada" -> out.add(it.barricada(n));
            case "bengala" -> out.add(it.bengala());
            case "item" -> {
                Material m = Material.matchMaterial(String.valueOf(f.get("m")));
                if (m != null) out.add(new ItemStack(m, n));
            }
            default -> { }
        }
        return out;
    }
}
