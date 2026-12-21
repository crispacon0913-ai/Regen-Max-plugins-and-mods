package com.lostworld.ww2.command;

import com.lostworld.ww2.Teams;
import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.util.Msg;
import com.lostworld.ww2.util.Names;
import com.lostworld.ww2.vehicle.Kind;
import com.lostworld.ww2.vehicle.VehicleDef;
import com.lostworld.ww2.war.WarSets;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.lostworld.ww2.command.Args.index;
import static com.lostworld.ww2.command.Args.need;
import static com.lostworld.ww2.command.Args.player;

/** /ww2 guerra: sets de guerra (y /ww2 set SET ... como antes). */
final class WarCommands {
    private final WW2Plugin plugin;

    WarCommands(WW2Plugin plugin) {
        this.plugin = plugin;
    }

    private static String team(String raw) {
        String t = Teams.normalize(raw);
        if (t == null) throw new IllegalArgumentException("Equipo: rojo o azul.");
        return t;
    }

    /** Acepta "quitar avion azul 1" (como en la v0.2) y "quitar azul 1". */
    private static String[] dropKind(String[] a, int at) {
        if (a.length > at + 1 && Kind.of(a[at]) != null && Teams.normalize(a[at]) == null) {
            List<String> l = new ArrayList<>(List.of(a));
            l.remove(at);
            return l.toArray(new String[0]);
        }
        return a;
    }

    void command(CommandSender s, String[] a) throws IOException {
        need(a, 2, "/ww2 guerra list | crear NOMBRE | borrar NOMBRE | SET ...");
        WarSets sets = plugin.sets();
        switch (Names.norm(a[1])) {
            case "list", "lista" -> {
                if (sets.all().isEmpty()) {
                    Msg.send(s, "<gray>No hay sets. /ww2 guerra crear NOMBRE</gray>");
                    return;
                }
                for (WarSets.WarSet ws : sets.all().values()) {
                    int n = 0;
                    for (var l : ws.slots.values()) n += l.size();
                    s.sendMessage(Msg.mm(" <yellow>" + ws.name + "</yellow> <gray>" + n + " vehiculos, " + ws.buttons.size() + " botones</gray>"
                            + (sets.running(ws.name) ? " <green>(activo)</green>" : "")));
                }
                return;
            }
            case "crear" -> {
                need(a, 3, "/ww2 guerra crear NOMBRE");
                String n = Names.id(a[2]);
                if (sets.get(n) != null) throw new IllegalArgumentException("Ya existe el set " + n + ".");
                if (plugin.defs().get(n) != null) throw new IllegalArgumentException("Ya hay un vehiculo llamado " + n + "; usa otro nombre.");
                sets.create(n);
                Msg.send(s, "<green>Set " + n + " creado.</green> <gray>Parate donde va cada vehiculo: /ww2 guerra " + n + " poner rojo|azul VEHICULO</gray>");
                return;
            }
            case "borrar" -> {
                need(a, 3, "/ww2 guerra borrar NOMBRE");
                if (sets.get(a[2]) == null) throw new IllegalArgumentException("No existe el set " + a[2] + ".");
                sets.delete(a[2]);
                Msg.send(s, "<green>Set borrado.</green>");
                return;
            }
            default -> {
            }
        }
        WarSets.WarSet ws = sets.get(a[1]);
        if (ws == null) throw new IllegalArgumentException("No existe el set " + a[1] + ". /ww2 guerra list");
        setCommand(s, ws, a);
    }

