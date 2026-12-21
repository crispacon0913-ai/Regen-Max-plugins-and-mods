package com.lostworld.practice.progress;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.tier.Tier;
import com.lostworld.practice.util.Text;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Ventana holografica de un jugador, armada como una pantalla de "Personalizacion":
 * titulo con cerrar, 5 pestanas, filas en el centro, a la izquierda su perfil (nombre, bloque de hierro,
 * rango, ELO y modalidad fuerte) y a la derecha un muneco con su skin y su armadura con trim,
 * el selector de trim ◀ ▶ y sus almas. Los clics se calculan con la mirada del jugador sobre el plano del panel.
 */
public class HoloPanel {

    // posiciones en el plano del panel (x = derecha, y = arriba), en bloques
    static final double TITLE_Y = 0.80;
    static final double CLOSE_X = 1.95;
    static final double TAB_Y = 0.58;
    static final double[] TAB_X = {-1.3, -0.65, 0.0, 0.65, 1.3};
    static final double ROW_Y0 = 0.36;
    static final double ROW_STEP = 0.17;
    static final double ROW_HALF_W = 1.45;
    static final int ROWS = 6;
    static final double FOOT_Y = -0.72;
    static final double[] FOOT_X = {-0.6, 0.0, 0.6}; // anterior, pagina, siguiente
    static final double SIDE_X = 1.95;
    static final double TRIM_Y = -0.74;
    static final double TRIM_ARROW_DX = 0.6;
    static final double BOTTOM_Y = -1.12;

    private final PracticePlugin plugin;
    final Player owner;
    final PanelContent.Nav nav = new PanelContent.Nav();
    private final List<Entity> entities = new ArrayList<>();
    private TextDisplay title, closeBtn;
    private final TextDisplay[] tabs = new TextDisplay[5];
    private final TextDisplay[] rows = new TextDisplay[ROWS];
    private final TextDisplay[] foot = new TextDisplay[3];
    private TextDisplay nameText, rankText, statText;
    private TextDisplay trimPrev, trimName, trimNext, almasBox, publicBtn;
    private BlockDisplay ironBlock, ironPedestal, modelPedestal;
    private Mannequin model;
    private final ItemDisplay[] armor = new ItemDisplay[4];
    Interaction catcher;
    /** Se llama cuando aparecen o se quitan entidades despues de abrir (el muneco). */
    Runnable onEntitiesChanged;

    double yaw;              // hacia donde mira el panel
    Location center;         // centro del panel
    private float spin = 0f;
    private PanelContent.Page page;
    private int pages = 1;
    private boolean visibleToOthers;
    private boolean showModel;
    private Color bg, bgStrong;
    /** Mini panel (por defecto): solo perfil, muneco e info; la personalizacion esta en el menu principal. */
    final boolean mini;
    /** Tamano de todo el panel (retos.yml panel.escala, 1 = normal). */
    final double S;

