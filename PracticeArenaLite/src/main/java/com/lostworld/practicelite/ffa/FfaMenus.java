package com.lostworld.practicelite.ffa;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.gui.Menu;
import com.lostworld.practicelite.kit.Kit;
import com.lostworld.practicelite.util.Items;
import com.lostworld.practicelite.util.LocRef;
import com.lostworld.practicelite.util.Text;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Menus del FFA: el de los jugadores (elegir arena) y el de administracion
 * (cada opcion de la arena se cambia con un clic y se guarda al momento).
 */
public final class FfaMenus {

    private FfaMenus() {}

    private static final ItemStack FILLER = Items.make(Material.GRAY_STAINED_GLASS_PANE, " ", null, null);

    private static int gridSlot(int i) { return 10 + (i / 7) * 9 + (i % 7); }

    private static String onOff(boolean v) { return v ? "<green>SI" : "<red>NO"; }

    private static List<String> lore(String... lines) { return new ArrayList<>(List.of(lines)); }

    private static String time(int seconds) {
        if (seconds <= 0) return "nunca";
        if (seconds % 60 == 0) return (seconds / 60) + " min";
        return seconds >= 60 ? (seconds / 60) + " min " + (seconds % 60) + "s" : seconds + "s";
    }

    private static int next(int current, int... values) {
        for (int v : values) if (v > current) return v;
        return values[0];
    }

    private static <E extends Enum<E>> E next(E current) {
        E[] all = current.getDeclaringClass().getEnumConstants();
        return all[(current.ordinal() + 1) % all.length];
    }

    // =====================================================================
    //  Jugadores: elegir arena
    // =====================================================================

    public static void select(PracticePlugin plugin, Player p) {
        FfaManager ffa = plugin.ffa();
        List<FfaArena> list = new ArrayList<>();
        for (FfaArena a : ffa.all()) if (a.enabled()) list.add(a);
        if (list.isEmpty()) {
            Text.error(p, "No hay arenas FFA abiertas ahora mismo.");
            return;
        }
        int shown = Math.min(list.size(), 28);
        int rows = Math.min(6, (shown - 1) / 7 + 3);
        Menu menu = new Menu(Text.mm("<red><bold>FFA</bold> <dark_gray>- elige arena"), rows);
        for (int i = 0; i < shown; i++) {
            FfaArena a = list.get(i);
            boolean ready = ffa.playable(a);
            List<String> l = lore(
                    "<gray>Modo: <white>" + a.mode().display(),
                    "<gray>Jugando: <white>" + a.players().size() + (a.maxPlayers() > 0 ? "/" + a.maxPlayers() : ""),
                    "",
                    "<gray>Al matar: <white>" + killLine(a),
                    "<gray>Botin del muerto: <white>" + a.loot().label(),
                    "<gray>Romper bloques: <white>" + a.breakRule().label(),
                    "<gray>Reset del mapa: <white>" + (a.resetSeconds() > 0 ? "cada " + time(a.resetSeconds()) : "no"),
                    "");
            l.add(ready ? "<yellow>Clic para entrar" : "<red>Todavia no esta lista");
            menu.set(gridSlot(i), Items.make(FfaManager.iconOf(a), a.display(), l, null), pl -> {
                pl.closeInventory();
                ffa.join(pl, a);
            });
        }
        menu.open(p);
    }

    private static String killLine(FfaArena a) {
        List<String> parts = new ArrayList<>();
        if (a.refillOnKill()) parts.add("kit renovado");
        else if (a.healOnKill()) parts.add("vida completa");
        if (a.loot() == FfaArena.Loot.ASESINO) parts.add("te quedas su botin");
        return parts.isEmpty() ? "nada extra" : String.join(", ", parts);
    }

    // =====================================================================
    //  Administracion
    // =====================================================================

