package com.lostworld.practice.progress;

import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.tier.Tier;
import com.lostworld.practice.util.SafeFiles;
import com.lostworld.practice.util.Text;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Menu principal: al entrar, cada jugador aparece en un lugar aparte (/bienvenida aqui) frente a una pantalla
 * holografica plana y fija, solo suya. No camina, pero mira: la tarjeta que mira se ilumina y abajo sale su
 * descripcion. Clic = elegir. JUGAR lo manda al spawn normal de la arena PvP. Se configura en retos.yml -> bienvenida.
 */
public class WelcomeScreen implements Listener, CommandExecutor {

    // tarjetas en el plano de la pantalla (x = derecha, y = arriba, en bloques, centro de cada tarjeta)
    private static final double TITLE_Y = 1.45, SUB_Y = 1.12;
    private static final double CARD_Y = 0.15, CARD_H = 1.25;
    private static final double SIDE_X = 1.85, SIDE_W = 1.45, PLAY_W = 1.75;
    private static final double TRIM_Y = -0.74, TRIM_DX = 0.72;
    // pantalla de una seccion: filas a la izquierda del muneco
    private static final double LIST_X = -0.5, LIST_W = 3.1, LIST_Y0 = 0.6, LIST_H = 0.4, LIST_STEP = 0.45;
    private static final int LIST_ROWS = 4;
    private static final double NAV_Y = -1.22;
    private static final double SMALL_Y = -1.22, SMALL_H = 0.34, SMALL_W = 1.05, SMALL_STEP = 1.2;
    private static final double INFO_Y = -1.72;

    private final PracticePlugin plugin;
    private final File spotFile;
    private Location spot;                              // donde aparece el jugador mirando la pantalla
    private final Map<UUID, Scene> open = new HashMap<>();
    private final Map<UUID, UUID> byEntity = new HashMap<>();
    private final Set<UUID> seen = new HashSet<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();

    /** Una tarjeta clickeable: rectangulo de vidrio + texto. */
    private static final class Cell {
        final String id, action, label, info;
        final double x, y, w, h;
        BlockDisplay glass, accent;
        TextDisplay text;
        Transformation glassBase, textBase;
        Material normal, hoverMat;
        Color glow, glowHover;

        Cell(String id, String action, String label, String info, double x, double y, double w, double h) {
            this.id = id; this.action = action; this.label = label; this.info = info;
            this.x = x; this.y = y; this.w = w; this.h = h;
        }

        boolean hit(double px, double py) { return Math.abs(px - x) <= w / 2 && Math.abs(py - y) <= h / 2; }
    }

    private final class Scene {
        final Player owner;
        final Location eye;
        final double yaw;
        final double S;
        final List<Entity> entities = new ArrayList<>();
        final List<Cell> cells = new ArrayList<>();
        final List<Entity> pageEntities = new ArrayList<>();   // lo que cambia al pasar de pantalla
        final List<Cell> pageCells = new ArrayList<>();
        final PanelContent.Nav nav = new PanelContent.Nav();
        String section = null;                                 // null = pantalla de inicio
        boolean building = false;
        TextDisplay infoText, trimText;
        Mannequin model;
        Cell hover;
        final long openedAt = System.currentTimeMillis();
        int ticks = 0;
        /** Animacion de entrada: cada display nace chiquito y crece a su tamano 2 ticks despues. */
        final Map<Display, Transformation> pending = new HashMap<>();
        final Map<Display, Integer> pendingAt = new HashMap<>();
        Cell jugarCell;

        Scene(Player owner) {
            this.owner = owner;
            this.eye = owner.getEyeLocation();
            this.yaw = owner.getLocation().getYaw();
            this.S = Math.max(0.3, Math.min(3.0, cfg().getDouble("tamano", 1.35)));
        }

        /** Punto del plano: x a la derecha, y arriba; depth > 0 = mas lejos del jugador. */
        Location at(double x, double y, double depth) {
            Vector f = HoloPanel.forward(yaw).multiply(cfg().getDouble("distancia-pantalla", 4.0) + depth);
            Vector r = HoloPanel.right(yaw).multiply(x * S);
            Location l = new Location(eye.getWorld(), eye.getX() + f.getX() + r.getX(), eye.getY() - 0.1 + y * S, eye.getZ() + f.getZ() + r.getZ());
            l.setYaw((float) yaw + 180f);   // mirando al jugador
            l.setPitch(0f);
            return l;
        }

        private <T extends Entity> T own(T e) {
            e.setVisibleByDefault(false);
            owner.showEntity(plugin, e);
            entities.add(e);
            if (building) pageEntities.add(e);
            byEntity.put(e.getUniqueId(), owner.getUniqueId());
            return e;
        }

        TextDisplay text(String mm, double x, double y, float scale, int lineWidth) {
            float s = (float) (scale * S);
            TextDisplay t = own(eye.getWorld().spawn(at(x, y, 0), TextDisplay.class, d -> {
                d.text(Text.mm(mm));
                d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                d.setAlignment(TextDisplay.TextAlignment.CENTER);
                d.setLineWidth(lineWidth);
                d.setShadowed(true);
                d.setPersistent(false);
                d.setBillboard(Display.Billboard.FIXED);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setInterpolationDuration(7);
                d.setTransformation(new Transformation(new Vector3f(0, 0, 0.03f), new Quaternionf(), new Vector3f(0.001f), new Quaternionf()));
            }));
            return grow(t,
                    // un poco hacia el jugador para que quede delante del vidrio
                    new Transformation(new Vector3f(0, 0, 0.03f), new Quaternionf(), new Vector3f(s), new Quaternionf()));
        }

        /** Programa el crecimiento de un display recien creado. */
        <T extends Display> T grow(T d, Transformation target) {
            pending.put(d, target);
            pendingAt.put(d, ticks + 2);
            return d;
        }

        BlockDisplay glass(double x, double y, double w, double h, Material block, Color glow) {
            return glass(x, y, w, h, block, glow, 0.0);
        }

        /** Rectangulo plano de un bloque (vidrio, concreto...) centrado en (x, y); back = cuanto mas atras va. */
        BlockDisplay glass(double x, double y, double w, double h, Material block, Color glow, double back) {
            Transformation target = rect(w, h, 1.0, (float) back, 0f);
            BlockData data = block.createBlockData();
            BlockDisplay b = own(eye.getWorld().spawn(at(x, y, 0), BlockDisplay.class, d -> {
                d.setBlock(data);
                d.setPersistent(false);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setInterpolationDuration(7);
                d.setTransformation(new Transformation(new Vector3f(0, 0, -0.04f), new Quaternionf(), new Vector3f(0.001f), new Quaternionf()));
                if (glow != null) {
                    d.setGlowing(true);
                    d.setGlowColorOverride(glow);
                }
            }));
            return grow(b, target);
        }

        /** Transformacion de un rectangulo de w x h (por k), empujado hacia el jugador "lift" bloques. */
        Transformation rect(double w, double h, double k, float back, float lift) {
            float sw = (float) (w * S * k), sh = (float) (h * S * k), t = 0.03f;
            return new Transformation(new Vector3f(-sw / 2, -sh / 2, -t - 0.01f - back + lift), new Quaternionf(), new Vector3f(sw, sh, t), new Quaternionf());
        }

        Cell cell(String id, String action, String label, String info, double x, double y, double w, double h, float textScale) {
            return cell(id, action, label, info, x, y, w, h, textScale, normalGlass(), hoverGlass(), glowColor(false), glowColor(true), null);
        }

