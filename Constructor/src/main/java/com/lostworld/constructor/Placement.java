package com.lostworld.constructor;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Modo colocar: un fantasma de la forma que mueves con herramientas en la barra.
 * Traer · Girar · Subir/Bajar · Empujar · Espejo · Colocar · Cancelar.
 * La barra del jugador se guarda en plugins/Constructor/barras/UUID.yml y se devuelve al salir.
 */
public final class Placement implements Listener {

    public static final class Session {
        public final Player player;
        public final Shape shape;
        public final String title;
        public World world;
        public final Frame frame;
        /** Lo que pasa al confirmar (recibe el marco final y la direccion en que mira el jugador). */
        final Consumer<Session> onConfirm;
        final List<BlockDisplay> displays = new ArrayList<>();
        int[] shown = new int[0];
        String note = "";
        long lastAction;
        public BlockFace confirmFacing = BlockFace.SOUTH;

        Session(Player player, Shape shape, String title, World world, Frame frame, Consumer<Session> onConfirm) {
            this.player = player;
            this.shape = shape;
            this.title = title;
            this.world = world;
            this.frame = frame;
            this.onConfirm = onConfirm;
        }
    }

    private static final String T_TRAER = "c-traer", T_GIRAR = "c-girar", T_SUBIR = "c-subir", T_EMPUJAR = "c-empujar",
            T_ESPEJO = "c-espejo", T_COLOCAR = "c-colocar", T_CANCELAR = "c-cancelar";

    static final String TAG = "lwc_fantasma";

    private final ConstructorPlugin plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final File barDir;
    private long tick;

    public Placement(ConstructorPlugin plugin) {
        this.plugin = plugin;
        this.barDir = new File(plugin.getDataFolder(), "barras");
        Bukkit.getScheduler().runTaskTimer(plugin, this::loop, 5L, 5L);
    }

    public Session get(Player p) {
        return sessions.get(p.getUniqueId());
    }

    // =====================================================================
    //  Empezar / terminar
    // =====================================================================

    public void start(Player p, Shape shape, String title, String note, Consumer<Session> onConfirm) {
        BlockFace f = Frame.cardinal(p.getLocation().getYaw());
        int[] at = targetOrigin(p);
        startAt(p, shape, title, note, p.getWorld(), new Frame(at[0], at[1], at[2], Frame.turnsFor(f), false), onConfirm);
    }

    /** Igual, pero el fantasma empieza en ese lugar (para mover algo que ya esta puesto). */
    public void startAt(Player p, Shape shape, String title, String note, World w, Frame frame, Consumer<Session> onConfirm) {
        Session old = sessions.get(p.getUniqueId());
        if (old != null) end(old, false);
        Session s = new Session(p, shape, title, w, frame, onConfirm);
        s.note = note == null ? "" : note;
        if (!saveBar(p)) {
            Text.error(p, "No pude guardar tu barra de items; no empiezo el modo colocar para no perder nada.");
            return;
        }
        sessions.put(p.getUniqueId(), s);
        giveTools(p);
        buildPreview(s);
        Text.ok(p, "Colocando <white>" + Text.esc(title) + "</white> <gray>(" + shape.dims() + ", " + shape.solidCount() + " bloques)");
        Text.info(p, "Herramientas en tu barra: <white>Traer</white> (clic der: donde miras · izq: a tus pies), <white>Girar</white>, "
                + "<white>Subir</white>, <white>Empujar</white> (hacia donde miras), <white>Espejo</white>, <white>Colocar</white>, <white>Cancelar</white>. "
                + "Shift = de a 5.");
        if (!s.note.isEmpty()) Text.info(p, s.note);
    }

    /** Termina la sesion. confirm = poner los bloques. */
    public void end(Session s, boolean confirm) {
        sessions.remove(s.player.getUniqueId());
        clearPreview(s);
        restoreBar(s.player);
        if (confirm) {
            s.confirmFacing = Frame.cardinal(s.player.getLocation().getYaw());
            s.onConfirm.accept(s);
        }
    }

    public void stopAll() {
        for (Session s : new ArrayList<>(sessions.values())) end(s, false);
    }

    private int[] targetOrigin(Player p) {
        Block b = p.getTargetBlockExact(120);
        if (b != null) return new int[]{b.getX(), b.getY() + 1, b.getZ()};
        Location l = p.getEyeLocation().add(p.getEyeLocation().getDirection().multiply(8));
        return new int[]{l.getBlockX(), l.getBlockY(), l.getBlockZ()};
    }

    // =====================================================================
    //  Barra de herramientas (se guarda y se devuelve)
    // =====================================================================

    private File barFile(UUID id) {
        return new File(barDir, id + ".yml");
    }

