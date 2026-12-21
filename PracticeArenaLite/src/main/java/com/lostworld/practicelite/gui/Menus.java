package com.lostworld.practicelite.gui;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.kit.Kit;
import com.lostworld.practicelite.match.Match;
import com.lostworld.practicelite.match.MatchType;
import com.lostworld.practicelite.trim.TrimManager;
import com.lostworld.practicelite.util.Items;
import com.lostworld.practicelite.util.Text;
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
        com.lostworld.practicelite.stats.Leaderboards lb = plugin.leaderboards();
        if (lb.lastRefresh() == 0L) lb.refresh();
        Menu menu = new Menu(Text.mm("<gold><bold>Top ELO"), 3);
        menu.set(13, topIcon(plugin, p, "global", Material.NETHER_STAR), null);
        menu.set(15, Items.make(Material.GRAY_DYE, "<gray>Tops por modo, victorias, SkyWars...",
                List.of("<gray>Disponibles en la version <gold>Pro", "<yellow>Clic para ver"), null), player -> {
            player.closeInventory();
            plugin.pro().info(player);
        });
        menu.open(p);
    }

    private static ItemStack topIcon(PracticePlugin plugin, Player p, String board, Material icon) {
        com.lostworld.practicelite.stats.Leaderboards lb = plugin.leaderboards();
        List<String> lore = new ArrayList<>();
        lore.add("");
        String[] colors = {"<gold><bold>", "<white><bold>", "<#cd7f32><bold>"};
        for (int n = 1; n <= 10; n++) {
            com.lostworld.practicelite.stats.Leaderboards.Entry e = lb.at(board, n);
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
        if (kits.isEmpty()) {
            Text.error(p, "Todavia no hay kits con items configurados.");
            return;
        }
        int shown = Math.min(kits.size(), 21);
        int gridRows = (shown - 1) / 7 + 1;
        int rows = Math.min(6, gridRows + 2);
        Menu menu = new Menu(Text.mm("<green>Editor de kits"), rows);
        for (int i = 0; i < shown; i++) {
            Kit kit = kits.get(i);
            ItemStack icon = Items.make(kit.icon(), kit.display(),
                    List.of("<gray>Reordena los items de este kit.", "<yellow>Clic para editar"), null);
            menu.set(gridSlot(i), icon, player -> new KitEditorMenu(plugin, player, kit).open(player));
        }
        menu.open(p);
    }

    // =====================================================================
    //  Party
    // =====================================================================

    public static void party(PracticePlugin plugin, Player p) {
        com.lostworld.practicelite.party.Party party = plugin.parties().get(p.getUniqueId());
        Menu menu = new Menu(Text.mm("<light_purple>Party"), 3);

        if (party == null) {
            int max = plugin.parties().maxSize(p);
            menu.set(13, Items.make(Material.NAME_TAG, "<green><bold>Crear party",
                    List.of("<gray>Capacidad: <white>" + max + " jugadores",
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
}