        Cell cell(String id, String action, String label, String info, double x, double y, double w, double h, float textScale,
                  Material normal, Material hoverMat, Color glow, Color glowHover, Material accent) {
            Cell c = new Cell(id, action, label, info, x, y, w, h);
            c.normal = normal;
            c.hoverMat = hoverMat;
            c.glow = glow;
            c.glowHover = glowHover;
            c.glass = glass(x, y, w, h, normal, glow);
            c.glassBase = pending.get(c.glass);
            if (accent != null) c.accent = glass(x, y + h / 2 - 0.025, w, 0.05, accent, null, -0.005);
            // el texto se ancla abajo: lo bajo media altura de sus lineas para centrarlo
            int lines = label.split("\n", -1).length;
            c.text = text(label, x, y - lines * 0.125 * textScale, textScale, (int) Math.max(100, w / (0.025 * textScale) - 8));
            c.textBase = pending.get(c.text);
            cells.add(c);
            if (building) pageCells.add(c);
            return c;
        }

        void spawn() {
            ConfigurationSection c = cfg();
            // fondo oscuro que tapa el mapa, con borde de neon
            Material back = mat(c.getString("fondo-bloque", "BLACK_STAINED_GLASS"), Material.BLACK_STAINED_GLASS);
            int layers = Math.max(1, Math.min(4, c.getInt("capas-fondo", 3)));   // cada capa de vidrio lo oscurece mas
            for (int i = 0; i < layers; i++) glass(0, -0.05, 6.3, 4.1, back, i == 0 ? glowColor(false) : null, 0.15 + i * 0.03);
            glass(0, 1.72, 6.3, 0.06, Material.LIGHT_BLUE_CONCRETE, null, 0.1);
            glass(0, -2.07, 6.3, 0.06, Material.LIGHT_BLUE_CONCRETE, null, 0.1);
            text(c.getString("titulo", "<aqua><bold>LOST WORLD</bold> <white><bold>PvP"), 0, TITLE_Y, 1.6f, 400);
            glass(0, TITLE_Y - 0.07, 3.2, 0.035, Material.LIGHT_BLUE_CONCRETE, glowColor(false), 0.0);
            text(vars(c.getString("subtitulo", "<gray>¡Bienvenido, <white>%player%<gray>!  <dark_gray>·  <green>%online% conectados"), owner), 0, SUB_Y, 0.55f, 600);

            glass(0, INFO_Y + 0.075, 4.4, 0.24, Material.BLACK_STAINED_GLASS, null, 0.02);
            infoText = text(c.getString("pie", "<dark_gray>Mira una opcion y haz clic"), 0, INFO_Y, 0.5f, 600);

            Location base = at(0, -2.1, 0);
            own(eye.getWorld().spawn(base, Interaction.class, it -> {
                it.setInteractionWidth((float) (6.5 * S));
                it.setInteractionHeight((float) (4.0 * S));
                it.setResponsive(true);
                it.setPersistent(false);
            }));
            buildPage();
        }

