package com.lostworld.constructor;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ConstructorPlugin extends JavaPlugin implements TabExecutor {

    private Selections selections;
    private ShapeStore shapes;
    private Paster paster;
    private Placement placement;
    private Roads roads;
    private Neighborhoods neighborhoods;

    public Selections selections() { return selections; }
    public ShapeStore shapes() { return shapes; }
    public Paster paster() { return paster; }
    public Placement placement() { return placement; }
    /** Casas y barrios. Otros plugins: neighborhoods().point(uuid, "spawn") = punto fijo de la casa del jugador. */
    public Neighborhoods neighborhoods() { return neighborhoods; }
    private City city;
    public City city() { return city; }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Tools.init(this);
        shapes = new ShapeStore(this);
        shapes.loadAll();
        selections = new Selections(this);
        paster = new Paster(this);
        placement = new Placement(this);
        roads = new Roads(this);
        neighborhoods = new Neighborhoods(this);
        neighborhoods.load();
        city = new City(this);
        var pm = Bukkit.getPluginManager();
        pm.registerEvents(selections, this);
        pm.registerEvents(placement, this);
        pm.registerEvents(roads, this);
        for (String c : List.of("forma", "camino", "constructor", "casa", "barrio", "ciudad")) {
            PluginCommand pc = getCommand(c);
            if (pc != null) {
                pc.setExecutor(this);
                pc.setTabCompleter(this);
            }
        }
    }

    @Override
    public void onDisable() {
        if (placement != null) placement.stopAll();
        if (paster != null) paster.stop();
    }

    /** Agrega a ops los bloques de la forma puestos con ese marco. */
    public static void addOps(Shape s, Frame f, World w, Paster.Ops ops) {
        Map<Integer, BlockData> cache = new HashMap<>();
        int[] o = new int[3];
        int minH = w.getMinHeight(), maxH = w.getMaxHeight();
        for (int i = 0; i < s.size(); i++) {
            f.toWorld(s.xs[i], s.ys[i], s.zs[i], o);
            if (o[1] < minH || o[1] >= maxH) continue;
            final int pi = s.pal[i];
            ops.add(o[0], o[1], o[2], cache.computeIfAbsent(pi, k -> f.data(s.palette[k])));
        }
    }

    // =====================================================================
    //  Comandos
    // =====================================================================

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Solo jugadores.");
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("casa")) {
            if (!p.hasPermission("constructor.casa") && !p.hasPermission("constructor.admin")) {
                Text.error(p, "No tienes permiso.");
                return true;
            }
            neighborhoods.houseCommand(p, args);
            return true;
        }
        if (!p.hasPermission("constructor.admin")) {
            Text.error(p, "No tienes permiso (constructor.admin).");
            return true;
        }
        switch (cmd.getName().toLowerCase(Locale.ROOT)) {
            case "camino" -> roads.command(p, args);
            case "barrio" -> neighborhoods.barrioCommand(p, args);
            case "ciudad" -> city.command(p, args);
            case "constructor" -> {
                if (args.length > 0 && args[0].equalsIgnoreCase("recargar")) {
                    reloadConfig();
                    shapes.loadAll();
                    neighborhoods.load();
                    Text.ok(p, "Config y formas recargados.");
                } else {
                    Text.raw(p, "<gold><bold>Constructor " + getPluginMeta().getVersion() + "</bold>");
                    Text.raw(p, "<white>/forma</white> <gray>guardar, pegar, mover, alargar, deshacer");
                    Text.raw(p, "<white>/camino</white> <gray>carreteras con curvas y subidas");
                    Text.raw(p, "<white>/casa</white> <gray>y</gray> <white>/barrio</white> <gray>casas con puntos fijos y barrios por manzanas");
                    Text.raw(p, "<gray>Formas: " + shapes.all().size());
                }
            }
            default -> shape(p, args);
        }
        return true;
    }

    private void shape(Player p, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "ayuda";
        if (placement.command(p, sub, args)) return;
        String name = args.length > 1 ? args[1] : null;
        switch (sub) {
            case "varita" -> {
                p.getInventory().addItem(Selections.wand());
                Text.ok(p, "Varita de seleccion: clic izquierdo esquina 1, clic derecho esquina 2.");
            }
            case "guardar" -> {
                if (!ShapeStore.validName(name)) {
                    Text.error(p, "/forma guardar <nombre> [conaire]  <gray>(mira hacia el frente de la forma)");
                    return;
                }
                Selections.Sel sel = selections.need(p);
                if (sel == null) return;
                Shape old = shapes.get(name);
                if (old != null && !old.type.equals(Shape.FORMA)) {
                    Text.error(p, "Ya existe un " + old.type + " con ese nombre.");
                    return;
                }
                boolean air = args.length > 2 && args[2].toLowerCase(Locale.ROOT).startsWith("con");
                int[] b = sel.box();
                Shape s;
                try {
                    s = Shape.capture(name, sel.world(), b[0], b[1], b[2], b[3], b[4], b[5],
                            Frame.turnsFor(Frame.cardinal(p.getLocation().getYaw())), air, getConfig().getInt("forma.max-bloques", 600000));
                } catch (Shape.TooBig e) {
                    Text.error(p, e.getMessage());
                    return;
                }
                try {
                    shapes.save(s);
                } catch (IOException e) {
                    Text.error(p, "No se pudo guardar: " + e.getMessage());
                    return;
                }
                Text.ok(p, "Forma <white>" + name + "</white> " + (old != null ? "reemplazada" : "guardada") + ": " + s.dims() + ", " + s.solidCount()
                        + " bloques" + (air ? " (con aire: al pegarla borra lo que haya)" : "") + ". <gray>/forma pegar " + name);
            }
            case "pegar" -> {
                Shape s = shapes.get(name);
                if (s == null || s.type.equals(Shape.PERFIL)) {
                    Text.error(p, "No existe esa forma. /forma lista");
                    return;
                }
                placement.start(p, s, s.name, "", ses -> {
                    Paster.Ops ops = new Paster.Ops();
                    addOps(s, ses.frame, ses.world, ops);
                    paster.submit(ses.world, ops, p, "Forma " + s.name, null);
                });
            }
            case "alargar", "repetir" -> stretch(p, args);
            case "deshacer" -> {
                if (paster.undo(p)) Text.ok(p, "Deshaciendo lo ultimo que pusiste...");
                else Text.error(p, "No hay nada para deshacer.");
            }
            case "lista" -> {
                if (shapes.all().isEmpty()) {
                    Text.info(p, "No hay formas guardadas.");
                    return;
                }
                for (String t : List.of(Shape.FORMA, Shape.PERFIL, Shape.ESTADIO, Shape.CASA)) {
                    List<String> l = shapes.names(t);
                    if (l.isEmpty()) continue;
                    String label = t.equals(Shape.FORMA) ? "Formas" : t.equals(Shape.PERFIL) ? "Perfiles de camino" : t.equals(Shape.CASA) ? "Casas" : "Estadios";
                    Text.raw(p, "<gold>" + label + ":</gold> <white>" + String.join(", ", l));
                }
            }
            case "info" -> {
                Shape s = shapes.get(name);
                if (s == null) {
                    Text.error(p, "No existe. /forma lista");
                    return;
                }
                Text.info(p, "<white>" + s.name + "</white>: " + s.type + " · " + s.dims() + " · " + s.solidCount() + " bloques · "
                        + s.palette.length + " tipos de bloque");
            }
            case "borrar" -> {
                Shape s = shapes.get(name);
                if (s == null) {
                    Text.error(p, "No existe. /forma lista");
                    return;
                }
                shapes.delete(s.name);
                Text.ok(p, "Forma " + s.name + " borrada.");
            }
            default -> {
                Text.raw(p, "<gold><bold>Formas</bold>");
                Text.raw(p, "<white>/forma varita</white> <gray>marca 2 esquinas (izq / der)");
                Text.raw(p, "<white>/forma guardar <nombre> [conaire]</white> <gray>mirando hacia el frente");
                Text.raw(p, "<white>/forma pegar <nombre></white> <gray>fantasma + herramientas: traer, girar, subir, empujar, espejo, colocar");
                Text.raw(p, "<white>/forma alargar <veces> [subir N] [espacio N] [conaire]</white> <gray>repite la seleccion hacia donde miras");
                Text.raw(p, "<white>/forma deshacer · lista · info · borrar");
                Text.raw(p, "<gray>Con el fantasma puesto: /forma girar [izq] · subir N · bajar N · mover X Y Z · aqui · espejo · colocar · cancelar");
            }
        }
    }

    /** /forma alargar <veces> [subir N] [espacio N] [conaire] */
    private void stretch(Player p, String[] args) {
        if (args.length < 2) {
            Text.error(p, "/forma alargar <veces> [subir N] [espacio N] [conaire]  <gray>(repite la seleccion hacia donde miras)");
            return;
        }
        Selections.Sel sel = selections.need(p);
        if (sel == null) return;
        int times, up = 0, gap = 0;
        boolean air = false;
        try {
            times = Integer.parseInt(args[1]);
            for (int i = 2; i < args.length; i++) {
                String a = args[i].toLowerCase(Locale.ROOT);
                if (a.equals("subir") && i + 1 < args.length) up = Integer.parseInt(args[++i]);
                else if (a.equals("bajar") && i + 1 < args.length) up = -Integer.parseInt(args[++i]);
                else if (a.equals("espacio") && i + 1 < args.length) gap = Integer.parseInt(args[++i]);
                else if (a.startsWith("con")) air = true;
            }
        } catch (NumberFormatException e) {
            Text.error(p, "Numeros enteros. Ej: /forma alargar 10 subir 1");
            return;
        }
        if (times < 1 || times > 500) {
            Text.error(p, "Entre 1 y 500 veces.");
            return;
        }
        BlockFace f = Frame.look(p.getLocation().getYaw(), p.getLocation().getPitch());
        int[] b = sel.box();
        int len = f.getModX() != 0 ? b[3] - b[0] + 1 : f.getModY() != 0 ? b[4] - b[1] + 1 : b[5] - b[2] + 1;
        int step = len + gap;
        World w = sel.world();
        // lee la seleccion una vez
        List<int[]> pos = new ArrayList<>();
        List<BlockData> data = new ArrayList<>();
        for (int x = b[0]; x <= b[3]; x++)
            for (int y = b[1]; y <= b[4]; y++)
                for (int z = b[2]; z <= b[5]; z++) {
                    BlockData d = w.getBlockAt(x, y, z).getBlockData();
                    if (!air && d.getMaterial().isAir()) continue;
                    pos.add(new int[]{x, y, z});
                    data.add(d);
                }
        long total = (long) pos.size() * times;
        int max = getConfig().getInt("forma.max-bloques", 600000);
        if (total > max) {
            Text.error(p, "Serian " + total + " bloques (maximo " + max + "). Menos veces o una seleccion mas chica.");
            return;
        }
        Paster.Ops ops = new Paster.Ops();
        int minH = w.getMinHeight(), maxH = w.getMaxHeight();
        for (int t = 1; t <= times; t++) {
            int dx = f.getModX() * step * t, dy = f.getModY() * step * t + up * t, dz = f.getModZ() * step * t;
            for (int i = 0; i < pos.size(); i++) {
                int[] q = pos.get(i);
                int y = q[1] + dy;
                if (y < minH || y >= maxH) continue;
                ops.add(q[0] + dx, y, q[2] + dz, data.get(i));
            }
        }
        paster.submit(w, ops, p, "Alargar x" + times, null);
        String dir = switch (f) {
            case UP -> "arriba";
            case DOWN -> "abajo";
            case NORTH -> "al norte";
            case SOUTH -> "al sur";
            case EAST -> "al este";
            default -> "al oeste";
        };
        Text.ok(p, "Repitiendo " + times + " veces " + dir + (up != 0 ? ", subiendo " + up + " cada vez" : "") + " (" + ops.n + " bloques).");
    }

    // =====================================================================
    //  Autocompletar
    // =====================================================================

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        String c = cmd.getName().toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            out = switch (c) {
                case "camino" -> List.of("perfil", "varita", "construir", "borrar", "quitar-punto", "curva", "losas", "lista");
                case "constructor" -> List.of("recargar");
                case "casa" -> sender.hasPermission("constructor.admin")
                        ? List.of("ir", "mia", "reclamar", "instalar", "crear", "punto", "grupo", "lista", "info")
                        : List.of("ir", "mia", "reclamar");
                case "ciudad" -> List.of("info", "generar");
                case "barrio" -> List.of("plan", "sorteo", "generar", "cancelar", "lista", "lotes", "tp", "asignar", "liberar", "quitar");
                default -> List.of("varita", "guardar", "pegar", "alargar", "deshacer", "lista", "info", "borrar",
                        "girar", "subir", "bajar", "mover", "aqui", "espejo", "colocar", "cancelar");
            };
        } else if (args.length == 2) {
            String s = args[0].toLowerCase(Locale.ROOT);
            if (c.equals("forma") && List.of("pegar", "info", "borrar").contains(s)) out = new ArrayList<>(shapes.names(null));
            else if (c.equals("camino") && s.equals("varita")) out = shapes.names(Shape.PERFIL);
            else if (c.equals("camino") && (s.equals("curva") || s.equals("losas"))) out = List.of("si", "no");
            else if (c.equals("forma") && s.equals("girar")) out = List.of("der", "izq");
            else if (c.equals("casa") && List.of("punto", "grupo", "info").contains(s)) out = shapes.names(Shape.CASA);
            else if (c.equals("casa") && s.equals("ir")) out = Neighborhoods.POINTS;
            else if (c.equals("barrio") && s.equals("asignar")) for (Player pl : Bukkit.getOnlinePlayers()) out.add(pl.getName());
        } else if (args.length == 3 && c.equals("casa") && args[0].equalsIgnoreCase("punto")) {
            out = Neighborhoods.POINTS;
        } else if (args.length == 3 && c.equals("barrio") && args[0].equalsIgnoreCase("plan")) {
            out = new ArrayList<>(List.of("todas"));
            for (Shape sh : shapes.all().values()) if (sh.type.equals(Shape.CASA) && !sh.group.isEmpty() && !out.contains("grupo:" + sh.group)) out.add("grupo:" + sh.group);
        } else if (args.length > 3 && c.equals("barrio") && args[0].equalsIgnoreCase("plan") && args.length % 2 == 0) {
            out = List.of("calle", "largo", "separacion", "retiro", "perfil");
        } else if (args.length >= 3 && c.equals("forma") && args[0].equalsIgnoreCase("alargar")) {
            out = List.of("subir", "bajar", "espacio", "conaire");
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> res = new ArrayList<>();
        for (String s : out) if (s.toLowerCase(Locale.ROOT).startsWith(last)) res.add(s);
        return res;
    }
}
