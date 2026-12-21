package com.lostworld.practice.gui;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.arena.Arena;
import com.lostworld.practice.arena.ArenaManager;
import com.lostworld.practice.kit.BlockRule;
import com.lostworld.practice.kit.DeathDrops;
import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.match.MatchType;
import com.lostworld.practice.util.Items;
import com.lostworld.practice.util.Text;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Menus de administracion: arenas (modos por clic, soltar items, activar, bordes, tp)
 * y reglas de cada modo (kit). Cada clic guarda al momento.
 */
public final class AdminMenus {

    private AdminMenus() {}

    private static final ItemStack FILLER = Items.make(Material.GRAY_STAINED_GLASS_PANE, " ", null, null);

    private static int gridSlot(int i) { return 10 + (i / 7) * 9 + (i % 7); }

    private static String onOff(boolean v) { return v ? "<green>SI" : "<red>NO"; }

    private static ItemStack toggle(boolean on, String name, List<String> lore) {
        return Items.make(on ? Material.LIME_DYE : Material.GRAY_DYE, name, lore, null);
    }

    private static List<String> lore(String... lines) { return new ArrayList<>(List.of(lines)); }

    // =====================================================================
    //  Arenas
    // =====================================================================

    public static void arenaList(PracticePlugin plugin, Player p) {
        List<Arena> arenas = new ArrayList<>(plugin.arenas().all());
        arenas.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        if (arenas.isEmpty()) {
            Text.error(p, "No hay arenas. Crea una con /practice arena create <nombre>.");
            return;
        }
        int shown = Math.min(arenas.size(), 28);
        Menu menu = new Menu(Text.mm("<dark_green>Arenas"), 6);
        for (int i = 0; i < shown; i++) {
            Arena a = arenas.get(i);
            Material icon = !a.enabled() ? Material.RED_TERRACOTTA : a.busy() ? Material.YELLOW_TERRACOTTA : Material.GRASS_BLOCK;
            List<String> l = lore(
                    "<gray>Modos: <white>" + (a.isSkyWars() ? "<aqua>mapa de SkyWars" : a.isGeneral() ? "general (todos los que no tienen arena propia)" : String.join(", ", a.groups())),
                    "<gray>Estado: " + (!a.enabled() ? "<red>desactivada" : a.busy() ? "<yellow>en uso" : "<green>activa"),
                    "<gray>Esquinas: " + onOff(a.hasRegion()),
                    "<gray>Soltar items al morir: <white>" + arenaDropsLabel(a),
                    "",
                    "<yellow>Clic para configurar");
            menu.set(gridSlot(i), Items.make(icon, "<white>" + a.name(), l, null), pl -> arenaPage(plugin, pl, a));
        }
        if (arenas.size() > shown) {
            menu.set(4, Items.make(Material.PAPER, "<yellow>Hay " + arenas.size() + " arenas",
                    lore("<gray>Solo caben 28 en el menu.", "<gray>Las demas: <white>/practice arena menu <nombre>"), null), null);
        }
        menu.set(49, Items.make(Material.BOOK, "<gold>Reglas de los modos", lore("<gray>Romper, construir, soltar items...", "<yellow>Clic para abrir"), null),
                pl -> kitList(plugin, pl));
        menu.fill(FILLER);
        menu.open(p);
    }

    private static String arenaDropsLabel(Arena a) {
        return a.deathDrops() == null ? "lo que diga cada modo" : a.deathDrops().label();
    }

    /** Modos que se pueden asignar: el grupo de cada kit jugable, mas los que ya tenga la arena. */
    private static Map<String, List<Kit>> groupChoices(PracticePlugin plugin, Arena a) {
        Map<String, List<Kit>> out = new LinkedHashMap<>();
        List<Kit> kits = new ArrayList<>(plugin.kits().all());
        kits.sort((x, y) -> x.name().compareToIgnoreCase(y.name()));
        for (Kit k : kits) {
            if (!k.hasItems() || plugin.events().isEventKit(k.name())) continue;
            out.computeIfAbsent(ArenaManager.groupOf(k), g -> new ArrayList<>()).add(k);
        }
        for (String g : a.groups()) out.computeIfAbsent(g, x -> new ArrayList<>());
        return out;
    }