    private boolean saveBar(Player p) {
        File f = barFile(p.getUniqueId());
        if (f.exists()) restoreBar(p); // quedo una barra sin devolver (caida del servidor): primero se devuelve
        YamlConfiguration y = new YamlConfiguration();
        for (int i = 0; i < 9; i++) y.set("slot" + i, p.getInventory().getItem(i));
        y.set("seleccionado", p.getInventory().getHeldItemSlot());
        try {
            if (!barDir.exists() && !barDir.mkdirs()) return false;
            y.save(f);
            return true;
        } catch (IOException e) {
            plugin.getLogger().warning("No se pudo guardar la barra de " + p.getName() + ": " + e.getMessage());
            return false;
        }
    }

    private void restoreBar(Player p) {
        File f = barFile(p.getUniqueId());
        // quita las herramientas que queden en cualquier lado del inventario
        ItemStack[] inv = p.getInventory().getContents();
        for (int i = 0; i < inv.length; i++) {
            String id = Tools.id(inv[i]);
            if (id != null && id.startsWith("c-")) p.getInventory().setItem(i, null);
        }
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        for (int i = 0; i < 9; i++) {
            ItemStack it = y.getItemStack("slot" + i);
            ItemStack cur = p.getInventory().getItem(i);
            if (cur != null && !cur.getType().isAir()) {
                // algo nuevo quedo en ese hueco: que no se pierda nada
                if (it != null) p.getInventory().addItem(it).values().forEach(r -> p.getWorld().dropItem(p.getLocation(), r));
            } else {
                p.getInventory().setItem(i, it);
            }
        }
        p.getInventory().setHeldItemSlot(Math.max(0, Math.min(8, y.getInt("seleccionado", 0))));
        if (!f.delete()) plugin.getLogger().warning("No se pudo borrar " + f);
    }

    private void giveTools(Player p) {
        for (int i = 0; i < 9; i++) p.getInventory().setItem(i, null);
        p.getInventory().setItem(0, Tools.make(T_TRAER, Material.ENDER_EYE, "<aqua><bold>Traer",
                "Clic derecho: la forma va donde miras", "Clic izquierdo: la forma va a tus pies"));
        p.getInventory().setItem(1, Tools.make(T_GIRAR, Material.COMPASS, "<yellow><bold>Girar 90°",
                "Clic derecho: gira a la derecha", "Clic izquierdo: gira a la izquierda"));
        p.getInventory().setItem(2, Tools.make(T_SUBIR, Material.FEATHER, "<white><bold>Subir / Bajar",
                "Clic derecho: sube 1", "Clic izquierdo: baja 1", "Shift: de a 5"));
        p.getInventory().setItem(3, Tools.make(T_EMPUJAR, Material.ARROW, "<white><bold>Empujar",
                "Clic derecho: 1 bloque hacia donde miras", "Clic izquierdo: 1 bloque hacia ti", "Shift: de a 5"));
        p.getInventory().setItem(4, Tools.make(T_ESPEJO, Material.AMETHYST_SHARD, "<light_purple><bold>Espejo",
                "Clic: da vuelta la forma (izquierda <-> derecha)"));
        p.getInventory().setItem(7, Tools.make(T_COLOCAR, Material.EMERALD, "<green><bold>Colocar",
                "Clic derecho: pone los bloques de verdad", "Se puede deshacer con /forma deshacer"));
        p.getInventory().setItem(8, Tools.make(T_CANCELAR, Material.BARRIER, "<red><bold>Cancelar",
                "Clic: sale sin poner nada"));
        p.getInventory().setHeldItemSlot(0);
    }

    // =====================================================================
    //  Fantasma (BlockDisplays solo visibles para el jugador)
    // =====================================================================

    private void buildPreview(Session s) {
        clearPreview(s);
        int max = Math.max(0, plugin.getConfig().getInt("vista-previa.max-bloques", 1500));
        int[] vis = s.shape.visible();
        if (vis.length > max) {
            vis = s.shape.topView();
            s.player.sendActionBar(Text.mm("<gray>Forma grande: el fantasma muestra solo la parte de arriba"));
        }
        if (vis.length > max) {
            int stride = (int) Math.ceil(vis.length / (double) Math.max(1, max));
            int[] o = new int[(vis.length + stride - 1) / stride];
            for (int i = 0, k = 0; i < vis.length && k < o.length; i += stride) o[k++] = vis[i];
            vis = o;
        }
        s.shown = vis;
        Location at = new Location(s.world, s.frame.ox, s.frame.oy, s.frame.oz);
        int[] r = new int[3];
        Map<Integer, BlockData> cache = new HashMap<>();
        for (int i : vis) {
            s.frame.rotate(s.shape.xs[i], s.shape.ys[i], s.shape.zs[i], r);
            BlockData d = cache.computeIfAbsent(s.shape.pal[i], k -> s.frame.data(s.shape.palette[k]));
            final int rx = r[0], ry = r[1], rz = r[2];
            BlockDisplay bd = s.world.spawn(at, BlockDisplay.class, e -> {
                e.setPersistent(false);
                e.addScoreboardTag(TAG);
                e.setVisibleByDefault(false);
                e.setBlock(d);
                e.setTransformation(cellTransform(rx, ry, rz));
                e.setTeleportDuration(smooth());
                e.setInterpolationDuration(smooth());
                e.setBrightness(new Display.Brightness(15, 15));
                e.setViewRange(4f);
            });
            s.player.showEntity(plugin, bd);
            s.displays.add(bd);
        }
    }

