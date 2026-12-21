package com.lostworld.ww2.command;

import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.util.Msg;
import com.lostworld.ww2.util.Names;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /batalla: lo que usan los jugadores para los eventos de WW2 (unirse, salir, info). */
public final class BattleCommand implements TabExecutor {
    private final WW2Plugin plugin;

    public BattleCommand(WW2Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        try {
            var p = Args.player(s);
            String sub = a.length == 0 ? "unirse" : Names.norm(a[0]);
            switch (sub) {
                case "unirse", "join", "entrar" -> plugin.games().join(p);
                case "salir", "leave" -> plugin.games().leave(p);
                case "info" -> plugin.games().info(p);
                default -> s.sendMessage(Msg.mm("<gray>/" + label + " unirse | salir | info</gray>"));
            }
        } catch (IllegalArgumentException e) {
            s.sendMessage(Msg.mm(Msg.PREFIX + "<red>" + Msg.esc(e.getMessage()) + "</red>"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            for (String o : List.of("unirse", "salir", "info")) if (o.startsWith(a[0].toLowerCase(Locale.ROOT))) out.add(o);
        }
        return out;
    }
}
