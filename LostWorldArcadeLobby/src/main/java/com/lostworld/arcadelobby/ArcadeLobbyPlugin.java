package com.lostworld.arcadelobby;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class ArcadeLobbyPlugin extends JavaPlugin {
    private Pegador pegador;

    @Override
    public void onEnable() {
        pegador = new Pegador(this);
        var cmd = getCommand("arcadelobby");
        if (cmd != null) cmd.setExecutor(this);
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (a.length == 0) { ayuda(s); return true; }
        switch (a[0].toLowerCase()) {
            case "lista" -> {
                s.sendMessage("Modulos (en orden):");
                for (Modulo m : Modulos.todos()) s.sendMessage(" - " + m.clave() + ": " + m.nombre() + (m.opcional() ? " (opcional, no entra en todo)" : ""));
            }
            case "construir" -> {
                if (!(s instanceof Player p)) { s.sendMessage("Solo en el juego."); return true; }
                if (a.length < 2) { ayuda(s); return true; }
                // origen = bloque bajo tus pies (piso del lobby, centro)
                Location o = p.getLocation().getBlock().getLocation().subtract(0, 1, 0);
                if (a[1].equalsIgnoreCase("todo")) pegador.pegar(s, Modulos.construirTodo(), o, "lobby completo");
                else {
                    Modulo m = Modulos.buscar(a[1]);
                    if (m == null) { s.sendMessage("Modulo desconocido. Usa /arcadelobby lista"); return true; }
                    Lienzo lz = new Lienzo();
                    m.construir(lz);
                    pegador.pegar(s, lz, o, m.nombre());
                }
            }
            case "deshacer" -> pegador.deshacer(s);
            default -> ayuda(s);
        }
        return true;
    }

    private void ayuda(CommandSender s) {
        s.sendMessage("/arcadelobby lista | construir <modulo|todo> | deshacer");
        s.sendMessage("El origen es el bloque bajo tus pies: sera el centro del piso (61x61, 26 de alto). Ponte en un lugar plano y despejado.");
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        List<String> r = new ArrayList<>();
        if (a.length == 1) { r.add("lista"); r.add("construir"); r.add("deshacer"); }
        else if (a.length == 2 && a[0].equalsIgnoreCase("construir")) {
            r.add("todo");
            for (Modulo m : Modulos.todos()) r.add(m.clave());
        }
        return r;
    }
}