    void setCommand(CommandSender s, WarSets.WarSet ws, String[] a) throws IOException {
        WarSets sets = plugin.sets();
        need(a, 3, "/ww2 guerra " + ws.name + " poner | lista | quitar | tp | boton | iniciar | detener");
        String sub = Names.norm(a[2]);
        switch (sub) {
            case "poner", "avion", "torreta", "tanque", "helicoptero", "vehiculo" -> {
                need(a, 5, "/ww2 guerra " + ws.name + " poner rojo|azul VEHICULO [origen]");
                Player p = player(s);
                String team = team(a[3]);
                VehicleDef d = plugin.defs().get(Names.norm(a[4]));
                if (d == null) {
                    // la v0.2 llamaba a las torretas por su tipo; se pasaron como NOMBRE o NOMBRE-torreta
                    d = plugin.defs().get(Names.norm(a[4]) + "-torreta");
                }
                if (d == null) throw new IllegalArgumentException("No existe el vehiculo " + a[4] + ". /ww2 lista");
                if (d.missing() != null) throw new IllegalArgumentException(d.name + ": " + d.missing() + ".");
                boolean exact = a.length > 5 && Names.norm(a[5]).startsWith("origen");
                if (exact && !d.anchored) throw new IllegalArgumentException(d.name + " no se construyo en el mundo; parate donde va y saca 'origen'.");
                int max = sets.maxPerTeam(d.kind);
                if (sets.count(ws, team, d.kind) >= max)
                    throw new IllegalArgumentException("Ese equipo ya tiene " + max + " " + d.kind.label.toLowerCase(Locale.ROOT) + "s (maximo en config.yml).");
                Location at = p.getLocation().clone();
                at.setPitch(0);
                List<WarSets.Slot> slots = ws.slots.get(team);
                slots.add(new WarSets.Slot(d.name, at, exact));
                sets.save();
                Msg.send(s, "<green>" + d.kind.label + " " + d.name + " es el numero " + slots.size() + " del equipo " + team + "</green> <gray>("
                        + (exact ? "va justo donde lo construiste" : "aqui, mirando hacia donde mirabas") + "). Boton: /ww2 guerra " + ws.name
                        + " boton " + team + " " + slots.size() + "</gray>");
            }
            case "lista", "aviones", "torretas" -> {
                for (String t : Teams.NAMES) {
                    List<WarSets.Slot> slots = ws.slots.get(t);
                    if (slots.isEmpty()) continue;
                    s.sendMessage(Msg.mm("<" + Teams.color(t) + ">Equipo " + t + "</" + Teams.color(t) + ">"));
                    for (int i = 0; i < slots.size(); i++) {
                        WarSets.Slot sl = slots.get(i);
                        Location l = sl.at();
                        final int idx = i;
                        boolean button = ws.buttons.stream().anyMatch(b -> b.team().equals(t) && b.index() == idx);
                        VehicleDef d = plugin.defs().get(sl.vehicle());
                        s.sendMessage(Msg.mm(" <white>" + (i + 1) + ".</white> " + (d == null ? "<red>" + sl.vehicle() + " (no existe)</red>" : d.kind.label + " " + d.name)
                                + " <gray>" + (sl.exact() ? "donde se construyo" : l.getWorld().getName() + " " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ())
                                + (button ? " - con boton" : " - sin boton") + "</gray>"));
                    }
                }
            }
            case "quitar" -> {
                String[] b = dropKind(a, 3);
                need(b, 5, "/ww2 guerra " + ws.name + " quitar rojo|azul N");
                String team = team(b[3]);
                int i = index(b[4]);
                List<WarSets.Slot> slots = ws.slots.get(team);
                if (i < 0 || i >= slots.size()) throw new IllegalArgumentException("Ese numero no existe. /ww2 guerra " + ws.name + " lista");
                slots.remove(i);
                sets.slotRemoved(ws, team, i);
                sets.save();
                Msg.send(s, "<green>Quitado.</green> <gray>Los numeros siguientes bajaron uno.</gray>");
            }
            case "tp" -> {
                String[] b = dropKind(a, 3);
                need(b, 5, "/ww2 guerra " + ws.name + " tp rojo|azul N");
                Player p = player(s);
                List<WarSets.Slot> slots = ws.slots.get(team(b[3]));
                int i = index(b[4]);
                if (i < 0 || i >= slots.size()) throw new IllegalArgumentException("Ese numero no existe.");
                p.teleport(slots.get(i).at());
            }
            case "boton" -> {
                String[] b = dropKind(a, 3);
                need(b, 5, "/ww2 guerra " + ws.name + " boton rojo|azul N (mirando el boton o bloque)");
                Player p = player(s);
                Block target = p.getTargetBlockExact(6);
                if (target == null || target.getType().isAir()) throw new IllegalArgumentException("Mira el boton o bloque (a menos de 6 bloques).");
                String team = team(b[3]);
                if (!sets.setButton(ws, team, index(b[4]), target)) throw new IllegalArgumentException("Ese numero no existe. /ww2 guerra " + ws.name + " lista");
                Msg.send(s, "<green>Boton puesto:</green> <gray>clic derecho en " + target.getType().name().toLowerCase(Locale.ROOT)
                        + " trae ese vehiculo cuando no este en juego.</gray>");
            }
            case "iniciar" -> {
                int n = sets.start(ws.name);
                Msg.send(s, "<green>Set " + ws.name + " activo: " + n + " vehiculos puestos.</green>");
            }
            case "detener" -> {
                sets.stop(ws.name);
                Msg.send(s, "<green>Set " + ws.name + " detenido.</green>");
            }
            default -> throw new IllegalArgumentException("Opciones: poner, lista, quitar, tp, boton, iniciar, detener.");
        }
    }
}