    public static void arenaPage(PracticePlugin plugin, Player p, Arena a) {
        if (plugin.arenas().get(a.name()) == null) { // la borraron mientras el menu estaba abierto
            arenaList(plugin, p);
            return;
        }
        Menu menu = new Menu(Text.mm("<dark_green>Arena: " + a.name()), 6);

        menu.set(4, Items.make(Material.MAP, "<white>" + a.name(), lore(
                "<gray>Modos: <white>" + (a.isGeneral() ? "general" : String.join(", ", a.groups())),
                "<gray>Esquinas: " + onOff(a.hasRegion()) + (a.hasRegion() && !a.is3D() ? " <yellow>(misma altura: sin techo ni piso)" : ""),
                "<gray>Sirve para 1v1: " + onOff(plugin.arenas().usable(a, MatchType.UNRANKED_1V1))
                        + " <gray>party: " + onOff(plugin.arenas().usable(a, MatchType.PARTY_SPLIT))
                        + " <gray>ffa: " + onOff(plugin.arenas().usable(a, MatchType.PARTY_FFA)),
                "",
                "<gray>Activa un modo para que sus partidas usen esta arena.",
                "<gray>Sin ningun modo = arena general.",
                "<gray>Un modo con arenas propias solo juega en esas."), null), null);

        // ---- modos (grupos) ----
        // un mapa de SkyWars solo lo usa SkyWars: los modos no aplican
        Map<String, List<Kit>> choices = a.isSkyWars() ? new LinkedHashMap<>() : groupChoices(plugin, a);
        if (a.isSkyWars()) {
            menu.set(22, Items.make(Material.FEATHER, "<aqua>Mapa de SkyWars", lore(
                    "<gray>Islas: <white>" + a.islands().size() + " <gray>Cofres: <white>" + a.chests().size(),
                    "<gray>Este mapa solo se usa para SkyWars,",
                    "<gray>asi que los modos de duelo no aplican aqui.",
                    "<gray>Se configura con los comandos de SkyWars (ver GUIA-SKYWARS.md)."), null), null);
        }
        int i = 0;
        for (Map.Entry<String, List<Kit>> e : choices.entrySet()) {
            if (i >= 21) break;
            String group = e.getKey();
            List<Kit> kits = e.getValue();
            boolean on = a.hasGroup(group);
            List<String> names = new ArrayList<>();
            for (Kit k : kits) names.add(k.name());
            List<String> l = lore(
                    on ? "<green>Activo en esta arena" : "<gray>No activo",
                    "<gray>Kits: <white>" + (names.isEmpty() ? "ninguno (grupo viejo)" : String.join(", ", names)),
                    "",
                    on ? "<yellow>Clic para quitar" : "<yellow>Clic para activar");
            ItemStack icon = on && !kits.isEmpty()
                    ? Items.make(kits.get(0).icon(), "<green>" + group, l, null)
                    : toggle(on, (on ? "<green>" : "<gray>") + group, l);
            menu.set(gridSlot(i), icon, pl -> {
                if (a.hasGroup(group)) a.removeGroup(group);
                else a.addGroup(group);
                plugin.arenas().save();
                arenaPage(plugin, pl, a);
            });
            i++;
        }

        // ---- fila de abajo ----
        menu.set(45, Items.make(Material.ARROW, "<gray>Volver a las arenas", null, null), pl -> arenaList(plugin, pl));

        menu.set(46, Items.make(Material.BARRIER, "<red>Quitar todos los modos", lore(
                "<gray>La arena queda como general.", "<yellow>Clic para limpiar"), null), pl -> {
            a.clearGroups();
            plugin.arenas().save();
            arenaPage(plugin, pl, a);
        });

        menu.set(47, Items.make(Material.CHEST, "<gold>Soltar items al morir", lore(
                "<gray>Ahora: <white>" + arenaDropsLabel(a),
                "",
                "<gray>Si se sueltan, el que mata recoge las gaps,",
                "<gray>flechas y todo lo del muerto.",
                "<gray>\"lo que diga cada modo\" usa la regla del kit.",
                "",
                "<yellow>Clic para cambiar"), null), pl -> {
            DeathDrops d = a.deathDrops();
            a.setDeathDrops(d == null ? DeathDrops.NEVER : d == DeathDrops.ALWAYS ? null : d.next());
            plugin.arenas().save();
            arenaPage(plugin, pl, a);
        });

        menu.set(48, toggle(a.enabled(), a.enabled() ? "<green>Arena activa" : "<red>Arena desactivada",
                lore("<yellow>Clic para " + (a.enabled() ? "desactivar" : "activar"))), pl -> {
            a.setEnabled(!a.enabled());
            plugin.arenas().save();
            arenaPage(plugin, pl, a);
        });

        menu.set(50, Items.make(Material.BLAZE_ROD, "<aqua>Ver bordes", lore("<gray>Particulas por 15 segundos."), null), pl -> {
            pl.closeInventory();
            if (!a.hasRegion()) {
                Text.error(pl, "Esta arena no tiene esquinas. Usa /practice arena wand " + a.name());
                return;
            }
            plugin.arenas().showOutline(pl, a, 15);
            Text.ok(pl, "Mostrando los bordes de <white>" + a.name() + "</white> por 15 segundos.");
        });

        menu.set(51, Items.make(Material.ENDER_PEARL, "<aqua>Ir a la arena", null, null), pl -> {
            pl.closeInventory();
            Location l = a.centerLocation();
            if (l == null) Text.error(pl, "La arena no tiene puntos definidos (o su mundo no esta cargado).");
            else pl.teleport(l);
        });

        menu.set(53, Items.make(Material.BOOK, "<gold>Reglas de los modos", null, null), pl -> kitList(plugin, pl));
        menu.fill(FILLER);
        menu.open(p);
    }