    HoloPanel(PracticePlugin plugin, Player owner) {
        this.plugin = plugin;
        this.owner = owner;
        this.yaw = owner.getLocation().getYaw();
        this.mini = !plugin.progress().config().getString("panel.modo", "mini").equalsIgnoreCase("completo");
        this.S = Math.max(0.3, Math.min(3.0, plugin.progress().config().getDouble("panel.escala", 1.0)));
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

    private double distance() { return plugin.progress().config().getDouble("panel.distancia", 2.8); }

    Location computeCenter() {
        Location eye = owner.getEyeLocation();
        Vector f = forward(yaw).multiply(distance());
        return new Location(eye.getWorld(), eye.getX() + f.getX(), eye.getY() - 0.15, eye.getZ() + f.getZ());
    }

    private Location at(double x, double y) {
        Vector r = right(yaw).multiply(x * S);
        Location l = center.clone().add(r.getX(), y * S, r.getZ());
        l.setYaw((float) yaw + 180f);
        l.setPitch(0f);
        return l;
    }

    // ---------------- crear / borrar ----------------

    void spawn() {
        center = computeCenter();
        World w = center.getWorld();
        int alpha = Math.max(0, Math.min(255, plugin.progress().config().getInt("panel.opacidad", 90)));
        int rgb = 0x3a8fff;
        try {
            rgb = Integer.parseInt(plugin.progress().config().getString("panel.fondo", "#3a8fff").replace("#", ""), 16);
        } catch (NumberFormatException ignored) {
        }
        bg = Color.fromARGB(alpha, (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255);
        bgStrong = Color.fromARGB(Math.min(255, alpha + 80), (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255);

        title = text(w, at(0, TITLE_Y), 0.65f, bgStrong);
        closeBtn = text(w, at(CLOSE_X, TITLE_Y), 0.6f, Color.fromARGB(Math.min(255, alpha + 60), 200, 40, 60));
        for (int i = 0; i < 5; i++) tabs[i] = text(w, at(TAB_X[i], TAB_Y), 0.45f, bg);
        for (int i = 0; i < ROWS; i++) rows[i] = text(w, at(0, rowY(i)), 0.4f, bg);
        for (int i = 0; i < 3; i++) foot[i] = text(w, at(FOOT_X[i], FOOT_Y), 0.5f, bg);

        // columna izquierda: perfil
        nameText = text(w, at(-SIDE_X, 0.36), 0.5f, bgStrong);
        ironPedestal = pedestal(w, at(-SIDE_X, -0.24), 0.55f);
        ironBlock = w.spawn(at(-SIDE_X, -0.2), BlockDisplay.class, d -> {
            d.setBlock(Material.IRON_BLOCK.createBlockData());
            common(d);
            d.setTransformation(new Transformation(new Vector3f((float) (-0.2 * S), 0f, (float) (-0.2 * S)), new Quaternionf(), new Vector3f((float) (0.4 * S)), new Quaternionf()));
        });
        entities.add(ironBlock);
        rankText = text(w, at(-SIDE_X, -0.66), 0.42f, bgStrong);
        statText = text(w, at(-SIDE_X, BOTTOM_Y - 0.12), 0.34f, bg);

        // columna derecha: armadura, trim actual y almas
        modelPedestal = pedestal(w, at(SIDE_X, -0.58), 0.75f);
        trimPrev = text(w, at(SIDE_X - TRIM_ARROW_DX, TRIM_Y), 0.55f, bgStrong);
        trimName = text(w, at(SIDE_X, TRIM_Y), 0.38f, bg);
        trimNext = text(w, at(SIDE_X + TRIM_ARROW_DX, TRIM_Y), 0.55f, bgStrong);
        almasBox = text(w, at(SIDE_X, BOTTOM_Y), 0.42f, bgStrong);
        publicBtn = text(w, at(0, BOTTOM_Y + 0.05), 0.38f, bg);

        catcher = w.spawn(center.clone().add(0, -1.25 * S, 0), Interaction.class, it -> {
            it.setInteractionWidth((float) (4.8 * S));
            it.setInteractionHeight((float) (2.4 * S));
            it.setResponsive(true);
            it.setPersistent(false);
            it.setVisibleByDefault(false); // nadie mas necesita su caja de clics
        });
        owner.showEntity(plugin, catcher);
        entities.add(catcher);
        showModel = plugin.progress().setting(owner, "vista-armadura");
        if (showModel) spawnModel();
        visibleToOthers = plugin.progress().setting(owner, "panel-publico");
        applyVisibility();
        render();
    }

    /** Disco azul brillante debajo del muneco y del bloque, como un pedestal holografico. */
    private BlockDisplay pedestal(World w, Location l, float baseSize) {
        float size = (float) (baseSize * S);
        BlockDisplay d = w.spawn(l, BlockDisplay.class, b -> {
            b.setBlock(Material.LIGHT_BLUE_STAINED_GLASS.createBlockData());
            common(b);
            b.setGlowing(true);
            b.setGlowColorOverride(Color.fromRGB(0x55ccff));
            b.setTransformation(new Transformation(new Vector3f(-size / 2, 0f, -size / 2), new Quaternionf(), new Vector3f(size, (float) (0.04 * S), size), new Quaternionf()));
        });
        entities.add(d);
        return d;
    }

    /** Muneco con la skin del jugador y su armadura; si el servidor no lo soporta, piezas de armadura flotando. */
    private void spawnModel() {
        Location l = at(SIDE_X, -0.54);
        ItemStack[] pieces = armorPreview();
        try {
            model = l.getWorld().spawn(l, Mannequin.class, m -> {
                m.setPersistent(false);
                m.setGravity(false);
                m.setInvulnerable(true);
                m.setSilent(true);
                m.setCollidable(false);
                m.setImmovable(true);
                m.setDescription(null);
                m.setCustomNameVisible(false);
                PlayerProfile prof = owner.getPlayerProfile();
                m.setProfile(ResolvableProfile.resolvableProfile(prof));
                AttributeInstance sc = m.getAttribute(Attribute.SCALE);
                if (sc != null) sc.setBaseValue(plugin.progress().config().getDouble("panel.tamano-muneco", 0.55) * S);
                equip(m, pieces);
            });
            entities.add(model);
            return;
        } catch (Throwable t) {
            model = null;
        }
        for (int i = 0; i < 4; i++) {
            final ItemStack it = pieces[i];
            armor[i] = l.getWorld().spawn(at(SIDE_X, 0.42 - i * 0.26), ItemDisplay.class, d -> {
                d.setItemStack(it);
                common(d);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f((float) (0.42 * S)), new Quaternionf()));
            });
            entities.add(armor[i]);
        }
    }

    private void removeModel() {
        if (model != null) {
            entities.remove(model);
            model.remove();
            model = null;
        }
        for (int i = 0; i < 4; i++) {
            if (armor[i] == null) continue;
            entities.remove(armor[i]);
            armor[i].remove();
            armor[i] = null;
        }
    }

    private static void equip(Mannequin m, ItemStack[] pieces) {
        EntityEquipment eq = m.getEquipment();
        eq.setHelmet(pieces[0]);
        eq.setChestplate(pieces[1]);
        eq.setLeggings(pieces[2]);
        eq.setBoots(pieces[3]);
    }

    private void applyVisibility() {
        for (Entity e : entities) {
            if (e == catcher) continue;
            e.setVisibleByDefault(visibleToOthers);
            if (!visibleToOthers) owner.showEntity(plugin, e);
        }
    }

    private TextDisplay text(World w, Location l, float scale, Color bg) {
        TextDisplay t = w.spawn(l, TextDisplay.class, d -> {
            d.setBackgroundColor(bg);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setLineWidth(600);
            d.setShadowed(true);
            d.setSeeThrough(false);
            common(d);
            d.setBillboard(Display.Billboard.VERTICAL); // siempre de frente a quien lo mira
            // abre con una animacion: crece desde cero
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.01f), new Quaternionf()));
        });
        t.setMetadata("lwp_scale", new org.bukkit.metadata.FixedMetadataValue(plugin, (float) (scale * S)));
        entities.add(t);
        return t;
    }

    private void common(Display d) {
        d.setPersistent(false);
        d.setTeleportDuration(2);
        d.setInterpolationDuration(6);
        d.setBrightness(new Display.Brightness(15, 15));
        d.setViewRange(0.6f);
    }

    /** Segundo paso de la animacion de apertura (un par de ticks despues de crear). */
    void grow() {
        for (Entity e : entities) {
            if (e instanceof TextDisplay t && t.hasMetadata("lwp_scale")) {
                float s = t.getMetadata("lwp_scale").get(0).asFloat();
                t.setInterpolationDelay(0);
                t.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(s), new Quaternionf()));
            }
        }
    }

    void remove() {
        for (Entity e : entities) e.remove();
        entities.clear();
    }

    boolean owns(Entity e) {
        for (Entity x : entities) if (x.getUniqueId().equals(e.getUniqueId())) return true;
        return false;
    }

    List<UUID> ids() {
        List<UUID> out = new ArrayList<>();
        for (Entity e : entities) out.add(e.getUniqueId());
        return out;
    }

    static double rowY(int i) { return ROW_Y0 - i * ROW_STEP; }

    // ---------------- contenido ----------------

    private ItemStack[] armorPreview() { return plugin.trims().previewArmor(owner); }

    /** Vuelve a dibujar todo (al abrir, cambiar de pestana o de pagina, o al hacer clic). */
    void render() {
        // ajustes que cambian lo que se ve
        boolean wantModel = plugin.progress().setting(owner, "vista-armadura");
        boolean changed = false;
        if (wantModel != showModel) {
            showModel = wantModel;
            if (showModel) spawnModel();
            else removeModel();
            changed = true;
        }
        boolean pub = plugin.progress().setting(owner, "panel-publico");
        if (pub != visibleToOthers || changed) {
            visibleToOthers = pub;
            applyVisibility();
        }
        if (changed && onEntitiesChanged != null) onEntitiesChanged.run();

        if (mini) {
            renderMini();
            return;
        }
        page = PanelContent.build(plugin, owner, nav, this::render);
        int perPage = ROWS - (page.header() != null ? 1 : 0);
        pages = Math.max(1, (page.rows().size() + perPage - 1) / perPage);
        if (nav.page >= pages) nav.page = pages - 1;
        PlayerProgress pp = plugin.progress().get(owner.getUniqueId());
        UUID id = owner.getUniqueId();

        title.text(Text.mm("<aqua>⚙ <white><bold>PERSONALIZACIÓN</bold> <aqua>⚙"));
        closeBtn.text(Text.mm("<white><bold>✖"));
        PanelContent.Tab[] all = PanelContent.Tab.values();
        for (int i = 0; i < 5; i++) {
            boolean sel = all[i] == nav.tab;
            tabs[i].text(Text.mm(sel ? "<yellow><bold>" + all[i].label() : "<gray>" + all[i].label()));
            tabs[i].setBackgroundColor(sel ? bgStrong : bg);
        }
        for (int i = 0; i < ROWS; i++) {
            PanelContent.Row r = rowAt(i);
            boolean header = page.header() != null && i == 0;
            rows[i].text(r == null ? Text.mm("") : Text.mm((r.click() != null && !header ? "<white>▸ " : "") + r.text()));
            rows[i].setBackgroundColor(r == null ? Color.fromARGB(0, 0, 0, 0) : header ? bgStrong : bg);
        }
        boolean many = pages > 1;
        foot[0].text(Text.mm(!many ? "" : nav.page > 0 ? "<white><bold>◀" : "<dark_gray>◀"));
        foot[1].text(Text.mm(!many ? "" : "<gray>" + (nav.page + 1) + "/" + pages));
        foot[2].text(Text.mm(!many ? "" : nav.page < pages - 1 ? "<white><bold>▶" : "<dark_gray>▶"));
        for (TextDisplay f : foot) f.setBackgroundColor(many ? bg : Color.fromARGB(0, 0, 0, 0));

        Tier tier = plugin.tiers().tierOf(id);
        String[] best = PanelContent.bestMode(plugin, id);
        nameText.text(Text.mm("<white><bold>" + Text.escape(owner.getName())));
        rankText.text(Text.mm(tier.mini() + " <white><bold>" + tier.name().toUpperCase(Locale.ROOT) + "</bold>"
                + "\n<gray>ELO GLOBAL <yellow><bold>" + plugin.stats().globalElo(id) + "</bold> <gold>🏆"
                + "\n<gray>Modalidad fuerte: <white>" + (best == null ? "-" : best[0])));
        statText.text(Text.mm(String.join("\n", PanelContent.statLines(plugin, id))));

        trimPrev.text(Text.mm("<aqua><bold>◀"));
        trimNext.text(Text.mm("<aqua><bold>▶"));
        trimName.text(Text.mm("<gray>Trim actual\n" + PanelContent.trimName(plugin, id)));
        almasBox.text(Text.mm("<aqua>✦ <white><bold>" + pp.almas + " ALMAS</bold>\n<yellow>¡Compra en la tienda!\n<gray>Trims • Efectos • Flechas"));
        publicBtn.text(Text.mm("<gray>Mostrar a otros: " + PanelContent.toggleMark(visibleToOthers)));

        ItemStack[] pieces = armorPreview();
        if (model != null && model.isValid()) equip(model, pieces);
        for (int i = 0; i < 4; i++) if (armor[i] != null) armor[i].setItemStack(pieces[i]);
    }

    private static final Color CLEAR = Color.fromARGB(0, 0, 0, 0);

    /** Mini panel: titulo, perfil a la izquierda, info en el centro, muneco a la derecha y un boton al menu principal. */
    private void renderMini() {
        UUID id = owner.getUniqueId();
        PlayerProgress pp = plugin.progress().get(id);
        page = null;
        pages = 1;
        title.text(Text.mm("<aqua>✦ <white><bold>" + Text.escape(owner.getName()) + "</bold> <aqua>✦"));
        closeBtn.text(Text.mm("<white><bold>✖"));
        for (TextDisplay t : tabs) {
            t.text(Text.mm(""));
            t.setBackgroundColor(CLEAR);
        }
        List<String> info = new ArrayList<>();
        info.add("<aqua><bold>INFORMACION GENERAL");
        info.addAll(PanelContent.statLines(plugin, id));
        info.add("<aqua>✦ <white>" + pp.almas + " almas <dark_gray>· <gray>Trims <white>" + plugin.progress().unlockedCount(owner) + "/18");
        for (int i = 0; i < ROWS; i++) {
            String line = i < info.size() ? info.get(i) : "";
            rows[i].text(Text.mm(line));
            rows[i].setBackgroundColor(line.isEmpty() ? CLEAR : i == 0 ? bgStrong : bg);
        }
        foot[0].text(Text.mm(""));
        foot[2].text(Text.mm(""));
        foot[0].setBackgroundColor(CLEAR);
        foot[2].setBackgroundColor(CLEAR);
        foot[1].text(Text.mm("<white><bold>⚙ PERSONALIZACIÓN Y OPCIONES"));
        foot[1].setBackgroundColor(bgStrong);

        Tier tier = plugin.tiers().tierOf(id);
        String[] best = PanelContent.bestMode(plugin, id);
        nameText.text(Text.mm("<white><bold>" + Text.escape(owner.getName())));
        rankText.text(Text.mm(tier.mini() + " <white><bold>" + tier.name().toUpperCase(Locale.ROOT) + "</bold>"
                + "\n<gray>ELO GLOBAL <yellow><bold>" + plugin.stats().globalElo(id) + "</bold> <gold>🏆"
                + "\n<gray>Modalidad fuerte: <white>" + (best == null ? "-" : best[0])));
        statText.text(Text.mm(""));
        statText.setBackgroundColor(CLEAR);
        trimPrev.text(Text.mm(""));
        trimNext.text(Text.mm(""));
        trimPrev.setBackgroundColor(CLEAR);
        trimNext.setBackgroundColor(CLEAR);
        trimName.text(Text.mm("<gray>Trim actual\n" + PanelContent.trimName(plugin, id)));
        almasBox.text(Text.mm("<aqua>✦ <white><bold>" + pp.almas + " ALMAS</bold>\n<yellow>Tienda en el menu principal"));
        publicBtn.text(Text.mm(""));
        publicBtn.setBackgroundColor(CLEAR);
        ItemStack[] pieces = armorPreview();
        if (model != null && model.isValid()) equip(model, pieces);
        for (int i = 0; i < 4; i++) if (armor[i] != null) armor[i].setItemStack(pieces[i]);
    }

    /** Fila que se ve en la posicion i (la fija de arriba va primero). */
    PanelContent.Row rowAt(int i) {
        if (page == null) return null;
        int idx = i;
        if (page.header() != null) {
            if (i == 0) return page.header();
            idx = i - 1;
        }
        int perPage = ROWS - (page.header() != null ? 1 : 0);
        int k = nav.page * perPage + idx;
        return k < page.rows().size() ? page.rows().get(k) : null;
    }

    int pages() { return pages; }

    // ---------------- seguir al jugador ----------------

    void follow() {
        Location eye = owner.getLocation();
        double diff = wrap(eye.getYaw() - yaw);
        double max = plugin.progress().config().getDouble("panel.giro-max", 55);
        boolean follow = plugin.progress().config().getBoolean("panel.sigue-al-jugador", true);
        if (follow && Math.abs(diff) > max) yaw += diff - Math.signum(diff) * max * 0.5; // se vuelve a poner enfrente
        Location c = follow ? computeCenter() : center;
        boolean moved = center == null || c.distanceSquared(center) > 0.0004 || Math.abs(diff) > max;
        center = c;
        spin += 3f;
        if (moved) place();
        Quaternionf rot = new Quaternionf(new AxisAngle4f((float) Math.toRadians(spin), 0, 1, 0));
        for (ItemDisplay d : armor) {
            if (d == null) continue;
            Transformation t = d.getTransformation();
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(2);
            d.setTransformation(new Transformation(t.getTranslation(), rot, t.getScale(), t.getRightRotation()));
        }
        Transformation tb = ironBlock.getTransformation();
        ironBlock.setInterpolationDelay(0);
        ironBlock.setInterpolationDuration(2);
        ironBlock.setTransformation(new Transformation(tb.getTranslation(), rot, tb.getScale(), tb.getRightRotation()));
        if (model != null && model.isValid()) {
            // el muneco se balancea despacio para lucir la armadura
            float my = (float) yaw + 180f + (float) Math.sin(Math.toRadians(spin * 0.5)) * 35f;
            model.setRotation(my, 0f);
            model.setBodyYaw(my);
        }
    }

    private void place() {
        title.teleport(at(0, TITLE_Y));
        closeBtn.teleport(at(CLOSE_X, TITLE_Y));
        for (int i = 0; i < 5; i++) tabs[i].teleport(at(TAB_X[i], TAB_Y));
        for (int i = 0; i < ROWS; i++) rows[i].teleport(at(0, rowY(i)));
        for (int i = 0; i < 3; i++) foot[i].teleport(at(FOOT_X[i], FOOT_Y));
        nameText.teleport(at(-SIDE_X, 0.36));
        ironPedestal.teleport(at(-SIDE_X, -0.24));
        ironBlock.teleport(at(-SIDE_X, -0.2));
        rankText.teleport(at(-SIDE_X, -0.66));
        statText.teleport(at(-SIDE_X, BOTTOM_Y - 0.12));
        modelPedestal.teleport(at(SIDE_X, -0.58));
        trimPrev.teleport(at(SIDE_X - TRIM_ARROW_DX, TRIM_Y));
        trimName.teleport(at(SIDE_X, TRIM_Y));
        trimNext.teleport(at(SIDE_X + TRIM_ARROW_DX, TRIM_Y));
        almasBox.teleport(at(SIDE_X, BOTTOM_Y));
        publicBtn.teleport(at(0, BOTTOM_Y + 0.05));
        if (model != null && model.isValid()) {
            Location l = at(SIDE_X, -0.54);
            l.setYaw(model.getYaw());
            model.teleport(l);
        }
        for (int i = 0; i < 4; i++) if (armor[i] != null) armor[i].teleport(at(SIDE_X, 0.42 - i * 0.26));
        catcher.teleport(center.clone().add(0, -1.25 * S, 0));
    }

    static double wrap(double a) {
        a %= 360;
        if (a > 180) a -= 360;
        if (a < -180) a += 360;
        return a;
    }

    // ---------------- clics ----------------

    /** Punto del plano del panel al que mira el jugador: {x, y} en bloques, o null. */
    double[] aim() {
        Location eye = owner.getEyeLocation();
        Vector d = eye.getDirection();
        Vector f = forward(yaw);
        double denom = d.dot(f);
        if (denom <= 0.05) return null;
        Vector toC = center.toVector().subtract(eye.toVector());
        double t = toC.dot(f) / denom;
        if (t <= 0 || t > 8) return null;
        Vector hit = eye.toVector().add(d.multiply(t));
        Vector rel = hit.subtract(center.toVector());
        return new double[]{rel.dot(right(yaw)) / S, rel.getY() / S};
    }
}
