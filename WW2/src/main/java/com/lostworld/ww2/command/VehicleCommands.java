package com.lostworld.ww2.command;

import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.model.BlockMerge;
import com.lostworld.ww2.util.Msg;
import com.lostworld.ww2.util.Names;
import com.lostworld.ww2.vehicle.Kind;
import com.lostworld.ww2.vehicle.Vehicle;
import com.lostworld.ww2.vehicle.VehicleDef;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static com.lostworld.ww2.command.Args.need;
import static com.lostworld.ww2.command.Args.num;
import static com.lostworld.ww2.command.Args.player;

/** /ww2 crear, set (de un vehiculo), ver, info, lista, borrar, probar. */
final class VehicleCommands {
    private record Spot(String vehicle, Location at, boolean exact) {}

    private final WW2Plugin plugin;
    /** La ultima muestra de cada jugador, para rehacerla al cambiar algo. */
    private final Map<UUID, Spot> spots = new HashMap<>();

    VehicleCommands(WW2Plugin plugin) {
        this.plugin = plugin;
    }

    VehicleDef def(String name) {
        VehicleDef d = plugin.defs().get(Names.norm(name));
        if (d == null) throw new IllegalArgumentException("No existe el vehiculo " + name + ". /ww2 lista");
        return d;
    }

    // ------------------------------------------------------------------ crear

    void create(CommandSender s, String[] a) throws IOException {
        need(a, 3, "/ww2 crear avion|helicoptero|tanque|torreta|lancha|barco|decorado NOMBRE");
        Kind k = Kind.of(a[1]);
        String rawName = a[2];
        if (k == null) {
            // tambien se acepta /ww2 crear NOMBRE torreta
            k = Kind.of(a[2]);
            rawName = a[1];
        }
        if (k == null) throw new IllegalArgumentException("Tipo: avion, helicoptero, tanque, torreta, lancha, barco o decorado.");
        String n = Names.id(rawName);
        if (plugin.defs().get(n) != null) throw new IllegalArgumentException("Ya existe un vehiculo " + n + ". /ww2 borrar " + n + " si quieres empezar de nuevo.");
        if (plugin.sets().get(n) != null) throw new IllegalArgumentException("Ya hay un set de guerra llamado " + n + "; usa otro nombre.");
        VehicleDef d = plugin.defs().create(n, k);
        if (k == Kind.TORRETA && a.length > 3 && (a[3].equalsIgnoreCase("mg") || a[3].equalsIgnoreCase("aa"))) {
            d.turretClass = a[3].toLowerCase(Locale.ROOT);
            plugin.defs().save(d);
        }
        Msg.send(s, "<green>" + k.label + " <white>" + n + "</white> creado.</green>");
        StringBuilder parts = new StringBuilder();
        for (String p : k.parts) {
            parts.append("\n <yellow>/ww2 set ").append(n).append(' ').append(p).append("</yellow> <gray>- ").append(k.partHelp(p))
                    .append(p.equals(k.required) ? " (obligatoria)" : " (opcional)").append("</gray>");
        }
        s.sendMessage(Msg.mm("<gray>Piezas (cada una te da su hacha):</gray>" + parts));
        s.sendMessage(Msg.mm("<gray>Construyelo entero en su lugar. Guarda primero la pieza de abajo <white>mirando hacia el frente</white>: "
                + "ese lado queda como frente y todas las piezas quedan donde las construiste.</gray>"));
    }

    // ------------------------------------------------------------------ plantillas

    void template(CommandSender s, String[] a) throws IOException {
        org.bukkit.configuration.file.YamlConfiguration t = plugin.defs().templates();
        if (a.length < 2) {
            Msg.send(s, "<gold>Plantillas</gold> <gray>(vehiculos ya hechos con modelos del pack):</gray>");
            for (String id : t.getKeys(false)) {
                Msg.send(s, " <yellow>" + id + "</yellow> <gray>- " + Msg.esc(t.getString(id + ".nombre", id)) + " (" + t.getString(id + ".tipo") + ", " + t.getString(id + ".bando") + ")</gray>");
            }
            Msg.send(s, "<gray>Usa <white>/ww2 plantilla ID [NOMBRE]</white> y despues <white>/ww2 spawn NOMBRE</white>. Hace falta el pack de armas y vehiculos.</gray>");
            return;
        }
        String id = Names.norm(a[1]);
        if (!t.isConfigurationSection(id)) throw new IllegalArgumentException("No existe la plantilla " + a[1] + ". /ww2 plantilla");
        String n = Names.id(a.length > 2 ? a[2] : id);
        if (plugin.defs().get(n) != null) throw new IllegalArgumentException("Ya existe un vehiculo " + n + ". /ww2 borrar " + n + " o elige otro nombre.");
        if (plugin.sets().get(n) != null) throw new IllegalArgumentException("Ya hay un set de guerra llamado " + n + "; usa otro nombre.");
        VehicleDef d = plugin.defs().createFromTemplate(id, n);
        Msg.send(s, "<green>" + Msg.esc(t.getString(id + ".nombre", id)) + " creado como <white>" + n + "</white>.</green> <gray>Probalo con <white>/ww2 spawn " + n + "</white>. Los asientos y la boca se ajustan con <white>/ww2 set " + n + " PUNTO</white>.</gray>");
    }