    public static void adminList(PracticePlugin plugin, Player p) {
        List<FfaArena> list = new ArrayList<>(plugin.ffa().all());
        if (list.isEmpty()) {
            Text.error(p, "No hay arenas FFA. Crea una con <white>/practice ffa create NOMBRE crystal|nethpot|uhc</white>.");
            return;
        }
        int shown = Math.min(list.size(), 28);
        Menu menu = new Menu(Text.mm("<dark_red>Arenas FFA"), 6);
        for (int i = 0; i < shown; i++) {
            FfaArena a = list.get(i);
            String problem = a.problem(plugin.ffa().kitOf(a));
            menu.set(gridSlot(i), Items.make(FfaManager.iconOf(a), a.display() + " <dark_gray>(" + a.name() + ")", lore(
                    "<gray>Modo: <white>" + a.mode().display(),
                    "<gray>Estado: " + (!a.enabled() ? "<red>cerrada" : problem != null ? "<red>" + problem : "<green>abierta"),
                    "<gray>Jugando: <white>" + a.players().size(),
                    "",
                    "<yellow>Clic para configurar"), null), pl -> arenaPage(plugin, pl, a));
        }
        menu.fill(FILLER);
        menu.open(p);
    }

    public static void arenaPage(PracticePlugin plugin, Player p, FfaArena a) {
        FfaManager ffa = plugin.ffa();
        if (ffa.get(a.name()) != a) {
            adminList(plugin, p);
            return;
        }
        Menu menu = new Menu(Text.mm("<dark_red>FFA: " + a.name()), 6);
        Consumer<Player> reopen = pl -> {
            ffa.save();
            arenaPage(plugin, pl, a);
        };
        String problem = a.problem(ffa.kitOf(a));

        // ---- fila 1: estado general ----
        menu.set(4, Items.make(FfaManager.iconOf(a), a.display(), lore(
                "<gray>Nombre interno: <white>" + a.name(),
                "<gray>Estado: " + (!a.enabled() ? "<red>cerrada" : problem != null ? "<red>" + problem : "<green>abierta"),
                "<gray>Jugando: <white>" + a.players().size(),
                "<gray>Cuboide: " + onOff(a.hasRegion()) + " <gray>Spawns: <white>" + a.spawns().size()
                        + " <gray>Centro: " + onOff(a.center() != null),
                "<gray>Bloques cambiados ahora: <white>" + a.blocks().size(),
                "",
                "<gray>Nombre visible: <white>/practice ffa display " + a.name() + " TEXTO",
                "<yellow>Clic con un item en la mano = usarlo de icono"), null), pl -> {
            ItemStack hand = pl.getInventory().getItemInMainHand();
            if (hand.getType().isAir()) {
                Text.info(pl, "Ponte en la mano el item que quieres de icono y haz clic de nuevo.");
                return;
            }
            a.icon = hand.getType();
            reopen.accept(pl);
        });
        menu.set(0, toggle(a.enabled(), "<white>Arena abierta", lore(
                "<gray>Cerrada = nadie puede entrar", "<gray>(los que estan adentro salen al lobby)", "", "<yellow>Clic para cambiar")), pl -> {
            a.enabled = !a.enabled;
            if (!a.enabled) ffa.kickAll(a, "<red>La arena FFA se cerro.");
            reopen.accept(pl);
        });
        menu.set(8, Items.make(a.mode().icon(), "<white>Modo: " + a.mode().color() + a.mode().display(), lore(
                "<gray>Cambia el nombre del modo y aplica", "<gray>sus valores de fabrica (botin, bloques, reset...).",
                "<gray>El kit, los spawns y el cuboide no se tocan.", "", "<yellow>Clic para pasar al siguiente modo"), null), pl -> {
            a.mode = next(a.mode);
            a.mode.applyDefaults(a);
            reopen.accept(pl);
        });

        // ---- fila 2: kill y muerte ----
        menu.set(10, Items.make(Material.CHEST, "<white>Kit: <yellow>" + a.kitLabel(), lore(
                "<gray>Con lo que aparece cada jugador.", "", "<yellow>Clic para elegir"), null), pl -> kitPage(plugin, pl, a));
        menu.set(11, Items.make(Material.HOPPER, "<white>Botin del muerto: <yellow>" + a.loot().label(), lore(
                "<gray>NADA = no suelta nada (NethPot)",
                "<gray>SUELO = sus items caen donde murio",
                "<gray>ASESINO = el que lo mato se queda todo (UHC)", "", "<yellow>Clic para cambiar"), null), pl -> {
            a.loot = next(a.loot);
            reopen.accept(pl);
        });
        menu.set(12, toggle(a.refillOnKill(), "<white>Renovar kit al matar", lore(
                "<gray>El asesino recibe el kit completo", "<gray>desde cero (pociones, totems...) y vida llena.", "", "<yellow>Clic para cambiar")), pl -> {
            a.refillOnKill = !a.refillOnKill;
            reopen.accept(pl);
        });
        menu.set(13, toggle(a.healOnKill(), "<white>Curar al matar", lore(
                "<gray>El asesino recupera toda la vida", "<gray>(sin tocar su inventario).", "", "<yellow>Clic para cambiar")), pl -> {
            a.healOnKill = !a.healOnKill;
            reopen.accept(pl);
        });
        menu.set(14, Items.make(Material.RESPAWN_ANCHOR, "<white>Al morir: <yellow>" + a.onDeath().label(), lore("", "<yellow>Clic para cambiar"), null), pl -> {
            a.onDeath = next(a.onDeath);
            reopen.accept(pl);
        });
        menu.set(15, Items.make(Material.SHIELD, "<white>Proteccion al aparecer: <yellow>" + time(a.spawnProtection()).replace("nunca", "no"), lore(
                "<gray>Nadie le puede pegar hasta que ataque", "<gray>o pase este tiempo.", "", "<yellow>Clic para cambiar"), null), pl -> {
            a.spawnProtection = next(a.spawnProtection, 0, 2, 3, 5, 10);
            reopen.accept(pl);
        });
        menu.set(16, Items.make(Material.IRON_SWORD, "<white>Tiempo de combate: <yellow>" + time(a.combatSeconds()).replace("nunca", "no"), lore(
                "<gray>Tras pegar o recibir un golpe no se puede", "<gray>salir con /salir durante este tiempo.",
                "<gray>Si se desconecta, cuenta como muerte.", "", "<yellow>Clic para cambiar"), null), pl -> {
            a.combatSeconds = next(a.combatSeconds, 0, 10, 15, 20, 30);
            reopen.accept(pl);
        });

        // ---- fila 3: bloques ----
        menu.set(19, Items.make(Material.DIAMOND_PICKAXE, "<white>Romper bloques: <yellow>" + a.breakRule().label(), lore(
                "<gray>NADA / solo PUESTOS por jugadores / TODO el mapa", "<gray>(Crystal = TODO). Todo se regenera con el reset.", "", "<yellow>Clic para cambiar"), null), pl -> {
            a.breakRule = next(a.breakRule);
            reopen.accept(pl);
        });
        menu.set(20, toggle(a.canPlace(), "<white>Poner bloques", lore("<gray>Obsidiana, cobble, agua, lava...", "", "<yellow>Clic para cambiar")), pl -> {
            a.place = !a.place;
            reopen.accept(pl);
        });
        menu.set(21, toggle(a.explosions(), "<white>Explosiones rompen bloques", lore("<gray>Cristales, anclas y TNT.", "", "<yellow>Clic para cambiar")), pl -> {
            a.explosions = !a.explosions;
            reopen.accept(pl);
        });
        menu.set(22, Items.make(Material.COBBLESTONE, "<white>Bloques puestos desaparecen: <yellow>" + (a.decaySeconds() > 0 ? "a los " + time(a.decaySeconds()) : "no"), lore(
                "<gray>Los bloques que pone un jugador se quitan", "<gray>solos tras este tiempo (util en UHC).", "", "<yellow>Clic para cambiar"), null), pl -> {
            a.decaySeconds = next(a.decaySeconds, 0, 15, 30, 60, 120, 300);
            reopen.accept(pl);
        });
        menu.set(23, toggle(a.dropBlocks, "<white>Bloques del mapa sueltan item", lore(
                "<gray>Si se rompe un bloque del mapa, cae su item.", "<gray>(Los puestos por jugadores siempre se recogen.)", "", "<yellow>Clic para cambiar")), pl -> {
            a.dropBlocks = !a.dropBlocks;
            reopen.accept(pl);
        });
        menu.set(24, toggle(a.protectBorder, "<white>Proteger bordes del cuboide", lore(
                "<gray>Paredes, piso y techo del cuboide", "<gray>nunca se rompen.", "", "<yellow>Clic para cambiar")), pl -> {
            a.protectBorder = !a.protectBorder;
            reopen.accept(pl);
        });

        // ---- fila 4: reset del mapa ----
        long left = ffa.secondsToReset(a);
        menu.set(28, Items.make(Material.CLOCK, "<white>Reset del mapa: <yellow>" + (a.resetSeconds() > 0 ? "cada " + time(a.resetSeconds()) : "no"), lore(
                "<gray>Regenera todos los bloques, limpia items", "<gray>y cristales, y mueve a los jugadores.",
                left >= 0 ? "<gray>Proximo en: <white>" + time((int) left) : "", "<gray>Tiempo exacto: <white>/practice ffa opcion " + a.name() + " reset 7m",
                "", "<yellow>Clic para cambiar"), null), pl -> {
            a.resetSeconds = next(a.resetSeconds, 0, 300, 600, 900, 1200, 1800);
            a.nextResetAt = a.resetSeconds > 0 ? System.currentTimeMillis() + a.resetSeconds * 1000L : 0L;
            reopen.accept(pl);
        });
        menu.set(29, Items.make(Material.COMPASS, "<white>En el reset van: <yellow>" + a.resetTarget().label(), lore(
                "<gray>SUPERFICIE = arriba de donde estaban (si estaban bajo tierra)",
                "<gray>CENTRO = al punto central", "<gray>SPAWNS = a un spawn al azar", "<gray>NINGUNO = no se mueven", "", "<yellow>Clic para cambiar"), null), pl -> {
            a.resetTarget = next(a.resetTarget);
            reopen.accept(pl);
        });
        menu.set(30, toggle(a.refillOnReset, "<white>Renovar kit en el reset", lore("", "<yellow>Clic para cambiar")), pl -> {
            a.refillOnReset = !a.refillOnReset;
            reopen.accept(pl);
        });
        menu.set(31, Items.make(Material.TNT, "<red>Resetear el mapa AHORA", lore("<gray>Bloques cambiados: <white>" + a.blocks().size(), "", "<yellow>Clic para resetear"), null), pl -> {
            ffa.resetMap(a, true);
            Text.ok(pl, "Reset del mapa de " + a.name() + " en marcha.");
            reopen.accept(pl);
        });
        menu.set(32, Items.make(Material.PLAYER_HEAD, "<white>Maximo de jugadores: <yellow>" + (a.maxPlayers() > 0 ? a.maxPlayers() : "sin limite"), lore("", "<yellow>Clic para cambiar"), null), pl -> {
            a.maxPlayers = next(a.maxPlayers, 0, 8, 12, 16, 24, 32, 50);
            reopen.accept(pl);
        });

        // ---- fila 5: reglas de pelea ----
        menu.set(37, toggle(a.hunger(), "<white>Hambre", lore("", "<yellow>Clic para cambiar")), pl -> {
            a.hunger = !a.hunger;
            reopen.accept(pl);
        });
        menu.set(38, toggle(a.naturalRegen(), "<white>Regeneracion natural", lore("<gray>NO = solo se cura con manzanas/pociones (UHC).", "", "<yellow>Clic para cambiar")), pl -> {
            a.naturalRegen = !a.naturalRegen;
            reopen.accept(pl);
        });
        menu.set(39, toggle(a.fallDamage(), "<white>Dano de caida", lore("", "<yellow>Clic para cambiar")), pl -> {
            a.fallDamage = !a.fallDamage;
            reopen.accept(pl);
        });
        menu.set(40, toggle(a.enderPearls(), "<white>Perlas de ender", lore("", "<yellow>Clic para cambiar")), pl -> {
            a.enderPearls = !a.enderPearls;
            reopen.accept(pl);
        });
        menu.set(41, toggle(a.itemDrop(), "<white>Tirar items (tecla Q)", lore("", "<yellow>Clic para cambiar")), pl -> {
            a.itemDrop = !a.itemDrop;
            reopen.accept(pl);
        });

        // ---- fila 6: lugares ----
        menu.set(45, Items.make(Material.BLAZE_ROD, "<white>Varita de esquinas", lore(
                "<gray>Clic izquierdo a un bloque = esquina 1", "<gray>Clic derecho = esquina 2",
                "<gray>Una esquina en el piso y otra en el techo.", "", "<yellow>Clic para recibirla"), null), pl -> {
            pl.closeInventory();
            pl.getInventory().addItem(wand(a));
            Text.ok(pl, "Varita de la arena FFA " + a.name() + " en tu inventario.");
        });
        menu.set(46, Items.make(Material.LIGHTNING_ROD, "<white>Poner el CENTRO aqui", lore(
                "<gray>Punto central (reset al centro y", "<gray>aparicion si no hay spawns).", "", "<yellow>Clic = tu posicion actual"), null), pl -> {
            a.center = LocRef.of(pl.getLocation());
            Text.ok(pl, "Centro de " + a.name() + " guardado.");
            reopen.accept(pl);
        });
        menu.set(47, Items.make(Material.RED_BED, "<white>Agregar SPAWN aqui <gray>(" + a.spawns().size() + ")", lore(
                "<gray>Cada jugador aparece en el spawn", "<gray>mas alejado de los demas.", "", "<yellow>Clic = tu posicion actual"), null), pl -> {
            a.spawns.add(LocRef.of(pl.getLocation()));
            Text.ok(pl, "Spawn #" + a.spawns().size() + " de " + a.name() + " guardado.");
            reopen.accept(pl);
        });
        menu.set(48, Items.make(Material.MAP, "<white>Ver / borrar spawns", lore("", "<yellow>Clic para abrir"), null), pl -> spawnPage(plugin, pl, a));
        menu.set(50, Items.make(Material.ENDER_PEARL, "<white>Ir a la arena", lore("<gray>Te lleva al centro (o al primer spawn).", "", "<yellow>Clic para ir"), null), pl -> {
            Location l = a.center() != null ? a.center().toLocation() : a.spawns().isEmpty() ? null : a.spawns().get(0).toLocation();
            pl.closeInventory();
            if (l == null) Text.error(pl, "La arena no tiene centro ni spawns todavia.");
            else pl.teleport(l);
        });
        menu.set(53, Items.make(Material.ARROW, "<gray>Volver", null, null), pl -> adminList(plugin, pl));
        menu.fill(FILLER);
        menu.open(p);
    }

