package com.lostworld.practice.gui;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.event.EventDef;
import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.match.Match;
import com.lostworld.practice.match.MatchType;
import com.lostworld.practice.party.Party;
import com.lostworld.practice.trim.TrimManager;
import com.lostworld.practice.util.Items;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public final class Menus {

    private Menus() {}

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static List<Kit> kitsWithItems(PracticePlugin plugin) {
        List<Kit> kits = new ArrayList<>();
        for (Kit k : plugin.kits().all()) if (k.hasItems()) kits.add(k);
        return kits;
    }

    /** Posicion i-esima en una cuadricula centrada (7 por fila, empezando en la fila 2). */
    private static int gridSlot(int i) { return 10 + (i / 7) * 9 + (i % 7); }

    // =====================================================================
    //  Selector de kit generico
    // =====================================================================

    public static void kitSelect(PracticePlugin plugin, Player p, String title, Consumer<Kit> onPick) {
        List<Kit> kits = kitsWithItems(plugin);
        kits.removeIf(k -> plugin.events().isEventKit(k.name())); // los kits de eventos no se juegan en colas ni duelos
        if (kits.isEmpty()) {
            Text.error(p, "Todavia no hay kits con items configurados.");
            return;
        }
        int shown = Math.min(kits.size(), 28);
        int rows = Math.min(6, (shown - 1) / 7 + 3);
        Menu menu = new Menu(Text.mm(title), rows);
        for (int i = 0; i < shown; i++) {
            Kit kit = kits.get(i);
            ItemStack icon = Items.make(kit.icon(), kit.display(), List.of("<gray>Clic para elegir"), null);
            menu.set(gridSlot(i), icon, player -> {
                player.closeInventory();
                onPick.accept(kit);
            });
        }
        menu.open(p);
    }

    // =====================================================================
    //  Tops de ELO (/elotop sin argumentos)
    // =====================================================================

    public static void tops(PracticePlugin plugin, Player p) {
        com.lostworld.practice.stats.Leaderboards lb = plugin.leaderboards();
        if (lb.lastRefresh() == 0L) lb.refresh();
        List<String> boards = new ArrayList<>(lb.expand(List.of("all-elo")));
        List<String> extra = lb.expand(List.of("wins", "sw"));
        int total = Math.min(boards.size() + extra.size(), 28);
        int rows = Math.min(6, Math.max(0, total - 1) / 7 + 3);
        Menu menu = new Menu(Text.mm("<gold><bold>Tops"), rows);
        int i = 0;
        for (String b : boards) {
            if (i >= total) break;
            Material icon = Material.NETHER_STAR;
            if (b.startsWith("elo_")) {
                Kit k = plugin.kits().get(b.substring(4));
                if (k != null) icon = k.icon();
            }
            menu.set(gridSlot(i++), topIcon(plugin, p, b, icon), null);
        }
        for (String b : extra) {
            if (i >= total) break;
            Material icon = switch (b) {
                case "wins" -> Material.GOLDEN_SWORD;
                case "sw_wins" -> Material.FEATHER;
                default -> Material.IRON_SWORD;
            };
            menu.set(gridSlot(i++), topIcon(plugin, p, b, icon), null);
        }
        if (i == 0) {
            Text.info(p, "Todavia no hay tops: juega una ranked para aparecer.");
            return;
        }
        menu.open(p);
    }

    private static ItemStack topIcon(PracticePlugin plugin, Player p, String board, Material icon) {
        com.lostworld.practice.stats.Leaderboards lb = plugin.leaderboards();
        List<String> lore = new ArrayList<>();
        lore.add("");
        String[] colors = {"<gold><bold>", "<white><bold>", "<#cd7f32><bold>"};
        for (int n = 1; n <= 10; n++) {
            com.lostworld.practice.stats.Leaderboards.Entry e = lb.at(board, n);
            if (e == null) break;
            String c = n <= 3 ? colors[n - 1] : "<gray>";
            String name = e.id().equals(p.getUniqueId()) ? "<green>" + Text.escape(e.name()) : "<white>" + Text.escape(e.name());
            lore.add(c + "#" + n + "</bold> " + name + " <dark_gray>- <yellow>" + e.value());
        }
        if (lore.size() == 1) lore.add("<gray>Nadie todavia");
        lore.add("");
        int pos = lb.positionOf(board, p.getUniqueId());
        lore.add("<gray>Tu puesto: <white>" + (pos == 0 ? "-" : "#" + pos));
        return Items.make(icon == null ? Material.PAPER : icon, "<gold><bold>Top " + lb.displayName(board), lore, null);
    }

    // =====================================================================
    //  Editor de kits (menu de entrada) y trims
    // =====================================================================

    public static void editorHome(PracticePlugin plugin, Player p) {
        List<Kit> kits = kitsWithItems(plugin);
        boolean trims = plugin.trims().enabled();
        if (kits.isEmpty() && !trims) {
            Text.error(p, "Todavia no hay kits con items configurados.");
            return;
        }
        int shown = Math.min(kits.size(), 21);
        int gridRows = shown == 0 ? 1 : (shown - 1) / 7 + 1;
        int rows = Math.min(6, gridRows + 2 + (trims ? 1 : 0));
        Menu menu = new Menu(Text.mm("<green>Editor de kits"), rows);

        for (int i = 0; i < shown; i++) {
            Kit kit = kits.get(i);
            ItemStack icon = Items.make(kit.icon(), kit.display(),
                    List.of("<gray>Reordena los items de este kit.", "<yellow>Clic para editar"), null);
            menu.set(gridSlot(i), icon, player -> new KitEditorMenu(plugin, player, kit).open(player));
        }

        if (trims) {
            boolean allowed = plugin.trims().canUseAny(p);
            List<String> lore = allowed
                    ? List.of("<gray>Elige el patron y material de tu armadura.", "<yellow>Clic para personalizar")
                    : List.of("<gray>Personaliza el trim de tu armadura.", "<red>🔒 Requiere un rango superior");
            menu.set(rows * 9 - 5, Items.make(Material.NETHERITE_CHESTPLATE, "<light_purple><bold>Trims de armadura", lore, null),
                    player -> {
                        if (!plugin.trims().canUseAny(player)) {
                            Text.error(player, "Los trims requieren un rango superior.");
                            return;
                        }
                        trimPatterns(plugin, player);
                    });
        }
        menu.open(p);
    }

    public static void trimPatterns(PracticePlugin plugin, Player p) {
        TrimManager tm = plugin.trims();
        List<String> patterns = tm.availablePatterns();
        String current = tm.pattern(p.getUniqueId());
        Menu menu = new Menu(Text.mm("<light_purple>Trims: elige el patron"), 6);

        int shown = Math.min(patterns.size(), 28);
        for (int i = 0; i < shown; i++) {
            String name = patterns.get(i);
            List<String> lore = new ArrayList<>();
            if (tm.canUsePattern(p, name)) lore.add("<yellow>Clic para elegir");
            else if (plugin.progress().enabled() && plugin.progress().mission(name) != null)
                lore.add("<red>🔒 Mision: <gray>" + plugin.progress().mission(name).text() + " <dark_gray>(Mi panel > Misiones)");
            else lore.add("<red>🔒 Requiere un rango superior");
            if (name.equals(current)) lore.add("<green>✔ Seleccionado");
            menu.set(gridSlot(i), Items.make(tm.patternIcon(name), "<white>" + cap(name), lore, null), player -> {
                if (!tm.canUsePattern(player, name)) {
                    Text.error(player, "Ese patron esta bloqueado: desbloquealo con su mision en Mi panel > Misiones (o con un rango).");
                    return;
                }
                trimMaterials(plugin, player, name);
            });
        }

        menu.set(45, Items.make(Material.ARROW, "<gray>Volver", List.of(), null), player -> editorHome(plugin, player));
        menu.set(49, Items.make(Material.BARRIER, "<red>Quitar trim", List.of("<gray>Tu armadura sale sin trim."), null), player -> {
            tm.clear(player.getUniqueId());
            player.closeInventory();
            Text.ok(player, "Trim eliminado.");
        });
        String curMat = tm.material(p.getUniqueId());
        menu.set(53, Items.make(Material.BOOK, "<aqua>Tu trim actual",
                List.of(current == null ? "<gray>Ninguno" : "<white>" + cap(current) + " <gray>+</gray> " + cap(curMat == null ? "?" : curMat)), null), null);
        menu.open(p);
    }

    private static void trimMaterials(PracticePlugin plugin, Player p, String pattern) {
        TrimManager tm = plugin.trims();
        List<String> materials = tm.availableMaterials();
        String current = tm.material(p.getUniqueId());
        Menu menu = new Menu(Text.mm("<light_purple>Trim " + cap(pattern) + ": material"), 5);

        int shown = Math.min(materials.size(), 14);
        for (int i = 0; i < shown; i++) {
            String name = materials.get(i);
            List<String> lore = new ArrayList<>();
            if (tm.canUseMaterial(p, name)) lore.add("<yellow>Clic para elegir");
            else if (plugin.progress() != null && plugin.progress().enabled() && plugin.progress().dyePrice(name) > 0)
                lore.add("<red>🔒 Tinte de <aqua>" + plugin.progress().dyePrice(name) + " almas <gray>(compralo en /perfil → Tienda)");
            else lore.add("<red>🔒 Requiere un rango superior");
            if (name.equals(current) && pattern.equals(tm.pattern(p.getUniqueId()))) lore.add("<green>✔ Seleccionado");
            menu.set(gridSlot(i), Items.make(tm.materialIcon(name), "<white>" + cap(name), lore, null), player -> {
                if (!tm.canUseMaterial(player, name)) {
                    Text.error(player, "Ese tinte esta bloqueado: compralo con almas en /perfil → Tienda → Tintes.");
                    return;
                }
                tm.set(player.getUniqueId(), pattern, name);
                player.closeInventory();
                Text.ok(player, "Trim guardado: <white>" + cap(pattern) + "</white> + <white>" + cap(name)
                        + "</white>. Se aplica a tu armadura en tus proximas partidas.");
            });
        }
        menu.set(36, Items.make(Material.ARROW, "<gray>Volver", List.of(), null), player -> trimPatterns(plugin, player));
        menu.open(p);
    }

    // =====================================================================
    //  Party
    // =====================================================================

    public static void party(PracticePlugin plugin, Player p) {
        Party party = plugin.parties().get(p.getUniqueId());
        Menu menu = new Menu(Text.mm("<light_purple>Party"), 3);

        if (party == null) {
            int max = plugin.parties().maxSize(p);
            menu.set(13, Items.make(Material.NAME_TAG, "<green><bold>Crear party",
                    List.of("<gray>Capacidad con tu rango: <white>" + max + " jugadores",
                            "<gray>Luego invita con <white>/party invite <jugador>"), null), player -> {
                player.closeInventory();
                plugin.parties().create(player);
            });
            menu.open(p);
            return;
        }

        List<String> lore = new ArrayList<>();
        lore.add("<gray>Miembros (" + party.members().size() + "/" + plugin.parties().maxSize(party) + "):");
        for (UUID id : party.members()) {
            Player m = Bukkit.getPlayer(id);
            String n = m != null ? m.getName() : "?";
            lore.add((party.isLeader(id) ? "<yellow>👑 " : "<white>• ") + n);
        }
        menu.set(4, Items.make(Material.BOOK, "<light_purple><bold>Tu party", lore, null), null);

        if (party.isLeader(p.getUniqueId())) {
            menu.set(10, Items.make(Material.DIAMOND_SWORD, "<aqua>Party Split <gray>(Azul vs Rojo)",
                    List.of("<gray>La party se divide en dos equipos.", "<yellow>Clic para elegir kit"), null), player ->
                    kitSelect(plugin, player, "<aqua>Party Split", kit ->
                            plugin.matches().startParty(player, kit, MatchType.PARTY_SPLIT)));
            menu.set(12, Items.make(Material.NETHERITE_AXE, "<red>Party FFA",
                    List.of("<gray>Todos contra todos en el centro.", "<yellow>Clic para elegir kit"), null), player ->
                    kitSelect(plugin, player, "<red>Party FFA", kit ->
                            plugin.matches().startParty(player, kit, MatchType.PARTY_FFA)));
            menu.set(14, Items.make(Material.BARRIER, "<red>Disolver party", List.of("<gray>Expulsa a todos y cierra la party."), null),
                    player -> {
                        player.closeInventory();
                        plugin.parties().disband(player);
                    });
        }
        menu.set(16, Items.make(Material.RED_DYE, "<red>Salir de la party", List.of(), null), player -> {
            player.closeInventory();
            plugin.parties().leave(player);
            plugin.lobby().giveItems(player);
        });
        menu.open(p);
    }

    // =====================================================================
    //  Espectar partidas
    // =====================================================================

    public static void spectate(PracticePlugin plugin, Player p) {
        List<Match> matches = new ArrayList<>(plugin.matches().all());
        Menu menu = new Menu(Text.mm("<aqua>Espectar partidas"), 6);

        if (matches.isEmpty()) {
            menu.set(22, Items.make(Material.BARRIER, "<red>No hay partidas activas",
                    List.of("<gray>Cuando alguien este peleando", "<gray>aparecera aqui. Pulsa Actualizar."), null), null);
        }
        int shown = Math.min(matches.size(), 28);
        for (int i = 0; i < shown; i++) {
            Match m = matches.get(i);
            List<String> lore = new ArrayList<>();
            lore.add("<gray>Modo: <white>" + m.modeName());
            lore.add("<gray>Estado: <white>" + m.statusLine());
            lore.add("<gray>Espectadores: <white>" + m.spectatorCount());
            lore.add("");
            List<String> names = m.participantNames();
            for (int n = 0; n < Math.min(names.size(), 6); n++) lore.add("<gray>• <white>" + Text.escape(names.get(n)));
            if (names.size() > 6) lore.add("<gray>... y " + (names.size() - 6) + " mas");
            lore.add("");
            lore.add("<yellow>Clic para espectar");
            menu.set(gridSlot(i), Items.make(m.kit().icon(), "<white>" + m.kit().display() + " <gray>- " + m.modeName(), lore, null),
                    player -> {
                        player.closeInventory();
                        plugin.matches().spectate(player, m);
                    });
        }
        if (matches.size() > shown) {
            menu.set(53, Items.make(Material.PAPER, "<gray>Hay " + (matches.size() - shown) + " partidas mas",
                    List.of("<gray>Usa /spectate NOMBRE para verlas."), null), null);
        }
        menu.set(49, Items.make(Material.CLOCK, "<green>Actualizar", List.of("<gray>Vuelve a cargar la lista."), null),
                player -> spectate(plugin, player));
        menu.open(p);
    }

    // =====================================================================
    //  Iniciar evento (hosts)
    // =====================================================================

    public static void eventStart(PracticePlugin plugin, Player p) {
        List<EventDef> defs = new ArrayList<>(plugin.events().all());
        if (defs.isEmpty()) {
            Text.error(p, "No hay eventos definidos todavia (se crean con /practice eventos create NOMBRE).");
            return;
        }
        int shown = Math.min(defs.size(), 28);
        int rows = Math.min(6, (shown - 1) / 7 + 3);
        Menu menu = new Menu(Text.mm("<gold>Iniciar evento"), rows);
        for (int i = 0; i < shown; i++) {
            EventDef d = defs.get(i);
            List<String> problems = plugin.events().problems(d);
            List<String> lore = new ArrayList<>();
            lore.add("<gray>Jugadores: <white>" + d.minPlayers + "-" + d.maxPlayers);
            lore.add("<gray>Respawns: <white>" + d.respawns);
            if (problems.isEmpty()) {
                lore.add("<yellow>Clic para abrir inscripciones");
            } else {
                lore.add("<red>Incompleto:");
                lore.add("<gray>" + problems.get(0));
            }
            menu.set(gridSlot(i), Items.make(problems.isEmpty() ? Material.CROSSBOW : Material.BARRIER, "<white>" + d.display, lore, null),
                    player -> {
                        player.closeInventory();
                        plugin.events().open(player, d);
                    });
        }
        menu.open(p);
    }
}
