package com.lostworld.practice.forge;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.gui.Menu;
import com.lostworld.practice.progress.PanelManager;
import com.lostworld.practice.progress.ProgressManager;
import com.lostworld.practice.trim.TrimManager;
import com.lostworld.practice.util.Items;
import com.lostworld.practice.util.Text;
import net.kyori.adventure.title.Title;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Una forja con yunque. La usa un jugador a la vez: alrededor del yunque le sale (solo a el) una vista previa
 * estatica de la pieza con el color del tinte de fondo, y botones que se usan mirando y haciendo clic.
 * FORJAR gasta 1 trim + 1 tinte y hace la animacion de los objetos girando y fundiendose en la pieza.
 */
public class ForgeStation {

    final PracticePlugin plugin;
    final ForgeManager fm;
    final String id;
    final Location anvil;     // bloque del yunque; yaw = hacia donde mira el jugador parado frente a la forja
    final double yaw;

    Player user;
    private int slot = 0;
    private String pattern, dye;
    private long lastAction;
    private int ticks;
    private final List<Entity> entities = new ArrayList<>();
    final Set<UUID> ids = new HashSet<>();
    private final List<Cell> cells = new ArrayList<>();
    private Cell hover;
    private ItemDisplay preview;
    private TextDisplay previewBack, previewName, costText;
    // animacion
    private int anim = -1;
    private int ambientTick;
    private final List<ItemDisplay> orbit = new ArrayList<>();
    private ItemDisplay result;
    private String forgedKey;
    private long lastClick;

    private static final class Cell {
        final String action;
        final double x, y, w, h;
        BlockDisplay glass;
        TextDisplay text;
        Material normal;
        Color glow;

        Cell(String action, double x, double y, double w, double h) {
            this.action = action; this.x = x; this.y = y; this.w = w; this.h = h;
        }

        boolean hit(double px, double py) { return Math.abs(px - x) <= w / 2 && Math.abs(py - y) <= h / 2; }
    }

    ForgeStation(PracticePlugin plugin, ForgeManager fm, String id, Location anvil) {
        this.plugin = plugin;
        this.fm = fm;
        this.id = id;
        this.anvil = anvil.clone();
        this.yaw = anvil.getYaw();
    }

    // ---------------- geometria ----------------

    static Vector forward(double yaw) {
        double r = Math.toRadians(yaw);
        return new Vector(-Math.sin(r), 0, Math.cos(r));
    }

    static Vector right(double yaw) {
        double r = Math.toRadians(yaw);
        return new Vector(-Math.cos(r), 0, -Math.sin(r));
    }

    private ConfigurationSection cfg() {
        ConfigurationSection c = plugin.progress().section("forja");
        return c != null ? c : plugin.progress().config().createSection("forja");
    }

    private double S() { return fm.scale(); }

    /** Centro de arriba del yunque. */
    Location top() { return new Location(anvil.getWorld(), anvil.getBlockX() + 0.5, anvil.getBlockY() + 1.0, anvil.getBlockZ() + 0.5); }

    /** Donde se para el jugador (para /forja si no hay spawn). */
    Location standPoint() {
        Vector f = forward(yaw).multiply(cfg().getDouble("distancia-jugador", 2.6));
        Location l = top().subtract(f);
        l.setY(anvil.getBlockY());
        l.setYaw((float) yaw);
        return l;
    }

    /** Punto del plano de la forja (x derecha, y arriba desde el yunque), un poco delante del yunque. */
    Location at(double x, double y, double depth) {
        double S = S();
        Vector f = forward(yaw).multiply(-cfg().getDouble("adelante", 0.55) + depth);
        Vector r = right(yaw).multiply(x * S);
        Location t = top();
        Location l = new Location(t.getWorld(), t.getX() + f.getX() + r.getX(), t.getY() + cfg().getDouble("altura", 0.0) + y * S, t.getZ() + f.getZ() + r.getZ());
        l.setYaw((float) yaw + 180f);
        l.setPitch(0f);
        return l;
    }

    // ---------------- abrir / cerrar ----------------

    public boolean busy() { return user != null; }

