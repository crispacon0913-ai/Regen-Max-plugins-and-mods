package com.lostworld.practicelite.board;

import com.lostworld.practicelite.PracticePlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Oculta/muestra el scoreboard del plugin TAB para un jugador usando su API por reflexion
 * (asi el plugin compila y funciona aunque TAB no este instalado o cambie de version).
 */
public class TabHook {

    private final PracticePlugin plugin;
    private boolean available = false;
    private boolean warned = false;
    private Object api;
    private Method getPlayer;
    private Method getScoreboardManager;
    private Method setScoreboardVisible;
    private Method getNameTagManager;
    private boolean nameTagWarned = false;

    public TabHook(PracticePlugin plugin) {
        this.plugin = plugin;
        init();
    }

    private void init() {
        if (Bukkit.getPluginManager().getPlugin("TAB") == null) return;
        try {
            Class<?> apiClass = Class.forName("me.neznamy.tab.api.TabAPI");
            Class<?> tabPlayerClass = Class.forName("me.neznamy.tab.api.TabPlayer");
            Class<?> managerClass = Class.forName("me.neznamy.tab.api.scoreboard.ScoreboardManager");
            api = apiClass.getMethod("getInstance").invoke(null);
            getPlayer = apiClass.getMethod("getPlayer", UUID.class);
            getScoreboardManager = apiClass.getMethod("getScoreboardManager");
            setScoreboardVisible = managerClass.getMethod("setScoreboardVisible", tabPlayerClass, boolean.class, boolean.class);
            try {
                getNameTagManager = apiClass.getMethod("getNameTagManager");
            } catch (NoSuchMethodException ignored) {
                getNameTagManager = null;
            }
            available = api != null;
        } catch (Throwable t) {
            plugin.getLogger().warning("No se pudo conectar con la API de TAB (" + t.getClass().getSimpleName()
                    + "). Oculta el scoreboard de TAB en spawn/arenas desde la config de TAB (display-condition).");
        }
    }

    public boolean isAvailable() { return available; }

    /**
     * Color del nombre sobre la cabeza cuando el plugin TAB maneja los nametags (si no, TAB pisa los equipos
     * del scoreboard y los colores de equipo no se ven). colorCode = "&b", "&c"... o null para quitarlo.
     * TAB toma el color del nombre del ultimo color del prefijo.
     */
    public void setNameTagColor(Player p, String colorCode) {
        if (!available || getNameTagManager == null) return;
        try {
            Object manager = getNameTagManager.invoke(api);
            Object tabPlayer = getPlayer.invoke(api, p.getUniqueId());
            if (manager == null || tabPlayer == null) return; // la funcion de nametags de TAB esta apagada
            Method setPrefix = null;
            for (Method m : manager.getClass().getMethods()) {
                if (m.getName().equals("setPrefix") && m.getParameterCount() == 2) {
                    setPrefix = m;
                    break;
                }
            }
            if (setPrefix == null) return;
            setPrefix.invoke(manager, tabPlayer, colorCode);
        } catch (Throwable t) {
            if (!nameTagWarned) {
                nameTagWarned = true;
                plugin.getLogger().warning("TAB: no se pudo cambiar el color del nametag: " + t);
            }
        }
    }

    /** true si se pudo cambiar la visibilidad. */
    public boolean setVisible(Player p, boolean visible) {
        if (!available) return false;
        try {
            Object tabPlayer = getPlayer.invoke(api, p.getUniqueId());
            Object manager = getScoreboardManager.invoke(api);
            if (tabPlayer == null || manager == null) return false;
            setScoreboardVisible.invoke(manager, tabPlayer, visible, false);
            return true;
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                plugin.getLogger().warning("TAB: no se pudo cambiar la visibilidad del scoreboard: " + t);
            }
            return false;
        }
    }
}