    private static ItemStack toggle(boolean on, String name, List<String> lore) {
        List<String> l = new ArrayList<>();
        l.add(on ? "<green>Activado" : "<red>Desactivado");
        l.addAll(lore);
        return Items.make(on ? Material.LIME_DYE : Material.GRAY_DYE, name, l, null);
    }

    public static ItemStack wand(FfaArena a) {
        return Items.make(Material.BLAZE_ROD, "<gold>Varita FFA: <white>" + a.name(),
                List.of("<gray>Clic izquierdo = esquina 1", "<gray>Clic derecho = esquina 2"), FfaListener.WAND_PREFIX + a.name());
    }

    // ---------------- kit ----------------

    private static void kitPage(PracticePlugin plugin, Player p, FfaArena a) {
        List<Kit> kits = new ArrayList<>();
        for (Kit k : plugin.kits().all()) if (k.hasItems()) kits.add(k);
        kits.sort((x, y) -> x.name().compareToIgnoreCase(y.name()));
        Menu menu = new Menu(Text.mm("<dark_red>Kit de " + a.name()), 6);
        int shown = Math.min(kits.size(), 28);
        for (int i = 0; i < shown; i++) {
            Kit k = kits.get(i);
            boolean sel = (a.ownKit == null || !a.ownKit.hasItems()) && k.name().equalsIgnoreCase(a.kitName);
            menu.set(gridSlot(i), Items.make(k.icon(), (sel ? "<green>✔ " : "<white>") + k.name(), lore(
                    "<gray>Kit de kits.yml (respeta el editor de kits).", "", "<yellow>Clic para usarlo"), null), pl -> {
                a.kitName = k.name();
                a.ownKit = null;
                plugin.ffa().save();
                Text.ok(pl, "La arena " + a.name() + " usa el kit " + k.name() + ".");
                arenaPage(plugin, pl, a);
            });
        }
        menu.set(48, Items.make(Material.ENDER_CHEST, "<gold>Usar MI inventario como kit", lore(
                "<gray>Guarda lo que llevas puesto ahora", "<gray>(inventario, armadura y mano izquierda)",
                "<gray>como kit propio de esta arena.", "<gray>No aparece en las colas ni duelos.", "", "<yellow>Clic para guardar"), null), pl -> {
            Kit own = new Kit("ffa-" + a.name());
            own.setItems(pl.getInventory().getStorageContents(), pl.getInventory().getArmorContents(), pl.getInventory().getItemInOffHand());
            if (!own.hasItems()) {
                Text.error(pl, "Tu inventario esta vacio.");
                return;
            }
            a.ownKit = own;
            plugin.ffa().save();
            Text.ok(pl, "Kit propio de " + a.name() + " guardado.");
            arenaPage(plugin, pl, a);
        });
        menu.set(50, Items.make(Material.BARRIER, "<red>Quitar el kit propio", lore("<gray>Vuelve a usar el kit de kits.yml elegido.", "", "<yellow>Clic"), null), pl -> {
            a.ownKit = null;
            plugin.ffa().save();
            arenaPage(plugin, pl, a);
        });
        menu.set(53, Items.make(Material.ARROW, "<gray>Volver", null, null), pl -> arenaPage(plugin, pl, a));
        menu.fill(FILLER);
        menu.open(p);
    }

