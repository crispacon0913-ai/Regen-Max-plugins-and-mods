package com.lostworld.practicelite.lobby;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.util.Items;
import com.lostworld.practicelite.util.LocRef;
import com.lostworld.practicelite.util.PlayerUtil;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class LobbyManager {

    private record Def(String id, ItemStack item, int slot, boolean enabled) {}

    private static final String[] IDS = {"unranked", "ranked", "ffa", "skywars", "party", "cosmetics", "pro", "kiteditor", "spectate", "leavequeue"};

    private final PracticePlugin plugin;
    private final Map<String, Def> defs = new LinkedHashMap<>();

    public LobbyManager(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        defs.clear();
        ConfigurationSection root = plugin.getConfig().getConfigurationSection("lobby.items");
        for (String id : IDS) {
            ConfigurationSection s = root == null ? null : root.getConfigurationSection(id);
            Material defMat;
            String defName;
            int defSlot;
            List<String> defLore;
            switch (id) {
                case "unranked" -> { defMat = Material.IRON_SWORD; defName = "<aqua><bold>Cola Unranked"; defSlot = 0;
                    defLore = List.of("<gray>Pelea 1v1 sin afectar tu ELO.", "<yellow>Clic derecho para elegir kit"); }
                case "ranked" -> { defMat = Material.DIAMOND_SWORD; defName = "<gold><bold>Cola Ranked"; defSlot = 1;
                    defLore = List.of("<gray>Mejor de 3 rondas. Sube tu ELO.", "<yellow>Clic derecho para elegir kit"); }
                case "ffa" -> { defMat = Material.NETHERITE_AXE; defName = "<red><bold>FFA"; defSlot = 2;
                    defLore = List.of("<gray>Arena siempre abierta: entra y sal", "<gray>cuando quieras.", "<yellow>Clic derecho para entrar"); }
                case "skywars" -> { defMat = Material.FEATHER; defName = "<yellow><bold>SkyWars"; defSlot = 3;
                    defLore = List.of("<gray>Islas, cofres y el ultimo en pie gana.", "<yellow>Clic derecho para entrar a la cola"); }
                case "party" -> { defMat = Material.NAME_TAG; defName = "<light_purple><bold>Party"; defSlot = 4;
                    defLore = List.of("<gray>Juega con tus amigos (Split o FFA).", "<gray>Hasta 6 jugadores.", "<yellow>Clic derecho para abrir"); }
                case "cosmetics" -> { defMat = Material.SMITHING_TABLE; defName = "<gold><bold>Menu y forja"; defSlot = 5;
                    defLore = List.of("<gray>Tu perfil, tu armadura forjada", "<gray>y la forja de trims.", "<yellow>Clic derecho para abrir"); }
                case "pro" -> { defMat = Material.NETHER_STAR; defName = "<gradient:#ffd700:#ff8c00><bold>Version Pro"; defSlot = 7;
                    defLore = List.of("<gray>Eventos, mapas y modos ilimitados,", "<gray>tops por modo, hologramas y mas.", "<yellow>Clic derecho para ver"); }
                case "kiteditor" -> { defMat = Material.ANVIL; defName = "<green><bold>Editor de kits"; defSlot = 6;
                    defLore = List.of("<gray>Reordena tus kits a tu gusto.", "<yellow>Clic derecho para abrir"); }
                case "spectate" -> { defMat = Material.ENDER_EYE; defName = "<aqua><bold>Espectar"; defSlot = 8; // en cola lo tapa "Salir de la cola"
                    defLore = List.of("<gray>Mira las partidas en curso.", "<yellow>Clic derecho para abrir"); }
                default -> { defMat = Material.RED_DYE; defName = "<red><bold>Salir de la cola"; defSlot = 8;
                    defLore = List.of("<gray>Cancela la busqueda de partida."); }
            }
            boolean enabled = s == null || s.getBoolean("enabled", true);
            int slot = s == null ? defSlot : s.getInt("slot", defSlot);
            Material mat = defMat;
            if (s != null && s.getString("material") != null) {
                Material m = Material.matchMaterial(s.getString("material"));
                if (m != null) mat = m;
            }
            String name = s == null ? defName : s.getString("name", defName);
            List<String> lore = s != null && !s.getStringList("lore").isEmpty() ? s.getStringList("lore") : defLore;
            defs.put(id, new Def(id, Items.make(mat, name, lore, id), slot, enabled));
        }
    }

    public Location lobbyLocation() {
        LocRef ref = plugin.arenas().lobbyRef();
        if (ref != null) {
            Location l = ref.toLocation();
            if (l != null) return l;
        }
        World w = Bukkit.getWorld(plugin.lobbyWorldName());
        return w == null ? null : w.getSpawnLocation();
    }

    /** Estado limpio de lobby + items, SIN teletransportar. */
    public void prepare(Player p) {
        if (!plugin.isBypass(p)) p.setGameMode(GameMode.SURVIVAL);
        PlayerUtil.reset(p);
        giveItems(p);
    }

    /** Teletransporta al lobby PvP y deja al jugador listo. */
    public void sendToLobby(Player p) {
        Location l = lobbyLocation();
        if (l == null) {
            plugin.getLogger().warning("El mundo de lobby '" + plugin.lobbyWorldName() + "' no esta cargado.");
        } else {
            p.teleport(l);
        }
        prepare(p);
    }

    /** Solo cuando el jugador cae al vacio del lobby. */
    public void teleportToLobby(Player p) {
        Location l = lobbyLocation();
        if (l != null) {
            p.setFallDistance(0f);
            p.teleport(l);
        }
    }

    public void giveItems(Player p) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(new ItemStack[4]);
        p.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
        boolean queued = plugin.queues().isQueued(p.getUniqueId());
        boolean inParty = plugin.parties().get(p.getUniqueId()) != null;
        for (Def d : defs.values()) {
            if (!d.enabled()) continue;
            if (d.id().equals("leavequeue") && !queued) continue;
            // en party se juega desde el menu de party: no se muestran las colas individuales
            if (inParty && (d.id().equals("unranked") || d.id().equals("ranked") || d.id().equals("ffa")
                    || d.id().equals("skywars"))) continue;
            if (d.id().equals("skywars") && !plugin.skywars().enabled()) continue;
            if (d.id().equals("pro") && !plugin.pro().showLobbyItem()) continue;
            if (d.slot() < 0 || d.slot() > 8) continue;
            p.getInventory().setItem(d.slot(), d.item().clone());
        }
        p.getInventory().setHeldItemSlot(0);
        p.updateInventory();
    }
}
