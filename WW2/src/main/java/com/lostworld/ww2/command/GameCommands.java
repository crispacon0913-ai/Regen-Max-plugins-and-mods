package com.lostworld.ww2.command;

import com.lostworld.ww2.Teams;
import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.ai.Pilot;
import com.lostworld.ww2.game.GameDef;
import com.lostworld.ww2.game.GameManager;
import com.lostworld.ww2.game.GameStore;
import com.lostworld.ww2.game.Spot;
import com.lostworld.ww2.util.Msg;
import com.lostworld.ww2.util.Names;
import com.lostworld.ww2.vehicle.Kind;
import com.lostworld.ww2.vehicle.VehicleDef;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static com.lostworld.ww2.command.Args.need;
import static com.lostworld.ww2.command.Args.num;
import static com.lostworld.ww2.command.Args.player;

/** /ww2 modo (armar los modos de juego) y /ww2 evento (abrirlos, empezarlos, detenerlos). */
final class GameCommands {
    static final List<String> SETTINGS = List.of("min", "max", "vidas", "reaparicion", "tiempo", "inscripcion", "vida-barco", "vida-motor",
            "max-vivos", "oleadas-auto", "descanso", "vida-extra", "vida-punto");

    private final WW2Plugin plugin;

    GameCommands(WW2Plugin plugin) {
        this.plugin = plugin;
    }

    private GameStore store() {
        return plugin.games().store();
    }

    private GameManager gm() {
        return plugin.games();
    }

    private GameDef def(String name) {
        GameDef d = store().get(Names.norm(name));
        if (d == null) throw new IllegalArgumentException("No existe el modo " + name + ". /ww2 modo lista");
        return d;
    }

    private static String team(String raw, GameDef d) {
        if (raw == null) {
            if (d.type == GameDef.Type.DEFENSA) return "azul";
            throw new IllegalArgumentException("Falta el equipo: rojo o azul.");
        }
        String t = Teams.normalize(raw);
        if (t == null) throw new IllegalArgumentException("Equipo: rojo o azul.");
        return t;
    }

    private static String rest(String[] a, int from) {
        return String.join(" ", Arrays.copyOfRange(a, from, a.length));
    }

    private static void ok(CommandSender s, String mm) {
        Msg.send(s, "<green>" + mm + "</green>");
    }

    // ------------------------------------------------------------------ /ww2 modo

    void modo(CommandSender s, String[] a) throws IOException {
        if (a.length < 2) {
            help(s);
            return;
        }
        String sub = Names.norm(a[1]);
        switch (sub) {
            case "lista", "list" -> {
                if (store().all().isEmpty()) Msg.send(s, "<gray>No hay modos. Crea uno con /ww2 modo crear NOMBRE defensa|cruceros|helicarriers</gray>");
                for (GameDef d : store().all().values()) {
                    List<String> p = d.problems(plugin);
                    s.sendMessage(Msg.mm(" <yellow>" + d.name + "</yellow> <gray>(" + d.type.key() + ") " + Msg.esc(d.display) + " - </gray>"
                            + (p.isEmpty() ? "<green>listo</green>" : "<red>le falta " + p.size() + " cosa" + (p.size() == 1 ? "" : "s") + "</red>")));
                }
                return;
            }
            case "crear" -> {
                need(a, 4, "/ww2 modo crear NOMBRE defensa|cruceros|helicarriers");
                String n = Names.id(a[2]);
                GameDef.Type t = GameDef.Type.of(a[3]);
                if (t == null) throw new IllegalArgumentException("Tipo: defensa, cruceros o helicarriers (la version Star Wars es cruceros con otros nombres).");
                if (store().get(n) != null) throw new IllegalArgumentException("Ya existe el modo " + n + ".");
                store().create(n, t);
                ok(s, "Modo <white>" + n + "</white> (" + t.key() + ") creado.");
                nextSteps(s, store().get(n));
                return;
            }
            case "borrar" -> {
                need(a, 3, "/ww2 modo borrar NOMBRE");
                GameDef d = def(a[2]);
                store().delete(d.name);
                ok(s, "Modo " + d.name + " borrado.");
                return;
            }
            default -> {
            }
        }
        GameDef d = def(a[1]);
        if (a.length < 3) {
            info(s, d);
            return;
        }
        String what = Names.norm(a[2]);
        switch (what) {
            case "info" -> info(s, d);
            case "ver", "mostrar" -> show(player(s), d);
            case "nombre" -> {
                need(a, 4, "/ww2 modo " + d.name + " nombre TEXTO");
                d.display = rest(a, 3);
                save(s, d, "Nombre: <white>" + Msg.esc(d.display) + "</white>");
            }
            case "equipo" -> {
                need(a, 5, "/ww2 modo " + d.name + " equipo rojo|azul NOMBRE");
                String t = team(a[3], d);
                d.teamNames.put(t, rest(a, 4));
                save(s, d, "El equipo " + t + " se llama <white>" + Msg.esc(d.teamName(t)) + "</white>.");
            }
            case "objetivo" -> {
                need(a, 5, "/ww2 modo " + d.name + " objetivo rojo|azul TEXTO|quitar");
                String t = team(a[3], d);
                if (Names.norm(a[4]).equals("quitar")) d.goals.remove(t);
                else d.goals.put(t, rest(a, 4));
                save(s, d, "Objetivo de " + t + ": <white>" + Msg.esc(d.goal(t)) + "</white>");
            }
            case "spawn", "aparece" -> spawn(s, d, a);
            case "kit" -> kit(s, d, a);
            case "guerra", "set" -> {
                need(a, 4, "/ww2 modo " + d.name + " guerra SET|ninguno");
                String n = Names.norm(a[3]);
                if (n.equals("ninguno") || n.equals("quitar")) d.warSet = null;
                else {
                    if (plugin.sets().get(n) == null) throw new IllegalArgumentException("No existe el set de guerra " + n + ". /ww2 guerra list");
                    d.warSet = n;
                }
                save(s, d, d.warSet == null ? "Sin set de guerra." : "Al empezar se activa el set <white>" + d.warSet + "</white> y al terminar se detiene.");
            }
            case "salida" -> {
                if (a.length > 3 && Names.norm(a[3]).equals("quitar")) d.exit = null;
                else d.exit = Spot.of(player(s).getLocation());
                save(s, d, d.exit == null ? "Al terminar cada uno vuelve a donde estaba." : "Al terminar todos van a <white>" + d.exit.text() + "</white>.");
            }
            case "ajuste", "ajustes" -> setting(s, d, a);
            case "barco" -> ship(s, d, a);
            case "aparicion", "apariciones" -> enemySpawn(s, d, a);
            case "enemigo", "enemigos" -> enemy(s, d, a);
            case "oleada", "oleadas" -> wave(s, d, a);
            case "decorado" -> decor(s, d, a);
            case "motor", "motores", "punto", "puntos" -> engine(s, d, a);
            case "colocar", "holograma" -> place(s, d, a);
            case "colocados", "colocado" -> placed(s, d, a);
            case "bot", "bots" -> bots(s, d, a);
            case "efectos" -> {
                need(a, 4, "/ww2 modo " + d.name + " efectos 0-3 (0 = nada, 1 = normal, 2 = mucho)");
                helicarriers(d);
                d.effects = Math.max(0, Math.min(3, num(a[3])));
                save(s, d, "Efectos en el aire: " + Msg.num(d.effects) + (d.effects <= 0 ? " (apagados)" : ""));
            }
            default -> help(s);
        }
    }

