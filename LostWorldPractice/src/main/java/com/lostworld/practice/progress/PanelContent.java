package com.lostworld.practice.progress;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.ffa.FfaStats;
import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.stats.StatsManager;
import com.lostworld.practice.tier.Tier;
import com.lostworld.practice.trim.TrimManager;
import com.lostworld.practice.util.Text;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Lo que muestra cada pestana de "Mi panel". Lo usan igual el panel holografico y el menu de cofre
 * (jugadores de Bedrock o /perfil menu): cada fila es un texto, un icono y una accion al hacer clic.
 */
public final class PanelContent {

    private PanelContent() {}

    public enum Tab {
        PERFIL("Perfil", Material.PLAYER_HEAD), ARMADURA("Armadura", Material.NETHERITE_CHESTPLATE), MISIONES("Misiones", Material.WRITABLE_BOOK),
        EFECTOS("Efectos", Material.BLAZE_POWDER), TIENDA("Tienda", Material.EMERALD);
        private final String label;
        private final Material icon;
        Tab(String label, Material icon) { this.label = label; this.icon = icon; }
        public String label() { return label; }
        public Material icon() { return icon; }
    }

    /** Fila: texto del panel (una linea), icono y descripcion para el menu de cofre, y que hace al clic (null = nada). */
    public record Row(String text, Material icon, List<String> lore, Consumer<Player> click, Object ref) {
        public Row(String text, Material icon, List<String> lore, Consumer<Player> click) { this(text, icon, lore, click, null); }
    }

    /** Estado de navegacion de un jugador. */
    public static final class Nav {
        public Tab tab = Tab.PERFIL;
        public int page = 0;
        public String trimPattern = null;
        public int effKind = 0;             // Efectos: 0 asesinatos, 1 flechas, 2 muertes
        public int shopSection = 0;         // Tienda: 0 asesinatos, 1 flechas, 2 muertes
        public String confirmBuy = null;
        public long confirmAt = 0L;

        public void go(Tab t) {
            tab = t;
            page = 0;
            trimPattern = null;
            confirmBuy = null;
        }
    }

    /** Contenido de una pestana: fila fija arriba (opcional) + filas que se paginan. */
    public record Page(Row header, List<Row> rows) {}

    public static Page build(PracticePlugin plugin, Player p, Nav nav, Runnable refresh) {
        return switch (nav.tab) {
            case PERFIL -> perfil(plugin, p, refresh);
            case ARMADURA -> trims(plugin, p, nav, refresh);
            case MISIONES -> new Page(null, misiones(plugin, p, nav, refresh, false));
            case EFECTOS -> efectos(plugin, p, nav, refresh);
            case TIENDA -> tienda(plugin, p, nav, refresh);
        };
    }

    // ---------------- perfil ----------------

    /** Kit con mas ELO del jugador (su modalidad mas fuerte), o null. */
    public static String[] bestMode(PracticePlugin plugin, UUID id) {
        StatsManager.PlayerStats ps = plugin.stats().peek(id);
        if (ps == null || ps.elo.isEmpty()) return null;
        Map.Entry<String, Integer> best = null;
        for (Map.Entry<String, Integer> e : ps.elo.entrySet()) {
            Kit k = plugin.kits().get(e.getKey());
            if (k == null || plugin.events().isEventKit(k.name())) continue;
            if (best == null || e.getValue() > best.getValue()) best = e;
        }
        if (best == null) return null;
        Kit k = plugin.kits().get(best.getKey());
        return new String[]{k == null ? best.getKey() : k.display(), String.valueOf(best.getValue())};
    }

