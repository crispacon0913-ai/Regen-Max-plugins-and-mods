package com.lostworld.practice.event;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.LocRef;
import com.lostworld.practice.util.Text;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * /event set info EVENTO ...  (presentacion por escenas) y /event set desc EVENTO ... (item Informacion).
 */
public final class EventIntroCommands {

    private EventIntroCommands() {}

    public static void help(Player p) {
        Text.info(p, "<gold><bold>Presentacion del evento</bold></gold> <gray>(se ve en espectador antes de empezar, en orden)");
        Text.info(p, "<white>/event set info EVENTO pos1 5s</white> - la escena 1 se ve desde donde estas parado/mirando, durante 5 s");
        Text.info(p, "<white>/event set info EVENTO 1 TEXTO</white> - texto de la escena 1 (acepta &6 o <gold>; separa lineas con |)");
        Text.info(p, "<white>/event set info EVENTO list</white> | <white>tp 1</white> | <white>remove 1</white> | <white>clear</white> | <white>preview</white>");
        Text.info(p, "<white>/event set lancha</white> - lanchas de desembarco | <white>/event set bomba</white> - bombardeo");
        Text.info(p, "<white>/event set desc EVENTO TEXTO</white> - agrega una linea al item Informacion | <white>desc EVENTO clear</white> | <white>desc EVENTO list</white>");
    }

    /** args = lo que viene despues de "/event set" (args[0] = info|desc). */
    public static void handle(PracticePlugin plugin, Player p, String[] args) {
        if (!p.hasPermission("practice.admin")) {
            Text.error(p, "No tienes permiso para configurar eventos.");
            return;
        }
        if (args.length < 3) {
            if (args[0].equalsIgnoreCase("lancha")) EventLandingCommands.helpLancha(p);
            else if (args[0].equalsIgnoreCase("bomba")) EventLandingCommands.helpBomba(p);
            else help(p);
            return;
        }
        EventManager em = plugin.events();
        EventDef d = em.get(args[1]);
        if (d == null) {
            Text.error(p, "No existe el evento '" + Text.escape(args[1]) + "'. Usa /practice eventos list.");
            return;
        }
        if (args[0].equalsIgnoreCase("desc")) {
            desc(em, p, d, args);
            return;
        }
        if (args[0].equalsIgnoreCase("lancha")) {
            EventLandingCommands.lancha(plugin, em, p, d, args);
            return;
        }
        if (args[0].equalsIgnoreCase("bomba")) {
            EventLandingCommands.bomba(plugin, em, p, d, args);
            return;
        }
        String what = args[2].toLowerCase(Locale.ROOT);
        switch (what) {
            case "list" -> list(p, d);
            case "clear" -> {
                d.scenes.clear();
                em.save();
                Text.ok(p, "Presentacion borrada.");
            }
            case "remove", "tp" -> {
                Integer n = args.length > 3 ? number(args[3]) : null;
                EventDef.Scene sc = n == null ? null : d.scenes.get(n);
                if (sc == null) {
                    Text.error(p, "Esa escena no existe. Mira /event set info " + d.id + " list");
                    return;
                }
                if (what.equals("remove")) {
                    d.scenes.remove(n);
                    em.save();
                    Text.ok(p, "Escena " + n + " eliminada.");
                } else {
                    Location l = sc.camera == null ? null : sc.camera.toLocation();
                    if (l == null) Text.error(p, "Esa escena no tiene posicion (o su mundo no esta cargado).");
                    else p.teleport(l);
                }
            }
            case "preview" -> preview(plugin, p, d);
            default -> {
                if (what.startsWith("pos")) {
                    setPos(plugin, em, p, d, args);
                    return;
                }
                Integer n = number(what);
                if (n == null || n < 1) {
                    help(p);
                    return;
                }
                if (args.length < 4) {
                    EventDef.Scene sc = d.scenes.get(n);
                    Text.info(p, sc == null ? "La escena " + n + " no existe." : "Escena " + n + ": " + Text.escape(sc.text));
                    return;
                }
                EventDef.Scene sc = d.scenes.computeIfAbsent(n, k -> new EventDef.Scene());
                sc.text = strip(String.join(" ", Arrays.copyOfRange(args, 3, args.length)));
                em.save();
                Text.ok(p, "Texto de la escena " + n + " guardado.");
                if (sc.camera == null) Text.info(p, "Falta su posicion: parate donde se vea y usa <white>/event set info " + d.id + " pos" + n + " 5s</white>");
            }
        }
    }