    // ------------------------------------------------------------------ set

    void set(CommandSender s, VehicleDef d, String[] a) throws IOException {
        Kind k = d.kind;
        need(a, 3, "/ww2 set " + d.name + " " + String.join("|", k.parts) + "|" + String.join("|", k.points) + "|escala|girar|mover|vida|hitbox|frente|fusion");
        String sub = Names.norm(a[2]);
        String part = k.part(sub);
        String point = k.point(sub);
        if (part != null) {
            setPart(s, d, part, a);
        } else if (point != null) {
            setPoint(s, d, point, a);
        } else {
            switch (sub) {
                case "escala" -> {
                    need(a, 4, "/ww2 set " + d.name + " escala 0.5");
                    double v = num(a[3]);
                    if (v < 0.05 || v > 10) throw new IllegalArgumentException("La escala va de 0.05 a 10.");
                    d.scale = v;
                    Msg.send(s, "<green>Escala " + Msg.num(v) + ".</green>");
                }
                case "girar" -> {
                    need(a, 4, "/ww2 set " + d.name + " girar 90");
                    d.turn = ((num(a[3]) % 360) + 360) % 360;
                    Msg.send(s, "<green>Girado " + Msg.num(d.turn) + "°.</green> <gray>(gira el dibujo y sus puntos; el frente sigue siendo +Z)</gray>");
                }
                case "mover" -> {
                    need(a, 6, "/ww2 set " + d.name + " mover X Y Z");
                    d.offset.set((float) num(a[3]), (float) num(a[4]), (float) num(a[5]));
                    Msg.send(s, "<green>Movido " + v(d.offset) + ".</green>");
                }
                case "vida" -> {
                    need(a, 4, "/ww2 set " + d.name + " vida 500 (0 = la de config.yml)");
                    d.health = Math.max(0, num(a[3]));
                    Msg.send(s, "<green>Vida " + (d.health > 0 ? Msg.num(d.health) : "de config.yml") + ".</green>");
                }
                case "hitbox" -> {
                    need(a, 5, "/ww2 set " + d.name + " hitbox ANCHO ALTO (0 0 = automatica)");
                    d.hitWidth = Math.max(0, num(a[3]));
                    d.hitHeight = Math.max(0, num(a[4]));
                    Msg.send(s, "<green>Hitbox " + Msg.num(d.width()) + " x " + Msg.num(d.height()) + ".</green>");
                }
                case "frente" -> {
                    Player p = player(s);
                    if (!d.anchored) throw new IllegalArgumentException("Todavia no tiene piezas.");
                    float now = Math.round(p.getLocation().getYaw() / 90f) * 90f;
                    float delta = now - d.face;
                    Matrix4f turn = new Matrix4f().rotateY((float) Math.toRadians(delta));
                    for (Vector3f v : d.points.values()) turn.transformPosition(v);
                    for (Vector3f v : d.passengers) turn.transformPosition(v);
                    d.face = now;
                    for (VehicleDef.PartData pd : d.parts.values()) {
                        if (pd.bdengine != null) continue;
                        pd.face = now;
                        plugin.defs().buildModel(d, pd);
                    }
                    Msg.send(s, "<green>El frente ahora es hacia donde miras.</green>");
                }
                case "fusion", "fusionar" -> {
                    need(a, 4, "/ww2 set " + d.name + " fusion todos|lisos|no|config");
                    String m = Names.norm(a[3]);
                    d.merge = m.equals("config") || m.equals("auto") ? null : BlockMerge.mode(m);
                    plugin.defs().rebuildAll(d);
                    int before = 0, after = 0;
                    for (VehicleDef.PartData pd : d.parts.values()) {
                        before += pd.model.sourceParts;
                        after += pd.model.parts.size();
                    }
                    Msg.send(s, "<green>Fusion de bloques: " + (d.merge == null ? "la de config.yml (" + plugin.rules().mergeMode + ")" : d.merge)
                            + ".</green> <gray>" + before + " bloques -> " + after + " entidades.</gray>");
                }
                case "clase", "tipo" -> {
                    if (k != Kind.TORRETA) throw new IllegalArgumentException("Solo las torretas tienen clase (aa o mg).");
                    need(a, 4, "/ww2 set " + d.name + " clase aa|mg");
                    String c = Names.norm(a[3]);
                    if (c.startsWith("antia")) c = "aa";
                    if (c.startsWith("ametra")) c = "mg";
                    if (!c.equals("aa") && !c.equals("mg")) throw new IllegalArgumentException("Clase: aa (antiaerea) o mg (ametralladora).");
                    d.turretClass = c;
                    Msg.send(s, "<green>Clase " + (c.equals("aa") ? "antiaerea" : "ametralladora") + ".</green>");
                }
                case "arco" -> {
                    if (k != Kind.TORRETA) throw new IllegalArgumentException("Solo las torretas tienen arco.");
                    need(a, 4, "/ww2 set " + d.name + " arco 60 (grados a cada lado; 180 = vuelta entera; 0 = config)");
                    d.arc = Math.max(0, Math.min(180, num(a[3])));
                    Msg.send(s, "<green>Arco " + (d.arc > 0 ? Msg.num(d.arc) + "°" : "de config.yml") + ".</green>");
                }
                default -> throw new IllegalArgumentException("Opciones: " + String.join(", ", k.parts) + ", " + String.join(", ", k.points)
                        + ", escala, girar, mover, vida, hitbox, frente, fusion" + (k == Kind.TORRETA ? ", clase, arco" : "") + ".");
            }
        }
        d.bake();
        plugin.defs().save(d);
        refresh(s, d);
    }

