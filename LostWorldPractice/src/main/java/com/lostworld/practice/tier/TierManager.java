package com.lostworld.practice.tier;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.Text;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class TierManager {

    private final PracticePlugin plugin;
    private final List<Tier> tiers = new ArrayList<>();

    public TierManager(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        tiers.clear();
        for (Map<?, ?> m : plugin.getConfig().getMapList("tiers.list")) {
            try {
                String id = String.valueOf(m.get("id"));
                String name = m.get("name") != null ? String.valueOf(m.get("name")) : id;
                String tag = m.get("tag") != null ? String.valueOf(m.get("tag")) : id;
                String color = m.get("color") != null ? String.valueOf(m.get("color")) : "white";
                int min = (m.get("min-elo") instanceof Number n) ? n.intValue() : 0;
                tiers.add(new Tier(id, name, tag, color, min));
            } catch (Exception ex) {
                plugin.getLogger().warning("Tier invalido en config.yml: " + ex.getMessage());
            }
        }
        if (tiers.isEmpty()) tiers.add(new Tier("IRON", "Hierro", "♦", "#9d9d9d", 0));
        tiers.sort(Comparator.comparingInt(Tier::minElo));
    }

    public Tier forElo(int elo) {
        Tier best = tiers.get(0);
        for (Tier t : tiers) {
            if (elo >= t.minElo()) best = t;
        }
        return best;
    }

    /** ELO que define el tier mostrado: el de un kit concreto, o (por defecto) el ELO GLOBAL. */
    public int displayElo(UUID id) {
        String kit = plugin.getConfig().getString("tiers.display-kit", "");
        if (kit != null && !kit.isBlank()) return plugin.stats().elo(id, kit);
        return plugin.stats().globalElo(id);
    }

    public Tier byId(String key) {
        for (Tier t : tiers) {
            if (t.id().equalsIgnoreCase(key) || t.name().equalsIgnoreCase(key)) return t;
        }
        return null;
    }

    public List<Tier> all() { return tiers; }

    public Tier tierOf(UUID id) { return forElo(displayElo(id)); }

    public Tier tierForKit(UUID id, String kit) { return forElo(plugin.stats().elo(id, kit)); }

    /**
     * Actualiza el nombre del jugador en la lista (tab): nombre + tier. nameColor se usa para los
     * equipos del Party Split (null = color normal). Si TAB pisa esto, usa los placeholders.
     */
    public void refresh(Player p, NamedTextColor nameColor) {
        if (plugin.tabList() != null && plugin.tabList().tabOn()) {
            plugin.tabList().applyListName(p, nameColor); // rango + nombre + tier (tablist.nombre)
            return;
        }
        boolean showTag = plugin.getConfig().getBoolean("tiers.tab-native", true);
        if (!showTag) {
            p.playerListName(nameColor == null ? null : Component.text(p.getName(), nameColor));
            return;
        }
        Component name = Component.text(p.getName(), nameColor != null ? nameColor : NamedTextColor.WHITE);
        p.playerListName(name.append(Component.text(" ")).append(Text.mm(tierOf(p.getUniqueId()).mini())));
    }

    public void refreshAll() {
        for (Player p : Bukkit.getOnlinePlayers()) refresh(p, null);
    }
}