    // =====================================================================
    //  Reglas de cada modo (kit)
    // =====================================================================

    public static void kitList(PracticePlugin plugin, Player p) {
        List<Kit> kits = new ArrayList<>(plugin.kits().all());
        kits.sort((x, y) -> x.name().compareToIgnoreCase(y.name()));
        if (kits.isEmpty()) {
            Text.error(p, "No hay kits todavia.");
            return;
        }
        int shown = Math.min(kits.size(), 28);
        Menu menu = new Menu(Text.mm("<gold>Reglas de los modos"), 6);
        for (int i = 0; i < shown; i++) {
            Kit k = kits.get(i);
            List<String> l = lore(
                    "<gray>Romper: <white>" + k.breakable().describe() + " <gray>Construir: " + onOff(k.canPlace()),
                    "<gray>Soltar items al morir: <white>" + k.deathDrops().label(),
                    "<gray>Arenas: <white>" + ArenaManager.groupOf(k));
            if (!k.hasItems()) l.add("<red>Sin items guardados");
            if (plugin.events().isEventKit(k.name())) l.add("<gold>Kit de evento");
            l.add("");
            l.add("<yellow>Clic para configurar");
            menu.set(gridSlot(i), Items.make(k.icon(), k.display(), l, null), pl -> kitRules(plugin, pl, k));
        }
        menu.set(49, Items.make(Material.GRASS_BLOCK, "<dark_green>Arenas", lore("<yellow>Clic para abrir"), null), pl -> arenaList(plugin, pl));
        menu.fill(FILLER);
        menu.open(p);
    }

    private static BlockRule nextRule(BlockRule r) {
        return switch (r.mode()) {
            case NONE -> BlockRule.PLACED;
            case PLACED -> BlockRule.ALL;
            case ALL, LIST -> BlockRule.NONE;
        };
    }

    private static String ruleLabel(BlockRule r) {
        return switch (r.mode()) {
            case NONE -> "<red>Nada";
            case PLACED -> "<yellow>Solo bloques puestos en la partida";
            case ALL -> "<green>Todo (menos borde e irrompibles)";
            case LIST -> "<aqua>Lista: " + r.describe();
        };
    }

