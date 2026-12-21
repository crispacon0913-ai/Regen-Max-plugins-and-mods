package com.lostworld.ww2armas;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Action bar con balas, recarga, cooldown de armas lentas y estado de apuntar. */
public final class Hud {
    private Hud() { }

    private static String barra(int llenos, int total, String on, String off) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < total; i++) b.append(i < llenos ? on : off).append('|');
        return b.toString();
    }

    private static String progreso(double f, int n, String c) {
        int l = (int) Math.round(Math.max(0, Math.min(1, f)) * n);
        return "§8[" + c + "■".repeat(l) + "§7" + "■".repeat(n - l) + "§8]";
    }

    public static Component barra(WW2ArmasPlugin pl, Player p, Arma a, ItemStack it, WW2ArmasPlugin.Estado e) {
        int now = org.bukkit.Bukkit.getCurrentTick();
        StringBuilder s = new StringBuilder();
        if (a.clase == Arma.Clase.GRANADA) {
            s.append("§6").append(a.nombre).append(" §7x§f").append(it.getAmount());
            return WW2ArmasPlugin.legacy(s.toString());
        }
        int b = pl.items().balas(it);
        int segs = Math.min(10, a.cargador);
        int llenos = a.cargador == 0 ? 0 : (int) Math.ceil(b * (double) segs / a.cargador);
        String col = b == 0 ? "§c" : (b * 4 <= a.cargador ? "§6" : "§e");
        if (a.cargador <= 12) s.append(col).append("▮".repeat(b)).append("§8").append("▯".repeat(Math.max(0, a.cargador - b)));
        else s.append(col).append("▮".repeat(llenos)).append("§8").append("▯".repeat(segs - llenos));
        s.append(" ").append(col).append(b).append("§7/").append(a.cargador);
        if (e.recarga != null) {
            double f = (now - e.recargaInicio) / (double) Math.max(1, e.recargaTotal);
            s.append("  §eRecargando ").append(progreso(f, 8, "§e"));
        } else if (b == 0) {
            s.append("  §cVacio §7(").append(pl.invertido() ? "clic izq." : "F").append(" recargar)");
        } else if (a.cadencia >= 8) {
            int pasado = now - e.ultimoDisparo;
            if (pasado < a.cadencia) s.append("  §cEnfriando ").append(progreso(pasado / (double) a.cadencia, 6, "§c"));
            else s.append("  §aListo");
        }
        if (e.apuntando) {
            String mira = pl.miraDe(a, it);
            s.append("  §b◎ ").append(pl.apuntadoListo(e) ? "apuntando" : "apuntando...");
            if (!mira.isEmpty()) s.append(" §3").append(mira);
        }
        return WW2ArmasPlugin.legacy(s.toString());
    }
}