    /** Lineas de estadisticas (columna izquierda del holograma y descripcion en el cofre). */
    public static List<String> statLines(PracticePlugin plugin, UUID id) {
        StatsManager.PlayerStats ps = plugin.stats().peek(id);
        FfaStats.Row fr = plugin.ffa().stats().peek(id);
        var sw = plugin.skywars().stats().peek(id);
        int rank = plugin.leaderboards().positionOf("global", id);
        List<String> out = new ArrayList<>();
        out.add("<gray>Top global: <white>" + (rank > 0 ? "#" + rank : "-"));
        out.add("<green>" + (ps == null ? 0 : ps.wins) + " V <dark_gray>· <red>" + (ps == null ? 0 : ps.losses) + " D");
        out.add("<gray>FFA <white>" + (fr == null ? 0 : fr.kills) + " kills <dark_gray>· <gold>racha " + (fr == null ? 0 : fr.bestStreak));
        out.add("<gray>SkyWars <yellow>" + (sw == null ? 0 : sw.wins) + " V");
        return out;
    }

    /** Ajustes que salen en Perfil, en el orden de "Configuracion visual". */
    static final String[][] SETTINGS = {
            {"panel-publico", "Holograma de perfil (lo ven otros)", "ENDER_EYE"},
            {"vista-armadura", "Vista de armadura", "ARMOR_STAND"},
            {"misiones-flotantes", "Misiones flotantes", "WRITABLE_BOOK"},
            {"mi-efecto", "Efectos de asesinato", "SKELETON_SKULL"},
            {"mi-muerte", "Efecto de muerte", "WITHER_SKELETON_SKULL"},
            {"mi-estela", "Particulas de flechas", "SPECTRAL_ARROW"},
            {"ver-efectos", "Ver efectos de otros", "GLASS"},
            {"ver-estelas", "Ver estelas de otros", "ARROW"},
            {"sonidos", "Sonidos del panel", "NOTE_BLOCK"},
    };

    public static String toggleMark(boolean on) {
        return on ? "<green><bold>■ ON" : "<red><bold>□ OFF";
    }

    private static Page perfil(PracticePlugin plugin, Player p, Runnable refresh) {
        UUID id = p.getUniqueId();
        Tier tier = plugin.tiers().tierOf(id);
        String[] best = bestMode(plugin, id);
        List<String> lore = new ArrayList<>();
        lore.add("<gray>Rango: " + tier.mini() + " <white>" + tier.name());
        lore.add("<gray>ELO global: <yellow>" + plugin.stats().globalElo(id));
        lore.add("<gray>Modalidad fuerte: <white>" + (best == null ? "-" : best[0] + " <yellow>" + best[1]));
        lore.addAll(statLines(plugin, id));
        lore.add("<gray>Trims: <white>" + plugin.progress().unlockedCount(p) + "/" + TrimManager.PATTERNS.size());
        Row header = new Row("<aqua><bold>⚙ Configuracion visual", Material.IRON_BLOCK, lore, null);
        ProgressManager pm = plugin.progress();
        List<Row> out = new ArrayList<>();
        for (String[] s : SETTINGS) {
            boolean on = pm.setting(p, s[0]);
            Material icon = Material.matchMaterial(s[2]);
            out.add(new Row("<white>" + s[1] + "  " + toggleMark(on),
                    icon == null ? Material.PAPER : icon, List.of(on ? "<green>Activado" : "<red>Desactivado", "<yellow>Clic para cambiar"), pl -> {
                pm.toggle(pl, s[0]);
                refresh.run();
            }));
        }
        return new Page(header, out);
    }

    private static Row info(String text, Material icon) { return new Row(text, icon, List.of(), null); }

    // ---------------- misiones ----------------