    private void save(CommandSender s, GameDef d, String msg) throws IOException {
        store().save(d);
        ok(s, msg);
    }

    private void nextSteps(CommandSender s, GameDef d) {
        List<String> p = d.problems(plugin);
        if (p.isEmpty()) {
            Msg.send(s, "<green>Listo para jugar:</green> <white>/ww2 evento abrir " + d.name + "</white> <gray>(o /ww2 evento probar " + d.name + " solo)</gray>");
            return;
        }
        Msg.send(s, "<gray>Le falta:</gray>");
        for (String x : p) s.sendMessage(Msg.mm(" <red>-</red> <gray>" + Msg.esc(x) + "</gray>"));
    }

    private void info(CommandSender s, GameDef d) {
        s.sendMessage(Msg.mm("<gold><bold>" + Msg.esc(d.display) + "</bold></gold> <gray>(" + d.name + ", " + d.type.key() + ")</gray>"));
        for (String t : d.playerTeams()) {
            s.sendMessage(Msg.mm(" <" + GameDef.color(t) + ">" + t + "</" + GameDef.color(t) + "> <white>" + Msg.esc(d.teamName(t)) + "</white> <gray>- "
                    + d.spawns.get(t).size() + " spawns, kit " + (d.kits.containsKey(t) ? "<green>si</green>" : "<yellow>no (entran sin nada)</yellow>")
                    + (d.versus() ? ", " + d.engines.get(t).size() + " " + d.pointsWord() : "") + "</gray>"));
            s.sendMessage(Msg.mm("   <gray>Objetivo: " + Msg.esc(d.goal(t)) + "</gray>"));
        }
        s.sendMessage(Msg.mm(" <gray>Jugadores " + d.minPlayers + "-" + d.maxPlayers + ", vidas " + (d.lives > 0 ? d.lives : "sin limite")
                + ", reaparicion " + d.respawnSeconds + "s, tiempo " + (d.timeLimit > 0 ? d.timeLimit + "s" : "sin limite")
                + ", set de guerra " + (d.warSet == null ? "ninguno" : d.warSet) + "</gray>"));
        if (d.type == GameDef.Type.DEFENSA) {
            s.sendMessage(Msg.mm(" <gray>Barco: " + (d.shipA == null ? "<red>esquina1 sin marcar</red>" : d.shipA.text()) + " a "
                    + (d.shipB == null ? "<red>esquina2 sin marcar</red>" : d.shipB.text()) + ", vida " + Math.round(d.shipHealth) + "</gray>"));
            s.sendMessage(Msg.mm(" <gray>Enemigos: " + (d.enemies.isEmpty() ? "ninguno" : String.join(", ", d.enemies)) + " | apariciones "
                    + d.enemySpawns.size() + " | max vivos " + d.maxAlive + " | descanso " + d.rest + "s | vida extra por oleada "
                    + Math.round(d.hpGrowth * 100) + "%</gray>"));
            s.sendMessage(Msg.mm(" <gray>Oleadas: " + (d.waves.isEmpty() ? d.autoWaves + " automaticas" : d.waves.size() + " armadas (/ww2 modo " + d.name + " oleada lista)") + "</gray>"));
            GameDef.Decor dc = d.decor;
            s.sendMessage(Msg.mm(" <gray>Decorado: " + (dc.models.isEmpty() ? "ninguno" : String.join(", ", dc.models)) + ", "
                    + (dc.heading == null ? "<yellow>rumbo sin marcar</yellow>" : "rumbo " + Math.round(dc.heading) + "°, agua y=" + Msg.num(dc.waterY))
                    + ", " + dc.count + " a la vez, velocidad " + Msg.num(dc.speed) + "</gray>"));
        } else {
            s.sendMessage(Msg.mm(" <gray>Vida de cada " + d.pointWord() + ": " + Math.round(d.engineHealth) + "</gray>"));
        }
        if (d.type == GameDef.Type.HELICARRIERS) {
            s.sendMessage(Msg.mm(" <gray>Vehiculos colocados: " + d.placed.size() + " (/ww2 modo " + d.name + " colocados)</gray>"));
            s.sendMessage(Msg.mm(" <gray>Bots: " + (d.enemies.isEmpty() ? "<yellow>ninguno (agrega aviones con /ww2 modo " + d.name + " bots agregar AVION)</yellow>" : String.join(", ", d.enemies))
                    + " | " + d.botBase + " + " + Msg.num(d.botPerPlayer) + " por jugador, max " + d.botMax + " | reaparecen en " + d.botRespawn + "s | "
                    + d.botLevel + " | bando " + d.botSide + " | dano a puntos " + Msg.num(d.botPointDamage) + " | apariciones " + d.enemySpawns.size()
                    + (d.enemySpawns.isEmpty() ? " (alrededor de las naves)" : "") + "</gray>"));
            s.sendMessage(Msg.mm(" <gray>Efectos en el aire: " + Msg.num(d.effects) + "</gray>"));
        }
        nextSteps(s, d);
    }

    // ------------------------------------------------------------------ partes del modo

