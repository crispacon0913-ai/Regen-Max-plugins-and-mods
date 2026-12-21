package com.lostworld.practice.command;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.SafeFiles;
import com.lostworld.practice.util.Text;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Codigos de creador (v2.2.8): /santinator da almas gratis una sola vez por jugador.
 * Cantidad y mensaje en config.yml -> codigos-creador.<comando>. Quien ya lo uso queda en codigos-usados.yml.
 */
public class CreatorCodes implements CommandExecutor {

    private final PracticePlugin plugin;
    private final File file;
    private final YamlConfiguration used;

    public CreatorCodes(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "codigos-usados.yml");
        this.used = SafeFiles.load(plugin, file);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String code = command.getName().toLowerCase(Locale.ROOT);
        if (!(sender instanceof Player p)) {
            Text.error(sender, "Solo jugadores.");
            return true;
        }
        String base = "codigos-creador." + code + ".";
        if (!plugin.getConfig().getBoolean(base + "activado", true)) {
            Text.error(p, "Este codigo ya no esta disponible.");
            return true;
        }
        if (plugin.progress() == null || !plugin.progress().enabled()) {
            Text.error(p, "Las almas estan desactivadas en este momento.");
            return true;
        }
        List<String> list = new ArrayList<>(used.getStringList(code));
        String id = p.getUniqueId().toString();
        if (list.contains(id)) {
            Text.info(p, plugin.getConfig().getString(base + "ya-usado", "Ya usaste este codigo. ¡Gracias por apoyar!"));
            return true;
        }
        int almas = Math.max(0, plugin.getConfig().getInt(base + "almas", 200));
        list.add(id);
        used.set(code, list);
        SafeFiles.write(plugin, file, used.saveToString());
        plugin.progress().addAlmas(p, almas, "codigo /" + code);
        String msg = plugin.getConfig().getString(base + "mensaje",
                "<gold><bold>¡Codigo de Santinator!</bold></gold> <white>Recibiste <aqua>%almas% almas</aqua> para empezar. Compra trims y tintes en el <light_purple>Vestidor</light_purple>.");
        p.sendMessage(Text.mm(msg.replace("%almas%", String.valueOf(almas)).replace("%player%", p.getName())));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
        return true;
    }
}