    private static List<Row> misiones(PracticePlugin plugin, Player p, Nav nav, Runnable refresh, boolean onlyLocked) {
        ProgressManager pm = plugin.progress();
        List<Mission> list = new ArrayList<>(pm.missions().values());
        list.sort(Comparator.comparingInt(m -> m.rarity().ordinal()));
        List<Row> out = new ArrayList<>();
        for (Mission m : list) {
            ProgressManager.State st = pm.state(p, m.pattern());
            if (onlyLocked && st != ProgressManager.State.LOCKED) continue;
            String name = m.rarity().color() + ProgressManager.cap(m.pattern()) + " <dark_gray>[" + m.rarity().display() + "]";
            String status;
            List<String> lore = new ArrayList<>();
            lore.add("<gray>" + m.text());
            switch (st) {
                case FREE, UNLOCKED -> status = "<green>✔ desbloqueado";
                case RANK -> status = "<gold>★ por tu rango";
                case ACTIVE -> {
                    List<String> parts = new ArrayList<>();
                    for (Map.Entry<String, Integer> r : m.requirements().entrySet()) {
                        int have = Math.min(r.getValue(), pm.progress(p, m, r.getKey()));
                        parts.add(have + "/" + r.getValue());
                        lore.add("<gray>" + ProgressManager.label(r.getKey()) + ": <white>" + have + "/" + r.getValue());
                    }
                    status = "<yellow>" + m.text() + " <white>" + String.join(" · ", parts);
                }
                default -> {
                    boolean confirming = m.pattern().equals(nav.confirmBuy) && System.currentTimeMillis() - nav.confirmAt < 4000;
                    status = confirming ? "<yellow><bold>¿Comprar por " + m.price() + " almas? Clic otra vez"
                            : "<aqua>" + m.price() + " almas <dark_gray>· <gray>" + m.text();
                    lore.add("<aqua>Precio: " + m.price() + " almas");
                    lore.add("<yellow>Clic para comprar la mision");
                }
            }
            Consumer<Player> click = st != ProgressManager.State.LOCKED ? null : pl -> {
                if (m.pattern().equals(nav.confirmBuy) && System.currentTimeMillis() - nav.confirmAt < 4000) {
                    nav.confirmBuy = null;
                    pm.buyMission(pl, m.pattern());
                } else {
                    nav.confirmBuy = m.pattern();
                    nav.confirmAt = System.currentTimeMillis();
                }
                refresh.run();
            };
            out.add(new Row(name + " " + status, plugin.trims().patternIcon(m.pattern()), lore, click));
        }
        return out;
    }

    // ---------------- tienda ----------------

    static final Cosmetic.Kind[] KINDS = {Cosmetic.Kind.KILL, Cosmetic.Kind.TRAIL, Cosmetic.Kind.DEATH};
    private static final String[] KIND_LABEL = {"Asesinatos", "Flechas", "Muertes"};
    private static final Material[] KIND_ICON = {Material.SKELETON_SKULL, Material.SPECTRAL_ARROW, Material.WITHER_SKELETON_SKULL};

    private static String kindBar(int sel) {
        StringBuilder sec = new StringBuilder();
        for (int i = 0; i < KIND_LABEL.length; i++) {
            if (i > 0) sec.append(" <dark_gray>• ");
            sec.append(i == sel ? "<aqua><bold>" + KIND_LABEL[i] + "</bold>" : "<gray>" + KIND_LABEL[i]);
        }
        return sec.toString();
    }

    private static String what(Cosmetic.Kind k) {
        return switch (k) {
            case KILL -> "<gray>Sale donde cae el rival que matas.";
            case TRAIL -> "<gray>Rastro de tus flechas y tridentes.";
            case DEATH -> "<gray>Sale donde mueres tu.";
        };
    }

    private static String tierTag(Cosmetic c) { return c.tier().color + "[" + c.tier().display + "]"; }