    public void open(Player p) {
        if (user != null && !user.equals(p)) {
            Text.error(p, "Esta forja la esta usando <white>" + user.getName() + "</white>. Busca otra libre.");
            p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.3f, 0.6f);
            return;
        }
        if (user != null) return;
        ForgeStation other = fm.sessionOf(p.getUniqueId());
        if (other != null) other.end(false);
        user = p;
        lastAction = System.currentTimeMillis();
        lastClick = lastAction + 400;   // el clic que abrio la forja no aprieta un boton
        List<String> pats = fm.ownedPatterns(p.getUniqueId());
        List<String> dyes = fm.ownedDyes(p.getUniqueId());
        pattern = pats.isEmpty() ? null : pats.get(0);
        dye = dyes.isEmpty() ? null : dyes.get(0);
        slot = 0;
        p.playSound(anvil, Sound.BLOCK_ANVIL_PLACE, 0.5f, 1.4f);
        if (PanelManager.isBedrock(p)) {
            openChest(p);
            return;
        }
        build();
        if (pats.isEmpty() || dyes.isEmpty()) {
            Text.info(p, "No tienes " + (pats.isEmpty() ? "trims" : "tintes") + ". Compralos en el menu principal > <white>Vestidor > Tienda de trims</white>.");
        }
    }

    public void end(boolean sound) {
        clearUi();
        for (ItemDisplay d : orbit) d.remove();
        orbit.clear();
        if (result != null) result.remove();
        result = null;
        anim = -1;
        if (sound && user != null && user.isOnline()) user.playSound(user.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.5f, 1.6f);
        user = null;
    }

    private void clearUi() {
        for (Entity e : entities) e.remove();
        entities.clear();
        ids.clear();
        cells.clear();
        hover = null;
        preview = null;
        previewBack = null;
        previewName = null;
        costText = null;
    }

    // ---------------- construccion de la interfaz ----------------

    private <T extends Entity> T own(T e) {
        e.setVisibleByDefault(false);
        user.showEntity(plugin, e);
        entities.add(e);
        ids.add(e.getUniqueId());
        return e;
    }

    private TextDisplay text(String mm, double x, double y, float scale, int width) {
        float s = (float) (scale * S());
        return own(anvil.getWorld().spawn(at(x, y, 0), TextDisplay.class, d -> {
            d.text(Text.mm(mm));
            d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setLineWidth(width);
            d.setShadowed(true);
            d.setPersistent(false);
            d.setBillboard(Display.Billboard.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(new Transformation(new Vector3f(0, 0, 0.03f), new Quaternionf(), new Vector3f(s), new Quaternionf()));
        }));
    }

    private BlockDisplay panel(double x, double y, double w, double h, Material block, Color glow, float back) {
        float sw = (float) (w * S()), sh = (float) (h * S()), t = 0.03f;
        BlockData data = block.createBlockData();
        return own(anvil.getWorld().spawn(at(x, y, 0), BlockDisplay.class, d -> {
            d.setBlock(data);
            d.setPersistent(false);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(new Transformation(new Vector3f(-sw / 2, -sh / 2, -t - 0.01f - back), new Quaternionf(), new Vector3f(sw, sh, t), new Quaternionf()));
            if (glow != null) {
                d.setGlowing(true);
                d.setGlowColorOverride(glow);
            }
        }));
    }

    private Cell cell(String action, String label, double x, double y, double w, double h, float ts, Material block, Color glow) {
        Cell c = new Cell(action, x, y, w, h);
        c.normal = block;
        c.glow = glow;
        c.glass = panel(x, y, w, h, block, glow, 0f);
        c.text = text(label, x, y - 0.11 * ts, ts, (int) Math.max(60, w / (0.025 * ts)));
        cells.add(c);
        return c;
    }

    private static final Color BORDER = Color.fromRGB(0xffb347), BORDER_ON = Color.WHITE;

    void build() {
        if (user == null) return;
        clearUi();
        UUID uid = user.getUniqueId();
        // titulo y fondo de la vista previa (text display con el color del tinte)
        text("<gold><bold>⚒ FORJA</bold> <gray>" + id, 0, 1.42, 0.5f, 300);
        int argb = (0xC8 << 24) | ForgeManager.dyeColor(dye);
        double bw = 1.15, bh = 1.15, by = 0.72;
        previewBack = own(anvil.getWorld().spawn(at(0, by - bh / 2, 0.06), TextDisplay.class, d -> {
            d.text(Text.mm(" "));
            d.setBackgroundColor(Color.fromARGB(argb));
            d.setBillboard(Display.Billboard.FIXED);
            d.setPersistent(false);
            d.setBrightness(new Display.Brightness(15, 15));
            // un espacio mide ~0.15 x 0.3 bloques con su fondo: se estira hasta bw x bh
            float sx = (float) (bw * S() / 0.15), sy = (float) (bh * S() / 0.3);
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(sx, sy, 1f), new Quaternionf()));
        }));
        preview = own(anvil.getWorld().spawn(at(0, by, -0.02), ItemDisplay.class, d -> {
            d.setItemStack(previewItem(slot, pattern, dye));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setBillboard(Display.Billboard.FIXED);
            d.setPersistent(false);
            d.setBrightness(new Display.Brightness(15, 15));
            float s = (float) (0.85 * S());
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(s), new Quaternionf()));
        }));
        previewName = text(pattern == null || dye == null ? "<gray>Elige patron y tinte"
                : fm.pieceName(pattern + ":" + dye), 0, 0.02, 0.38f, 300);

        // izquierda: la pieza
        text("<white><bold>PIEZA", -1.4, 1.2, 0.42f, 200);
        for (int i = 0; i < 4; i++) {
            boolean on = i == slot;
            String worn = fm.wearing(uid, i);
            String lbl = (on ? "<yellow><bold>▸ " : "<white>") + ForgeManager.SLOT_NAMES[i] + (worn != null ? " <green>✔" : "");
            cell("pieza:" + i, lbl, -1.4, 0.95 - i * 0.29, 0.95, 0.24, 0.36f,
                    on ? Material.ORANGE_STAINED_GLASS : Material.BLACK_STAINED_GLASS, on ? BORDER_ON : BORDER);
        }

        // derecha: patron y tinte con ◀ ▶
        text("<white><bold>PATRÓN", 1.4, 1.2, 0.42f, 200);
        String pl = pattern == null ? "<gray>Sin trims" : fm.rarity(pattern).color() + ProgressManager.cap(pattern) + " <gray>x" + fm.trims(uid, pattern);
        cell("patron:-1", "<white><bold>◀", 0.92, 0.95, 0.22, 0.24, 0.4f, Material.BLACK_STAINED_GLASS, BORDER);
        panel(1.4, 0.95, 0.68, 0.24, Material.GRAY_STAINED_GLASS, null, 0f);
        text(pl, 1.4, 0.95 - 0.11 * 0.34, 0.34f, 200);
        cell("patron:1", "<white><bold>▶", 1.88, 0.95, 0.22, 0.24, 0.4f, Material.BLACK_STAINED_GLASS, BORDER);

        text("<white><bold>TINTE", 1.4, 0.62, 0.42f, 200);
        String dl = dye == null ? "<gray>Sin tintes" : "<white>" + ForgeManager.matName(dye) + " <gray>x" + fm.dyes(uid, dye);
        cell("tinte:-1", "<white><bold>◀", 0.92, 0.37, 0.22, 0.24, 0.4f, Material.BLACK_STAINED_GLASS, BORDER);
        panel(1.4, 0.37, 0.68, 0.24, Material.GRAY_STAINED_GLASS, null, 0f);
        text(dl, 1.4, 0.37 - 0.11 * 0.34, 0.34f, 200);
        cell("tinte:1", "<white><bold>▶", 1.88, 0.37, 0.22, 0.24, 0.4f, Material.BLACK_STAINED_GLASS, BORDER);

        // abajo: forjar y salir
        boolean can = pattern != null && dye != null && fm.trims(uid, pattern) > 0 && fm.dyes(uid, dye) > 0;
        cell("forjar", can ? "<white><bold>⚒ FORJAR" : "<gray>⚒ FORJAR", 0, -0.28, 1.0, 0.3, 0.5f,
                can ? Material.LIME_STAINED_GLASS : Material.GRAY_STAINED_GLASS, can ? Color.fromRGB(0x5dff7a) : null);
        costText = text(can ? "<gray>Gasta 1 trim y 1 tinte" : "<gray>Compra trims y tintes en el <white>Vestidor", 0, -0.56, 0.3f, 300);
        cell("salir", "<red>✖ Salir", 1.4, -0.28, 0.6, 0.26, 0.36f, Material.BLACK_STAINED_GLASS, Color.fromRGB(0xff5555));

        // atrapa los clics derechos (con la mano vacia no hay evento si no le das a algo)
        // tres cajas a lo largo de la pantalla (una sola tan ancha se meteria hasta donde esta parado el jugador)
        for (double cx : new double[]{-1.4, 0, 1.4}) {
            Location base = at(cx, -0.75, 0.15);
            own(anvil.getWorld().spawn(base, Interaction.class, it -> {
                it.setInteractionWidth((float) (1.35 * S()));
                it.setInteractionHeight((float) (2.4 * S()));
                it.setResponsive(true);
                it.setPersistent(false);
            }));
        }
    }

    static ItemStack previewItem(int slot, String pattern, String dye) {
        ItemStack it = new ItemStack(TrimManager.PREVIEW[slot]);
        ArmorTrim t = ForgeManager.trim(pattern, dye);
        if (t != null && it.getItemMeta() instanceof ArmorMeta am) {
            am.setTrim(t);
            it.setItemMeta(am);
        }
        return it;
    }

    // ---------------- mirar y hacer clic ----------------

    private Cell aimed() {
        if (user == null) return null;
        Location e = user.getEyeLocation();
        Vector d = e.getDirection();
        Vector f = forward(yaw);
        double denom = d.dot(f);
        if (denom <= 0.05) return null;
        Location c = at(0, 0, 0);
        double t = c.toVector().subtract(e.toVector()).dot(f) / denom;
        if (t <= 0) return null;
        Vector rel = e.toVector().add(d.multiply(t)).subtract(c.toVector());
        double x = rel.dot(right(yaw)) / S(), y = (rel.getY()) / S();
        for (Cell cell : cells) if (cell.hit(x, y)) return cell;
        return null;
    }

    private void setHover(Cell h) {
        if (h == hover) return;
        if (hover != null && hover.glass.isValid()) {
            hover.glass.setBlock(hover.normal.createBlockData());
            if (hover.glow != null) hover.glass.setGlowColorOverride(hover.glow);
        }
        if (h != null && h.glass.isValid()) {
            h.glass.setBlock(Material.WHITE_STAINED_GLASS.createBlockData());
            h.glass.setGlowing(true);
            h.glass.setGlowColorOverride(Color.WHITE);
            user.playSound(user.getLocation(), Sound.UI_BUTTON_CLICK, 0.2f, 2f);
        }
        hover = h;
    }

    void click() {
        if (user == null || anim >= 0) return;
        long now = System.currentTimeMillis();
        if (now - lastClick < 220) return;
        lastClick = now;
        Cell c = aimed();
        if (c == null) return;
        lastAction = now;
        user.playSound(user.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
        act(c.action);
    }

    private void act(String a) {
        UUID uid = user.getUniqueId();
        if (a.startsWith("pieza:")) {
            slot = Integer.parseInt(a.substring(6));
            build();
        } else if (a.startsWith("patron:")) {
            pattern = cycle(fm.ownedPatterns(uid), pattern, a.endsWith("-1") ? -1 : 1);
            build();
        } else if (a.startsWith("tinte:")) {
            dye = cycle(fm.ownedDyes(uid), dye, a.endsWith("-1") ? -1 : 1);
            build();
        } else if (a.equals("forjar")) {
            startForge();
        } else if (a.equals("salir")) {
            end(true);
        }
    }

    private static String cycle(List<String> opts, String cur, int dir) {
        if (opts.isEmpty()) return null;
        int i = opts.indexOf(cur);
        if (i < 0) return opts.get(0);
        return opts.get(Math.floorMod(i + dir, opts.size()));
    }

    // ---------------- animacion ----------------

    private void startForge() {
        Player p = user;
        if (pattern == null || dye == null) {
            Text.error(p, "Necesitas un trim y un tinte. Compralos en el menu principal > <white>Vestidor > Tienda de trims</white>.");
            return;
        }
        int s = slot;
        String pat = pattern, mat = dye;
        if (!fm.forge(p, s, pat, mat)) return;
        forgedKey = pat + ":" + mat;
        if (preview != null && preview.isValid()) preview.setItemStack(new ItemStack(Material.AIR));
        // el recuadro del color del tinte tapaba la animacion: se quita mientras se forja (build() lo vuelve a poner)
        if (previewBack != null) {
            previewBack.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            previewBack.text(Text.mm(""));
        }
        if (previewName != null) previewName.text(Text.mm("<gold>Forjando..."));
        Location c = top().add(0, 0.35, 0);
        World w = c.getWorld();
        ItemStack[] parts = {new ItemStack(plugin.trims().patternIcon(pat)), new ItemStack(plugin.trims().materialIcon(mat)), new ItemStack(TrimManager.PREVIEW[s])};
        orbit.clear();
        for (ItemStack it : parts) {
            orbit.add(w.spawn(c, ItemDisplay.class, d -> {
                d.setItemStack(it);
                d.setPersistent(false);
                d.setBillboard(Display.Billboard.FIXED);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setTeleportDuration(2);
                d.setInterpolationDuration(2);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.55f), new Quaternionf()));
            }));
        }
        anim = 0;
        w.playSound(c, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 0.8f);
    }

    private void tickAnim() {
        Location c = top().add(0, 0.35, 0);
        World w = c.getWorld();
        int t = anim++;
        final int merge = 44, end = 92;
        if (t < merge) {
            double k = t / (double) merge;
            double radius = 0.95 * Math.pow(1 - k, 0.8);
            double spin = t * (6 + t * 0.55);                // cada vez mas rapido
            for (int i = 0; i < orbit.size(); i++) {
                ItemDisplay d = orbit.get(i);
                if (!d.isValid()) continue;
                double ang = Math.toRadians(spin + i * 120);
                Location l = c.clone().add(Math.cos(ang) * radius, 0.15 + Math.sin(k * Math.PI) * 0.55, Math.sin(ang) * radius);
                l.setYaw((float) (spin * 2 % 360));
                d.teleport(l);
                if (t % 2 == 0) w.spawnParticle(Particle.ENCHANT, l, 4, 0.05, 0.05, 0.05, 0.6);
                if (t % 3 == 0) w.spawnParticle(Particle.ELECTRIC_SPARK, l, 1, 0.02, 0.02, 0.02, 0.0);
            }
            if (t % 7 == 0) w.playSound(c, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 0.6f + (float) k * 1.3f);
            if (t == merge - 12) w.playSound(c, Sound.BLOCK_BEACON_POWER_SELECT, 0.6f, 1.8f);
            return;
        }
        if (t == merge) {
            for (ItemDisplay d : orbit) d.remove();
            orbit.clear();
            Location mid = c.clone().add(0, 0.55, 0);
            w.spawnParticle(Particle.FIREWORK, mid, 40, 0.1, 0.1, 0.1, 0.18);
            w.spawnParticle(Particle.ELECTRIC_SPARK, mid, 30, 0.2, 0.2, 0.2, 0.3);
            w.spawnParticle(Particle.LAVA, mid, 8, 0.2, 0.1, 0.2, 0.0);
            w.spawnParticle(Particle.END_ROD, mid, 20, 0.05, 0.05, 0.05, 0.12);
            w.playSound(c, Sound.BLOCK_ANVIL_USE, 1f, 1.0f);
            w.playSound(c, Sound.BLOCK_SMITHING_TABLE_USE, 1f, 1.0f);
            w.playSound(c, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.7f, 1.2f);
            ItemStack out = previewItem(slot, forgedKey.split(":")[0], forgedKey.split(":")[1]);
            result = w.spawn(mid, ItemDisplay.class, d -> {
                d.setItemStack(out);
                d.setPersistent(false);
                d.setBillboard(Display.Billboard.FIXED);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setGlowing(true);
                d.setGlowColorOverride(Color.fromRGB(ForgeManager.dyeColor(forgedKey.split(":")[1])));
                d.setTeleportDuration(2);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.01f), new Quaternionf()));
            });
            return;
        }
        if (t == merge + 2 && result != null && result.isValid()) {
            result.setInterpolationDelay(0);
            result.setInterpolationDuration(10);
            result.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(1.0f), new Quaternionf()));
        }
        if (t < end) {
            if (result != null && result.isValid()) {
                double k = (t - merge) / (double) (end - merge);
                Location l = c.clone().add(0, 0.55 + k * 0.4, 0);
                l.setYaw((float) ((t - merge) * 14 % 360));
                result.teleport(l);
                if (t % 4 == 0) w.spawnParticle(Particle.WAX_ON, l, 2, 0.25, 0.25, 0.25, 0.0);
            }
            return;
        }
        // fin
        if (result != null) result.remove();
        result = null;
        anim = -1;
        Player p = user;
        if (p == null || !p.isOnline()) return;
        p.showTitle(Title.title(Text.mm("<gold><bold>¡Pieza forjada!"), Text.mm(ForgeManager.SLOT_NAMES[slot] + " " + fm.pieceName(forgedKey)),
                Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(2000), Duration.ofMillis(400))));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.3f);
        Text.ok(p, ForgeManager.SLOT_NAMES[slot] + " forjado y puesto: " + fm.pieceName(forgedKey) + "<green>. Cambia tus piezas en el <white>Vestidor</white>.");
        // si se le acabo el trim o el tinte, pasa al siguiente que tenga
        UUID uid = p.getUniqueId();
        if (pattern != null && fm.trims(uid, pattern) <= 0) pattern = cycle(fm.ownedPatterns(uid), null, 1);
        if (dye != null && fm.dyes(uid, dye) <= 0) dye = cycle(fm.ownedDyes(uid), null, 1);
        build();
    }

    // ---------------- tick ----------------

    /** Lava, llamitas y humo alrededor del yunque (forja.particulas.yunques). */
    void ambient() {
        if (!plugin.progress().config().getBoolean("forja.particulas.yunques")) return;
        if ((++ambientTick & 3) != 0) return;
        World w = anvil.getWorld();
        Location c = top();
        boolean near = false;
        for (Player p : w.getPlayers()) if (p.getLocation().distanceSquared(c) < 576) { near = true; break; }
        if (!near) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        boolean working = anim >= 0;
        w.spawnParticle(Particle.LAVA, c.clone().add(r.nextDouble(-0.4, 0.4), 0.05, r.nextDouble(-0.4, 0.4)), working ? 3 : 1, 0.05, 0, 0.05, 0);
        double a = r.nextDouble(Math.PI * 2), rad = 0.75 + r.nextDouble(0.3);
        Location ring = c.clone().add(Math.cos(a) * rad, -0.95, Math.sin(a) * rad);
        w.spawnParticle(Particle.SMALL_FLAME, ring, 1, 0.03, 0.02, 0.03, 0.01);
        if ((ambientTick & 15) == 0) w.spawnParticle(Particle.LARGE_SMOKE, c.clone().add(0, 0.2, 0), 1, 0.15, 0.05, 0.15, 0.01);
        if ((ambientTick & 31) == 0) w.spawnParticle(Particle.FLAME, ring, 3, 0.1, 0.1, 0.1, 0.01);
        if (working) w.spawnParticle(Particle.FLAME, c.clone().add(0, 0.3, 0), 2, 0.4, 0.2, 0.4, 0.01);
    }

    void tick() {
        ambient();
        if (user == null) {
            if (anim >= 0) anim = -1;
            return;
        }
        ticks++;
        Player p = user;
        if (!p.isOnline() || p.getWorld() != anvil.getWorld() || p.getLocation().distanceSquared(top()) > 49
                || plugin.matches().isInMatch(p.getUniqueId()) || plugin.ffa().isIn(p.getUniqueId())) {
            end(false);
            return;
        }
        if (anim >= 0) {
            tickAnim();
            return;
        }
        long idle = System.currentTimeMillis() - lastAction;
        if (idle > cfg().getLong("inactividad-segundos", 90) * 1000L) {
            Text.info(p, "Dejaste la forja libre por inactividad.");
            end(true);
            return;
        }
        if (!PanelManager.isBedrock(p) && ticks % 2 == 0) setHover(aimed());
    }

    // ---------------- Bedrock: menu de cofre ----------------

    private void openChest(Player p) {
        UUID uid = p.getUniqueId();
        Menu menu = new Menu(Text.mm("<gold>⚒ Forja <dark_gray>· <gray>" + id), 6);
        for (int i = 0; i < 4; i++) {
            int s = i;
            boolean on = i == slot;
            menu.set(10 + i * 2, Items.make(TrimManager.PREVIEW[i], (on ? "<yellow><bold>▸ " : "<white>") + ForgeManager.SLOT_NAMES[i],
                    List.of("<gray>Puesta: " + fm.pieceName(fm.wearing(uid, i)), "<yellow>Clic para elegir"), null), pl -> {
                slot = s;
                lastAction = System.currentTimeMillis();
                openChest(pl);
            });
        }
        ItemStack prev = previewItem(slot, pattern, dye);
        menu.set(4, Items.make(prev.getType(), "<gold>Vista previa", List.of(pattern == null || dye == null ? "<gray>Elige patron y tinte" : fm.pieceName(pattern + ":" + dye)), null), null);
        if (prev.getItemMeta() instanceof ArmorMeta am) {
            ItemStack shown = menu.getInventory().getItem(4);
            if (shown != null && shown.getItemMeta() instanceof ArmorMeta sm) {
                sm.setTrim(am.getTrim());
                shown.setItemMeta(sm);
            }
        }
        int k = 27;
        for (String pat : fm.ownedPatterns(uid)) {
            if (k > 35) break;
            boolean on = pat.equals(pattern);
            ItemStack it = Items.make(plugin.trims().patternIcon(pat), (on ? "<yellow><bold>▸ " : "") + fm.rarity(pat).color() + ProgressManager.cap(pat),
                    List.of("<gray>Tienes: <white>" + fm.trims(uid, pat), "<yellow>Clic para elegir"), null);
            it.setAmount(Math.max(1, Math.min(64, fm.trims(uid, pat))));
            menu.set(k++, it, pl -> {
                pattern = pat;
                openChest(pl);
            });
        }
        k = 36;
        for (String m : fm.ownedDyes(uid)) {
            if (k > 44) break;
            boolean on = m.equals(dye);
            ItemStack it = Items.make(plugin.trims().materialIcon(m), (on ? "<yellow><bold>▸ " : "<white>") + ForgeManager.matName(m),
                    List.of("<gray>Tienes: <white>" + fm.dyes(uid, m), "<yellow>Clic para elegir"), null);
            it.setAmount(Math.max(1, Math.min(64, fm.dyes(uid, m))));
            menu.set(k++, it, pl -> {
                dye = m;
                openChest(pl);
            });
        }
        menu.set(49, Items.make(Material.ANVIL, "<green><bold>⚒ FORJAR", List.of("<gray>Gasta 1 trim y 1 tinte"), null), pl -> {
            if (pattern == null || dye == null) {
                Text.error(pl, "Necesitas un trim y un tinte (Mi panel > Armadura).");
                return;
            }
            if (fm.forge(pl, slot, pattern, dye)) {
                pl.playSound(pl.getLocation(), Sound.BLOCK_ANVIL_USE, 1f, 1f);
                Text.ok(pl, ForgeManager.SLOT_NAMES[slot] + " forjado: " + fm.pieceName(pattern + ":" + dye));
                if (fm.trims(uid, pattern) <= 0) pattern = cycle(fm.ownedPatterns(uid), null, 1);
                if (dye != null && fm.dyes(uid, dye) <= 0) dye = cycle(fm.ownedDyes(uid), null, 1);
            }
            openChest(pl);
        });
        menu.set(53, Items.make(Material.BARRIER, "<red>Salir", List.of(), null), pl -> {
            pl.closeInventory();
            end(false);
        });
        menu.fill(Items.make(Material.GRAY_STAINED_GLASS_PANE, " ", List.of(), null));
        menu.open(p);
    }
}
