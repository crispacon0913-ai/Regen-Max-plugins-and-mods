package com.lostworld.ww2.game;

import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.util.Msg;
import com.lostworld.ww2.vehicle.Kind;
import com.lostworld.ww2.vehicle.Vehicle;
import com.lostworld.ww2.vehicle.VehicleDef;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Herramienta para armar un modo con hologramas (como poner paredes en Fortnite): se ve un holograma brillante
 * de lo que vas a poner donde miras; con la rueda lo giras, con shift + rueda lo subes o bajas, y con clic derecho
 * lo dejas. Sirve para vehiculos (torretas, aviones, helicopteros...), spawns de jugadores, apariciones de bots
 * y puntos clave.
 */
public final class Placer implements Listener {
    public enum What { VEHICULO, SPAWN, APARICION, PUNTO }

    private static final class Session {
        GameDef d;
        What what;
        VehicleDef vehicle;
        String team;
        int respawn = -1;
        float yaw;
        double lift, radius = 2.5;
        boolean air, noGhost;
        double airDist = 12;
        Vehicle ghost;
        final List<Display> marks = new ArrayList<>();
        TextDisplay label;
        Location at;
        long nextClick;
        int placed;
    }

    private final WW2Plugin plugin;
    private final NamespacedKey key;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private BukkitTask task;
    private long tick;