    private static Page tienda(PracticePlugin plugin, Player p, Nav nav, Runnable refresh) {
        ProgressManager pm = plugin.progress();
        PlayerProgress pp = pm.get(p.getUniqueId());
        int sel = Math.floorMod(nav.shopSection, KINDS.length);
        Cosmetic.Kind kind = KINDS[sel];
        Row header = new Row("<white>✦ " + pp.almas + " almas <dark_gray>| " + kindBar(sel) + " <yellow>(clic)", KIND_ICON[sel],
                List.of("<gray>Las almas se ganan jugando partidas", "<gray>y haciendo kills (tope " + pm.dailyCap(p) + " al dia).",
                        "<gray>Hoy llevas: <aqua>" + pm.earnedToday(p), "<yellow>Clic para cambiar de seccion"), pl -> {
            nav.shopSection = (sel + 1) % KINDS.length;
            nav.page = 0;
            nav.confirmBuy = null;
            refresh.run();
        });
        List<Row> rows = new ArrayList<>();
        String eq = pm.equipped(p, kind);
        for (Cosmetic c : pm.cosmetics(kind).values()) {
            boolean owned = pm.owns(p, c);
            boolean on = c.id().equals(eq);
            boolean confirming = c.ownedKey().equals(nav.confirmBuy) && System.currentTimeMillis() - nav.confirmAt < 4000;
            String status = on ? "<green>✔ puesto" : owned ? "<green>tuyo <dark_gray>· <yellow>clic para ponerlo"
                    : c.exclusive() ? "<gold>★ Solo en la tienda del servidor"
                    : confirming ? "<yellow><bold>¿Comprar por " + c.price() + "? Clic otra vez"
                    : "<aqua>" + c.price() + " almas";
            List<String> lore = new ArrayList<>();
            lore.add(tierTag(c));
            lore.add(what(kind));
            lore.add(owned ? "<gray>Ya es tuyo" : c.exclusive() ? "<gold>Exclusivo de la tienda" : "<aqua>Precio: " + c.price() + " almas");
            Consumer<Player> click = c.exclusive() && !owned ? pl -> pm.clickCosmetic(pl, c) : pl -> {
                if (!pm.owns(pl, c) && !(c.ownedKey().equals(nav.confirmBuy) && System.currentTimeMillis() - nav.confirmAt < 4000)) {
                    nav.confirmBuy = c.ownedKey();
                    nav.confirmAt = System.currentTimeMillis();
                } else {
                    nav.confirmBuy = null;
                    pm.clickCosmetic(pl, c);
                }
                refresh.run();
            };
            rows.add(new Row(tierTag(c) + " " + c.name() + " <dark_gray>· " + status, c.icon(), lore, click, c));
        }
        return new Page(header, rows);
    }

    private static Page efectos(PracticePlugin plugin, Player p, Nav nav, Runnable refresh) {
        ProgressManager pm = plugin.progress();
        int sel = Math.floorMod(nav.effKind, KINDS.length);
        Cosmetic.Kind kind = KINDS[sel];
        Row header = new Row(kindBar(sel) + " <yellow>(clic)", KIND_ICON[sel], List.of("<yellow>Clic para cambiar de seccion"), pl -> {
            nav.effKind = (sel + 1) % KINDS.length;
            nav.page = 0;
            refresh.run();
        });
        List<Row> rows = new ArrayList<>();
        String eq = pm.equipped(p, kind);
        for (Cosmetic c : pm.cosmetics(kind).values()) {
            if (!pm.owns(p, c)) continue;
            boolean on = c.id().equals(eq);
            rows.add(new Row(tierTag(c) + " " + c.name() + "  " + toggleMark(on), c.icon(), List.of(what(kind), "<yellow>Clic para " + (on ? "quitarlo" : "ponerlo")), pl -> {
                pm.clickCosmetic(pl, c);
                refresh.run();
            }, c));
        }
        if (rows.isEmpty()) rows.add(new Row("<gray>Todavia no tienes ninguno <dark_gray>· <yellow>clic para ir a la Tienda", Material.EMERALD,
                List.of("<yellow>Clic para ir a la Tienda"), pl -> {
            nav.go(Tab.TIENDA);
            nav.shopSection = sel;
            refresh.run();
        }));
        return new Page(header, rows);
    }

    // ---------------- trims ----------------