    private static void setPos(PracticePlugin plugin, EventManager em, Player p, EventDef d, String[] args) {
        String rest = args[2].substring(3);
        int i = 3;
        if (rest.isEmpty() && args.length > 3) rest = args[i++]; // "pos 1" tambien vale
        Integer n = number(rest);
        if (n == null || n < 1) {
            Text.error(p, "Uso: /event set info " + d.id + " pos1 5s");
            return;
        }
        if (!plugin.isPracticeWorld(p.getWorld())) {
            Text.error(p, "La camara tiene que estar en " + plugin.lobbyWorldName() + " o " + plugin.arenaWorldName() + ".");
            return;
        }
        EventDef.Scene sc = d.scenes.computeIfAbsent(n, k -> new EventDef.Scene());
        if (args.length > i) {
            Integer secs = number(args[i].toLowerCase(Locale.ROOT).replace("s", ""));
            if (secs == null || secs < 1 || secs > 120) {
                Text.error(p, "Los segundos van de 1 a 120 (ej: 5s).");
                return;
            }
            sc.seconds = secs;
        }
        sc.camera = LocRef.of(p.getLocation());
        em.save();
        Text.ok(p, "Escena " + n + ": camara guardada aqui (mirando hacia donde miras), dura <white>" + sc.seconds + "s</white>.");
        if (sc.text == null || sc.text.isBlank()) Text.info(p, "Ponle texto: <white>/event set info " + d.id + " " + n + " TEXTO</white>");
        Text.info(p, "Total de la presentacion: <white>" + IntroPlayer.totalSeconds(d) + "s</white>. Pruebala con <white>/event set info " + d.id + " preview</white>");
    }

    private static void list(Player p, EventDef d) {
        if (d.scenes.isEmpty()) {
            Text.info(p, "El evento no tiene presentacion. Empieza con <white>/event set info " + d.id + " pos1 5s</white>");
            return;
        }
        Text.info(p, "<gold>Presentacion de " + Text.escape(d.display) + "</gold> <gray>(" + IntroPlayer.totalSeconds(d) + "s en total)");
        for (Map.Entry<Integer, EventDef.Scene> e : d.scenes.entrySet()) {
            EventDef.Scene sc = e.getValue();
            String pos = sc.camera == null ? "<red>sin posicion (se salta)</red>"
                    : "<white>" + sc.camera.world() + " " + Math.round(sc.camera.x()) + " " + Math.round(sc.camera.y()) + " " + Math.round(sc.camera.z()) + "</white>";
            Text.info(p, " <yellow>" + e.getKey() + ".</yellow> " + pos + " <gray>" + sc.seconds + "s -</gray> " + Text.escape(sc.text == null ? "" : sc.text));
        }
    }

    private static void desc(EventManager em, Player p, EventDef d, String[] args) {
        String a = args[2].toLowerCase(Locale.ROOT);
        if (args.length == 3 && a.equals("clear")) {
            d.info.clear();
            em.save();
            Text.ok(p, "Descripcion borrada: el item Informacion mostrara el resumen automatico.");
            return;
        }
        if (args.length == 3 && a.equals("list")) {
            if (d.info.isEmpty()) Text.info(p, "Sin descripcion propia: se muestra el resumen automatico.");
            for (int i = 0; i < d.info.size(); i++) Text.info(p, " " + (i + 1) + ". " + Text.escape(d.info.get(i)));
            return;
        }
        d.info.add(strip(String.join(" ", Arrays.copyOfRange(args, 2, args.length))));
        em.save();
        Text.ok(p, "Linea " + d.info.size() + " agregada al item Informacion.");
    }

    /** El admin se ve la presentacion a si mismo y vuelve a donde estaba. */
    private static void preview(PracticePlugin plugin, Player p, EventDef d) {
        if (d.playableScenes().isEmpty()) {
            Text.error(p, "No hay escenas con posicion todavia.");
            return;
        }
        if (plugin.matches().isInMatch(p.getUniqueId()) || IntroPlayer.isWatching(p.getUniqueId())) {
            Text.error(p, "Ahora no puedes ver la presentacion.");
            return;
        }
        Location back = p.getLocation();
        GameMode gm = p.getGameMode();
        Runnable restore = () -> {
            if (!p.isOnline()) return;
            p.teleport(back);
            p.setGameMode(gm);
            Text.info(p, "Fin de la vista previa.");
        };
        final IntroPlayer[] holder = new IntroPlayer[1];
        holder[0] = new IntroPlayer(plugin, d, () -> p.isOnline() ? List.of(p) : List.of(),
                () -> {
                    boolean ok = p.isOnline() && !plugin.matches().isInMatch(p.getUniqueId());
                    if (!ok) org.bukkit.Bukkit.getScheduler().runTask(plugin, restore);
                    return ok;
                }, restore, false);
        holder[0].start();
    }

    private static Integer number(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Quita comillas que envuelvan todo el texto: /event set info ww2 1 "texto". */
    private static String strip(String s) {
        String t = s.trim();
        if (t.length() >= 2 && (t.startsWith("\"") && t.endsWith("\""))) t = t.substring(1, t.length() - 1);
        return t;
    }
}