    public Placer(WW2Plugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "colocador");
    }

    // ------------------------------------------------------------------ empezar / terminar

    /** Le da la herramienta al jugador para poner eso en el modo. vehicle solo para VEHICULO (y opcional en APARICION). */
    public void start(Player p, GameDef d, What what, VehicleDef vehicle, String team, int respawn, double radius) {
        if (vehicle != null && vehicle.kind == Kind.BARCO) throw new IllegalArgumentException("Los barcos caminables no se colocan con la herramienta.");
        if (vehicle != null && vehicle.missing() != null) throw new IllegalArgumentException(vehicle.name + ": " + vehicle.missing());
        stop(p, false);
        Session s = new Session();
        s.d = d;
        s.what = what;
        s.vehicle = vehicle;
        s.team = team;
        s.respawn = respawn;
        if (radius > 0) s.radius = radius;
        s.yaw = Math.round(p.getLocation().getYaw() / 15f) * 15f;
        sessions.put(p.getUniqueId(), s);
        giveTool(p);
        if (task == null) task = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 1L, 1L);
        Msg.send(p, "<green>Holograma listo.</green> <gray>Mira donde lo quieres poner.</gray>");
        Msg.send(p, "<yellow>Clic derecho</yellow> <gray>colocar |</gray> <yellow>Rueda</yellow> <gray>" + (what == What.PUNTO ? "radio" : "girar 15°")
                + " |</gray> <yellow>F</yellow> <gray>girar 90° |</gray> <yellow>Shift + rueda</yellow> <gray>subir/bajar |</gray> <yellow>Clic izquierdo</yellow> <gray>pegado/en el aire |</gray> "
                + "<yellow>Shift + clic izquierdo</yellow> <gray>quitar el mas cercano |</gray> <yellow>Q</yellow> <gray>salir</gray>");
    }

    public void stop(Player p, boolean tell) {
        Session s = sessions.remove(p.getUniqueId());
        if (s == null) return;
        clear(s);
        removeTool(p);
        if (tell) Msg.send(p, "<gray>Saliste de la herramienta de colocar (" + s.placed + " colocados).</gray>");
        if (sessions.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    public void stopAll() {
        for (UUID id : new ArrayList<>(sessions.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) stop(p, false);
            else clear(sessions.remove(id));
        }
    }

    private void clear(Session s) {
        if (s.ghost != null) plugin.vehicles().remove(s.ghost);
        s.ghost = null;
        for (Display d : s.marks) d.remove();
        s.marks.clear();
        if (s.label != null) s.label.remove();
        s.label = null;
    }

    private void giveTool(Player p) {
        ItemStack it = new ItemStack(Material.ECHO_SHARD);
        ItemMeta m = it.getItemMeta();
        m.displayName(Msg.mm("<!italic><aqua><bold>Colocador</bold></aqua> <gray>(holograma)</gray>"));
        m.lore(List.of(Msg.mm("<!italic><gray>Clic derecho: colocar</gray>"), Msg.mm("<!italic><gray>Q: salir</gray>")));
        m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        m.setEnchantmentGlintOverride(true);
        it.setItemMeta(m);
        var inv = p.getInventory();
        int slot = inv.getHeldItemSlot();
        if (inv.getItem(slot) != null && !inv.getItem(slot).getType().isAir()) {
            int free = -1;
            for (int k = 0; k < 9; k++) if (inv.getItem(k) == null || inv.getItem(k).getType().isAir()) {
                free = k;
                break;
            }
            if (free < 0) {
                // sin lugar libre en la barra: lo que habia en la mano va al inventario (o al piso)
                ItemStack old = inv.getItem(slot);
                inv.setItem(slot, null);
                for (ItemStack left : inv.addItem(old).values()) p.getWorld().dropItem(p.getLocation(), left);
            } else slot = free;
        }
        inv.setItem(slot, it);
        inv.setHeldItemSlot(slot);
    }

    private void removeTool(Player p) {
        var inv = p.getInventory();
        for (int k = 0; k < inv.getSize(); k++) if (isTool(inv.getItem(k))) inv.setItem(k, null);
    }

    public boolean isTool(ItemStack it) {
        if (it == null || it.getType() != Material.ECHO_SHARD || !it.hasItemMeta()) return false;
        return it.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    private Session holding(Player p) {
        Session s = sessions.get(p.getUniqueId());
        return s != null && isTool(p.getInventory().getItemInMainHand()) ? s : null;
    }

    // ------------------------------------------------------------------ cada tick

    private void tickAll() {
        tick++;
        for (UUID id : new ArrayList<>(sessions.keySet())) {
            Player p = Bukkit.getPlayer(id);
            Session s = sessions.get(id);
            if (p == null || !p.isOnline()) {
                clear(sessions.remove(id));
                continue;
            }
            if (!isTool(p.getInventory().getItemInMainHand())) {
                // guardo la herramienta: se esconde el holograma hasta que la vuelva a tomar
                if (!p.getInventory().contains(Material.ECHO_SHARD)) {
                    stop(p, true);
                    continue;
                }
                clear(s);
                continue;
            }
            Location at = target(p, s);
            s.at = at;
            show(p, s, at);
            if (tick % 5 == 0) hud(p, s);
            if (tick % 10 == 0) others(p, s);
        }
    }

    /** Donde va: lo que mira (encima, o al costado si mira una pared) o en el aire a unos bloques. */
    private Location target(Player p, Session s) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        Location at = null;
        if (!s.air) {
            RayTraceResult r = p.getWorld().rayTraceBlocks(eye, dir, 90, FluidCollisionMode.NEVER, true);
            if (r != null) {
                Vector hit = r.getHitPosition();
                BlockFace face = r.getHitBlockFace() == null ? BlockFace.UP : r.getHitBlockFace();
                if (face == BlockFace.UP) {
                    // apoyado sobre el bloque, en la grilla de medio bloque
                    hit.setX(Math.round(hit.getX() * 2) / 2.0);
                    hit.setZ(Math.round(hit.getZ() * 2) / 2.0);
                    if (s.what == What.PUNTO) hit.setY(hit.getY() + s.radius);
                } else {
                    Vector n = face.getDirection();
                    double out = s.what == What.PUNTO ? s.radius : 0.5;
                    hit.add(n.multiply(out));
                }
                at = hit.toLocation(p.getWorld());
            }
        }
        if (at == null) at = eye.clone().add(dir.multiply(s.airDist));
        at.add(0, s.lift, 0);
        at.setYaw(s.yaw);
        at.setPitch(0);
        return at;
    }

    private Color color(Session s) {
        if (s.what == What.APARICION) return Color.ORANGE;
        return "rojo".equals(s.team) ? Color.RED : Color.AQUA;
    }

    private Material glass(Session s) {
        if (s.what == What.APARICION) return Material.ORANGE_STAINED_GLASS;
        return "rojo".equals(s.team) ? Material.RED_STAINED_GLASS : Material.LIGHT_BLUE_STAINED_GLASS;
    }

    private void show(Player p, Session s, Location at) {
        VehicleDef vd = (s.what == What.VEHICULO || s.what == What.APARICION) && !s.noGhost ? s.vehicle : null;
        if (vd != null) {
            if (s.ghost == null || s.ghost.dead) {
                s.ghost = plugin.vehicles().ghost(vd, at, color(s));
                if (s.ghost == null) {
                    s.noGhost = true; // sin modelo: se ve una caja de vidrio
                    return;
                }
            }
            plugin.vehicles().ghostMove(s.ghost, at);
        } else if (s.marks.isEmpty()) {
            spawnMarks(s, at);
        } else {
            moveMarks(s, at);
        }
        if (s.label == null || !s.label.isValid()) {
            s.label = at.getWorld().spawn(labelAt(s, at), TextDisplay.class, t -> {
                t.setPersistent(false);
                t.setBillboard(Display.Billboard.CENTER);
                t.setAlignment(TextDisplay.TextAlignment.CENTER);
                t.setTeleportDuration(2);
                t.setSeeThrough(true);
                t.setVisibleByDefault(false);
            });
            p.showEntity(plugin, s.label);
        } else {
            s.label.teleport(labelAt(s, at));
        }
        s.label.text(Msg.mm(title(s)));
    }

    private Location labelAt(Session s, Location at) {
        double up = switch (s.what) {
            case PUNTO -> s.radius + 0.6;
            case SPAWN -> 2.4;
            default -> s.vehicle != null ? s.vehicle.height() + 0.8 : 2;
        };
        Location l = at.clone().add(0, up, 0);
        l.setYaw(0);
        return l;
    }

    private String title(Session s) {
        String c = s.what == What.APARICION ? "gold" : GameDef.color(s.team);
        String team = s.team == null ? "" : " <" + c + ">" + s.d.teamName(s.team) + "</" + c + ">";
        return switch (s.what) {
            case VEHICULO -> "<white>" + Msg.esc(s.vehicle.name) + "</white>" + team + "\n<gray>" + Math.round(s.yaw) + "°</gray>";
            case SPAWN -> "<white>Spawn</white>" + team + "\n<gray>" + Math.round(s.yaw) + "°</gray>";
            case APARICION -> "<gold>Aparicion de bots</gold>\n<gray>" + Math.round(s.yaw) + "°</gray>";
            case PUNTO -> "<white>" + Msg.esc(cap(s.d.pointWord())) + " " + (s.d.engines.get(s.team).size() + 1) + "</white>" + team
                    + "\n<gray>radio " + Msg.num(s.radius) + "</gray>";
        };
    }

    private static String cap(String w) {
        return Character.toUpperCase(w.charAt(0)) + w.substring(1);
    }

    /** Holograma de vidrio de color para lo que no es un vehiculo. */
    private void spawnMarks(Session s, Location at) {
        Material glass = glass(s);
        Color glow = color(s);
        switch (s.what) {
            case SPAWN -> {
                s.marks.add(box(at, glass, glow, 0.6f, 1.8f, 0.6f));
                s.marks.add(box(at, Material.WHITE_STAINED_GLASS, glow, 0.25f, 0.25f, 0.25f)); // la nariz: hacia donde mira
            }
            case PUNTO -> {
                float d = (float) (s.radius * 2);
                s.marks.add(box(at, glass, glow, d, d, d));
            }
            default -> s.marks.add(box(at, glass, glow, 3f, 1f, 3f));
        }
        moveMarks(s, at);
    }

    private BlockDisplay box(Location at, Material m, Color glow, float sx, float sy, float sz) {
        Location l = at.clone();
        l.setYaw(0);
        l.setPitch(0);
        return at.getWorld().spawn(l, BlockDisplay.class, e -> {
            e.setPersistent(false);
            e.setBlock(m.createBlockData());
            e.setGlowing(true);
            e.setGlowColorOverride(glow);
            e.setBrightness(new Display.Brightness(15, 15));
            e.setTeleportDuration(2);
            e.setTransformation(new Transformation(new Vector3f(-sx / 2, 0, -sz / 2), new AxisAngle4f(), new Vector3f(sx, sy, sz), new AxisAngle4f()));
        });
    }

    private void moveMarks(Session s, Location at) {
        for (int k = 0; k < s.marks.size(); k++) {
            Display d = s.marks.get(k);
            if (!d.isValid()) continue;
            Location l = at.clone();
            l.setYaw(0);
            l.setPitch(0);
            if (s.what == What.PUNTO) {
                float r = (float) s.radius;
                l.add(0, -r, 0);
                d.setTransformation(new Transformation(new Vector3f(-r, 0, -r), new AxisAngle4f(), new Vector3f(2 * r, 2 * r, 2 * r), new AxisAngle4f()));
            }
            if (s.what == What.SPAWN && k == 1) {
                double yr = Math.toRadians(s.yaw);
                l.add(-Math.sin(yr) * 0.45, 1.45, Math.cos(yr) * 0.45);
            }
            d.teleport(l);
        }
    }

    private void hud(Player p, Session s) {
        String mode = s.air ? "<yellow>en el aire</yellow>" : "<green>pegado</green>";
        p.sendActionBar(Msg.mm("<aqua>Colocador</aqua> <gray>|</gray> " + mode + " <gray>| giro <white>" + Math.round(s.yaw) + "°</white> | altura <white>"
                + (s.lift >= 0 ? "+" : "") + Msg.num(s.lift) + "</white>" + (s.what == What.PUNTO ? " | radio <white>" + Msg.num(s.radius) + "</white>" : "")
                + " | colocados <white>" + s.placed + "</white> | <yellow>Q</yellow> salir</gray>"));
    }

    /** Lo que ya esta puesto de ese tipo: chispas de colores (solo las ve quien coloca). */
    private void others(Player p, Session s) {
        GameDef d = s.d;
        switch (s.what) {
            case VEHICULO -> {
                for (GameDef.Placed pl : d.placed) dot(p, pl.at().location(), "rojo".equals(pl.team()) ? Color.RED : Color.AQUA);
            }
            case SPAWN -> {
                for (Spot sp : d.spawns.get(s.team)) dot(p, sp.location(), color(s));
            }
            case APARICION -> {
                for (Spot sp : d.enemySpawns) dot(p, sp.location(), Color.ORANGE);
            }
            case PUNTO -> {
                for (String t : d.engines.keySet())
                    for (GameDef.Engine e : d.engines.get(t)) dot(p, e.center().location(), "rojo".equals(t) ? Color.RED : Color.AQUA);
            }
        }
    }

    private static void dot(Player p, Location l, Color c) {
        if (l == null || l.getWorld() != p.getWorld() || l.distanceSquared(p.getLocation()) > 160 * 160) return;
        p.spawnParticle(Particle.DUST, l.clone().add(0, 0.3, 0), 8, 0.15, 0.5, 0.15, 0, new Particle.DustOptions(c, 1.6f));
    }

    // ------------------------------------------------------------------ acciones

    private void place(Player p, Session s) {
        if (s.at == null || tick < s.nextClick) return;
        s.nextClick = tick + 5;
        Location at = s.at.clone();
        GameDef d = s.d;
        String msg;
        switch (s.what) {
            case VEHICULO -> {
                d.placed.add(new GameDef.Placed(s.vehicle.name, s.team, Spot.of(at), s.respawn));
                msg = "Colocado " + d.placed.size() + ": <white>" + Msg.esc(s.vehicle.name) + "</white> del equipo " + d.teamName(s.team);
            }
            case SPAWN -> {
                d.spawns.get(s.team).add(Spot.of(at));
                msg = "Spawn " + d.spawns.get(s.team).size() + " de <white>" + Msg.esc(d.teamName(s.team)) + "</white>";
            }
            case APARICION -> {
                d.enemySpawns.add(Spot.of(at));
                msg = "Aparicion de bots " + d.enemySpawns.size();
            }
            case PUNTO -> {
                d.engines.get(s.team).add(new GameDef.Engine(Spot.of(at), s.radius));
                msg = cap(d.pointWord()) + " " + d.engines.get(s.team).size() + " de <white>" + Msg.esc(d.teamName(s.team)) + "</white> (radio " + Msg.num(s.radius) + ")";
            }
            default -> msg = "";
        }
        try {
            plugin.games().store().save(d);
        } catch (IOException ex) {
            Msg.send(p, "<red>No se pudo guardar el modo: " + Msg.esc(ex.getMessage()) + "</red>");
            return;
        }
        s.placed++;
        Msg.send(p, "<green>" + msg + "</green> <gray>en " + Math.round(at.getX()) + " " + Math.round(at.getY()) + " " + Math.round(at.getZ()) + ".</gray>");
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_PLACE, 1f, 1.2f);
        at.getWorld().spawnParticle(Particle.END_ROD, at.clone().add(0, 0.5, 0), 20, 0.4, 0.4, 0.4, 0.05);
    }

    /** Quita lo mas cercano al holograma (de lo que se esta colocando), a menos de 8 bloques. */
    private void removeNearest(Player p, Session s) {
        if (s.at == null || tick < s.nextClick) return;
        s.nextClick = tick + 5;
        GameDef d = s.d;
        Location at = s.at;
        String msg = null;
        switch (s.what) {
            case VEHICULO -> {
                int best = nearest(d.placed.stream().map(GameDef.Placed::at).toList(), at);
                if (best >= 0) msg = "Quite " + d.placed.remove(best).vehicle();
            }
            case SPAWN -> {
                int best = nearest(d.spawns.get(s.team), at);
                if (best >= 0) {
                    d.spawns.get(s.team).remove(best);
                    msg = "Quite un spawn de " + d.teamName(s.team);
                }
            }
            case APARICION -> {
                int best = nearest(d.enemySpawns, at);
                if (best >= 0) {
                    d.enemySpawns.remove(best);
                    msg = "Quite una aparicion de bots";
                }
            }
            case PUNTO -> {
                List<Spot> centers = d.engines.get(s.team).stream().map(GameDef.Engine::center).toList();
                int best = nearest(centers, at);
                if (best >= 0) {
                    d.engines.get(s.team).remove(best);
                    msg = "Quite el " + d.pointWord() + " " + (best + 1) + " de " + d.teamName(s.team) + " (los siguientes corren un numero)";
                }
            }
        }
        if (msg == null) {
            Msg.send(p, "<gray>No hay nada de eso a menos de 8 bloques del holograma.</gray>");
            return;
        }
        try {
            plugin.games().store().save(d);
        } catch (IOException ex) {
            Msg.send(p, "<red>No se pudo guardar el modo: " + Msg.esc(ex.getMessage()) + "</red>");
            return;
        }
        Msg.send(p, "<yellow>" + Msg.esc(msg) + ".</yellow>");
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1f, 0.8f);
    }

    private static int nearest(List<Spot> list, Location at) {
        int best = -1;
        double bd = 8 * 8;
        for (int k = 0; k < list.size(); k++) {
            Location l = list.get(k).location();
            if (l == null || l.getWorld() != at.getWorld()) continue;
            double dd = l.distanceSquared(at);
            if (dd < bd) {
                bd = dd;
                best = k;
            }
        }
        return best;
    }

    private void toggleAir(Player p, Session s) {
        if (tick < s.nextClick) return;
        s.nextClick = tick + 5;
        s.air = !s.air;
        if (s.air) {
            s.airDist = s.at == null ? 12 : Math.max(4, Math.min(40, s.at.distance(p.getEyeLocation())));
            s.lift = 0;
        }
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, s.air ? 1.5f : 1f);
    }

    // ------------------------------------------------------------------ eventos

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        Session s = holding(p);
        if (s == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK) place(p, s);
        else if (a == Action.LEFT_CLICK_AIR || a == Action.LEFT_CLICK_BLOCK) {
            if (p.isSneaking()) removeNearest(p, s);
            else toggleAir(p, s);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        Session s = holding(e.getPlayer());
        if (s == null) return;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND) place(e.getPlayer(), s);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHitEntity(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p)) return;
        Session s = holding(p);
        if (s == null) return;
        e.setCancelled(true);
        if (p.isSneaking()) removeNearest(p, s);
        else toggleAir(p, s);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent e) {
        if (holding(e.getPlayer()) != null) e.setCancelled(true);
    }

    /** La rueda del mouse: gira (o cambia el radio); con shift sube y baja. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onScroll(PlayerItemHeldEvent e) {
        Player p = e.getPlayer();
        Session s = sessions.get(p.getUniqueId());
        if (s == null || !isTool(p.getInventory().getItem(e.getPreviousSlot()))) return;
        e.setCancelled(true);
        int delta = e.getNewSlot() - e.getPreviousSlot();
        if (delta > 4) delta -= 9;
        if (delta < -4) delta += 9;
        int dir = delta > 0 ? 1 : -1;
        if (p.isSneaking()) s.lift = Math.round((s.lift - dir * 0.5) * 2) / 2.0;
        else if (s.what == What.PUNTO) {
            s.radius = Math.max(0.5, Math.min(8, s.radius - dir * 0.5));
            for (Display d : s.marks) d.remove();
            s.marks.clear();
        } else s.yaw = (float) wrap360(s.yaw - dir * 15f);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.3f, 1.8f);
    }

    /** F: gira 90 grados. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Session s = holding(e.getPlayer());
        if (s == null) return;
        e.setCancelled(true);
        s.yaw = (float) wrap360(Math.round((s.yaw + 90f) / 90f) * 90f);
        e.getPlayer().playSound(e.getPlayer().getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
    }

    /** Q: sale de la herramienta. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) {
        if (!isTool(e.getItemDrop().getItemStack())) return;
        e.getItemDrop().remove();
        Bukkit.getScheduler().runTask(plugin, () -> stop(e.getPlayer(), true));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        stop(e.getPlayer(), false);
    }

    private static double wrap360(double a) {
        a %= 360;
        if (a < 0) a += 360;
        return a;
    }
}