    private void setPart(CommandSender s, VehicleDef d, String part, String[] a) throws IOException {
        if (a.length == 3) {
            Player p = player(s);
            plugin.wands().give(p, d, true, part);
            Msg.send(s, "<green>Hacha de " + d.kind.partLabel(part) + "</green> <gray>(" + d.kind.partHelp(part) + "). "
                    + "Clic izquierdo y derecho en las dos esquinas, despues <white>shift + clic derecho</white> para guardar."
                    + (d.anchored ? "" : " Es la primera pieza: guardala <white>mirando hacia el frente</white>.") + "</gray>");
            return;
        }
        String opt = Names.norm(a[3]);
        switch (opt) {
            case "quitar", "borrar" -> {
                if (d.parts.remove(part) == null) throw new IllegalArgumentException("No tiene " + d.kind.partLabel(part) + ".");
                if (d.parts.isEmpty()) d.anchored = false;
                Msg.send(s, "<green>" + d.kind.partLabel(part) + " quitada.</green>");
            }
            case "mover" -> {
                need(a, 7, "/ww2 set " + d.name + " " + part + " mover X Y Z");
                VehicleDef.PartData pd = d.parts.get(part);
                if (pd == null) throw new IllegalArgumentException("Primero guarda la pieza.");
                pd.move.set((float) num(a[4]), (float) num(a[5]), (float) num(a[6]));
                Msg.send(s, "<green>" + d.kind.partLabel(part) + " movida " + v(pd.move) + ".</green>");
            }
            case "importar" -> {
                need(a, 5, "/ww2 set " + d.name + " " + part + " importar archivo.txt");
                String file = new File(a[4]).getName();
                if (!new File(plugin.defs().dir(), file).isFile())
                    throw new IllegalArgumentException("No existe plugins/WW2/vehiculos/" + file + " (pega ahi el comando de BDEngine).");
                VehicleDef.PartData pd = new VehicleDef.PartData(part);
                pd.bdengine = file;
                plugin.defs().buildModel(d, pd);
                if (pd.model.parts.isEmpty()) throw new IllegalArgumentException("No encontre block_display ni item_display en " + file + ".");
                d.parts.put(part, pd);
                Msg.send(s, "<green>" + d.kind.partLabel(part) + " importada con " + pd.model.parts.size() + " piezas.</green> "
                        + "<gray>Si quedo corrida: /ww2 set " + d.name + " " + part + " mover X Y Z</gray>");
            }
            default -> throw new IllegalArgumentException("Opciones: /ww2 set " + d.name + " " + part + " [quitar | mover X Y Z | importar archivo.txt]");
        }
        d.bake();
        plugin.defs().save(d);
        refresh(s, d);
    }