    /** v2.1: con la forja, la pestana Armadura es el inventario (comprar trims y tintes, cambiar piezas, ir a la forja). */
    private static Page inventario(PracticePlugin plugin, Player p, Nav nav, Runnable refresh) {
        var fm = plugin.forge();
        ProgressManager pm = plugin.progress();
        UUID id = p.getUniqueId();
        Row header = new Row("<gold>⚒ Ir a la forja <dark_gray>· <aqua>✦ " + pm.get(id).almas + " almas <dark_gray>· <gray>fragmentos " + fm.fragments(id) + "/" + fm.fusionCost(),
                Material.ANVIL, List.of("<gray>Compra trims y tintes aqui,", "<gray>y crea cada pieza en una forja.", "<yellow>Clic para ir a la forja"), pl -> {
            pl.closeInventory();
            plugin.panels().close(pl);
            fm.sendToForge(pl);
        });
        List<Row> rows = new ArrayList<>();
        if (fm.rewardAvailable(p)) {
            rows.add(new Row("<gold><bold>🎁 Recompensa de bienvenida <yellow>(clic)", Material.CHEST, List.of("<white>2 trims y 2 tintes gratis"), pl -> {
                fm.claimReward(pl);
                refresh.run();
            }));
        }
        for (int i = 0; i < 4; i++) {
            int slot = i;
            List<String> owned = fm.pieces(id, i);
            String w = fm.wearing(id, i);
            rows.add(new Row("<white>" + com.lostworld.practice.forge.ForgeManager.SLOT_NAMES[i] + ": " + fm.pieceName(w) + " <dark_gray>(" + owned.size() + " forjadas)",
                    TrimManager.PREVIEW[i], List.of(owned.isEmpty() ? "<gray>Forja uno en la forja" : "<yellow>Clic para cambiar de pieza"), pl -> {
                fm.cycleWearing(pl, slot);
                refresh.run();
            }));
        }
        for (String pat : fm.sortedPatterns()) {
            Rarity r = fm.rarity(pat);
            boolean open = fm.unlocked(p, pat);
            int price = fm.trimPrice(r), have = fm.trims(id, pat);
            String key = "trim:" + pat;
            boolean confirming = key.equals(nav.confirmBuy) && System.currentTimeMillis() - nav.confirmAt < 4000;
            String status = !open ? "<red>🔒 bloqueado" : confirming ? "<yellow><bold>¿Comprar por " + price + "? Clic otra vez" : "<aqua>" + price + " almas";
            Mission m = pm.mission(pat);
            rows.add(new Row(r.color() + "Trim " + ProgressManager.cap(pat) + " <gray>x" + have + " <dark_gray>· " + status, tm(plugin).patternIcon(pat),
                    List.of("<gray>Tienes: <white>" + have, open ? "<yellow>Dos clics para comprar 1" : "<gray>Mision: " + (m == null ? "-" : m.text())), pl -> {
                if (!open) return;
                if (!key.equals(nav.confirmBuy) || System.currentTimeMillis() - nav.confirmAt >= 4000) {
                    nav.confirmBuy = key;
                    nav.confirmAt = System.currentTimeMillis();
                } else {
                    nav.confirmBuy = null;
                    fm.buyTrim(pl, pat);
                }
                refresh.run();
            }));
        }
        for (String mat : plugin.trims().availableMaterials()) {
            int price = fm.dyePrice(mat), have = fm.dyes(id, mat);
            String key = "tinte:" + mat;
            boolean confirming = key.equals(nav.confirmBuy) && System.currentTimeMillis() - nav.confirmAt < 4000;
            rows.add(new Row("<white>Tinte " + com.lostworld.practice.forge.ForgeManager.matName(mat) + " <gray>x" + have + " <dark_gray>· "
                    + (confirming ? "<yellow><bold>¿Comprar por " + price + "? Clic otra vez" : "<aqua>" + price + " almas"), plugin.trims().materialIcon(mat),
                    List.of("<gray>Tienes: <white>" + have, "<yellow>Dos clics para comprar 1"), pl -> {
                if (!key.equals(nav.confirmBuy) || System.currentTimeMillis() - nav.confirmAt >= 4000) {
                    nav.confirmBuy = key;
                    nav.confirmAt = System.currentTimeMillis();
                } else {
                    nav.confirmBuy = null;
                    fm.buyDye(pl, mat);
                }
                refresh.run();
            }));
        }
        return new Page(header, rows);
    }

