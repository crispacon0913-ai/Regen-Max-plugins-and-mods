package com.lostworld.ww2.naves;

import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.game.GameDef;
import com.lostworld.ww2.game.Spot;
import com.lostworld.ww2.util.Msg;
import com.lostworld.ww2.util.Names;
import com.lostworld.ww2.vehicle.VehicleDef;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * /ww2 nave construir imperial|rebelde [MODO]: levanta con bloques una nave grande estatica con interior
 * (hangar, sala de motores con nucleos, pasillos, torretas) donde esta parado el jugador, y si se da un modo
 * helicarriers/cruceros le registra nucleos, torretas, naves y apariciones. /ww2 nave quitar deshace la ultima.
 */
public final class ShipBuilder {
    private static final int PER_TICK = 6000;
    private final WW2Plugin plugin;
    private final File dir;
    private boolean busy;

    public ShipBuilder(WW2Plugin plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "naves");
    }

    // ------------------------------------------------------------------ comando

    public void command(CommandSender s, String[] a) throws IOException {
        String usage = "/ww2 nave construir imperial|rebelde [MODO] [rojo|azul] | quitar | info";
        if (a.length < 2) throw new IllegalArgumentException("Uso: " + usage);
        switch (Names.norm(a[1])) {
            case "construir", "build", "crear" -> {
                if (a.length < 3) throw new IllegalArgumentException("Uso: " + usage);
                Blueprint.Kind k = Blueprint.Kind.of(a[2]);
                if (k == null) throw new IllegalArgumentException("Naves: imperial o rebelde.");
                GameDef mode = null;
                String team = k.team;
                for (int i = 3; i < a.length; i++) {
                    String x = Names.norm(a[i]);
                    if (x.equals("rojo") || x.equals("azul")) team = x;
                    else {
                        mode = plugin.games().store().get(x);
                        if (mode == null) throw new IllegalArgumentException("No existe el modo " + a[i] + " (/ww2 modo lista).");
                        if (!mode.versus()) throw new IllegalArgumentException("El modo " + mode.name + " no es de cruceros ni helicarriers.");
                    }
                }
                if (!(s instanceof Player p)) throw new IllegalArgumentException("Hazlo dentro del juego.");
                build(p, k, mode, team);
            }
            case "quitar", "deshacer", "undo" -> undo(s);
            case "info" -> info(s);
            default -> throw new IllegalArgumentException("Uso: " + usage);
        }
    }

    public void tab(String[] a, List<String> out) {
        if (a.length == 2) out.addAll(List.of("construir", "quitar", "info"));
        else if (a.length == 3 && Names.norm(a[1]).startsWith("constr")) out.addAll(List.of("imperial", "rebelde"));
        else if (a.length >= 4 && Names.norm(a[1]).startsWith("constr")) {
            out.addAll(plugin.games().store().all().keySet());
            out.addAll(List.of("rojo", "azul"));
        }
    }

    private void info(CommandSender s) {
        Msg.send(s, "<gold>Naves grandes (estaticas, con interior)</gold>");
        Msg.send(s, "<gray>Parate donde quieres la <white>popa</white> (parte de atras), mirando hacia la <white>proa</white>, a la altura del piso de la nave y con bastante espacio libre adelante (112 de largo, 57 de ancho el destructor; 100 x 27 la fragata) y ~40 de alto.</gray>");
        Msg.send(s, " <yellow>/ww2 nave construir imperial|rebelde [MODO] [rojo|azul]</yellow> <gray>- la levanta. Con MODO (cruceros o helicarriers) tambien pone sus nucleos, torretas, naves del hangar y apariciones.</gray>");
        Msg.send(s, " <yellow>/ww2 nave quitar</yellow> <gray>- deshace la ultima nave construida (devuelve los bloques como estaban).</gray>");
        Msg.send(s, "<gray>Imperial por defecto del equipo rojo y rebelde del azul. Requiere antes <white>/ww2 pack generar</white>/el pack 1.8 para ver los modelos de las naves y torretas.</gray>");
    }

    // ------------------------------------------------------------------ construir

    private static int[] forward(float yaw) {
        int q = Math.floorMod(Math.round(yaw / 90f), 4);
        return switch (q) {
            case 0 -> new int[]{0, 1};
            case 1 -> new int[]{-1, 0};
            case 2 -> new int[]{0, -1};
            default -> new int[]{1, 0};
        };
    }

    /** Pasa coordenadas locales a mundo. */
    private record Frame(int ox, int oy, int oz, int fx, int fz) {
        int rx() {
            return -fz;
        }

        int rz() {
            return fx;
        }

        int wx(int x, int z) {
            return ox + x * rx() + z * fx;
        }

        int wz(int x, int z) {
            return oz + x * rz() + z * fz;
        }

        Location loc(World w, Blueprint.Mount m) {
            double wx = ox + 0.5 + m.x() * rx() + m.z() * fx;
            double wz = oz + 0.5 + m.x() * rz() + m.z() * fz;
            double dx = m.dx() * rx() + m.dz() * fx, dz = m.dx() * rz() + m.dz() * fz;
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            return new Location(w, wx, oy + m.y(), wz, yaw, 0);
        }
    }

    public void build(Player p, Blueprint.Kind kind, GameDef mode, String team) throws IOException {
        if (busy) throw new IllegalArgumentException("Ya se esta construyendo o deshaciendo una nave, espera a que termine.");
        World w = p.getWorld();
        Location l = p.getLocation();
        int[] f = forward(l.getYaw());
        Frame fr = new Frame(l.getBlockX(), l.getBlockY(), l.getBlockZ(), f[0], f[1]);
        Blueprint.Plan plan = Blueprint.build(kind);
        if (fr.oy() < w.getMinHeight() + 1 || fr.oy() + plan.height + 2 >= w.getMaxHeight())
            throw new IllegalArgumentException("No cabe en altura aqui: la nave mide " + (plan.height + 1) + " de alto desde donde estas parado (y " + fr.oy() + ", limite " + w.getMaxHeight() + ").");
        List<Long> keys = new ArrayList<>(plan.canvas.blocks().keySet());
        busy = true;
        Msg.send(p, "<gold>Construyendo " + kind.label + "</gold> <gray>(" + keys.size() + " bloques, orientada hacia donde miras). Pueden pasar unos segundos...</gray>");
        List<int[]> oldPos = new ArrayList<>(keys.size());
        List<String> oldData = new ArrayList<>(keys.size());
        Map<String, Integer> palette = new HashMap<>();
        List<String> paletteList = new ArrayList<>();
        int[] palIdx = new int[keys.size()];
        new BukkitRunnable() {
            int i = 0;

            @Override
            public void run() {
                try {
                    int end = Math.min(keys.size(), i + PER_TICK);
                    for (; i < end; i++) {
                        long k = keys.get(i);
                        Material m = plan.canvas.blocks().get(k);
                        int bx = fr.wx(Canvas.kx(k), Canvas.kz(k)), by = fr.oy() + Canvas.ky(k), bz = fr.wz(Canvas.kx(k), Canvas.kz(k));
                        Block b = w.getBlockAt(bx, by, bz);
                        BlockData old = b.getBlockData();
                        BlockData nu = m == Material.SCAFFOLDING ? Bukkit.createBlockData("minecraft:scaffolding[distance=0,bottom=false]") : m.createBlockData();
                        if (old.matches(nu)) continue;
                        String os = old.getAsString();
                        Integer pi = palette.get(os);
                        if (pi == null) {
                            pi = paletteList.size();
                            palette.put(os, pi);
                            paletteList.add(os);
                        }
                        oldPos.add(new int[]{bx, by, bz, pi});
                        b.setBlockData(nu, false);
                    }
                    if (i >= keys.size()) {
                        cancel();
                        finish();
                    }
                } catch (Exception e) {
                    cancel();
                    busy = false;
                    plugin.getLogger().warning("Error construyendo la nave: " + e);
                    Msg.send(p, "<red>Fallo la construccion: " + Msg.esc(String.valueOf(e.getMessage())) + "</red>");
                }
            }

            void finish() {
                try {
                    saveUndo(w.getName(), oldPos, paletteList);
                    String report = register(w, fr, plan, mode, team);
                    p.teleport(fr.loc(w, plan.entry));
                    Msg.send(p, "<green>" + kind.label + " lista.</green> <gray>Te lleve al hangar. " + report + "</gray>");
                    if (mode == null)
                        Msg.send(p, "<gray>Para usarla en un modo: <white>/ww2 nave quitar</white> y vuelve a construir con el nombre del modo, o pon los nucleos con <white>/ww2 modo NOMBRE colocar punto rojo|azul</white>.</gray>");
                } catch (Exception e) {
                    plugin.getLogger().warning("Error terminando la nave: " + e);
                    Msg.send(p, "<red>La nave se construyo pero fallo el registro: " + Msg.esc(String.valueOf(e.getMessage())) + "</red>");
                } finally {
                    busy = false;
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Registra en el modo los nucleos, torretas, naves y apariciones. Devuelve el resumen. */
    private String register(World w, Frame fr, Blueprint.Plan plan, GameDef mode, String team) throws IOException {
        if (mode == null) {
            StringBuilder sb = new StringBuilder("Nucleos (entrables y destruibles): ");
            for (Blueprint.Core c : plan.cores) {
                Location lc = fr.loc(w, new Blueprint.Mount(c.x(), c.y(), c.z(), 0, 1));
                sb.append(lc.getBlockX()).append(' ').append(lc.getBlockY()).append(' ').append(lc.getBlockZ()).append("; ");
            }
            return sb.toString();
        }
        for (Blueprint.Core c : plan.cores) {
            Location lc = fr.loc(w, new Blueprint.Mount(c.x(), c.y(), c.z(), 0, 1));
            mode.engines.computeIfAbsent(team, t -> new ArrayList<>()).add(new GameDef.Engine(Spot.of(lc), c.radius()));
        }
        String turret = plan.canvas == null ? null : (team.equals("rojo") && plan.craft.get(0).template().startsWith("tie") ? "turbolaser" : "canion_ion");
        ensure(turret);
        int n = 0;
        for (List<Blueprint.Mount> ms : List.of(plan.bayTurrets, plan.topTurrets)) {
            for (Blueprint.Mount m : ms) {
                mode.placed.add(new GameDef.Placed(turret, team, Spot.of(fr.loc(w, m)), -1));
                n++;
            }
        }
        int nc = 0;
        for (Blueprint.Craft c : plan.craft) {
            ensure(c.template());
            mode.placed.add(new GameDef.Placed(c.template(), team, Spot.of(fr.loc(w, c.at())), -1));
            nc++;
        }
        List<Spot> sp = mode.spawns.computeIfAbsent(team, t -> new ArrayList<>());
        for (Blueprint.Mount m : plan.spawns) sp.add(Spot.of(fr.loc(w, m)));
        plugin.games().store().save(mode);
        return "Registrado en el modo " + mode.name + " (" + team + "): " + plan.cores.size() + " nucleos, " + n + " torretas, " + nc + " naves en el hangar y " + plan.spawns.size() + " apariciones.";
    }

    /** Crea el vehiculo desde la plantilla si todavia no existe uno con ese nombre. */
    private void ensure(String id) throws IOException {
        VehicleDef d = plugin.defs().get(id);
        if (d == null) plugin.defs().createFromTemplate(id, id);
    }

    // ------------------------------------------------------------------ deshacer

    private void saveUndo(String world, List<int[]> pos, List<String> palette) throws IOException {
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("no se pudo crear " + dir);
        File f = new File(dir, "deshacer-" + System.currentTimeMillis() + ".gz");
        try (OutputStream os = Files.newOutputStream(f.toPath()); DataOutputStream out = new DataOutputStream(new GZIPOutputStream(os))) {
            out.writeUTF(world);
            out.writeInt(palette.size());
            for (String s : palette) out.writeUTF(s);
            out.writeInt(pos.size());
            for (int[] q : pos) {
                out.writeInt(q[0]);
                out.writeInt(q[1]);
                out.writeInt(q[2]);
                out.writeInt(q[3]);
            }
        }
    }

    private void undo(CommandSender s) throws IOException {
        if (busy) throw new IllegalArgumentException("Hay una nave en proceso, espera.");
        File[] fs = dir.listFiles((d, n) -> n.startsWith("deshacer-") && n.endsWith(".gz"));
        if (fs == null || fs.length == 0) throw new IllegalArgumentException("No hay ninguna nave para deshacer.");
        Arrays.sort(fs);
        File f = fs[fs.length - 1];
        String world;
        String[] palette;
        int[][] pos;
        try (InputStream is = Files.newInputStream(f.toPath()); DataInputStream in = new DataInputStream(new GZIPInputStream(is))) {
            world = in.readUTF();
            palette = new String[in.readInt()];
            for (int i = 0; i < palette.length; i++) palette[i] = in.readUTF();
            pos = new int[in.readInt()][];
            for (int i = 0; i < pos.length; i++) pos[i] = new int[]{in.readInt(), in.readInt(), in.readInt(), in.readInt()};
        }
        World w = Bukkit.getWorld(world);
        if (w == null) throw new IllegalArgumentException("El mundo " + world + " no esta cargado.");
        busy = true;
        Msg.send(s, "<gold>Deshaciendo la nave...</gold> <gray>(" + pos.length + " bloques)</gray>");
        new BukkitRunnable() {
            int i = pos.length - 1;

            @Override
            public void run() {
                try {
                    int stop = Math.max(-1, i - PER_TICK);
                    for (; i > stop; i--) {
                        int[] q = pos[i];
                        w.getBlockAt(q[0], q[1], q[2]).setBlockData(Bukkit.createBlockData(palette[q[3]]), false);
                    }
                    if (i < 0) {
                        cancel();
                        busy = false;
                        f.delete();
                        Msg.send(s, "<green>Nave deshecha.</green> <gray>Si la tenias registrada en un modo, quita sus puntos y vehiculos con /ww2 modo NOMBRE punto quitar y colocados.</gray>");
                    }
                } catch (Exception e) {
                    cancel();
                    busy = false;
                    Msg.send(s, "<red>Fallo al deshacer: " + Msg.esc(String.valueOf(e.getMessage())) + "</red>");
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }
}