    private int smooth() {
        return Math.max(0, Math.min(59, plugin.getConfig().getInt("vista-previa.suave-ticks", 3)));
    }

    private static Transformation cellTransform(int x, int y, int z) {
        float sc = 0.9f, off = 0.05f;
        return new Transformation(new Vector3f(x + off, y + off, z + off), new AxisAngle4f(), new Vector3f(sc, sc, sc), new AxisAngle4f());
    }

    private void clearPreview(Session s) {
        for (BlockDisplay d : s.displays) if (d.isValid()) d.remove();
        s.displays.clear();
    }

    /** El origen cambio: desliza el fantasma. */
    private void moved(Session s) {
        if (!s.world.equals(s.player.getWorld())) {
            s.world = s.player.getWorld();
            buildPreview(s);
            return;
        }
        Location at = new Location(s.world, s.frame.ox, s.frame.oy, s.frame.oz);
        for (BlockDisplay d : s.displays) if (d.isValid()) d.teleport(at);
        status(s);
    }

    /** El giro o el espejo cambio: los bloques se acomodan suave. */
    private void turned(Session s) {
        int[] r = new int[3];
        Map<Integer, BlockData> cache = new HashMap<>();
        for (int k = 0; k < s.displays.size() && k < s.shown.length; k++) {
            int i = s.shown[k];
            BlockDisplay d = s.displays.get(k);
            if (!d.isValid()) continue;
            s.frame.rotate(s.shape.xs[i], s.shape.ys[i], s.shape.zs[i], r);
            d.setBlock(cache.computeIfAbsent(s.shape.pal[i], q -> s.frame.data(s.shape.palette[q])));
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(smooth());
            d.setTransformation(cellTransform(r[0], r[1], r[2]));
        }
        status(s);
    }

    private void status(Session s) {
        String dir = switch (Frame.faceOf(s.frame.turns)) {
            case NORTH -> "norte";
            case EAST -> "este";
            case WEST -> "oeste";
            default -> "sur";
        };
        s.player.sendActionBar(Text.mm("<gold>" + Text.esc(s.title) + "</gold> <gray>· frente al " + dir
                + (s.frame.mirror ? " · <light_purple>espejo</light_purple>" : "") + " · " + s.frame.ox + " " + s.frame.oy + " " + s.frame.oz));
    }

    private void loop() {
        tick++;
        for (Session s : new ArrayList<>(sessions.values())) {
            if (!s.player.isOnline()) {
                end(s, false);
                continue;
            }
            if (!s.world.equals(s.player.getWorld())) continue;
            int[] b = s.shape.worldBounds(s.frame);
            Tools.outline(s.player, b[0], b[1], b[2], b[3], b[4], b[5], Tools.dust(0x55FF55, 1.0f), 300);
            // flecha del frente: puntos desde el ancla hacia adelante
            BlockFace f = Frame.faceOf(s.frame.turns);
            for (int i = 0; i < 6; i++) {
                s.player.spawnParticle(org.bukkit.Particle.DUST, s.frame.ox + 0.5 + f.getModX() * i * 0.7, s.frame.oy + 0.2,
                        s.frame.oz + 0.5 + f.getModZ() * i * 0.7, 1, 0, 0, 0, 0, Tools.dust(0xFF3333, 1.4f), true);
            }
            if (tick % 8 == 0) status(s);
        }
    }

    // =====================================================================
    //  Comandos equivalentes (/forma girar, subir, mover...)
    // =====================================================================