    private void setPoint(CommandSender s, VehicleDef d, String point, String[] a) throws IOException {
        if (a.length == 3) {
            Player p = player(s);
            plugin.wands().give(p, d, false, point);
            Msg.send(s, "<aqua>Marcador de " + point + "</aqua> <gray>(" + d.kind.pointHelp(point) + "). "
                    + "Clic derecho en un bloque = ese punto exacto; <white>shift + clic derecho</white> = tus pies. "
                    + "Sin hacha: <white>/ww2 set " + d.name + " " + point + " aqui</white>.</gray>");
            return;
        }
        String opt = Names.norm(a[3]);
        switch (opt) {
            case "aqui" -> {
                Player p = player(s);
                Vehicle pv = plugin.vehicles().testOf(p);
                Vector3f raw;
                if (pv != null && pv.preview && pv.def == d) {
                    // parado en la muestra: el punto se mide desde la muestra
                    raw = pv.rawFrom(p.getLocation());
                } else {
                    if (!d.anchored) throw new IllegalArgumentException("Primero guarda una pieza.");
                    if (!p.getWorld().getName().equals(d.world)) throw new IllegalArgumentException("Parate donde construiste " + d.name + ", o en su muestra (/ww2 ver " + d.name + ").");
                    raw = d.rawFromWorld(p.getLocation());
                }
                if (point.equals("pasajero")) d.passengers.add(raw);
                else d.points.put(point, raw);
                Msg.send(s, "<green>Punto " + point + " guardado.</green>");
            }
            case "quitar", "borrar" -> {
                if (point.equals("pasajero")) {
                    d.passengers.clear();
                    Msg.send(s, "<green>Asientos de pasajero borrados.</green>");
                } else {
                    d.points.remove(point);
                    Msg.send(s, "<green>Punto " + point + " quitado</green> <gray>(vuelve al automatico).</gray>");
                }
            }
            default -> throw new IllegalArgumentException("Opciones: /ww2 set " + d.name + " " + point + " [aqui | quitar]");
        }
        plugin.defs().save(d);
        refresh(s, d);
    }

    /** Si el jugador tiene una muestra de este vehiculo, la rehace con los cambios. */
    private void refresh(CommandSender s, VehicleDef d) {
        if (!(s instanceof Player p)) return;
        Spot spot = spots.get(p.getUniqueId());
        Vehicle pv = plugin.vehicles().testOf(p);
        if (spot == null || pv == null || !pv.preview || !spot.vehicle().equals(d.name)) return;
        show(p, d, spot.at(), spot.exact());
    }

    // ------------------------------------------------------------------ ver, info, lista, borrar

    void preview(CommandSender s, String[] a) {
        need(a, 2, "/ww2 ver NOMBRE [origen]");
        Player p = player(s);
        VehicleDef d = def(a[1]);
        String miss = d.missing();
        if (miss != null) throw new IllegalArgumentException("Todavia no se puede ver: " + miss + ".");
        boolean exact = a.length > 2 && Names.norm(a[2]).startsWith("origen");
        Location at = p.getLocation().clone();
        at.setPitch(0);
        if (exact) {
            if (!d.anchored) throw new IllegalArgumentException("No se construyo en el mundo (vino de la version vieja o de BDEngine).");
            World w = Bukkit.getWorld(d.world);
            if (w == null) throw new IllegalArgumentException("El mundo " + d.world + " no esta cargado.");
            at = new Location(w, d.ax, d.ay, d.az, d.face, 0);
        }
        show(p, d, at, exact);
        if (d.kind == Kind.BARCO) {
            Msg.send(s, "<green>Muestra de " + d.name + " por 3 minutos.</green> <gray>Ya se puede caminar encima. Las chispitas blancas marcan "
                    + "por donde se camina; verde = timon. Parado en la muestra: /ww2 set " + d.name + " timon aqui</gray>");
            return;
        }
        Msg.send(s, "<green>Muestra de " + d.name + " por 3 minutos.</green> <gray>Verde = asientos, fuego = boca, punto blanco = donde gira, "
                + "chispas = hitbox. Parado en la muestra: /ww2 set " + d.name + " PUNTO aqui</gray>");
    }

