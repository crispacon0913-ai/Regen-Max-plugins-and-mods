package com.lostworld.practicelite.lite;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.gui.Menu;
import com.lostworld.practicelite.util.Items;
import com.lostworld.practicelite.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;

/** Avisos de la version Pro: /practice pro, funciones bloqueadas, limites y un anuncio opcional cada X minutos. */
public class ProUpsell {

    /** Lo que trae la Pro y no la Lite (se muestra en /practice pro y en el menu). */
    private static final String[][] FEATURES = {
            {"GRASS_BLOCK", "Arenas ilimitadas", "Sin tope de arenas de duelo, FFA ni mapas de SkyWars (aqui: 6 en total)"},
            {"GOLDEN_SWORD", "Modalidades ilimitadas", "Todos los kits que quieras (aqui: 7)"},
            {"NAME_TAG", "Party sin tope", "Tamano de party por rango (aqui: 6 para todos)"},
            {"NETHERITE_CHESTPLATE", "Forja completa", "18 patrones, 11 tintes y armadura completa (aqui: 3 patrones, 3 tintes y 3 piezas)"},
            {"PLAYER_HEAD", "Rangos con beneficios", "Rangos propios con chat, tab y nametags, e importacion desde LuckPerms"},
            {"AMETHYST_SHARD", "Economia y misiones", "Moneda propia, tienda, misiones de trims y efectos de kill, flecha y muerte"},
            {"NETHER_STAR", "Tops por modo", "ELO por kit, top de victorias y hologramas propios"},
            {"CROSSBOW", "Eventos", "Eventos por equipos con objetivos, intro y desembarco"},
            {"ANVIL", "Menus de admin", "Editor de arenas y kits por menu"},
    };

    private final PracticePlugin plugin;
    private BukkitTask task;

    public ProUpsell(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    public String link() { return plugin.getConfig().getString("pro.link", "https://modrinth.com/"); }

    private String linkTag() {
        String l = link().replace("'", "");
        return "<click:open_url:'" + l + "'><hover:show_text:'<gray>Abrir " + Text.escape(l) + "'><gold><u>" + Text.escape(l) + "</u></gold></hover></click>";
    }

    public boolean showLobbyItem() { return plugin.getConfig().getBoolean("pro.lobby-item", true); }

    public void start() {
        if (task != null) task.cancel();
        long min = plugin.getConfig().getLong("pro.anuncio-minutos", 45);
        if (min <= 0) return;
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (plugin.isLobbyWorld(p.getWorld())) hint(p);
            }
        }, min * 1200L, min * 1200L);
    }

    /** Una linea corta con el enlace. */
    public void hint(CommandSender s) {
        s.sendMessage(Text.mm(Text.PREFIX + "<gray>Este servidor usa <white>PracticeArena Lite</white>. Arenas y modos ilimitados, rangos, forja completa y mas en la "
                + "<gold><bold>Pro</bold></gold>: " + linkTag()));
    }

    public void info(CommandSender s) {
        s.sendMessage(Text.mm("<gradient:#ffd700:#ff8c00><bold>PracticeArena Pro</bold></gradient> <gray>- todo lo de la Lite y ademas:"));
        for (String[] f : FEATURES) {
            s.sendMessage(Text.mm(" <gold>✦</gold> <white>" + f[1] + "</white> <dark_gray>-</dark_gray> <gray>" + f[2]));
        }
        s.sendMessage(Text.mm("<gray>Consiguela aqui: " + linkTag()));
    }

    public void locked(CommandSender s, String feature) {
        s.sendMessage(Text.mm(Text.PREFIX + "<red>🔒 " + Text.escape(feature) + "</red> <gray>es de la version <gold><bold>Pro</bold></gold>. "
                + "Mira <white>/practice pro</white> o " + linkTag()));
    }

    public void limitReached(CommandSender s, String why) {
        s.sendMessage(Text.mm(Text.PREFIX + "<red>" + why));
        s.sendMessage(Text.mm(Text.PREFIX + "<gray>Sin limites en la version <gold><bold>Pro</bold></gold>: " + linkTag()));
    }

    /** Item "Version Pro" del lobby. */
    public void openMenu(Player p) {
        Menu menu = new Menu(Text.mm("<gold><bold>PracticeArena Pro"), 4);
        for (int i = 0; i < FEATURES.length; i++) {
            String[] f = FEATURES[i];
            Material m = Material.matchMaterial(f[0]);
            menu.set(9 + i, Items.make(m == null ? Material.PAPER : m, "<gold>" + f[1],
                    List.of("<gray>" + f[2], "", "<red>🔒 Solo en la version Pro"), null), null);
        }
        menu.set(31, Items.make(Material.NETHER_STAR, "<gradient:#ffd700:#ff8c00><bold>Conseguir la Pro",
                List.of("<gray>Clic y te mando el enlace al chat."), null), player -> {
            player.closeInventory();
            info(player);
        });
        menu.open(p);
    }
}