    private void spawn(CommandSender s, GameDef d, String[] a) throws IOException {
        boolean remove = a.length > 3 && Names.norm(a[3]).equals("quitar");
        String t = team(a.length > (remove ? 4 : 3) ? a[remove ? 4 : 3] : null, d);
        Player p = player(s);
        List<Spot> list = d.spawns.get(t);
        if (remove) {
            if (!removeNearest(list, p.getLocation())) throw new IllegalArgumentException("El equipo " + t + " no tiene spawns en este mundo.");
            save(s, d, "Quite el spawn de " + t + " mas cercano (quedan " + list.size() + ").");
            return;
        }
        list.add(Spot.of(p.getLocation()));
        save(s, d, "Spawn " + list.size() + " de <white>" + Msg.esc(d.teamName(t)) + "</white> guardado donde estas (mirando hacia donde miras).");
    }

    private static boolean removeNearest(List<Spot> list, Location at) {
        Spot best = null;
        double bd = Double.MAX_VALUE;
        for (Spot sp : list) {
            Location l = sp.location();
            if (l == null || l.getWorld() != at.getWorld()) continue;
            double dd = l.distanceSquared(at);
            if (dd < bd) {
                bd = dd;
                best = sp;
            }
        }
        return best != null && list.remove(best);
    }

    private void kit(CommandSender s, GameDef d, String[] a) throws IOException {
        boolean remove = a.length > 3 && Names.norm(a[3]).equals("quitar");
        String t = team(a.length > (remove ? 4 : 3) ? a[remove ? 4 : 3] : null, d);
        if (remove) {
            d.kits.remove(t);
            save(s, d, "Kit de " + t + " quitado (entran sin nada).");
            return;
        }
        Player p = player(s);
        ItemStack[] items = p.getInventory().getContents();
        ItemStack[] copy = new ItemStack[items.length];
        int n = 0;
        for (int k = 0; k < items.length; k++) {
            copy[k] = items[k] == null || items[k].getType().isAir() ? null : items[k].clone();
            if (copy[k] != null) n++;
        }
        d.kits.put(t, copy);
        save(s, d, "Kit de <white>" + Msg.esc(d.teamName(t)) + "</white> guardado con tu inventario (" + n + " objetos, con armadura y mano izquierda).");
    }

    private void setting(CommandSender s, GameDef d, String[] a) throws IOException {
        need(a, 5, "/ww2 modo " + d.name + " ajuste " + String.join("|", SETTINGS) + " VALOR");
        String key = Names.norm(a[3]);
        double v = num(a[4]);
        int i = (int) Math.round(v);
        switch (key) {
            case "min" -> d.minPlayers = Math.max(1, i);
            case "max" -> d.maxPlayers = Math.max(1, i);
            case "vidas" -> d.lives = Math.max(0, i);
            case "reaparicion" -> d.respawnSeconds = Math.max(0, i);
            case "tiempo" -> d.timeLimit = Math.max(0, i);
            case "inscripcion" -> d.registration = Math.max(15, i);
            case "vida-barco" -> d.shipHealth = Math.max(1, v);
            case "vida-motor", "vida-punto" -> d.engineHealth = Math.max(1, v);
            case "max-vivos" -> d.maxAlive = Math.max(1, i);
            case "oleadas-auto" -> d.autoWaves = Math.max(1, i);
            case "descanso" -> d.rest = Math.max(1, i);
            case "vida-extra" -> d.hpGrowth = Math.max(0, v > 1 ? v / 100 : v);
            default -> throw new IllegalArgumentException("Ajustes: " + String.join(", ", SETTINGS) + ".");
        }
        save(s, d, key + " = " + a[4]);
    }

    /** El bloque que mira (hasta 8 bloques) o el de sus pies. */
    private static Block aimed(Player p) {
        Block b = p.getTargetBlockExact(8, FluidCollisionMode.NEVER);
        return b != null ? b : p.getLocation().getBlock();
    }

    private void ship(CommandSender s, GameDef d, String[] a) throws IOException {
        need(a, 4, "/ww2 modo " + d.name + " barco esquina1|esquina2");
        if (d.type != GameDef.Type.DEFENSA) throw new IllegalArgumentException("El barco a defender es del modo defensa.");
        Block b = aimed(player(s));
        String c = Names.norm(a[3]);
        if (c.equals("esquina1") || c.equals("1")) d.shipA = Spot.block(b.getLocation());
        else if (c.equals("esquina2") || c.equals("2")) d.shipB = Spot.block(b.getLocation());
        else throw new IllegalArgumentException("Uso: /ww2 modo " + d.name + " barco esquina1|esquina2 (mirando al bloque de la esquina)");
        save(s, d, "Esquina del barco: <white>" + b.getX() + " " + b.getY() + " " + b.getZ() + "</white>. <gray>Marca dos esquinas opuestas que encierren todo el barco (casco, cubierta y mastiles).</gray>");
    }

    private void enemySpawn(CommandSender s, GameDef d, String[] a) throws IOException {
        need(a, 4, "/ww2 modo " + d.name + " aparicion agregar|quitar");
        Player p = player(s);
        if (Names.norm(a[3]).equals("quitar")) {
            if (!removeNearest(d.enemySpawns, p.getLocation())) throw new IllegalArgumentException("No hay apariciones en este mundo.");
            save(s, d, "Quite la aparicion mas cercana (quedan " + d.enemySpawns.size() + ").");
            return;
        }
        d.enemySpawns.add(Spot.of(p.getLocation()));
        save(s, d, "Aparicion de enemigos " + d.enemySpawns.size() + " guardada donde estas (a esta altura). "
                + "<gray>Ponla en el aire, a unos 80-120 bloques del barco, donde la vean llegar.</gray>");
    }

    private VehicleDef aiVehicle(String name) {
        VehicleDef v = plugin.defs().get(Names.norm(name));
        if (v == null) throw new IllegalArgumentException("No existe el vehiculo " + name + ".");
        if (v.kind != Kind.AVION && v.kind != Kind.HELICOPTERO) throw new IllegalArgumentException("La IA solo maneja aviones y helicopteros.");
        return v;
    }

    private void enemy(CommandSender s, GameDef d, String[] a) throws IOException {
        need(a, 5, "/ww2 modo " + d.name + " enemigo agregar|quitar VEHICULO");
        boolean add = !Names.norm(a[3]).equals("quitar");
        if (add) {
            VehicleDef v = aiVehicle(a[4]);
            if (!d.enemies.contains(v.name)) d.enemies.add(v.name);
            save(s, d, "Enemigos de las oleadas automaticas: <white>" + String.join(", ", d.enemies) + "</white>");
        } else {
            d.enemies.remove(Names.norm(a[4]));
            save(s, d, "Enemigos: <white>" + (d.enemies.isEmpty() ? "ninguno" : String.join(", ", d.enemies)) + "</white>");
        }
    }