    private static TrimManager tm(PracticePlugin plugin) { return plugin.trims(); }

    private static Page trims(PracticePlugin plugin, Player p, Nav nav, Runnable refresh) {
        if (plugin.forge() != null && plugin.forge().enabled()) return inventario(plugin, p, nav, refresh);
        TrimManager tm = plugin.trims();
        ProgressManager pm = plugin.progress();
        String curP = tm.pattern(p.getUniqueId());
        String curM = tm.material(p.getUniqueId());
        if (nav.trimPattern == null) {
            Row header = new Row("<gray>Tu trim: <white>" + (curP == null ? "ninguno" : ProgressManager.cap(curP) + " + " + ProgressManager.cap(curM))
                    + " <dark_gray>· <red>clic para quitarlo", Material.BARRIER, List.of("<yellow>Clic para quitar tu trim"), pl -> {
                tm.clear(pl.getUniqueId());
                refresh.run();
            });
            List<Row> rows = new ArrayList<>();
            List<Mission> list = new ArrayList<>(pm.missions().values());
            list.sort(Comparator.comparingInt(m -> m.rarity().ordinal()));
            for (Mission m : list) {
                boolean ok = tm.canUsePattern(p, m.pattern());
                String text = m.rarity().color() + ProgressManager.cap(m.pattern()) + " <dark_gray>[" + m.rarity().display() + "] "
                        + (m.pattern().equals(curP) ? "<green>✔ puesto" : ok ? "<yellow>clic para elegir color" : "<red>🔒 <gray>" + m.text());
                rows.add(new Row(text, tm.patternIcon(m.pattern()), List.of(ok ? "<yellow>Clic para elegir el material" : "<red>Desbloquealo en Misiones"), pl -> {
                    if (!tm.canUsePattern(pl, m.pattern())) {
                        Text.error(pl, "Ese patron esta bloqueado: compra su mision en la pestana Misiones.");
                        return;
                    }
                    nav.trimPattern = m.pattern();
                    nav.page = 0;
                    refresh.run();
                }));
            }
            return new Page(header, rows);
        }
        String pat = nav.trimPattern;
        Row header = new Row("<gray>◀ Volver <dark_gray>· <white>" + ProgressManager.cap(pat) + ": <gray>elige el material", Material.ARROW,
                List.of("<yellow>Clic para volver a los patrones"), pl -> {
            nav.trimPattern = null;
            nav.page = 0;
            refresh.run();
        });
        List<Row> rows = new ArrayList<>();
        for (String mat : tm.availableMaterials()) rows.add(dyeRow(plugin, p, nav, refresh, mat, pat));
        return new Page(header, rows);
    }

    // ---------------- trim actual ◀ ▶ ----------------

    /** Pasa al patron siguiente (dir 1) o anterior (dir -1) de los que puede usar; "ninguno" tambien cuenta. */
    public static void cycleTrim(PracticePlugin plugin, Player p, int dir) {
        if (plugin.forge() != null && plugin.forge().enabled()) {
            Text.info(p, "Ahora cada pieza se forja aparte: abre el <white>Inventario</white> y ve a la <white>forja</white>.");
            return;
        }
        TrimManager tm = plugin.trims();
        List<String> opts = new ArrayList<>();
        opts.add(null);
        List<Mission> list = new ArrayList<>(plugin.progress().missions().values());
        list.sort(Comparator.comparingInt(m -> m.rarity().ordinal()));
        for (Mission m : list) if (tm.canUsePattern(p, m.pattern())) opts.add(m.pattern());
        for (String pat : TrimManager.PATTERNS) if (!opts.contains(pat) && plugin.progress().mission(pat) == null && tm.canUsePattern(p, pat)) opts.add(pat);
        String cur = tm.pattern(p.getUniqueId());
        int i = Math.max(0, opts.indexOf(cur));
        String next = opts.get(Math.floorMod(i + dir, opts.size()));
        if (next == null) {
            tm.clear(p.getUniqueId());
            return;
        }
        String mat = tm.material(p.getUniqueId());
        if (mat == null || !tm.canUseMaterial(p, mat)) {
            mat = null;
            for (String m : tm.availableMaterials()) if (tm.canUseMaterial(p, m)) { mat = m; break; }
        }
        if (mat == null) {
            Text.error(p, "Primero compra un tinte (color) en la Tienda → Tintes.");
            return;
        }
        tm.set(p.getUniqueId(), next, mat);
    }

