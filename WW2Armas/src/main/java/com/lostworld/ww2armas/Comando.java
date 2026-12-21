package com.lostworld.ww2armas;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class Comando implements CommandExecutor, TabCompleter {
    private final WW2ArmasPlugin plugin;
    public Comando(WW2ArmasPlugin plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (a.length == 0) { ayuda(s); return true; }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "lista" -> {
                s.sendMessage("§6Armas (" + plugin.registro().todas().size() + "):");
                for (Arma ar : plugin.registro().todas().values()) s.sendMessage("§7 - §e" + ar.id + " §7" + ar.nombre + " (" + ar.tipo + ")");
            }
            case "dar" -> {
                if (a.length < 2) { s.sendMessage("§cUso: /armas dar <arma> [jugador] [cantidad]"); return true; }
                Arma ar = plugin.registro().get(a[1]);
                if (ar == null) { s.sendMessage("§cArma desconocida. /armas lista"); return true; }
                Player t = a.length >= 3 ? Bukkit.getPlayerExact(a[2]) : (s instanceof Player p ? p : null);
                if (t == null) { s.sendMessage("§cJugador no encontrado."); return true; }
                int n = a.length >= 4 ? parse(a[3], 1) : 1;
                for (int i = 0; i < n; i++) dar(t, plugin.items().crear(ar));
                s.sendMessage("§aDada: " + ar.nombre + (n > 1 ? " x" + n : "") + " a " + t.getName());
            }
            case "municion" -> {
                if (a.length < 2) { s.sendMessage("§cUso: /armas municion <tipo> [cantidad] [jugador]"); return true; }
                int n = a.length >= 3 ? parse(a[2], 32) : 32;
                Player t = a.length >= 4 ? Bukkit.getPlayerExact(a[3]) : (s instanceof Player p ? p : null);
                if (t == null) { s.sendMessage("§cJugador no encontrado."); return true; }
                dar(t, plugin.items().municion(a[1].toLowerCase(Locale.ROOT), n));
                s.sendMessage("§aMunicion " + a[1] + " x" + n);
            }
            case "kit" -> {
                Player t = a.length >= 2 ? Bukkit.getPlayerExact(a[1]) : (s instanceof Player p ? p : null);
                if (t == null) { s.sendMessage("§cJugador no encontrado."); return true; }
                for (Arma ar : plugin.registro().todas().values()) dar(t, plugin.items().crear(ar));
                s.sendMessage("§aTodas las armas dadas a " + t.getName());
            }
            case "mira" -> {
                if (a.length < 2 || !List.of("x2", "x3", "x6").contains(a[1].toLowerCase(Locale.ROOT))) { s.sendMessage("§cUso: /armas mira <x2|x3|x6> [cantidad] [jugador]"); return true; }
                int n = a.length >= 3 ? parse(a[2], 1) : 1;
                Player t = a.length >= 4 ? Bukkit.getPlayerExact(a[3]) : (s instanceof Player p ? p : null);
                if (t == null) { s.sendMessage("§cJugador no encontrado."); return true; }
                for (int i = 0; i < n; i++) dar(t, plugin.items().crearMira(a[1].toLowerCase(Locale.ROOT)));
                s.sendMessage("§aMira " + a[1] + " x" + n + " para " + t.getName() + ". Se arrastra sobre el arma en el inventario.");
            }
            case "quitarmira" -> {
                if (!(s instanceof Player p)) return true;
                ItemStack it = p.getInventory().getItemInMainHand();
                Arma ar = plugin.registro().get(plugin.items().idDe(it));
                if (ar == null) { s.sendMessage("§cTen un arma en la mano."); return true; }
                String m = plugin.items().mira(it);
                if (m.isEmpty()) { s.sendMessage("§cEsa arma no tiene mira puesta."); return true; }
                plugin.limpiar(p);
                it = p.getInventory().getItemInMainHand();
                plugin.items().setMira(it, "");
                p.getInventory().setItemInMainHand(it);
                dar(p, plugin.items().crearMira(m));
                s.sendMessage("§aMira " + m + " quitada.");
            }
            case "recargar" -> { plugin.recargarTodo(); s.sendMessage("§aConfiguracion y armas recargadas (" + plugin.registro().todas().size() + ")."); }
            case "pack" -> {
                if (a.length >= 3 && a[1].equalsIgnoreCase("url")) {
                    plugin.getConfig().set("pack.url", a[2]);
                    plugin.getConfig().set("pack.sha1", a.length >= 4 ? a[3] : "");
                    plugin.saveConfig();
                    for (Player p : Bukkit.getOnlinePlayers()) ArmaListener.mandarPack(plugin, p);
                    s.sendMessage("§aPack actualizado y enviado a los jugadores conectados.");
                } else if (s instanceof Player p) { ArmaListener.mandarPack(plugin, p); s.sendMessage("§aPack enviado (si hay url en config)."); }
            }
            default -> ayuda(s);
        }
        return true;
    }

    private void dar(Player t, ItemStack it) {
        var sobra = t.getInventory().addItem(it);
        for (ItemStack r : sobra.values()) t.getWorld().dropItemNaturally(t.getLocation(), r);
    }

    private int parse(String s, int def) { try { return Math.max(1, Math.min(64, Integer.parseInt(s))); } catch (Exception e) { return def; } }

    private void ayuda(CommandSender s) {
        s.sendMessage("§6/armas lista §7- ver armas");
        s.sendMessage("§6/armas dar <arma> [jugador] [cantidad]");
        s.sendMessage("§6/armas kit [jugador] §7- todas las armas");
        s.sendMessage("§6/armas municion <tipo> [n] [jugador] §7- items de municion (modo inventario)");
        s.sendMessage("§6/armas mira <x2|x3|x6> [n] [jugador] §7- dar una mira; §6/armas quitarmira §7- sacarla del arma en mano");
        s.sendMessage("§6/armas recargar §7- recargar config, §6/armas pack §7- reenviar el pack, §6/armas pack url <enlace> [sha1] §7- cambiar el pack");
        s.sendMessage(plugin.invertido() ? "§7Controles: clic derecho (mantener) dispara, F apunta, clic izquierdo recarga." : "§7Controles: clic izquierdo dispara, clic derecho (mantener) apunta, F recarga.");
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        List<String> r = new ArrayList<>();
        if (a.length == 1) r.addAll(List.of("lista", "dar", "kit", "municion", "mira", "quitarmira", "recargar", "pack"));
        else if (a.length == 2 && a[0].equalsIgnoreCase("dar")) r.addAll(plugin.registro().todas().keySet());
        else if (a.length == 2 && a[0].equalsIgnoreCase("municion")) {
            Set<String> t = new HashSet<>();
            for (Arma ar : plugin.registro().todas().values()) if (!ar.municion.isEmpty()) t.add(ar.municion);
            r.addAll(t);
        } else if ((a.length == 3 && a[0].equalsIgnoreCase("dar")) || (a.length == 2 && a[0].equalsIgnoreCase("kit")) || a.length == 4)
            for (Player p : Bukkit.getOnlinePlayers()) r.add(p.getName());
        String pre = a[a.length - 1].toLowerCase(Locale.ROOT);
        r.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(pre));
        return r;
    }
}