    private void wave(CommandSender s, GameDef d, String[] a) throws IOException {
        String usage = "/ww2 modo " + d.name + " oleada lista | borrar-todas | N agregar VEHICULO CANTIDAD [patron] [objetivo] [vida] | N quitar | N descanso SEG";
        need(a, 4, usage);
        String sub = Names.norm(a[3]);
        if (sub.equals("lista")) {
            if (d.waves.isEmpty()) {
                Msg.send(s, "<gray>Sin oleadas armadas: se usan " + d.autoWaves + " automaticas con los enemigos " + d.enemies + ".</gray>");
                return;
            }
            for (int k = 0; k < d.waves.size(); k++) {
                GameDef.Wave w = d.waves.get(k);
                List<String> parts = new ArrayList<>();
                for (GameDef.Group g : w.groups) parts.add(g.text());
                s.sendMessage(Msg.mm(" <yellow>Oleada " + (k + 1) + "</yellow> <gray>" + (parts.isEmpty() ? "vacia" : Msg.esc(String.join(" + ", parts)))
                        + (w.rest >= 0 ? " | descanso " + w.rest + "s" : "") + "</gray>"));
            }
            return;
        }
        if (sub.equals("borrar-todas")) {
            d.waves.clear();
            save(s, d, "Oleadas borradas: se usan las automaticas.");
            return;
        }
        int n;
        try {
            n = Integer.parseInt(a[3]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Uso: " + usage);
        }
        if (n < 1 || n > d.waves.size() + 1) throw new IllegalArgumentException("La oleada va de 1 a " + (d.waves.size() + 1) + ".");
        need(a, 5, usage);
        String op = Names.norm(a[4]);
        if (op.equals("quitar")) {
            if (n > d.waves.size()) throw new IllegalArgumentException("No existe la oleada " + n + ".");
            d.waves.remove(n - 1);
            save(s, d, "Oleada " + n + " quitada (las siguientes corren un numero).");
            return;
        }
        if (n == d.waves.size() + 1) d.waves.add(new GameDef.Wave());
        GameDef.Wave w = d.waves.get(n - 1);
        if (op.equals("descanso")) {
            need(a, 6, usage);
            w.rest = Math.max(0, (int) num(a[5]));
            save(s, d, "Despues de la oleada " + n + " hay " + w.rest + " s de descanso.");
            return;
        }
        if (!op.equals("agregar")) throw new IllegalArgumentException("Uso: " + usage);
        need(a, 7, usage);
        VehicleDef v = aiVehicle(a[5]);
        int count = Math.max(1, Math.min(30, (int) num(a[6])));
        Pilot.Pattern pat = null;
        Pilot.Aim aim = null;
        double hp = 0;
        for (int k = 7; k < a.length; k++) {
            Pilot.Pattern pp = Pilot.Pattern.of(a[k]);
            Pilot.Aim aa = Pilot.Aim.of(a[k]);
            if (pp != null) pat = pp;
            else if (aa != null) aim = aa;
            else if (Names.norm(a[k]).equals("azar")) pat = null;
            else hp = num(a[k]);
        }
        if (pat != null && !(v.kind == Kind.HELICOPTERO ? Pilot.Pattern.HELI : Pilot.Pattern.PLANE).contains(pat))
            throw new IllegalArgumentException("Patron " + pat.key() + " no sirve para " + v.kind.label.toLowerCase(Locale.ROOT) + ". Avion: circulo, pasada, zigzag, bombardero, kamikaze. Helicoptero: flotar, kamikaze.");
        w.groups.add(new GameDef.Group(v.name, count, pat, aim, hp));
        save(s, d, "Oleada " + n + ": " + Msg.esc(w.groups.get(w.groups.size() - 1).text()));
    }

    private void decor(CommandSender s, GameDef d, String[] a) throws IOException {
        String usage = "/ww2 modo " + d.name + " decorado agregar|quitar MODELO | rumbo | agua [Y] | ajuste cantidad|velocidad|largo|lado-min|lado-max|estela VALOR";
        need(a, 4, usage);
        GameDef.Decor dc = d.decor;
        switch (Names.norm(a[3])) {
            case "agregar" -> {
                need(a, 5, usage);
                VehicleDef v = plugin.defs().get(Names.norm(a[4]));
                if (v == null || v.kind != Kind.DECORADO) throw new IllegalArgumentException("No existe el decorado " + a[4] + " (crealo con /ww2 crear decorado " + a[4] + ").");
                if (!dc.models.contains(v.name)) dc.models.add(v.name);
                save(s, d, "Decorados: <white>" + String.join(", ", dc.models) + "</white>");
            }
            case "quitar" -> {
                need(a, 5, usage);
                dc.models.remove(Names.norm(a[4]));
                save(s, d, "Decorados: <white>" + (dc.models.isEmpty() ? "ninguno" : String.join(", ", dc.models)) + "</white>");
            }
            case "rumbo" -> {
                Player p = player(s);
                dc.heading = (float) (Math.round(p.getLocation().getYaw() / 5f) * 5f);
                if (dc.waterY == 62 || dc.waterY == 0) {
                    Double w = waterBelow(p.getLocation());
                    if (w != null) dc.waterY = w;
                }
                save(s, d, "El barco \"navega\" hacia donde miras (" + Math.round(dc.heading) + "°): los islotes pasan hacia atras. Agua en y=" + Msg.num(dc.waterY)
                        + ". <gray>Si no es la altura del agua: /ww2 modo " + d.name + " decorado agua</gray>");
            }
            case "agua" -> {
                if (a.length > 4) dc.waterY = num(a[4]);
                else {
                    Double w = waterBelow(player(s).getLocation());
                    if (w == null) throw new IllegalArgumentException("No encontre agua debajo tuyo. Pon la altura: /ww2 modo " + d.name + " decorado agua Y");
                    dc.waterY = w;
                }
                save(s, d, "Altura del agua para los islotes: y=" + Msg.num(dc.waterY));
            }
            case "ajuste" -> {
                need(a, 6, usage);
                String k = Names.norm(a[4]);
                if (k.equals("estela")) dc.wake = !List.of("no", "false", "0").contains(Names.norm(a[5]));
                else {
                    double v = num(a[5]);
                    switch (k) {
                        case "cantidad" -> dc.count = Math.max(0, Math.min(20, (int) v));
                        case "velocidad" -> dc.speed = Math.max(0, v);
                        case "largo" -> dc.length = Math.max(20, v);
                        case "lado-min" -> dc.sideMin = Math.max(0, v);
                        case "lado-max" -> dc.sideMax = Math.max(0, v);
                        default -> throw new IllegalArgumentException("Uso: " + usage);
                    }
                }
                save(s, d, "decorado " + k + " = " + a[5]);
            }
            default -> throw new IllegalArgumentException("Uso: " + usage);
        }
    }

    /** La superficie del agua debajo (o a la altura) de ese lugar. */
    private static Double waterBelow(Location from) {
        Block b = from.getBlock();
        for (int k = 0; k < 60; k++) {
            Block x = b.getRelative(0, -k, 0);
            if (x.getType() == Material.WATER && x.getRelative(0, 1, 0).getType() != Material.WATER) return x.getY() + 0.9;
        }
        return null;
    }

    private void engine(CommandSender s, GameDef d, String[] a) throws IOException {
        String word = d.type == GameDef.Type.HELICARRIERS ? "punto" : "motor";
        String usage = "/ww2 modo " + d.name + " " + word + " rojo|azul [radio] | " + word + " quitar rojo|azul N";
        if (!d.versus()) throw new IllegalArgumentException("Los motores son del modo cruceros y los puntos clave del modo helicarriers.");
        need(a, 4, usage);
        if (Names.norm(a[3]).equals("quitar")) {
            need(a, 6, usage);
            String t = team(a[4], d);
            int i = (int) num(a[5]) - 1;
            List<GameDef.Engine> list = d.engines.get(t);
            if (i < 0 || i >= list.size()) throw new IllegalArgumentException("El equipo " + t + " tiene " + list.size() + " " + d.pointsWord() + ".");
            list.remove(i);
            save(s, d, cap(d.pointWord()) + " " + (i + 1) + " de " + t + " quitado.");
            return;
        }
        String t = team(a[3], d);
        double radius = a.length > 4 ? Math.max(0.5, Math.min(8, num(a[4]))) : 2.5;
        Block b = aimed(player(s));
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        d.engines.get(t).add(new GameDef.Engine(Spot.of(c), radius));
        save(s, d, cap(d.pointWord()) + " " + d.engines.get(t).size() + " de <white>" + Msg.esc(d.teamName(t)) + "</white> en " + b.getX() + " " + b.getY() + " " + b.getZ()
                + " (radio " + Msg.num(radius) + "). <gray>Todo bloque a esa distancia del centro es parte del " + d.pointWord() + ".</gray>");
    }

    private static String cap(String w) {
        return Character.toUpperCase(w.charAt(0)) + w.substring(1);
    }

    private static void helicarriers(GameDef d) {
        if (d.type != GameDef.Type.HELICARRIERS) throw new IllegalArgumentException("Eso es del modo helicarriers.");
    }

    /** /ww2 modo N colocar ...: la herramienta con holograma. */
    private void place(CommandSender s, GameDef d, String[] a) {
        String usage = "/ww2 modo " + d.name + " colocar VEHICULO rojo|azul [reaparece SEG] | spawn rojo|azul | aparicion | "
                + (d.versus() ? (d.type == GameDef.Type.HELICARRIERS ? "punto" : "motor") + " rojo|azul [radio] | " : "") + "salir";
        need(a, 4, usage);
        Player p = player(s);
        String what = Names.norm(a[3]);
        var placer = plugin.placer();
        switch (what) {
            case "salir", "terminar", "parar" -> placer.stop(p, true);
            case "spawn" -> {
                need(a, 5, usage);
                placer.start(p, d, com.lostworld.ww2.game.Placer.What.SPAWN, null, team(a[4], d), -1, 0);
            }
            case "aparicion", "bots", "bot" -> {
                VehicleDef v = d.enemies.isEmpty() ? null : plugin.defs().get(d.enemies.get(0));
                placer.start(p, d, com.lostworld.ww2.game.Placer.What.APARICION, v, null, -1, 0);
            }
            case "punto", "motor" -> {
                if (!d.versus()) throw new IllegalArgumentException("Los puntos clave son de los modos cruceros y helicarriers.");
                need(a, 5, usage);
                double r = a.length > 5 ? Math.max(0.5, Math.min(8, num(a[5]))) : 2.5;
                placer.start(p, d, com.lostworld.ww2.game.Placer.What.PUNTO, null, team(a[4], d), -1, r);
            }
            default -> {
                helicarriers(d);
                VehicleDef v = plugin.defs().get(what);
                if (v == null) throw new IllegalArgumentException("No existe el vehiculo " + a[3] + ". Uso: " + usage);
                need(a, 5, usage);
                String t = team(a[4], d);
                int respawn = -1;
                for (int k = 5; k < a.length; k++) {
                    String x = Names.norm(a[k]);
                    if (x.equals("reaparece") || x.equals("reaparicion")) continue;
                    respawn = Math.max(0, (int) num(a[k]));
                }
                placer.start(p, d, com.lostworld.ww2.game.Placer.What.VEHICULO, v, t, respawn, 0);
            }
        }
    }

    private void placed(CommandSender s, GameDef d, String[] a) throws IOException {
        helicarriers(d);
        String usage = "/ww2 modo " + d.name + " colocados [lista] | quitar N | cerca | reaparece N SEG | borrar-todos";
        String op = a.length > 3 ? Names.norm(a[3]) : "lista";
        switch (op) {
            case "lista" -> {
                if (d.placed.isEmpty()) {
                    Msg.send(s, "<gray>No hay vehiculos colocados. Ponlos con /ww2 modo " + d.name + " colocar VEHICULO rojo|azul</gray>");
                    return;
                }
                for (int k = 0; k < d.placed.size(); k++)
                    s.sendMessage(Msg.mm(" <yellow>" + (k + 1) + "</yellow> <gray>" + Msg.esc(d.placed.get(k).text()) + "</gray>"));
            }
            case "quitar" -> {
                need(a, 5, usage);
                int i = (int) num(a[4]) - 1;
                if (i < 0 || i >= d.placed.size()) throw new IllegalArgumentException("Hay " + d.placed.size() + " colocados.");
                GameDef.Placed x = d.placed.remove(i);
                save(s, d, "Quite " + x.vehicle() + " (los siguientes corren un numero).");
            }
            case "cerca" -> {
                Player p = player(s);
                int best = -1;
                double bd = 15 * 15;
                for (int k = 0; k < d.placed.size(); k++) {
                    Location l = d.placed.get(k).at().location();
                    if (l == null || l.getWorld() != p.getWorld()) continue;
                    double dd = l.distanceSquared(p.getLocation());
                    if (dd < bd) {
                        bd = dd;
                        best = k;
                    }
                }
                if (best < 0) throw new IllegalArgumentException("No hay vehiculos colocados a menos de 15 bloques.");
                GameDef.Placed x = d.placed.remove(best);
                save(s, d, "Quite " + x.vehicle() + " (el colocado mas cercano).");
            }
            case "reaparece", "reaparicion" -> {
                need(a, 6, usage);
                int i = (int) num(a[4]) - 1;
                if (i < 0 || i >= d.placed.size()) throw new IllegalArgumentException("Hay " + d.placed.size() + " colocados.");
                GameDef.Placed x = d.placed.get(i);
                d.placed.set(i, new GameDef.Placed(x.vehicle(), x.team(), x.at(), Math.max(0, (int) num(a[5]))));
                save(s, d, x.vehicle() + " reaparece " + Math.max(0, (int) num(a[5])) + " s despues de que lo destruyan.");
            }
            case "borrar-todos" -> {
                d.placed.clear();
                save(s, d, "Quite todos los vehiculos colocados.");
            }
            default -> throw new IllegalArgumentException("Uso: " + usage);
        }
    }

    private void bots(CommandSender s, GameDef d, String[] a) throws IOException {
        helicarriers(d);
        String usage = "/ww2 modo " + d.name + " bots agregar|quitar AVION | base N | por-jugador N | max N | reaparicion SEG | dificultad facil|normal|dificil|experto | bando ia|equipos | dano-puntos N";
        need(a, 5, usage);
        String op = Names.norm(a[3]);
        String val = Names.norm(a[4]);
        switch (op) {
            case "agregar" -> {
                VehicleDef v = aiVehicle(a[4]);
                if (!d.enemies.contains(v.name)) d.enemies.add(v.name);
                save(s, d, "Aviones de los bots: <white>" + String.join(", ", d.enemies) + "</white>");
            }
            case "quitar" -> {
                d.enemies.remove(val);
                save(s, d, "Aviones de los bots: <white>" + (d.enemies.isEmpty() ? "ninguno (sin bots)" : String.join(", ", d.enemies)) + "</white>");
            }
            case "base" -> {
                d.botBase = Math.max(0, (int) num(a[4]));
                save(s, d, "Siempre hay al menos " + d.botBase + " bots.");
            }
            case "por-jugador", "porjugador" -> {
                d.botPerPlayer = Math.max(0, num(a[4]));
                save(s, d, "Por cada jugador hay " + Msg.num(d.botPerPlayer) + " bots mas.");
            }
            case "max", "maximo" -> {
                d.botMax = Math.max(0, Math.min(60, (int) num(a[4])));
                save(s, d, "Como mucho " + d.botMax + " bots a la vez.");
            }
            case "reaparicion", "reaparece" -> {
                d.botRespawn = Math.max(0, (int) num(a[4]));
                save(s, d, "Cuando cae un bot, sale otro a los " + d.botRespawn + " s.");
            }
            case "dificultad" -> {
                if (!List.of("facil", "normal", "dificil", "experto").contains(val)) throw new IllegalArgumentException("Dificultad: facil, normal, dificil o experto.");
                d.botLevel = val;
                save(s, d, "Dificultad de los bots: " + val + ".");
            }
            case "bando" -> {
                if (!List.of("ia", "equipos").contains(val)) throw new IllegalArgumentException("Bando: ia (atacan a todos) o equipos (mitad de cada equipo).");
                d.botSide = val;
                save(s, d, val.equals("ia") ? "Los bots son de la IA: atacan a los dos equipos." : "Los bots van mitad con cada equipo y atacan al otro.");
            }
            case "dano-puntos", "danopuntos" -> {
                d.botPointDamage = Math.max(0, num(a[4]));
                save(s, d, d.botPointDamage <= 0 ? "Los bots no les hacen dano a los puntos clave (solo a jugadores y vehiculos)."
                        : "Los bots les hacen " + Math.round(d.botPointDamage * 100) + "% del dano a los puntos clave.");
            }
            default -> throw new IllegalArgumentException("Uso: " + usage);
        }
    }

    /** Muestra con particulas (solo a quien lo pide, 15 segundos) los spawns, el barco, los motores y las apariciones. */
    private void show(Player p, GameDef d) {
        final BukkitTask[] task = new BukkitTask[1];
        final int[] runs = {0};
        task[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (++runs[0] > 30 || !p.isOnline()) {
                task[0].cancel();
                return;
            }
            for (String t : d.playerTeams()) {
                Color col = "rojo".equals(t) ? Color.RED : Color.AQUA;
                for (Spot sp : d.spawns.get(t)) dot(p, sp.location(), col, 1.5f);
                for (GameDef.Engine e : d.engines.get(t)) ring(p, e.center().location(), e.radius(), col);
            }
            for (Spot sp : d.enemySpawns) dot(p, sp.location(), Color.ORANGE, 2.5f);
            for (GameDef.Placed pl : d.placed) dot(p, pl.at().location(), Color.YELLOW, 2f);
            if (d.shipA != null && d.shipB != null) {
                Location a = d.shipA.location(), b = d.shipB.location();
                if (a != null && b != null && a.getWorld() == p.getWorld()) edges(p, a, b);
            }
        }, 0L, 10L);
        Msg.send(p, "<gray>Mostrando por 15 s: spawns (<aqua>azul</aqua>/<red>rojo</red>), " + d.pointsWord() + " (anillos), apariciones de enemigos (<gold>naranja</gold>), "
                + "vehiculos colocados (<yellow>amarillo</yellow>) y el barco (borde verde).</gray>");
    }