    public static String trimName(PracticePlugin plugin, UUID id) {
        if (plugin.forge() != null && plugin.forge().enabled()) return "<white>" + plugin.forge().forgedCount(id) + "<gray>/4 piezas forjadas";
        String pat = plugin.trims().pattern(id);
        if (pat == null) return "<gray>Sin trim";
        Mission m = plugin.progress().mission(pat);
        return (m == null ? "<white>" : m.rarity().color()) + ProgressManager.cap(pat) + " <gray>+ <white>" + (plugin.trims().material(id) == null ? "-" : ProgressManager.cap(plugin.trims().material(id)));
    }

    // ---------------- tintes ----------------

    /** Fila de un tinte: si no lo tiene, se compra con dos clics; si lo tiene y hay patron, se pone. */
    private static Row dyeRow(PracticePlugin plugin, Player p, Nav nav, Runnable refresh, String mat, String pattern) {
        TrimManager tm = plugin.trims();
        ProgressManager pm = plugin.progress();
        boolean ok = tm.canUseMaterial(p, mat);
        boolean on = pattern != null && pattern.equals(tm.pattern(p.getUniqueId())) && mat.equals(tm.material(p.getUniqueId()));
        int price = pm.dyePrice(mat);
        boolean buyable = !ok && price > 0 && !pm.ownsDye(p, mat);
        String key = "tinte:" + mat;
        boolean confirming = key.equals(nav.confirmBuy) && System.currentTimeMillis() - nav.confirmAt < 4000;
        String status;
        if (on) status = "<green>✔ puesto";
        else if (ok) status = pattern != null ? "<yellow>clic para ponerlo" : "<green>✔ comprado";
        else if (!buyable) status = "<red>🔒 requiere rango";
        else if (confirming) status = "<yellow><bold>¿Comprar por " + price + " almas? Clic otra vez";
        else status = "<aqua>" + price + " almas <gray>· clic para comprar";
        List<String> lore = new ArrayList<>();
        lore.add("<gray>Color del trim. Una vez comprado sirve con todos tus patrones.");
        if (buyable) lore.add("<aqua>Precio: " + price + " almas");
        return new Row("<white>" + ProgressManager.cap(mat) + " <dark_gray>· " + status, tm.materialIcon(mat), lore, pl -> {
            if (!tm.canUseMaterial(pl, mat)) {
                if (pm.dyePrice(mat) <= 0 || pm.ownsDye(pl, mat)) {
                    Text.error(pl, "Ese tinte requiere un rango superior.");
                    return;
                }
                if (!key.equals(nav.confirmBuy) || System.currentTimeMillis() - nav.confirmAt >= 4000) {
                    nav.confirmBuy = key;
                    nav.confirmAt = System.currentTimeMillis();
                    refresh.run();
                    return;
                }
                nav.confirmBuy = null;
                if (!pm.buyDye(pl, mat)) {
                    refresh.run();
                    return;
                }
            }
            if (pattern != null && tm.canUseMaterial(pl, mat)) {
                tm.set(pl.getUniqueId(), pattern, mat);
                pm.sound(pl, org.bukkit.Sound.ITEM_ARMOR_EQUIP_NETHERITE, 1f);
            }
            refresh.run();
        });
    }
}