        /** Tarjeta de la derecha con el muneco y el trim con ◀ ▶ (en todas las pantallas menos Armadura). */
        void buildSideArmor() {
            ConfigurationSection c = cfg();
            // derecha: tu armadura con el muneco y el trim con ◀ ▶
            boolean forge = forgeOn();
            cell("armadura", "seccion:armadura", "", forge ? "<light_purple>Vestidor <dark_gray>· <yellow>Mira y cambia tus piezas forjadas. Adentro esta la tienda de trims"
                            : "<light_purple>Personalizar <dark_gray>· <yellow>Clic para elegir patron y mineral de tu armadura",
                    SIDE_X, CARD_Y, SIDE_W, CARD_H, 0.5f, normalGlass(), hoverGlass(), Color.fromRGB(0xb36bff), Color.WHITE, Material.PURPLE_CONCRETE);
            // titulo pegado arriba y muneco mas chico: antes la cabeza del muneco tapaba el titulo
            text(forge ? "<light_purple><bold>👕 VESTIDOR" : "<light_purple><bold>✦ PERSONALIZAR", SIDE_X, CARD_Y + CARD_H / 2 - 0.16, 0.4f, 300);
            if (c.getBoolean("mostrar-armadura", true)) {
                spawnModel(SIDE_X, CARD_Y - CARD_H / 2 + 0.05, 0.5);
                // pedestal brillante bajo el muneco
                Location ped = at(SIDE_X, CARD_Y - CARD_H / 2 + 0.03, -0.35);
                float ps = (float) (0.75 * S);
                BlockDisplay pd = own(eye.getWorld().spawn(ped, BlockDisplay.class, d -> {
                    d.setBlock(Material.LIGHT_BLUE_STAINED_GLASS.createBlockData());
                    d.setPersistent(false);
                    d.setBrightness(new Display.Brightness(15, 15));
                    d.setGlowing(true);
                    d.setGlowColorOverride(Color.fromRGB(0x55ccff));
                    d.setInterpolationDuration(7);
                    d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.001f), new Quaternionf()));
                }));
                grow(pd, new Transformation(new Vector3f(-ps / 2, -0.02f, -ps / 2), new Quaternionf(), new Vector3f(ps, 0.04f, ps), new Quaternionf()));
            }
            trimText = text(trimLabel(), SIDE_X, TRIM_Y - 0.08, 0.35f, 260);
            if (forge) return;   // con la forja cada pieza se cambia en el Inventario
            cell("trim-prev", "trim:-1", "<aqua><bold>◀", "<gray>Trim anterior", SIDE_X - TRIM_DX, TRIM_Y, 0.34, 0.3, 0.6f);
            cell("trim-next", "trim:1", "<aqua><bold>▶", "<gray>Trim siguiente", SIDE_X + TRIM_DX, TRIM_Y, 0.34, 0.3, 0.6f);
        }

        /** Vuelve a armar la parte que cambia: inicio o una seccion. */
        void buildPage() {
            for (Entity e : pageEntities) {
                byEntity.remove(e.getUniqueId());
                entities.remove(e);
                e.remove();
            }
            pageEntities.clear();
            cells.removeAll(pageCells);
            pageCells.clear();
            rowActions.clear();
            if (hover != null && !cells.contains(hover)) hover = null;
            if (jugarCell != null && !cells.contains(jugarCell)) jugarCell = null;
            model = null;
            trimText = null;
            building = true;
            try {
                previewText = null;
                if (section == null) buildSideArmor();
                if (section == null) buildHome();
                else if ("armadura".equals(section) && forgeOn()) buildWardrobe();
                else if ("tiendatrims".equals(section) && forgeOn()) buildInventory();
                else if ("armadura".equals(section)) buildArmor();
                else buildSection();
            } finally {
                building = false;
            }
            if (model != null && model.isValid()) equip(model);
            if (trimText != null && !"armadura".equals(section) && !"tiendatrims".equals(section)) trimText.text(Text.mm(trimLabel()));
            if (forgeOn() && plugin.forge().rewardAvailable(owner)) {
                building = true;
                try {
                    rewardCell = cell("recompensa", "recompensa", "<gold><bold>🎁 Recompensa", "<gold>¡Regalo de bienvenida! <white>2 trims y 2 tintes para que forjes tus primeras piezas",
                            2.2, TITLE_Y, 1.3, 0.32, 0.45f, Material.ORANGE_STAINED_GLASS, Material.YELLOW_STAINED_GLASS, Color.fromRGB(0xffc83d), Color.WHITE, Material.YELLOW_CONCRETE);
                } finally {
                    building = false;
                }
            }
        }

        Cell rewardCell;

        // ---------------- inventario (v2.1 forja): tintes | personaje | trims ----------------

        void buildInventory() {
            UUID id = owner.getUniqueId();
            var tm = plugin.trims();
            var fm = plugin.forge();
            ProgressManager pm = plugin.progress();
            text("<aqua><bold>⛃ TIENDA DE TRIMS", 0, LIST_Y0 + 0.26, 0.7f, 400);
            text("<white><bold>◆ TINTES", MAT_X0 + MAT_DX / 2, GRID_Y0 + 0.2, 0.5f, 200);
            text("<white><bold>✦ TRIMS", PAT_X0 + PAT_DX, GRID_Y0 + 0.2, 0.5f, 200);

            // izquierda: tintes (cuantos tienes; dos clics compra uno)
            List<String> mats = tm.availableMaterials();
            for (int i = 0; i < mats.size(); i++) {
                String mat = mats.get(i);
                int have = fm.dyes(id, mat), price = fm.dyePrice(mat);
                boolean confirming = ("tinte:" + mat).equals(confirmDye) && System.currentTimeMillis() - confirmDyeAt < 4000;
                String name = com.lostworld.practice.forge.ForgeManager.matName(mat);
                String label = confirming ? "<yellow><bold>¿" + price + "✦?" : (have > 0 ? "<white>" : "<gray>") + name + " <aqua>x" + have;
                String info = "<white>Tinte " + name + " <dark_gray>· <gray>tienes <white>" + have + " <dark_gray>· <aqua>" + price
                        + " almas <dark_gray>· <yellow>dos clics para comprar 1";
                double x = MAT_X0 + (i % 2) * MAT_DX, y = GRID_Y0 - (i / 2) * GRID_DY;
                cell("mat-" + mat, "comprar-tinte:" + mat, label, info, x, y, 0.72, 0.25, 0.34f,
                        have > 0 ? normalGlass() : Material.GRAY_STAINED_GLASS, hoverGlass(), glowColor(false), Color.WHITE, null);
            }

            // centro: el personaje con las piezas puestas
            spawnModel(0, -0.95, 0.78);
            trimText = text("<gold>⚒ Ve a la forja para crear tus armaduras\n<gray>Fragmentos: <white>" + fm.fragments(id) + "<gray>/" + fm.fusionCost() + "  <dark_gray>·  <aqua>✦ " + pm.get(id).almas,
                    0, 0.55, 0.34f, 360);

            // derecha: trims por patron (bloqueados con candado)
            List<String> pats = fm.sortedPatterns();
            for (int i = 0; i < pats.size(); i++) {
                String pat = pats.get(i);
                Rarity r = fm.rarity(pat);
                boolean open = fm.unlocked(owner, pat);
                int have = fm.trims(id, pat), price = fm.trimPrice(r);
                boolean confirming = ("trim:" + pat).equals(confirmDye) && System.currentTimeMillis() - confirmDyeAt < 4000;
                String name = ProgressManager.cap(pat);
                String label = confirming ? "<yellow><bold>¿" + price + "✦?" : open || have > 0 ? r.color() + name + " <aqua>x" + have : "<dark_gray>🔒 <gray>" + name;
                Mission m = pm.mission(pat);
                String info = r.color() + name + " <dark_gray>[" + r.display() + "] <gray>tienes <white>" + have + " "
                        + (open ? "<dark_gray>· <aqua>" + price + " almas <dark_gray>· <yellow>dos clics para comprar 1"
                        : "<dark_gray>· <gray>Bloqueado: " + (m == null ? "" : "<white>" + m.text() + " <gray>(Misiones)") + " o caja de fragmentos");
                double x = PAT_X0 + (i % 3) * PAT_DX, y = GRID_Y0 - (i / 3) * GRID_DY;
                cell("pat-" + pat, "comprar-trim:" + pat, label, info, x, y, 0.66, 0.25, 0.34f,
                        open ? normalGlass() : Material.GRAY_STAINED_GLASS, hoverGlass(),
                        Color.fromRGB(Integer.parseInt(r.hex().replace("#", ""), 16)), Color.WHITE, null);
            }

            // abajo: volver al vestidor e ir a la forja (las piezas se cambian en el vestidor)
            cell("volver", "seccion:armadura", "<white>◀ Vestidor", "<gray>Volver al vestidor", -2.2, NAV_Y, 1.0, 0.3, 0.42f);
            text("<gray>Dos clics en un trim o tinte para comprar 1", 0, NAV_Y, 0.34f, 400);
            cell("forja", "forja", "<gold><bold>⚒ Ir a la forja", "<gold>Te lleva a la zona de forjas <gray>(ahi creas cada pieza con tus trims y tintes)",
                    2.3, NAV_Y, 1.0, 0.3, 0.42f, Material.ORANGE_STAINED_GLASS, Material.YELLOW_STAINED_GLASS, Color.fromRGB(0xffb347), Color.WHITE, null);
        }

        // ---------------- vestidor (v2.2.7): tus piezas puestas | personaje | tienda y forja ----------------

        void buildWardrobe() {
            UUID id = owner.getUniqueId();
            var fm = plugin.forge();
            ProgressManager pm = plugin.progress();
            text("<light_purple><bold>👕 VESTIDOR", 0, LIST_Y0 + 0.26, 0.7f, 400);

            // izquierda: tus 4 piezas (clic = cambia a otra pieza forjada de esa ranura)
            text("<white><bold>TUS PIEZAS", -1.85, 0.62, 0.45f, 300);
            for (int i = 0; i < 4; i++) {
                List<String> owned = fm.pieces(id, i);
                String w = fm.wearing(id, i);
                int idx = w == null ? 0 : owned.indexOf(w) + 1;
                String slot = com.lostworld.practice.forge.ForgeManager.SLOT_NAMES[i];
                String lbl = "<white><bold>" + slot + "</bold> <dark_gray>" + idx + "/" + owned.size() + "\n"
                        + (w != null ? "<gold>" + fm.pieceName(w) : "<gray>" + (owned.isEmpty() ? "Sin forjar" : "Sin pieza"));
                String info = "<white>" + slot + ": " + fm.pieceName(w)
                        + (owned.size() > 1 ? " <dark_gray>· <yellow>clic para ponerte otra pieza forjada"
                        : owned.size() == 1 ? " <dark_gray>· <gray>solo tienes esta" : " <dark_gray>· <gray>forjala en la forja");
                cell("ranura-" + i, "ranura:" + i, lbl, info, -1.85, 0.3 - i * 0.4, 1.55, 0.36, 0.32f,
                        w != null ? normalGlass() : Material.GRAY_STAINED_GLASS, hoverGlass(), glowColor(false), Color.WHITE, null);
            }

            // centro: el personaje con lo que tienes puesto
            spawnModel(0, -0.95, 0.78);
            trimText = text("<gray>Piezas forjadas <white>" + fm.forgedCount(id) + "<gray>/4  <dark_gray>·  <aqua>✦ " + pm.get(id).almas
                    + "\n<gray>Fragmentos: <white>" + fm.fragments(id) + "<gray>/" + fm.fusionCost(), 0, 0.55, 0.34f, 360);

            // derecha: tienda de trims (aparte) e ir a la forja
            cell("tiendatrims", "seccion:tiendatrims", "<aqua><bold>⛃ Tienda\nde trims", "<aqua>Compra trims y tintes con tus almas <gray>(los gastas al forjar)",
                    1.85, 0.12, 1.4, 0.7, 0.5f, Material.LIGHT_BLUE_STAINED_GLASS, Material.CYAN_STAINED_GLASS, Color.fromRGB(0x3ad0ff), Color.WHITE, Material.LIGHT_BLUE_CONCRETE);
            cell("forja", "forja", "<gold><bold>⚒ Ir a la forja", "<gold>Te lleva a la zona de forjas <gray>(ahi creas cada pieza con tus trims y tintes)",
                    1.85, -0.62, 1.4, 0.4, 0.45f, Material.ORANGE_STAINED_GLASS, Material.YELLOW_STAINED_GLASS, Color.fromRGB(0xffb347), Color.WHITE, Material.ORANGE_CONCRETE);

            cell("volver", "volver", "<white>◀ Volver", "<gray>Volver al menu principal", -2.4, NAV_Y, 0.7, 0.3, 0.42f);
        }

        void buildHome() {
            ConfigurationSection c = cfg();
            UUID id = owner.getUniqueId();
            String name = Text.escape(owner.getName());
            Tier tier = plugin.tiers().tierOf(id);
            PlayerProgress pp = plugin.progress().get(id);
            String prof = "<white><bold>" + name + "</bold>\n" + tier.mini() + " <white>" + tier.name()
                    + "\n<gray>ELO <yellow><bold>" + plugin.stats().globalElo(id) + "</bold>\n<aqua>✦ <white>" + pp.almas + " almas";
            String[] best = PanelContent.bestMode(plugin, id);
            cell("perfil", "seccion:misiones", prof, "<gray>Modalidad fuerte: <white>" + (best == null ? "-" : best[0]) + " <dark_gray>· <yellow>Clic para ver tus misiones",
                    -SIDE_X, CARD_Y, SIDE_W, CARD_H, 0.55f, normalGlass(), hoverGlass(), glowColor(false), glowColor(true), Material.LIGHT_BLUE_CONCRETE);
            jugarCell = cell("jugar", c.getString("jugar.accion", "jugar"), vars(c.getString("jugar.texto", "<white><bold>⚔\nJUGAR"), owner),
                    vars(c.getString("jugar.descripcion", "<white>Duelos, ranked, party, eventos y SkyWars"), owner), 0, CARD_Y, PLAY_W, CARD_H, 1.05f,
                    Material.GREEN_STAINED_GLASS, Material.LIME_STAINED_GLASS, Color.fromRGB(0x5dff7a), Color.WHITE, Material.LIME_CONCRETE);
            List<Map<?, ?>> raw = c.getMapList("botones");
            int n = raw.size();
            double step = n > 4 ? 0.98 : SMALL_STEP, w = n > 4 ? 0.9 : SMALL_W;
            for (int i = 0; i < n; i++) {
                Map<?, ?> m = raw.get(i);
                Object t = m.get("texto"), a = m.get("accion"), d = m.get("descripcion");
                if (t == null || a == null) continue;
                double x = (i - (n - 1) / 2.0) * step;
                cell("b" + i, String.valueOf(a), vars(String.valueOf(t), owner), d == null ? "" : vars(String.valueOf(d), owner), x, SMALL_Y, w, SMALL_H, 0.5f,
                        normalGlass(), hoverGlass(), glowColor(false), glowColor(true), Material.LIGHT_BLUE_CONCRETE);
            }
        }

        /** Una seccion (Armadura, Misiones, Efectos, Tienda, Ajustes) en su propia pantalla, con las mismas opciones del panel. */
        void buildSection() {
            PanelContent.Page page = PanelContent.build(plugin, owner, nav, this::buildPage);
            List<String> missionText = "misiones".equals(section) ? missionLines() : null;
            text("<aqua><bold>" + sectionTitle(section), LIST_X, LIST_Y0 + 0.3, 0.7f, 400);
            boolean grid = "efectos".equals(section) || "tienda".equals(section);
            if (grid) {
                buildGrid(page);
                return;
            }
            List<PanelContent.Row> shown = new ArrayList<>();
            int perPage = LIST_ROWS - (page.header() != null ? 1 : 0);
            int pages = Math.max(1, (page.rows().size() + perPage - 1) / perPage);
            if (nav.page >= pages) nav.page = pages - 1;
            if (page.header() != null) shown.add(page.header());
            for (int i = nav.page * perPage; i < Math.min(page.rows().size(), (nav.page + 1) * perPage); i++) shown.add(page.rows().get(i));
            int first = nav.page * perPage;
            for (int i = 0; i < shown.size(); i++) {
                PanelContent.Row row = shown.get(i);
                double y = LIST_Y0 - i * LIST_STEP;
                String info = row.lore().isEmpty() ? "" : String.join(" <dark_gray>· ", row.lore());
                String label = row.text();
                int idx = first + i - (page.header() != null ? 1 : 0);
                if (missionText != null && idx >= 0 && idx < missionText.size()) label = missionText.get(idx);
                float ts = label.contains("\n") ? 0.4f : 0.45f;
                if (row.click() == null) {
                    glass(LIST_X, y, LIST_W, LIST_H, normalGlass(), null);
                    int lines = label.split("\n", -1).length;
                    text(label, LIST_X, y - lines * 0.125 * ts, ts, (int) (LIST_W / (0.025 * ts)) - 8);
                } else {
                    Cell cl = cell("fila" + i, "fila", label, info, LIST_X, y, LIST_W, LIST_H, ts);
                    rowActions.put(cl, row);
                }
            }
            cell("volver", "volver", "<white>◀ Volver", "<gray>Volver al menu principal", LIST_X - 1.1, NAV_Y, 0.8, 0.3, 0.45f);
            if (pages > 1) {
                if (nav.page > 0) cell("pag-ant", "pagina:-1", "<white><bold>◀", "<gray>Pagina anterior", LIST_X + 0.2, NAV_Y, 0.34, 0.3, 0.55f);
                text("<gray>" + (nav.page + 1) + "/" + pages, LIST_X + 0.65, NAV_Y - 0.05, 0.45f, 100);
                if (nav.page < pages - 1) cell("pag-sig", "pagina:1", "<white><bold>▶", "<gray>Pagina siguiente", LIST_X + 1.1, NAV_Y, 0.34, 0.3, 0.55f);
            }
        }

        final Map<Cell, PanelContent.Row> rowActions = new HashMap<>();

        // ---------------- efectos y tienda: cuadricula 2x4 + vista previa a la derecha ----------------

        private static final double GRID_W = 1.54, GRID_H = 0.3, GRID_STEP = 0.34;
        TextDisplay previewText;
        Cell previewFor;
        int previewAt = -1000;

        void buildGrid(PanelContent.Page page) {
            if (page.header() != null) {
                PanelContent.Row h = page.header();
                Cell cl = cell("fila-h", "fila", h.text(), h.lore().isEmpty() ? "" : String.join(" <dark_gray>· ", h.lore()), LIST_X, LIST_Y0, LIST_W, LIST_H, 0.42f);
                rowActions.put(cl, h);
            }
            int perPage = 8;
            int pages = Math.max(1, (page.rows().size() + perPage - 1) / perPage);
            if (nav.page >= pages) nav.page = pages - 1;
            int first = nav.page * perPage;
            for (int i = first; i < Math.min(page.rows().size(), first + perPage); i++) {
                PanelContent.Row row = page.rows().get(i);
                int k = i - first;
                double x = LIST_X + (k % 2 == 0 ? -0.79 : 0.79);
                double y = LIST_Y0 - 0.45 - (k / 2) * GRID_STEP;
                String label = row.text();
                int cut = label.indexOf(" <dark_gray>· ");
                if (cut > 0) label = label.substring(0, cut) + "\n" + label.substring(cut + " <dark_gray>· ".length());
                String info = row.lore().isEmpty() ? "" : String.join(" <dark_gray>· ", row.lore());
                if (row.click() == null) {
                    glass(x, y, GRID_W, GRID_H, normalGlass(), null);
                    text(label, x, y - 0.06, 0.34f, (int) (GRID_W / (0.025 * 0.34f)) - 8);
                } else {
                    Cell cl = cell("fila" + k, "fila", label, info, x, y, GRID_W, GRID_H, 0.34f);
                    rowActions.put(cl, row);
                }
            }
            cell("volver", "volver", "<white>◀ Volver", "<gray>Volver al menu principal", LIST_X - 1.1, NAV_Y, 0.8, 0.3, 0.45f);
            if (pages > 1) {
                if (nav.page > 0) cell("pag-ant", "pagina:-1", "<white><bold>◀", "<gray>Pagina anterior", LIST_X + 0.2, NAV_Y, 0.34, 0.3, 0.55f);
                text("<gray>" + (nav.page + 1) + "/" + pages, LIST_X + 0.65, NAV_Y - 0.05, 0.45f, 100);
                if (nav.page < pages - 1) cell("pag-sig", "pagina:1", "<white><bold>▶", "<gray>Pagina siguiente", LIST_X + 1.1, NAV_Y, 0.34, 0.3, 0.55f);
            }
            if (plugin.progress().config().getBoolean("cosmeticos.vista-previa", true)) {
                glass(SIDE_X, CARD_Y, SIDE_W, CARD_H + 0.5, Material.BLACK_STAINED_GLASS, null);
                text("<aqua><bold>VISTA PREVIA", SIDE_X, CARD_Y + CARD_H / 2 + 0.02, 0.42f, 300);
                previewText = text("<gray>Mira un efecto", SIDE_X, CARD_Y - CARD_H / 2 - 0.2, 0.34f, 260);
            }
            previewFor = null;
        }

        /** Mientras miras un efecto, se repite en el escenario de la derecha (solo lo ves tu). */
        void tickPreview() {
            if (previewText == null || !previewText.isValid()) return;
            PanelContent.Row row = hover == null ? null : rowActions.get(hover);
            if (row == null || !(row.ref() instanceof Cosmetic c)) {
                if (previewFor != null) previewText.text(Text.mm("<gray>Mira un efecto"));
                previewFor = null;
                return;
            }
            if (hover == previewFor && ticks - previewAt < 45) return;
            if (hover != previewFor) previewText.text(Text.mm(c.tier().color + "[" + c.tier().display + "]\n" + c.name()));
            previewFor = hover;
            previewAt = ticks;
            ProgressManager pm = plugin.progress();
            if (c.kind() == Cosmetic.Kind.TRAIL) {
                Location from = at(SIDE_X - SIDE_W / 2 + 0.1, CARD_Y + 0.05, -0.6);
                Location to = at(SIDE_X + SIDE_W / 2 - 0.1, CARD_Y + 0.25, -0.6);
                pm.effects().previewTrail(c, from, to.toVector().subtract(from.toVector()).multiply(1 / 20.0), List.of(owner));
            } else {
                pm.effects().burst(c, at(SIDE_X, CARD_Y - CARD_H / 2 - 0.05, -0.6), List.of(owner));
            }
        }

        /** Misiones en el mismo orden que PanelContent: nombre y estado arriba, descripcion y barra de progreso abajo. */
        List<String> missionLines() {
            ProgressManager pm = plugin.progress();
            List<Mission> list = new ArrayList<>(pm.missions().values());
            list.sort(java.util.Comparator.comparingInt(m -> m.rarity().ordinal()));
            List<String> out = new ArrayList<>();
            for (Mission m : list) {
                ProgressManager.State st = pm.state(owner, m.pattern());
                String head = m.rarity().color() + "<bold>" + ProgressManager.cap(m.pattern()) + "</bold> <dark_gray>[" + m.rarity().display() + "]  ";
                String line2;
                switch (st) {
                    case FREE, UNLOCKED -> {
                        head += "<green>✔ Completada";
                        line2 = "<gray>" + m.text() + "  " + bar(1, 1);
                    }
                    case RANK -> {
                        head += "<gold>★ Por tu rango";
                        line2 = "<gray>" + m.text();
                    }
                    case ACTIVE -> {
                        double sum = 0;
                        List<String> parts = new ArrayList<>();
                        for (Map.Entry<String, Integer> e : m.requirements().entrySet()) {
                            int have = Math.min(e.getValue(), pm.progress(owner, m, e.getKey()));
                            sum += e.getValue() <= 0 ? 1 : (double) have / e.getValue();
                            parts.add("<white>" + have + "<gray>/" + e.getValue());
                        }
                        double frac = m.requirements().isEmpty() ? 0 : sum / m.requirements().size();
                        head += "<yellow>▶ En progreso " + (int) Math.round(frac * 100) + "%";
                        line2 = "<gray>" + m.text() + "  " + String.join(" <dark_gray>· ", parts) + "  " + bar(frac, 1);
                    }
                    default -> {
                        boolean confirming = m.pattern().equals(nav.confirmBuy) && System.currentTimeMillis() - nav.confirmAt < 4000;
                        head += confirming ? "<yellow><bold>¿Comprar? Clic otra vez" : "<aqua>" + m.price() + " almas <gray>· clic para comprar";
                        line2 = "<gray>" + m.text();
                    }
                }
                out.add(head + "\n" + line2);
            }
            return out;
        }

        String bar(double have, double need) {
            double f = need <= 0 ? 1 : Math.max(0, Math.min(1, have / need));
            int on = (int) Math.round(f * 10);
            return "<green>" + "■".repeat(on) + "<dark_gray>" + "■".repeat(10 - on);
        }

        // ---------------- personalizacion: mineral | personaje | patron ----------------

        private static final double MAT_X0 = -2.55, MAT_DX = 0.78, PAT_X0 = 1.22, PAT_DX = 0.72, GRID_Y0 = 0.5, GRID_DY = 0.29;
        String confirmDye = null;
        long confirmDyeAt = 0L;

        void buildArmor() {
            UUID id = owner.getUniqueId();
            var tm = plugin.trims();
            ProgressManager pm = plugin.progress();
            String curP = tm.pattern(id), curM = tm.material(id);
            text("<aqua><bold>⛨ PERSONALIZACIÓN", 0, LIST_Y0 + 0.26, 0.7f, 400);
            text("<white><bold>◆ MINERAL", MAT_X0 + MAT_DX / 2, GRID_Y0 + 0.2, 0.5f, 200);
            text("<white><bold>✦ PATRÓN", PAT_X0 + PAT_DX, GRID_Y0 + 0.2, 0.5f, 200);

            // izquierda: minerales (se compran uno por uno)
            List<String> mats = tm.availableMaterials();
            for (int i = 0; i < mats.size(); i++) {
                String mat = mats.get(i);
                boolean ok = tm.canUseMaterial(owner, mat);
                boolean on = mat.equals(curM) && curP != null;
                int price = pm.dyePrice(mat);
                boolean confirming = mat.equals(confirmDye) && System.currentTimeMillis() - confirmDyeAt < 4000;
                String label = on ? "<white><bold>✔ " + ProgressManager.cap(mat) : ok ? "<white>" + ProgressManager.cap(mat)
                        : confirming ? "<yellow><bold>¿Comprar?" : "<gray>" + ProgressManager.cap(mat) + " <aqua>" + price + "✦";
                String info = ok ? (on ? "<green>Puesto" : "<yellow>Clic para ponerlo") : "<white>" + ProgressManager.cap(mat)
                        + " <dark_gray>· <aqua>" + price + " almas <dark_gray>· <yellow>dos clics para comprarlo";
                double x = MAT_X0 + (i % 2) * MAT_DX, y = GRID_Y0 - (i / 2) * GRID_DY;
                Cell cl = cell("mat-" + mat, "mineral:" + mat, label, info, x, y, 0.72, 0.25, 0.36f,
                        on ? Material.LIGHT_BLUE_STAINED_GLASS : ok ? normalGlass() : Material.GRAY_STAINED_GLASS, hoverGlass(),
                        on ? Color.WHITE : glowColor(false), Color.WHITE, null);
                cl.glow = on ? Color.WHITE : cl.glow;
            }

            // centro: el personaje grande
            spawnModel(0, -1.0, 1.05);
            Location ped = at(0, -1.0, -0.35);
            float ps = (float) (1.1 * S);
            BlockDisplay pd = own(eye.getWorld().spawn(ped, BlockDisplay.class, d -> {
                d.setBlock(Material.LIGHT_BLUE_STAINED_GLASS.createBlockData());
                d.setPersistent(false);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setGlowing(true);
                d.setGlowColorOverride(Color.fromRGB(0x55ccff));
                d.setInterpolationDuration(7);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.001f), new Quaternionf()));
            }));
            grow(pd, new Transformation(new Vector3f(-ps / 2, -0.03f, -ps / 2), new Quaternionf(), new Vector3f(ps, 0.04f, ps), new Quaternionf()));

            // derecha: patrones (los bloqueados muestran su mision al mirarlos)
            List<Mission> list = new ArrayList<>(pm.missions().values());
            list.sort(java.util.Comparator.comparingInt(m -> m.rarity().ordinal()));
            for (int i = 0; i < list.size(); i++) {
                Mission m = list.get(i);
                boolean ok = tm.canUsePattern(owner, m.pattern());
                boolean on = m.pattern().equals(curP);
                String name = ProgressManager.cap(m.pattern());
                String label = on ? "<white><bold>✔ " + name : ok ? m.rarity().color() + name : "<dark_gray>🔒 <gray>" + name;
                String info = m.rarity().color() + name + " <dark_gray>[" + m.rarity().display() + "] "
                        + (ok ? (on ? "<green>Puesto" : "<yellow>Clic para ponerlo") : "<gray>Mision: <white>" + m.text() + " <dark_gray>(en Misiones)");
                double x = PAT_X0 + (i % 3) * PAT_DX, y = GRID_Y0 - (i / 3) * GRID_DY;
                Cell cl = cell("pat-" + m.pattern(), "patron:" + m.pattern(), label, info, x, y, 0.66, 0.25, 0.36f,
                        on ? Material.LIGHT_BLUE_STAINED_GLASS : ok ? normalGlass() : Material.GRAY_STAINED_GLASS, hoverGlass(),
                        on ? Color.WHITE : Color.fromRGB(Integer.parseInt(m.rarity().hex().replace("#", ""), 16)), Color.WHITE, null);
            }

            trimText = text("<gray>Tu trim: " + PanelContent.trimName(plugin, id), 0, 0.6, 0.45f, 400);
            cell("quitar", "quitar-trim", "<red>✖ Quitar trim", "<gray>Deja la armadura sin trim", 0.55, NAV_Y, 0.9, 0.3, 0.45f);
            cell("volver", "volver", "<white>◀ Volver", "<gray>Volver al menu principal", -0.55, NAV_Y, 0.9, 0.3, 0.45f);
        }

        void spawnModel(double x, double y, double size) {
            Location l = at(x, y, -0.35);
            try {
                model = own(eye.getWorld().spawn(l, Mannequin.class, m -> {
                    m.setPersistent(false);
                    m.setGravity(false);
                    m.setInvulnerable(true);
                    m.setSilent(true);
                    m.setCollidable(false);
                    m.setImmovable(true);
                    m.setDescription(null);
                    m.setProfile(ResolvableProfile.resolvableProfile(owner.getPlayerProfile()));
                    AttributeInstance sc = m.getAttribute(Attribute.SCALE);
                    if (sc != null) sc.setBaseValue(size * S);
                    equip(m);
                }));
            } catch (Throwable t) {
                model = null;
            }
        }

        void equip(Mannequin m) {
            ItemStack[] out = plugin.trims().previewArmor(owner);
            EntityEquipment eq = m.getEquipment();
            eq.setHelmet(out[0]);
            eq.setChestplate(out[1]);
            eq.setLeggings(out[2]);
            eq.setBoots(out[3]);
        }

        String trimLabel() {
            if (forgeOn()) return "<gray>Piezas forjadas\n<white>" + plugin.forge().forgedCount(owner.getUniqueId()) + "<gray>/4";
            return "<gray>Tu trim\n" + PanelContent.trimName(plugin, owner.getUniqueId());
        }

        /** Tarjeta a la que mira el jugador, o null. */
        Cell aimed() {
            Location e = owner.getEyeLocation();
            Vector d = e.getDirection();
            Vector f = HoloPanel.forward(yaw);
            double denom = d.dot(f);
            if (denom <= 0.05) return null;
            Location c = at(0, 0, 0);
            double t = c.toVector().subtract(e.toVector()).dot(f) / denom;
            if (t <= 0) return null;
            Vector rel = e.toVector().add(d.multiply(t)).subtract(c.toVector());
            double x = rel.dot(HoloPanel.right(yaw)) / S, y = rel.getY() / S;
            for (Cell cell : cells) if (cell.hit(x, y)) return cell;
            return null;
        }

        /** La tarjeta que miras se ilumina y "sale" hacia ti un poco mas grande. */
        void setHover(Cell h) {
            if (h == hover) return;
            if (hover != null) lift(hover, false);
            if (h != null) {
                lift(h, true);
                owner.playSound(owner.getLocation(), Sound.UI_BUTTON_CLICK, 0.2f, 2f);
            }
            hover = h;
            if (infoText != null) infoText.text(Text.mm(h == null || h.info.isBlank() ? cfg().getString("pie", "<dark_gray>Mira una opcion y haz clic") : h.info));
        }

        void lift(Cell c, boolean on) {
            if (!c.glass.isValid()) return;
            c.glass.setBlock((on ? c.hoverMat : c.normal).createBlockData());
            c.glass.setGlowColorOverride(on ? c.glowHover : c.glow);
            if (pending.containsKey(c.glass)) return; // todavia esta apareciendo
            double k = on ? 1.06 : 1.0;
            float up = on ? 0.06f : 0f;
            c.glass.setInterpolationDelay(0);
            c.glass.setInterpolationDuration(4);
            c.glass.setTransformation(rect(c.w, c.h, k, 0f, up));
            if (c.textBase != null && c.text.isValid()) {
                Vector3f sc = new Vector3f(c.textBase.getScale()).mul((float) k);
                c.text.setInterpolationDelay(0);
                c.text.setInterpolationDuration(4);
                c.text.setTransformation(new Transformation(new Vector3f(0, 0, 0.03f + up), new Quaternionf(), sc, new Quaternionf()));
            }
            if (c.accent != null && c.accent.isValid()) c.accent.setBlock((on ? Material.WHITE_CONCRETE : accentOf(c)).createBlockData());
        }

        Material accentOf(Cell c) {
            return switch (c.id) {
                case "jugar" -> Material.LIME_CONCRETE;
                case "armadura" -> Material.PURPLE_CONCRETE;
                case "recompensa" -> Material.YELLOW_CONCRETE;
                default -> Material.LIGHT_BLUE_CONCRETE;
            };
        }

        void tick() {
            ticks++;
            // animacion de entrada
            if (!pending.isEmpty()) {
                for (Display d : new ArrayList<>(pending.keySet())) {
                    if (pendingAt.getOrDefault(d, 0) > ticks) continue;
                    Transformation t = pending.remove(d);
                    pendingAt.remove(d);
                    if (!d.isValid()) continue;
                    d.setInterpolationDelay(0);
                    d.setTransformation(t);
                }
            }
            setHover(aimed());
            tickPreview();
            // JUGAR late suave para llamar la atencion
            if (jugarCell != null && jugarCell != hover && jugarCell.glass.isValid() && ticks % 10 == 0) {
                jugarCell.glass.setGlowColorOverride((ticks / 10) % 2 == 0 ? Color.fromRGB(0x5dff7a) : Color.fromRGB(0xc8ffd2));
            }
            if (model != null && model.isValid()) {
                float my = (float) yaw + 180f + (float) Math.sin(ticks * 0.05) * 30f;
                model.setRotation(my, 0f);
                model.setBodyYaw(my);
            }
        }

        void remove() {
            for (Entity e : entities) {
                byEntity.remove(e.getUniqueId());
                e.remove();
            }
            entities.clear();
        }
    }

    public WelcomeScreen(PracticePlugin plugin) {
        this.plugin = plugin;
        this.spotFile = new File(plugin.getDataFolder(), "bienvenida.yml");
    }

    private ConfigurationSection cfg() {
        ConfigurationSection c = plugin.progress().config().getConfigurationSection("bienvenida");
        return c != null ? c : plugin.progress().config().createSection("bienvenida");
    }

    private boolean forgeOn() { return plugin.forge() != null && plugin.forge().enabled(); }

    private Material normalGlass() { return mat(cfg().getString("vidrio", "BLUE_STAINED_GLASS"), Material.BLUE_STAINED_GLASS); }
    private Material hoverGlass() { return mat(cfg().getString("vidrio-seleccion", "LIGHT_BLUE_STAINED_GLASS"), Material.LIGHT_BLUE_STAINED_GLASS); }

    private static Material mat(String s, Material def) {
        Material m = s == null ? null : Material.matchMaterial(s);
        return m == null || !m.isBlock() ? def : m;
    }

    private Color glowColor(boolean hover) {
        String hex = cfg().getString(hover ? "borde-seleccion" : "borde", hover ? "#ffffff" : "#3ad0ff");
        try {
            return Color.fromRGB(Integer.parseInt(hex.replace("#", ""), 16));
        } catch (NumberFormatException e) {
            return Color.AQUA;
        }
    }

    private String vars(String s, Player p) {
        return s.replace("%player%", Text.escape(p.getName()))
                .replace("%online%", String.valueOf(Bukkit.getOnlinePlayers().size()))
                .replace("%almas%", String.valueOf(plugin.progress().get(p.getUniqueId()).almas))
                .replace("%elo%", String.valueOf(plugin.stats().globalElo(p.getUniqueId())));
    }

    public void start() {
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, "BungeeCord");
        YamlConfiguration y = SafeFiles.load(plugin, spotFile);
        String w = y.getString("mundo");
        World world = w == null ? null : Bukkit.getWorld(w);
        if (world != null) spot = new Location(world, y.getDouble("x"), y.getDouble("y"), y.getDouble("z"), (float) y.getDouble("yaw"), (float) y.getDouble("pitch"));
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public void shutdown() {
        for (Scene s : new ArrayList<>(open.values())) close(s.owner, false);
        open.clear();
        byEntity.clear();
    }

    public boolean isOpen(Player p) { return open.containsKey(p.getUniqueId()); }

    public void show(Player p) { show(p, null); }

    /** Abre el menu principal; section = armadura|misiones|efectos|tienda|ajustes para entrar directo a esa pantalla. */
    public void show(Player p, String section) {
        if (PanelManager.isBedrock(p)) {
            if (section != null) plugin.panels().openChest(p, null);
            return; // no ven hologramas: usan el menu de cofre
        }
        close(p, false);
        plugin.panels().close(p);
        if (spot != null) {
            Location to = spot.clone();
            p.teleport(to);
        }
        p.setRotation(p.getLocation().getYaw(), 0f);
        Scene s = new Scene(p);
        if (section != null && SECTIONS.containsKey(section)) {
            s.section = section;
            s.nav.go(SECTIONS.get(section));
        }
        s.spawn();
        open.put(p.getUniqueId(), s);
        // en el menu no se ven entre ellos
        for (Scene o : open.values()) {
            if (o == s) continue;
            p.hidePlayer(plugin, o.owner);
            o.owner.hidePlayer(plugin, p);
        }
        p.playSound(p.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.6f, 1.3f);
    }

    public void close(Player p, boolean sound) {
        Scene s = open.remove(p.getUniqueId());
        if (s == null) return;
        s.remove();
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o == p) continue;
            p.showPlayer(plugin, o);
            if (!open.containsKey(o.getUniqueId())) o.showPlayer(plugin, p);
            else p.hidePlayer(plugin, o); // sigue en el menu: tampoco lo ve
        }
        if (sound && p.isOnline()) p.playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.6f, 1.6f);
    }

    private void tick() {
        for (Scene s : new ArrayList<>(open.values())) {
            Player p = s.owner;
            if (!p.isOnline() || p.getWorld() != s.eye.getWorld() || plugin.matches().isInMatch(p.getUniqueId()) || plugin.ffa().isIn(p.getUniqueId())) {
                close(p, false);
                continue;
            }
            s.tick();
        }
    }

    private void click(Player p) {
        Scene s = open.get(p.getUniqueId());
        if (s == null) return;
        long now = System.currentTimeMillis();
        Long last = lastClick.get(p.getUniqueId());
        if (last != null && now - last < 220) return;
        lastClick.put(p.getUniqueId(), now);
        if (now - s.openedAt < 700) return;
        Cell c = s.aimed();
        if (c == null) return;
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
        run(p, s, c);
    }

    /** Lo que hace cada tarjeta. Todo lo que no sea trim/mensaje/servidor saca al jugador al spawn normal. */
    private void run(Player p, Scene s, Cell c) {
        if (c.action.equals("fila")) {
            PanelContent.Row row = s.rowActions.get(c);
            if (row != null && row.click() != null) {
                row.click().accept(p); // la fila ya vuelve a armar la pantalla
            }
            return;
        }
        run(p, s, c.action);
    }

    private void armorClick(Player p, Scene s, String low) {
        var tm = plugin.trims();
        ProgressManager pm = plugin.progress();
        UUID id = p.getUniqueId();
        if (low.equals("quitar-trim")) {
            tm.clear(id);
        } else if (low.startsWith("patron:")) {
            String pat = low.substring(7);
            if (!tm.canUsePattern(p, pat)) {
                Text.error(p, "Ese patron esta bloqueado: compra y cumple su mision en Misiones.");
                return;
            }
            String mat = tm.material(id);
            if (mat == null || !tm.canUseMaterial(p, mat)) {
                mat = null;
                for (String m : tm.availableMaterials()) if (tm.canUseMaterial(p, m)) { mat = m; break; }
            }
            if (mat == null) {
                Text.error(p, "Primero consigue un mineral: elige uno a la izquierda y compralo con almas.");
                return;
            }
            tm.set(id, pat, mat);
        } else {
            String mat = low.substring(8);
            if (!tm.canUseMaterial(p, mat)) {
                if (pm.dyePrice(mat) <= 0 || pm.ownsDye(p, mat)) {
                    Text.error(p, "Ese mineral requiere un rango superior.");
                    return;
                }
                if (!mat.equals(s.confirmDye) || System.currentTimeMillis() - s.confirmDyeAt >= 4000) {
                    s.confirmDye = mat;
                    s.confirmDyeAt = System.currentTimeMillis();
                    s.buildPage();
                    return;
                }
                s.confirmDye = null;
                if (!pm.buyDye(p, mat)) {
                    s.buildPage();
                    return;
                }
            }
            String pat = tm.pattern(id);
            if (pat != null && tm.canUsePattern(p, pat)) tm.set(id, pat, mat);
            else Text.info(p, "Mineral listo. Ahora elige un patron a la derecha.");
        }
        p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 0.8f, 1.2f);
        s.buildPage();
    }

    private static final Map<String, PanelContent.Tab> SECTIONS = Map.of(
            "armadura", PanelContent.Tab.ARMADURA, "misiones", PanelContent.Tab.MISIONES, "efectos", PanelContent.Tab.EFECTOS,
            "tienda", PanelContent.Tab.TIENDA, "ajustes", PanelContent.Tab.PERFIL, "tiendatrims", PanelContent.Tab.ARMADURA);

    private static String sectionTitle(String s) {
        return switch (s) {
            case "armadura" -> "⛨ PERSONALIZACIÓN";
            case "tiendatrims" -> "⛃ TIENDA DE TRIMS";
            case "misiones" -> "✎ MISIONES";
            case "efectos" -> "✦ EFECTOS";
            case "tienda" -> "⛃ TIENDA";
            default -> "⚙ AJUSTES";
        };
    }

    private void run(Player p, Scene s, String action) {
        String low = action.trim().toLowerCase(Locale.ROOT);
        if (low.startsWith("seccion:")) {
            String sec = low.substring(8).trim();
            PanelContent.Tab tab = SECTIONS.get(sec);
            if (tab == null) return;
            s.section = sec;
            s.nav.go(tab);
            s.rowActions.clear();
            s.buildPage();
            p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.2f);
            return;
        }
        if (low.startsWith("comprar-trim:") || low.startsWith("comprar-tinte:")) {
            boolean trim = low.startsWith("comprar-trim:");
            String what = low.substring(low.indexOf(':') + 1);
            String key = (trim ? "trim:" : "tinte:") + what;
            if (!key.equals(s.confirmDye) || System.currentTimeMillis() - s.confirmDyeAt >= 4000) {
                if (trim && !plugin.forge().unlocked(p, what)) {
                    Mission m = plugin.progress().mission(what);
                    Text.info(p, "Patron bloqueado. " + (m == null ? "" : "Mision: <white>" + m.text() + "</white> (en Misiones). ") + "Tambien sale en las cajas de fragmentos.");
                    return;
                }
                s.confirmDye = key;
                s.confirmDyeAt = System.currentTimeMillis();
            } else {
                s.confirmDye = null;
                if (trim) plugin.forge().buyTrim(p, what);
                else plugin.forge().buyDye(p, what);
            }
            s.rowActions.clear();
            s.buildPage();
            return;
        }
        if (low.startsWith("ranura:")) {
            plugin.forge().cycleWearing(p, Integer.parseInt(low.substring(7)));
            p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 0.8f, 1.2f);
            s.rowActions.clear();
            s.buildPage();
            return;
        }
        if (low.equals("recompensa")) {
            plugin.forge().claimReward(p);
            s.rowActions.clear();
            s.buildPage();
            return;
        }
        if (low.equals("forja")) {
            close(p, true);
            plugin.lobby().sendToLobby(p);
            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) plugin.forge().sendToForge(p); }, 2L);
            return;
        }
        if (low.startsWith("mineral:") || low.startsWith("patron:") || low.equals("quitar-trim")) {
            armorClick(p, s, low);
            return;
        }
        if (low.equals("volver")) {
            s.section = null;
            s.rowActions.clear();
            s.buildPage();
            p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.0f);
            return;
        }
        if (low.startsWith("pagina:")) {
            s.nav.page = Math.max(0, s.nav.page + (low.endsWith("-1") ? -1 : 1));
            s.rowActions.clear();
            s.buildPage();
            p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.2f);
            return;
        }
        if (low.startsWith("trim:")) {
            PanelContent.cycleTrim(plugin, p, low.endsWith("-1") ? -1 : 1);
            if (s.model != null && s.model.isValid()) s.equip(s.model);
            if (s.trimText != null) s.trimText.text(Text.mm(s.trimLabel()));
            if ("armadura".equals(s.section)) {
                s.rowActions.clear();
                s.buildPage();
            }
            p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 0.8f, 1.2f);
            return;
        }
        if (low.startsWith("mensaje:")) {
            p.sendMessage(Text.mm(action.substring(action.indexOf(':') + 1).trim()));
            return;
        }
        if (low.startsWith("servidor:")) {
            String server = action.substring(action.indexOf(':') + 1).trim();
            ByteArrayDataOutput out = ByteStreams.newDataOutput();
            out.writeUTF("Connect");
            out.writeUTF(server);
            p.sendPluginMessage(plugin, "BungeeCord", out.toByteArray());
            Text.info(p, "Conectando a <white>" + server + "</white>...");
            return;
        }
        close(p, true);
        plugin.lobby().sendToLobby(p);
        if (low.equals("jugar") || low.equals("listo")) {
            String msg = cfg().getString("al-jugar", "<green><bold>¡A jugar!");
            if (!msg.isBlank()) p.showTitle(net.kyori.adventure.title.Title.title(Text.mm(msg), Text.mm("")));
        } else if (low.equals("panel")) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline()) return;
                plugin.panels().toggle(p);
            }, 5L);
        } else if (low.startsWith("comando:")) {
            String cmd = action.substring(action.indexOf(':') + 1).trim();
            if (cmd.startsWith("/")) cmd = cmd.substring(1);
            String run = cmd.replace("%player%", p.getName());
            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) p.performCommand(run); }, 5L);
        }
    }

    // ---------------- eventos ----------------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        String mode = cfg().getString("mostrar", "siempre").toLowerCase(Locale.ROOT);
        // los que siguen en el menu no ven al que entra
        for (Scene s : open.values()) s.owner.hidePlayer(plugin, p);
        if (!cfg().getBoolean("enabled", true) || mode.equals("nunca")) return;
        if (mode.equals("primera-vez") && p.hasPlayedBefore()) return;
        if (mode.equals("una-vez") && seen.contains(p.getUniqueId())) return;
        showLater(p);
    }

    /** Abre el menu despues del retraso, solo si sigue en el mundo lobby de la arena (no en survival, partidas ni FFA). */
    private void showLater(Player p) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || isOpen(p) || !plugin.isLobbyWorld(p.getWorld())) return;
            if (plugin.matches().isInMatch(p.getUniqueId()) || plugin.ffa().isIn(p.getUniqueId())) return;
            seen.add(p.getUniqueId());
            show(p);
        }, Math.max(15L, cfg().getLong("retraso-ticks", 20L)));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        close(e.getPlayer(), false);
        lastClick.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        close(p, false);
        // llega al lobby de la arena desde otro mundo (survival, hub...): se abre el menu.
        // Si viene de las arenas (murio, termino la partida, salio del FFA) no se abre.
        if (!plugin.isLobbyWorld(p.getWorld()) || plugin.isPracticeWorld(e.getFrom())) return;
        String mode = cfg().getString("mostrar", "siempre").toLowerCase(Locale.ROOT);
        if (!cfg().getBoolean("enabled", true) || mode.equals("nunca") || mode.equals("primera-vez")) return;
        if (mode.equals("una-vez") && seen.contains(p.getUniqueId())) return;
        showLater(p);
    }

    /** Quieto mientras esta en el menu (puede mirar). */
    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!open.containsKey(e.getPlayer().getUniqueId())) return;
        Location from = e.getFrom(), to = e.getTo();
        if (from.getX() != to.getX() || from.getZ() != to.getZ() || from.getY() != to.getY()) {
            Location keep = from.clone();
            keep.setYaw(to.getYaw());
            keep.setPitch(to.getPitch());
            e.setTo(keep);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && open.containsKey(p.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (open.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        UUID owner = byEntity.get(e.getRightClicked().getUniqueId());
        if (owner == null && !open.containsKey(e.getPlayer().getUniqueId())) return;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND && open.containsKey(e.getPlayer().getUniqueId())) click(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttackEntity(PrePlayerAttackEntityEvent e) {
        UUID owner = byEntity.get(e.getAttacked().getUniqueId());
        if (owner == null && !open.containsKey(e.getPlayer().getUniqueId())) return;
        e.setCancelled(true);
        if (open.containsKey(e.getPlayer().getUniqueId())) click(e.getPlayer());
    }

    /** En el menu los items no hacen nada: el clic va a la pantalla. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent e) {
        if (!open.containsKey(e.getPlayer().getUniqueId())) return;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND) click(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() == PlayerAnimationType.ARM_SWING && open.containsKey(e.getPlayer().getUniqueId())) click(e.getPlayer());
    }

    // ---------------- /bienvenida ----------------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Text.error(sender, "Solo jugadores.");
            return true;
        }
        if (args.length > 0 && p.hasPermission("practice.admin")) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("aqui")) {
                spot = p.getLocation().clone();
                spot.setPitch(0f);
                YamlConfiguration y = new YamlConfiguration();
                y.set("mundo", spot.getWorld().getName());
                y.set("x", spot.getX());
                y.set("y", spot.getY());
                y.set("z", spot.getZ());
                y.set("yaw", (double) spot.getYaw());
                y.set("pitch", 0.0);
                SafeFiles.write(plugin, spotFile, y.saveToString());
                Text.ok(p, "Menu principal guardado aqui: los jugadores aparecen en este punto y la pantalla sale hacia donde miras.");
                return true;
            }
            if (sub.equals("quitar")) {
                spot = null;
                SafeFiles.write(plugin, spotFile, "");
                Text.ok(p, "Punto quitado: el menu sale donde este el jugador.");
                return true;
            }
        }
        if (isOpen(p)) {
            close(p, true);
            plugin.lobby().sendToLobby(p);
            return true;
        }
        if (plugin.matches().isInMatch(p.getUniqueId()) || plugin.ffa().isIn(p.getUniqueId())) {
            Text.error(p, "No puedes abrir el menu principal en una partida.");
            return true;
        }
        show(p);
        return true;
    }
}