    private static void dot(Player p, Location l, Color c, float size) {
        if (l == null || l.getWorld() != p.getWorld()) return;
        p.spawnParticle(Particle.DUST, l.clone().add(0, 0.2, 0), 6, 0.1, 0.3, 0.1, 0, new Particle.DustOptions(c, size));
    }

    private static void ring(Player p, Location c, double r, Color col) {
        if (c == null || c.getWorld() != p.getWorld()) return;
        for (int k = 0; k < 24; k++) {
            double a = k * Math.PI / 12;
            p.spawnParticle(Particle.DUST, c.getX() + Math.cos(a) * r, c.getY(), c.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0, new Particle.DustOptions(col, 1.2f));
        }
    }

    private static void edges(Player p, Location a, Location b) {
        double x1 = Math.min(a.getBlockX(), b.getBlockX()), y1 = Math.min(a.getBlockY(), b.getBlockY()), z1 = Math.min(a.getBlockZ(), b.getBlockZ());
        double x2 = Math.max(a.getBlockX(), b.getBlockX()) + 1, y2 = Math.max(a.getBlockY(), b.getBlockY()) + 1, z2 = Math.max(a.getBlockZ(), b.getBlockZ()) + 1;
        double step = Math.max(0.7, Math.max(x2 - x1, Math.max(y2 - y1, z2 - z1)) / 30);
        Particle.DustOptions dust = new Particle.DustOptions(Color.LIME, 1.2f);
        double[][] e = {
                {x1, y1, z1, x2, y1, z1}, {x1, y2, z1, x2, y2, z1}, {x1, y1, z2, x2, y1, z2}, {x1, y2, z2, x2, y2, z2},
                {x1, y1, z1, x1, y2, z1}, {x2, y1, z1, x2, y2, z1}, {x1, y1, z2, x1, y2, z2}, {x2, y1, z2, x2, y2, z2},
                {x1, y1, z1, x1, y1, z2}, {x2, y1, z1, x2, y1, z2}, {x1, y2, z1, x1, y2, z2}, {x2, y2, z1, x2, y2, z2}};
        for (double[] k : e) {
            double len = Math.sqrt(Math.pow(k[3] - k[0], 2) + Math.pow(k[4] - k[1], 2) + Math.pow(k[5] - k[2], 2));
            for (double t = 0; t <= len + 1e-6; t += step) {
                double f = len == 0 ? 0 : t / len;
                p.spawnParticle(Particle.DUST, k[0] + (k[3] - k[0]) * f, k[1] + (k[4] - k[1]) * f, k[2] + (k[5] - k[2]) * f, 1, 0, 0, 0, 0, dust);
            }
        }
    }