    private void show(Player p, VehicleDef d, Location at, boolean exact) {
        Vehicle v = plugin.vehicles().preview(p, d, at, exact);
        if (v != null) spots.put(p.getUniqueId(), new Spot(d.name, at, exact));
    }

    void info(CommandSender s, String[] a) {
        need(a, 2, "/ww2 info NOMBRE");
        VehicleDef d = def(a[1]);
        s.sendMessage(Msg.mm("<gold>" + d.kind.label + " " + d.name + "</gold>" + (d.kind == Kind.TORRETA
                ? " <gray>(" + ("aa".equals(d.turretClass) ? "antiaerea" : "ametralladora") + ")</gray>" : "")));
        StringBuilder parts = new StringBuilder();
        for (String p : d.kind.parts) {
            VehicleDef.PartData pd = d.parts.get(p);
            parts.append(" <gray>").append(d.kind.partLabel(p)).append(":</gray> ")
                    .append(pd == null ? "<dark_gray>-</dark_gray>" : "<white>" + pd.model.parts.size() + "</white>"
                            + (pd.model.sourceParts > pd.model.parts.size() ? " <dark_gray>(de " + pd.model.sourceParts + ")</dark_gray>" : ""));
        }
        s.sendMessage(Msg.mm(" <gray>piezas</gray>" + parts + " <gray>fusion</gray> "
                + (d.merge == null ? "<dark_gray>config (" + plugin.rules().mergeMode + ")</dark_gray>" : d.merge)
                + " <gray>pack</gray> " + (d.pack ? "<green>si</green>" : "<dark_gray>no</dark_gray>")));
        if (d.kind == Kind.BARCO && d.has("casco")) {
            var h = plugin.vehicles().ships().hull(d);
            var f = h.facings[0];
            s.sendMessage(Msg.mm(" <gray>se camina sobre</gray> <white>" + h.size() + "</white> <gray>bloques invisibles (" + (d.has("colision")
                    ? "de la pieza colision" : "calculados del casco") + "), " + f.interior.length + " de adentro se secan bajo el agua; "
                    + (f.maxX - f.minX + 1) + " x " + (f.maxY - f.minY + 1) + " x " + (f.maxZ - f.minZ + 1) + " bloques</gray>"));
        }
        StringBuilder pts = new StringBuilder();
        for (String p : d.kind.points) {
            if (p.equals("pasajero")) {
                pts.append(" <gray>pasajeros:</gray> <white>").append(d.passengers.size()).append("</white>");
                continue;
            }
            pts.append(" <gray>").append(p).append(":</gray> ").append(d.points.containsKey(p) ? "<green>✔</green>" : "<dark_gray>auto</dark_gray>");
        }
        s.sendMessage(Msg.mm(" <gray>puntos</gray>" + pts));
        s.sendMessage(Msg.mm(" <gray>escala</gray> " + Msg.num(d.scale) + " <gray>girar</gray> " + Msg.num(d.turn) + " <gray>mover</gray> " + v(d.offset)
                + " <gray>tamano</gray> " + Msg.num(Math.round((d.bounds.maxX - d.bounds.minX) * 10) / 10.0) + " x " + Msg.num(Math.round(d.bounds.height() * 10) / 10.0)
                + " x " + Msg.num(Math.round(d.bounds.length() * 10) / 10.0)));
        s.sendMessage(Msg.mm(" <gray>vida</gray> " + (d.health > 0 ? Msg.num(d.health) : "<dark_gray>config</dark_gray>") + " <gray>hitbox</gray> "
                + Msg.num(Math.round(d.width() * 10) / 10.0) + " x " + Msg.num(Math.round(d.height() * 10) / 10.0)
                + (d.anchored ? " <gray>construido en</gray> " + d.world + " " + (int) d.ax + " " + (int) d.ay + " " + (int) d.az : "")));
        String miss = d.missing();
        s.sendMessage(Msg.mm(miss == null ? " <green>Listo para usar.</green> <gray>" + Msg.esc(plugin.wands().nextStep(d)) + "</gray>"
                : " <red>" + Msg.esc(miss) + "</red>"));
    }

    void list(CommandSender s) {
        if (plugin.defs().all().isEmpty()) {
            Msg.send(s, "<gray>No hay vehiculos. /ww2 crear torreta NOMBRE</gray>");
            return;
        }
        for (Kind k : Kind.values()) {
            var names = plugin.defs().names(k);
            if (names.isEmpty()) continue;
            StringBuilder b = new StringBuilder("<gold>" + k.label + ":</gold>");
            for (String n : names) {
                VehicleDef d = plugin.defs().get(n);
                b.append(' ').append(d.missing() == null ? "<white>" : "<red>").append(n).append(d.missing() == null ? "</white>" : "</red>");
            }
            s.sendMessage(Msg.mm(b.toString()));
        }
    }