    public boolean command(Player p, String sub, String[] args) {
        Session s = get(p);
        if (s == null) return false;
        int n = 1;
        if (args.length > 1) {
            try {
                n = Integer.parseInt(args[1]);
            } catch (NumberFormatException ignored) {
            }
        }
        switch (sub) {
            case "girar" -> {
                boolean left = args.length > 1 && args[1].toLowerCase().startsWith("i");
                s.frame.turns = Math.floorMod(s.frame.turns + (left ? -1 : 1), 4);
                turned(s);
            }
            case "subir" -> {
                s.frame.oy += n;
                moved(s);
            }
            case "bajar" -> {
                s.frame.oy -= n;
                moved(s);
            }
            case "mover" -> {
                if (args.length < 4) {
                    Text.error(p, "/forma mover X Y Z");
                    return true;
                }
                try {
                    s.frame.ox += Integer.parseInt(args[1]);
                    s.frame.oy += Integer.parseInt(args[2]);
                    s.frame.oz += Integer.parseInt(args[3]);
                } catch (NumberFormatException e) {
                    Text.error(p, "Numeros enteros: /forma mover X Y Z");
                    return true;
                }
                moved(s);
            }
            case "aqui" -> {
                s.frame.ox = p.getLocation().getBlockX();
                s.frame.oy = p.getLocation().getBlockY();
                s.frame.oz = p.getLocation().getBlockZ();
                moved(s);
            }
            case "espejo" -> {
                s.frame.mirror = !s.frame.mirror;
                turned(s);
            }
            case "colocar", "confirmar" -> end(s, true);
            case "cancelar" -> {
                end(s, false);
                Text.info(p, "Cancelado.");
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    // =====================================================================
    //  Eventos
    // =====================================================================

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        String id = Tools.id(e.getItem());
        if (id == null || !id.startsWith("c-")) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        Session s = get(p);
        if (s == null) {
            p.getInventory().setItemInMainHand(null);
            return;
        }
        long now = p.getWorld().getFullTime();
        if (now - s.lastAction < 3 && now >= s.lastAction) return;
        s.lastAction = now;
        boolean right = e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK;
        int step = p.isSneaking() ? 5 : 1;
        switch (id) {
            case T_TRAER -> {
                int[] at = right ? targetOrigin(p) : new int[]{p.getLocation().getBlockX(), p.getLocation().getBlockY(), p.getLocation().getBlockZ()};
                s.frame.ox = at[0];
                s.frame.oy = at[1];
                s.frame.oz = at[2];
                moved(s);
            }
            case T_GIRAR -> {
                s.frame.turns = Math.floorMod(s.frame.turns + (right ? 1 : -1), 4);
                turned(s);
            }
            case T_SUBIR -> {
                s.frame.oy += right ? step : -step;
                moved(s);
            }
            case T_EMPUJAR -> {
                BlockFace f = Frame.look(p.getLocation().getYaw(), p.getLocation().getPitch());
                int k = right ? step : -step;
                s.frame.ox += f.getModX() * k;
                s.frame.oy += f.getModY() * k;
                s.frame.oz += f.getModZ() * k;
                moved(s);
            }
            case T_ESPEJO -> {
                s.frame.mirror = !s.frame.mirror;
                turned(s);
            }
            case T_COLOCAR -> {
                if (right) end(s, true);
                else Text.info(p, "Clic <white>derecho</white> con la esmeralda para colocar.");
            }
            case T_CANCELAR -> {
                end(s, false);
                Text.info(p, "Cancelado, no se puso nada.");
            }
            default -> { }
        }
    }

    /** Plugins de proteccion pueden cancelar entidades; el fantasma es solo visual y solo para quien coloca. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawn(org.bukkit.event.entity.EntitySpawnEvent e) {
        if (e.isCancelled() && e.getEntity().getScoreboardTags().contains(TAG)) e.setCancelled(false);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        String id = Tools.id(e.getItemInHand());
        if (id != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        String id = Tools.id(e.getItemDrop().getItemStack());
        if (id != null && id.startsWith("c-")) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (sessions.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !sessions.containsKey(p.getUniqueId())) return;
        String a = Tools.id(e.getCurrentItem()), b = Tools.id(e.getCursor());
        if ((a != null && a.startsWith("c-")) || (b != null && b.startsWith("c-")) || e.getClick().isKeyboardClick()) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        e.getDrops().removeIf(it -> {
            String id = Tools.id(it);
            return id != null && id.startsWith("c-");
        });
        Session s = get(e.getEntity());
        if (s != null) {
            sessions.remove(s.player.getUniqueId());
            clearPreview(s);
            // la barra se devuelve al reaparecer (al entrar o al siguiente tick vivo)
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (s.player.isOnline()) restoreBar(s.player);
            }, 2L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Session s = get(e.getPlayer());
        if (s != null) end(s, false);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        // si el servidor se cayo en medio de una sesion, devuelve la barra
        if (barFile(e.getPlayer().getUniqueId()).exists()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (e.getPlayer().isOnline() && get(e.getPlayer()) == null) restoreBar(e.getPlayer());
            }, 10L);
        }
    }
}