    private void help(CommandSender s) {
        s.sendMessage(Msg.mm("<gold><bold>Modos de juego</bold></gold> <gray>(guia: GUIA-MODOS.md)</gray>"));
        line(s, "/ww2 modo crear NOMBRE defensa|cruceros|helicarriers", "crea un modo");
        line(s, "/ww2 modo lista | NOMBRE info | NOMBRE ver", "que tiene y que le falta / verlo con particulas");
        line(s, "/ww2 modo NOMBRE nombre TEXTO | equipo rojo|azul NOMBRE | objetivo rojo|azul TEXTO", "textos");
        line(s, "/ww2 modo NOMBRE spawn [rojo|azul] | spawn quitar [equipo]", "donde aparece cada equipo");
        line(s, "/ww2 modo NOMBRE kit [rojo|azul]", "guarda tu inventario como kit");
        line(s, "/ww2 modo NOMBRE guerra SET | salida | ajuste CLAVE VALOR", "set de vehiculos, a donde van al final, numeros");
        line(s, "/ww2 modo NOMBRE barco esquina1|esquina2", "defensa: el barco (mirando a cada esquina)");
        line(s, "/ww2 modo NOMBRE aparicion agregar | enemigo agregar VEHICULO", "defensa: de donde salen y quienes");
        line(s, "/ww2 modo NOMBRE oleada N agregar VEHICULO CANTIDAD [patron] [objetivo]", "defensa: oleadas a mano");
        line(s, "/ww2 modo NOMBRE decorado agregar ISLOTE | rumbo | agua", "defensa: islotes que pasan");
        line(s, "/ww2 modo NOMBRE motor rojo|azul [radio]", "cruceros: motores (mirando al bloque)");
        line(s, "/ww2 modo NOMBRE colocar VEHICULO|spawn|aparicion|punto rojo|azul", "con holograma (clic derecho coloca, rueda gira)");
        line(s, "/ww2 modo NOMBRE punto rojo|azul [radio] | colocados | bots ... | efectos N", "helicarriers");
        line(s, "/ww2 evento abrir NOMBRE [segundos] | iniciar | forzar | detener | probar NOMBRE", "eventos");
    }