    // ---------------- spawns ----------------

    private static void spawnPage(PracticePlugin plugin, Player p, FfaArena a) {
        Menu menu = new Menu(Text.mm("<dark_red>Spawns de " + a.name()), 6);
        int shown = Math.min(a.spawns().size(), 28);
        for (int i = 0; i < shown; i++) {
            final int idx = i;
            LocRef r = a.spawns().get(i);
            menu.set(gridSlot(i), Items.make(Material.RED_BED, "<white>Spawn #" + (i + 1), lore(
                    String.format("<gray>%s %.1f %.1f %.1f", r.world(), r.x(), r.y(), r.z()), "", "<yellow>Clic para ir o borrar"), null),
                    pl -> spawnOptions(plugin, pl, a, idx));
        }
        menu.set(49, Items.make(Material.RED_BED, "<white>Agregar SPAWN aqui", lore("", "<yellow>Clic = tu posicion actual"), null), pl -> {
            a.spawns.add(LocRef.of(pl.getLocation()));
            plugin.ffa().save();
            spawnPage(plugin, pl, a);
        });
        menu.set(53, Items.make(Material.ARROW, "<gray>Volver", null, null), pl -> arenaPage(plugin, pl, a));
        menu.fill(FILLER);
        menu.open(p);
    }

    private static void spawnOptions(PracticePlugin plugin, Player p, FfaArena a, int idx) {
        if (idx >= a.spawns().size()) {
            spawnPage(plugin, p, a);
            return;
        }
        Menu menu = new Menu(Text.mm("<dark_red>Spawn #" + (idx + 1)), 3);
        menu.set(11, Items.make(Material.ENDER_PEARL, "<white>Ir", null, null), pl -> {
            Location l = a.spawns().get(idx).toLocation();
            pl.closeInventory();
            if (l != null) pl.teleport(l);
        });
        menu.set(13, Items.make(Material.COMPASS, "<white>Mover aqui", lore("<gray>Reemplaza este spawn por tu posicion."), null), pl -> {
            a.spawns.set(idx, LocRef.of(pl.getLocation()));
            plugin.ffa().save();
            spawnPage(plugin, pl, a);
        });
        menu.set(15, Items.make(Material.LAVA_BUCKET, "<red>Borrar", null, null), pl -> {
            a.spawns.remove(idx);
            plugin.ffa().save();
            spawnPage(plugin, pl, a);
        });
        menu.set(22, Items.make(Material.ARROW, "<gray>Volver", null, null), pl -> spawnPage(plugin, pl, a));
        menu.fill(FILLER);
        menu.open(p);
    }
}
