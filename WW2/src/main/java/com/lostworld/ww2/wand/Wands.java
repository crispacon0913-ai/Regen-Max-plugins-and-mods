package com.lostworld.ww2.wand;

import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.model.BlockCapture;
import com.lostworld.ww2.util.Msg;
import com.lostworld.ww2.vehicle.Kind;
import com.lostworld.ww2.vehicle.VehicleDef;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Las hachas para armar vehiculos. Cada tipo de vehiculo tiene su hacha; cada hacha sabe de que vehiculo
 * y de que pieza (o punto) es.
 * <ul>
 *   <li>Hacha de pieza: clic izquierdo = esquina 1, clic derecho = esquina 2, shift + clic derecho = guardar.</li>
 *   <li>Hacha de punto: clic derecho en un bloque = ese punto exacto, shift + clic derecho = tus pies.</li>
 * </ul>
 */
public final class Wands {
    public record Wand(String vehicle, boolean part, String name) {}

    private static final class Sel {
        Block a, b;
    }

    private final WW2Plugin plugin;
    private final NamespacedKey key;
    private final Map<UUID, Sel> sels = new HashMap<>();
    private BukkitTask task;
    private long tick;

    public Wands(WW2Plugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "hacha");
    }

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::show, 10L, 10L);
    }

    public void stop() {
        if (task != null) task.cancel();
    }

    // ------------------------------------------------------------------ items

    public ItemStack item(VehicleDef d, boolean part, String name) {
        ItemStack it = new ItemStack(d.kind.wand);
        ItemMeta meta = it.getItemMeta();
        String label = part ? d.kind.partLabel(name) : name;
        meta.displayName(Msg.mm((part ? "<gold>Hacha de " : "<aqua>Marcador de ") + d.name + ": " + label + (part ? "</gold>" : "</aqua>"))
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(part ? List.of(
                Msg.mm("<gray>Clic izquierdo: esquina 1</gray>").decoration(TextDecoration.ITALIC, false),
                Msg.mm("<gray>Clic derecho: esquina 2</gray>").decoration(TextDecoration.ITALIC, false),
                Msg.mm("<yellow>Shift + clic derecho: guardar la pieza</yellow>").decoration(TextDecoration.ITALIC, false))
                : List.of(
                Msg.mm("<gray>Clic derecho en un bloque: ese punto exacto</gray>").decoration(TextDecoration.ITALIC, false),
                Msg.mm("<yellow>Shift + clic derecho: tus pies</yellow>").decoration(TextDecoration.ITALIC, false)));
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, d.name + "|" + (part ? "pieza" : "punto") + "|" + name);
        it.setItemMeta(meta);
        return it;
    }

    public Wand read(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        String v = it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (v == null) return null;
        String[] p = v.split("\\|", 3);
        return p.length < 3 ? null : new Wand(p[0], p[1].equals("pieza"), p[2]);
    }

    /** Da el hacha (en la mano si se puede). */
    public void give(Player p, VehicleDef d, boolean part, String name) {
        ItemStack it = item(d, part, name);
        // si ya tiene un hacha del mismo vehiculo y pieza, no le da otra
        for (int k = 0; k < 36; k++) {
            Wand w = read(p.getInventory().getItem(k));
            if (w != null && w.vehicle().equals(d.name) && w.part() == part && w.name().equals(name)) {
                p.getInventory().setHeldItemSlot(k < 9 ? k : p.getInventory().getHeldItemSlot());
                if (k >= 9) {
                    ItemStack held = p.getInventory().getItemInMainHand();
                    p.getInventory().setItem(k, held);
                    p.getInventory().setItemInMainHand(it);
                }
                return;
            }
        }
        if (p.getInventory().getItemInMainHand().getType().isAir()) p.getInventory().setItemInMainHand(it);
        else p.getInventory().addItem(it).values().forEach(rest -> p.getWorld().dropItem(p.getLocation(), rest));
        if (part) sels.remove(p.getUniqueId());
    }

    // ------------------------------------------------------------------ clics

    public void corner(Player p, Block b, boolean first) {
        Sel s = sels.computeIfAbsent(p.getUniqueId(), k -> new Sel());
        if (first) s.a = b;
        else s.b = b;
        String size = "";
        if (s.a != null && s.b != null && s.a.getWorld() == s.b.getWorld()) {
            size = " <gray>(" + (Math.abs(s.a.getX() - s.b.getX()) + 1) + " x " + (Math.abs(s.a.getY() - s.b.getY()) + 1) + " x "
                    + (Math.abs(s.a.getZ() - s.b.getZ()) + 1) + ")</gray> <yellow>Shift + clic derecho para guardar.</yellow>";
        }
        p.sendActionBar(Msg.mm("<green>Esquina " + (first ? 1 : 2) + "</green> " + b.getX() + " " + b.getY() + " " + b.getZ() + size));
    }

    /** Shift + clic derecho con el hacha de pieza. */
    public void savePart(Player p, Wand w) {
        VehicleDef d = plugin.defs().get(w.vehicle());
        if (d == null) throw new IllegalArgumentException("El vehiculo " + w.vehicle() + " ya no existe.");
        Sel s = sels.get(p.getUniqueId());
        if (s == null || s.a == null || s.b == null) throw new IllegalArgumentException("Marca las dos esquinas: clic izquierdo y clic derecho en bloques.");
        if (s.a.getWorld() != s.b.getWorld()) throw new IllegalArgumentException("Las esquinas estan en mundos distintos.");
        World world = s.a.getWorld();
        boolean first = !d.anchored;
        if (first) {
            // el ancla: el centro de abajo de la primera pieza, con el frente hacia donde mira el jugador
            d.world = world.getName();
            d.ax = (Math.min(s.a.getX(), s.b.getX()) + Math.max(s.a.getX(), s.b.getX()) + 1) / 2.0;
            d.ay = Math.min(s.a.getY(), s.b.getY());
            d.az = (Math.min(s.a.getZ(), s.b.getZ()) + Math.max(s.a.getZ(), s.b.getZ()) + 1) / 2.0;
            d.face = Math.round(p.getLocation().getYaw() / 90f) * 90f;
            d.anchored = true;
        } else if (!world.getName().equals(d.world)) {
            throw new IllegalArgumentException("Todas las piezas de " + d.name + " van en el mismo mundo (" + d.world + ").");
        }
        boolean ship = d.kind == com.lostworld.ww2.vehicle.Kind.BARCO;
        // los barcos son grandes; en su pieza de colision las barreras cuentan (sirven para tapar huecos sin que se vean)
        BlockCapture.Result res = BlockCapture.capture(world, s.a, s.b, d.ax, d.ay, d.az,
                ship ? BlockCapture.MAX_SHIP_BLOCKS : BlockCapture.MAX_BLOCKS, ship ? BlockCapture.MAX_SHIP_VOLUME : BlockCapture.MAX_VOLUME,
                ship && w.name().equals("colision"));
        VehicleDef.PartData part = new VehicleDef.PartData(w.name());
        part.face = d.face;
        part.blocks = res.lines();
        try {
            plugin.defs().buildModel(d, part);
            d.parts.put(w.name(), part);
            d.bake();
            plugin.defs().save(d);
        } catch (IOException e) {
            if (first) d.anchored = false;
            throw new IllegalArgumentException("No se pudo guardar: " + e.getMessage());
        }
        sels.remove(p.getUniqueId());
        Msg.send(p, "<green>Pieza <white>" + d.kind.partLabel(w.name()) + "</white> de " + d.name + " guardada (" + res.lines().size()
                + " bloques).</green>" + (first ? " <gray>El frente quedo hacia donde mirabas.</gray>" : ""));
        String next = nextStep(d);
        if (next != null) Msg.send(p, "<gray>Siguiente: " + next + "</gray>");
    }

    /** Clic derecho con el hacha de punto. */
    public void savePoint(Player p, Wand w, Location at) {
        VehicleDef d = plugin.defs().get(w.vehicle());
        if (d == null) throw new IllegalArgumentException("El vehiculo " + w.vehicle() + " ya no existe.");
        // si tiene su muestra puesta (/ww2 ver) se marca sobre la muestra: sirve para piezas de BDEngine
        com.lostworld.ww2.vehicle.Vehicle pv = plugin.vehicles().testOf(p);
        Vector3f raw;
        if (pv != null && pv.preview && pv.def == d && pv.world == at.getWorld() && pv.location().distanceSquared(at) < 40 * 40) {
            raw = pv.rawFrom(at);
        } else {
            if (!d.anchored) throw new IllegalArgumentException("Pon la muestra con /ww2 ver " + d.name + " y marca el punto sobre ella, o guarda primero una pieza con su hacha.");
            if (!at.getWorld().getName().equals(d.world)) throw new IllegalArgumentException("Marca el punto donde construiste " + d.name + " (mundo " + d.world + "), o sobre su muestra (/ww2 ver " + d.name + ").");
            raw = d.rawFromWorld(at);
        }
        if (w.name().equals("pasajero")) d.passengers.add(raw);
        else d.points.put(w.name(), raw);
        try {
            plugin.defs().save(d);
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo guardar: " + e.getMessage());
        }
        at.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, at, 8, 0.05, 0.05, 0.05, 0);
        p.sendActionBar(Msg.mm("<green>Punto <white>" + w.name() + "</white> guardado"
                + (w.name().equals("pasajero") ? " (asiento " + d.passengers.size() + ")" : "") + ".</green>"));
    }

    /** Que le falta, para guiar al que lo arma. */
    public String nextStep(VehicleDef d) {
        for (String part : d.kind.parts) {
            if (!d.has(part) && part.equals(d.kind.required)) return "/ww2 set " + d.name + " " + part + " (" + d.kind.partHelp(part) + ")";
        }
        String seat = switch (d.kind) {
            case AVION, HELICOPTERO -> "piloto";
            case TANQUE -> "conductor";
            case TORRETA -> "asiento";
            case LANCHA -> "conductor";
            case BARCO -> "timon";
            case DECORADO -> null;
        };
        if (seat == null) return "/ww2 ver " + d.name + " para verlo";
        if (!d.points.containsKey(seat)) return "/ww2 set " + d.name + " " + seat + " (" + d.kind.pointHelp(seat) + ")";
        if (d.kind == com.lostworld.ww2.vehicle.Kind.BARCO) return "/ww2 ver " + d.name + " para ver por donde se camina, o /ww2 probar " + d.name + " en el agua";
        if (!d.points.containsKey("boca")) return "/ww2 set " + d.name + " boca (" + d.kind.pointHelp("boca") + ")";
        return "/ww2 ver " + d.name + " para verlo, o /ww2 probar " + d.name;
    }

    // ------------------------------------------------------------------ particulas

    private void show() {
        tick++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            Wand w = read(p.getInventory().getItemInMainHand());
            if (w == null) continue;
            if (w.part()) {
                Sel s = sels.get(p.getUniqueId());
                if (s != null && s.a != null && s.b != null && s.a.getWorld() == p.getWorld() && s.b.getWorld() == p.getWorld()) {
                    box(p, s.a, s.b);
                } else if (s != null) {
                    if (s.a != null && s.a.getWorld() == p.getWorld()) box(p, s.a, s.a);
                    if (s.b != null && s.b.getWorld() == p.getWorld()) box(p, s.b, s.b);
                }
            }
            VehicleDef d = plugin.defs().get(w.vehicle());
            if (d != null && d.anchored && p.getWorld().getName().equals(d.world)) points(p, d, w);
        }
    }

    /** Dibuja el borde de la zona marcada (solo lo ve el que tiene el hacha). */
    private void box(Player p, Block a, Block b) {
        double x1 = Math.min(a.getX(), b.getX()), y1 = Math.min(a.getY(), b.getY()), z1 = Math.min(a.getZ(), b.getZ());
        double x2 = Math.max(a.getX(), b.getX()) + 1, y2 = Math.max(a.getY(), b.getY()) + 1, z2 = Math.max(a.getZ(), b.getZ()) + 1;
        double longest = Math.max(x2 - x1, Math.max(y2 - y1, z2 - z1));
        double step = Math.max(0.5, longest / 24);
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(255, 170, 0), 0.8f);
        double[][] edges = {
                {x1, y1, z1, x2, y1, z1}, {x1, y2, z1, x2, y2, z1}, {x1, y1, z2, x2, y1, z2}, {x1, y2, z2, x2, y2, z2},
                {x1, y1, z1, x1, y2, z1}, {x2, y1, z1, x2, y2, z1}, {x1, y1, z2, x1, y2, z2}, {x2, y1, z2, x2, y2, z2},
                {x1, y1, z1, x1, y1, z2}, {x2, y1, z1, x2, y1, z2}, {x1, y2, z1, x1, y2, z2}, {x2, y2, z1, x2, y2, z2}};
        for (double[] e : edges) {
            double len = Math.sqrt(Math.pow(e[3] - e[0], 2) + Math.pow(e[4] - e[1], 2) + Math.pow(e[5] - e[2], 2));
            for (double t = 0; t <= len + 1e-6; t += step) {
                double f = len == 0 ? 0 : t / len;
                p.spawnParticle(Particle.DUST, e[0] + (e[3] - e[0]) * f, e[1] + (e[4] - e[1]) * f, e[2] + (e[5] - e[2]) * f, 1, 0, 0, 0, 0, dust);
            }
        }
    }

    /** Muestra donde quedaron los puntos ya marcados del vehiculo (donde se construyo). */
    private void points(Player p, VehicleDef d, Wand w) {
        for (Map.Entry<String, Vector3f> e : d.points.entrySet()) {
            Vector3f at = d.worldFromRaw(e.getValue());
            boolean mine = !w.part() && e.getKey().equals(w.name());
            p.spawnParticle(mine ? Particle.HAPPY_VILLAGER : e.getKey().equals("boca") ? Particle.FLAME : Particle.END_ROD,
                    at.x, at.y, at.z, mine ? 3 : 1, 0.03, 0.03, 0.03, 0);
        }
        for (Vector3f v : d.passengers) {
            Vector3f at = d.worldFromRaw(v);
            p.spawnParticle(Particle.WAX_ON, at.x, at.y, at.z, 1, 0.03, 0.03, 0.03, 0);
        }
        if (tick % 2 == 0) {
            p.spawnParticle(Particle.DUST, d.ax, d.ay + 0.05, d.az, 4, 0.05, 0, 0.05, 0,
                    new Particle.DustOptions(Color.fromRGB(80, 160, 255), 1.2f));
        }
    }
}