    private static void line(CommandSender s, String cmd, String what) {
        s.sendMessage(Msg.mm("<yellow>" + cmd + "</yellow>" + (what.isEmpty() ? "" : " <gray>- " + what + "</gray>")));
    }

    // ------------------------------------------------------------------ /ww2 evento

    void evento(CommandSender s, String[] a) {
        need(a, 2, "/ww2 evento abrir NOMBRE [segundos] | iniciar | forzar | detener | probar NOMBRE | estado");
        switch (Names.norm(a[1])) {
            case "abrir", "open" -> {
                need(a, 3, "/ww2 evento abrir NOMBRE [segundos]");
                GameDef d = def(a[2]);
                gm().open(d, s, a.length > 3 ? (int) num(a[3]) : -1);
                ok(s, "Inscripciones abiertas para " + d.name + ".");
            }
            case "iniciar", "empezar" -> gm().start(false);
            case "forzar" -> gm().start(true);
            case "detener", "parar", "cancelar" -> {
                if (gm().state() == GameManager.State.NONE) throw new IllegalArgumentException("No hay ningun evento de WW2.");
                gm().stop("El evento fue detenido por un admin.");
                ok(s, "Evento detenido; todos recuperaron sus cosas.");
            }
            case "probar" -> {
                need(a, 3, "/ww2 evento probar NOMBRE");
                GameDef d = def(a[2]);
                gm().test(d, player(s));
                ok(s, "Prueba de " + d.name + " empezada solo contigo. <gray>/ww2 evento detener para terminar.</gray>");
            }
            case "estado" -> {
                var g = gm().game();
                Msg.send(s, "<gray>Estado: <white>" + gm().state().name().toLowerCase(Locale.ROOT) + "</white>"
                        + (gm().openDef() != null ? ", inscripciones de " + gm().openDef().name : "")
                        + (g != null ? ", partida de " + g.def.name + " con " + g.teamOf.size() + " jugadores" : "") + "</gray>");
            }
            default -> throw new IllegalArgumentException("/ww2 evento abrir NOMBRE [segundos] | iniciar | forzar | detener | probar NOMBRE | estado");
        }
    }