    public static void kitRules(PracticePlugin plugin, Player p, Kit k) {
        if (plugin.kits().get(k.name()) == null) {
            kitList(plugin, p);
            return;
        }
        Menu menu = new Menu(Text.mm("<gold>Reglas: " + k.name()), 6);
        Consumer<Player> refresh = pl -> {
            plugin.kits().save();
            kitRules(plugin, pl, k);
        };

        menu.set(4, Items.make(k.icon(), k.display(), lore(
                "<gray>Cada clic se guarda al momento.",
                "<gray>Las partidas que ya empezaron siguen con las reglas de antes."), null), null);

        menu.set(10, Items.make(Material.IRON_PICKAXE, "<white>Romper bloques", lore(
                "<gray>Ahora: " + ruleLabel(k.breakable()),
                "<gray>Los bloques que pone un jugador siempre se pueden romper.",
                "", "<yellow>Clic: nada > solo puestos > todo"), null), pl -> {
            k.setBreakable(nextRule(k.breakable()));
            refresh.accept(pl);
        });

        menu.set(11, Items.make(Material.BRICKS, "<white>Construir", lore(
                "<gray>Ahora: " + (k.placeableSetting() == null ? "<white>automatico (" + (k.canPlace() ? "<green>si" : "<red>no") + "<white>, segun romper)"
                        : onOff(k.placeableSetting())),
                "", "<yellow>Clic: automatico > si > no"), null), pl -> {
            Boolean v = k.placeableSetting();
            k.setPlaceable(v == null ? Boolean.TRUE : v ? Boolean.FALSE : null);
            refresh.accept(pl);
        });

        menu.set(12, Items.make(Material.TNT, "<white>Explosiones rompen", lore(
                "<gray>Ahora: " + ruleLabel(k.explodable()),
                "<gray>TNT, cristales, anclas de respawn.",
                "", "<yellow>Clic: nada > solo puestos > todo"), null), pl -> {
            k.setExplodable(nextRule(k.explodable()));
            refresh.accept(pl);
        });

        menu.set(13, toggle(k.protectBorder(), "<white>Proteger el borde", lore(
                "<gray>Ahora: " + onOff(k.protectBorder()),
                "<gray>Las paredes, piso y techo del cuboide no se rompen.",
                "", "<yellow>Clic para cambiar")), pl -> {
            k.setProtectBorder(!k.protectBorder());
            refresh.accept(pl);
        });

        menu.set(14, Items.make(Material.CHEST, "<gold>Soltar items al morir", lore(
                "<gray>Ahora: <white>" + k.deathDrops().label(),
                "<gray>El que mata recoge las gaps y todo lo del muerto.",
                "<gray>Una arena puede cambiar esto en su propio menu.",
                "", "<yellow>Clic: nunca > solo party > siempre"), null), pl -> {
            k.setDeathDrops(k.deathDrops().next());
            refresh.accept(pl);
        });

        menu.set(15, toggle(k.itemDrop(), "<white>Tirar items con Q", lore(
                "<gray>Ahora: " + onOff(k.itemDrop()), "", "<yellow>Clic para cambiar")), pl -> {
            k.setItemDrop(!k.itemDrop());
            refresh.accept(pl);
        });

        menu.set(16, toggle(k.enderPearls(), "<white>Perlas de ender", lore(
                "<gray>Ahora: " + onOff(k.enderPearls()), "", "<yellow>Clic para cambiar")), pl -> {
            k.setEnderPearls(!k.enderPearls());
            refresh.accept(pl);
        });

        menu.set(19, toggle(k.fallDamage(), "<white>Dano por caida", lore(
                "<gray>Ahora: " + onOff(k.fallDamage()), "", "<yellow>Clic para cambiar")), pl -> {
            k.setFallDamage(!k.fallDamage());
            refresh.accept(pl);
        });

        menu.set(20, toggle(k.hunger(), "<white>Hambre", lore(
                "<gray>Ahora: " + onOff(k.hunger()), "", "<yellow>Clic para cambiar")), pl -> {
            k.setHunger(!k.hunger());
            refresh.accept(pl);
        });

        menu.set(21, toggle(k.naturalRegen(), "<white>Regeneracion natural", lore(
                "<gray>Ahora: " + onOff(k.naturalRegen()), "<gray>Apagada = UHC (solo gaps y pociones curan).",
                "", "<yellow>Clic para cambiar")), pl -> {
            k.setNaturalRegen(!k.naturalRegen());
            refresh.accept(pl);
        });

        menu.set(22, Items.make(Material.GRASS_BLOCK, "<white>Modo de juego", lore(
                "<gray>Ahora: <white>" + k.gamemode().name(), "", "<yellow>Clic: SURVIVAL > ADVENTURE"), null), pl -> {
            k.setGamemode(k.gamemode() == GameMode.SURVIVAL ? GameMode.ADVENTURE : GameMode.SURVIVAL);
            refresh.accept(pl);
        });

        String group = ArenaManager.groupOf(k);
        List<String> arenas = new ArrayList<>();
        for (Arena a : plugin.arenas().all()) if (a.hasGroup(group)) arenas.add(a.name());
        menu.set(23, Items.make(Material.NAME_TAG, "<white>Arenas de este modo", lore(
                "<gray>Grupo: <white>" + group,
                "<gray>Arenas con este modo: <white>" + (arenas.isEmpty() ? "ninguna (usa las generales)" : String.join(", ", arenas)),
                "<gray>Para compartir arenas entre kits:",
                "<white>/practice kit set " + k.name() + " arena-group <grupo>",
                "", "<yellow>Clic para ir al menu de arenas"), null), pl -> arenaList(plugin, pl));

        {
            Boolean st = k.stunSetting();
            boolean def = plugin.getConfig().getBoolean("stun.por-defecto", true);
            String now = st == null ? "<white>AUTO <gray>(config: " + onOff(def) + "<gray>)" : onOff(st);
            menu.set(24, Items.make(st == null ? Material.STONE_AXE : (st ? Material.GOLDEN_AXE : Material.WOODEN_AXE), "<gold>Stun (hacha + espada)", lore(
                    "<gray>Ahora: " + now,
                    "<gray>Al romper el escudo con hacha se quita la",
                    "<gray>inmunidad de 10 ticks: el remate entra al instante.",
                    "", "<yellow>Clic: auto > SI > NO"), null), pl -> {
                k.setStun(st == null ? Boolean.TRUE : (st ? Boolean.FALSE : null));
                refresh.accept(pl);
            });
        }

        menu.set(45, Items.make(Material.ARROW, "<gray>Volver a los modos", null, null), pl -> kitList(plugin, pl));
        menu.fill(FILLER);
        menu.open(p);
    }
}