    void delete(CommandSender s, String[] a) {
        need(a, 2, "/ww2 borrar NOMBRE");
        VehicleDef d = def(a[1]);
        for (Vehicle v : new java.util.ArrayList<>(plugin.vehicles().vehicles())) if (v.def == d) plugin.vehicles().remove(v);
        plugin.defs().delete(d.name);
        Msg.send(s, "<green>Vehiculo " + d.name + " borrado.</green>");
    }

    // ------------------------------------------------------------------ probar

    void test(CommandSender s, String[] a) {
        need(a, 2, "/ww2 probar NOMBRE [aire] | probar blanco NOMBRE");
        Player p = player(s);
        if (Names.norm(a[1]).equals("blanco")) {
            need(a, 3, "/ww2 probar blanco NOMBRE");
            VehicleDef d = def(a[2]);
            if (d.kind != Kind.AVION && d.kind != Kind.HELICOPTERO) throw new IllegalArgumentException("El blanco tiene que ser un avion o un helicoptero.");
            check(d);
            plugin.vehicles().drone(p, d);
            Msg.send(s, "<green>" + d.kind.label + " blanco volando en circulos por 2 minutos, 30 bloques arriba y adelante.</green>");
            return;
        }
        // compatibilidad: /ww2 probar torreta NOMBRE
        int at = 1;
        if (a.length > 2 && Kind.of(a[1]) != null && plugin.defs().get(Names.norm(a[1])) == null) at = 2;
        VehicleDef d = def(a[at]);
        check(d);
        boolean air = a.length > at + 1 && Names.norm(a[at + 1]).equals("aire");
        if (plugin.vehicles().test(p, d, air) == null && d.kind == Kind.BARCO)
            throw new IllegalArgumentException("No se pudo sacar el barco: no tiene bloques por donde caminar (revisa el casco o la pieza colision).");
        if (d.kind == Kind.BARCO) {
            Msg.send(s, "<green>Barco de prueba listo y tomaste el timon.</green> <gray>Sale centrado donde estas: hazlo parado en el agua. "
                    + "Se borra solo un rato despues de que no quede nadie arriba.</gray>");
            return;
        }
        Msg.send(s, "<green>" + d.kind.label + " de prueba listo.</green> <gray>Se borra solo un rato despues de que quede vacio.</gray>");
    }

    /** /ww2 spawn NOMBRE [cantidad] [rojo|azul]: varias copias para probar con otros. */
    void spawn(CommandSender s, String[] a) {
        need(a, 2, "/ww2 spawn NOMBRE [cantidad] [rojo|azul]");
        Player p = player(s);
        VehicleDef d = def(a[1]);
        check(d);
        int n = 1;
        String team = null;
        for (int k = 2; k < a.length; k++) {
            String t = com.lostworld.ww2.Teams.normalize(a[k]);
            if (t != null) team = t;
            else {
                try {
                    n = Integer.parseInt(a[k]);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Uso: /ww2 spawn NOMBRE [cantidad] [rojo|azul]");
                }
            }
        }
        if (n < 1 || n > 10) throw new IllegalArgumentException("La cantidad va de 1 a 10.");
        int made = plugin.vehicles().spawnCopies(p, d, n, team).size();
        Msg.send(s, "<green>Saque " + made + " " + plural(d.kind.label.toLowerCase(Locale.ROOT), made) + " " + d.name
                + (team == null ? " (cualquiera se puede subir)" : " del equipo " + team) + ".</green> <gray>Se quitan con /ww2 limpiar.</gray>");
    }

    private static String plural(String w, int n) {
        return n == 1 ? w : w.endsWith("n") ? w.substring(0, w.length() - 2) + "ones" : w + "s";
    }

    private static void check(VehicleDef d) {
        String miss = d.missing();
        if (miss != null) throw new IllegalArgumentException("Todavia no se puede usar: " + miss + ".");
    }

    static String v(Vector3f v) {
        return Msg.num(Math.round(v.x * 100) / 100.0) + " " + Msg.num(Math.round(v.y * 100) / 100.0) + " " + Msg.num(Math.round(v.z * 100) / 100.0);
    }
}