    // ------------------------------------------------------------------ tab

    void tab(String[] a, List<String> out) {
        String first = Names.norm(a[0]);
        if (first.equals("evento")) {
            if (a.length == 2) out.addAll(List.of("abrir", "iniciar", "forzar", "detener", "probar", "estado"));
            else if (a.length == 3 && List.of("abrir", "probar").contains(Names.norm(a[1]))) out.addAll(store().all().keySet());
            return;
        }
        if (a.length == 2) {
            out.addAll(List.of("crear", "lista", "borrar"));
            out.addAll(store().all().keySet());
            return;
        }
        String sub = Names.norm(a[1]);
        if (sub.equals("crear")) {
            if (a.length == 4) out.addAll(List.of("defensa", "cruceros", "helicarriers"));
            return;
        }
        if (sub.equals("borrar")) {
            if (a.length == 3) out.addAll(store().all().keySet());
            return;
        }
        GameDef d = store().get(sub);
        if (d == null) return;
        if (a.length == 3) {
            out.addAll(List.of("info", "ver", "nombre", "equipo", "objetivo", "spawn", "kit", "guerra", "salida", "ajuste"));
            out.addAll(switch (d.type) {
                case DEFENSA -> List.of("barco", "aparicion", "enemigo", "oleada", "decorado", "colocar");
                case CRUCEROS -> List.of("motor", "colocar");
                case HELICARRIERS -> List.of("punto", "colocar", "colocados", "bots", "aparicion", "efectos");
            });
            return;
        }
        String what = Names.norm(a[2]);
        switch (what) {
            case "equipo", "objetivo", "motor", "punto" -> {
                boolean pt = what.equals("motor") || what.equals("punto");
                if (a.length == 4) {
                    out.addAll(Teams.NAMES);
                    if (pt) out.add("quitar");
                } else if (a.length == 5 && pt && Names.norm(a[3]).equals("quitar")) out.addAll(Teams.NAMES);
            }
            case "colocar" -> {
                if (a.length == 4) {
                    out.addAll(List.of("spawn", "aparicion", "salir"));
                    if (d.versus()) out.add(d.type == GameDef.Type.HELICARRIERS ? "punto" : "motor");
                    if (d.type == GameDef.Type.HELICARRIERS) for (Kind k : Kind.values()) if (k != Kind.BARCO) out.addAll(plugin.defs().names(k));
                } else if (a.length == 5 && !List.of("aparicion", "salir").contains(Names.norm(a[3]))) out.addAll(Teams.NAMES);
                else if (a.length == 6 && plugin.defs().get(Names.norm(a[3])) != null) out.addAll(List.of("30", "60", "0"));
            }
            case "colocados" -> {
                if (a.length == 4) out.addAll(List.of("lista", "quitar", "cerca", "reaparece", "borrar-todos"));
            }
            case "bots" -> {
                if (a.length == 4) out.addAll(List.of("agregar", "quitar", "base", "por-jugador", "max", "reaparicion", "dificultad", "bando", "dano-puntos"));
                else if (a.length == 5) {
                    switch (Names.norm(a[3])) {
                        case "agregar" -> {
                            out.addAll(plugin.defs().names(Kind.AVION));
                            out.addAll(plugin.defs().names(Kind.HELICOPTERO));
                        }
                        case "quitar" -> out.addAll(d.enemies);
                        case "dificultad" -> out.addAll(List.of("facil", "normal", "dificil", "experto"));
                        case "bando" -> out.addAll(List.of("ia", "equipos"));
                        default -> {
                        }
                    }
                }
            }
            case "efectos" -> {
                if (a.length == 4) out.addAll(List.of("0", "1", "2"));
            }
            case "spawn", "kit" -> {
                if (a.length == 4) {
                    out.addAll(Teams.NAMES);
                    out.add("quitar");
                } else if (a.length == 5) out.addAll(Teams.NAMES);
            }
            case "guerra" -> {
                if (a.length == 4) {
                    out.add("ninguno");
                    out.addAll(plugin.sets().all().keySet());
                }
            }
            case "salida" -> {
                if (a.length == 4) out.add("quitar");
            }
            case "ajuste" -> {
                if (a.length == 4) out.addAll(SETTINGS);
            }
            case "barco" -> {
                if (a.length == 4) out.addAll(List.of("esquina1", "esquina2"));
            }
            case "aparicion" -> {
                if (a.length == 4) out.addAll(List.of("agregar", "quitar"));
            }
            case "enemigo" -> {
                if (a.length == 4) out.addAll(List.of("agregar", "quitar"));
                else if (a.length == 5) {
                    out.addAll(plugin.defs().names(Kind.AVION));
                    out.addAll(plugin.defs().names(Kind.HELICOPTERO));
                }
            }
            case "oleada" -> {
                if (a.length == 4) {
                    out.addAll(List.of("lista", "borrar-todas"));
                    for (int k = 1; k <= d.waves.size() + 1; k++) out.add(String.valueOf(k));
                } else if (a.length == 5) out.addAll(List.of("agregar", "quitar", "descanso"));
                else if (a.length == 6 && Names.norm(a[4]).equals("agregar")) {
                    out.addAll(plugin.defs().names(Kind.AVION));
                    out.addAll(plugin.defs().names(Kind.HELICOPTERO));
                } else if (a.length == 7) out.addAll(List.of("1", "2", "3", "4"));
                else if (a.length >= 8) {
                    for (Pilot.Pattern p : Pilot.Pattern.values()) out.add(p.key());
                    for (Pilot.Aim m : Pilot.Aim.values()) out.add(m.key());
                }
            }
            case "decorado" -> {
                if (a.length == 4) out.addAll(List.of("agregar", "quitar", "rumbo", "agua", "ajuste"));
                else if (a.length == 5 && List.of("agregar", "quitar").contains(Names.norm(a[3]))) out.addAll(plugin.defs().names(Kind.DECORADO));
                else if (a.length == 5 && Names.norm(a[3]).equals("ajuste")) out.addAll(List.of("cantidad", "velocidad", "largo", "lado-min", "lado-max", "estela"));
            }
            default -> {
            }
        }
    }
}
