package com.lostworld.practice.lobby;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.Items;
import com.lostworld.practice.util.LocRef;
import com.lostworld.practice.util.PlayerUtil;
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

    private static final String[] IDS = {"unranked", "ranked", "ffa", "skywars", "party", "kiteditor", "spectate", "perfil", "leavequeue", "arcade"};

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
                    defLore = List.of("<gray>Arenas siempre abiertas: entra y sal", "<gray>cuando quieras (Crystal, NethPot, UHC).", "<yellow>Clic derecho para elegir arena"); }
                case "skywars" -> { defMat = Material.NETHER_STAR; defName = "<yellow><bold>SkyWars"; defSlot = 3;
                    defLore = List.of("<gray>Islas, cofres y el ultimo en pie gana.", "<yellow>Clic derecho para entrar a la cola"); }
                case "party" -> { defMat = Material.NAME_TAG; defName = "<light_purple><bold>Party"; defSlot = 4;
                    defLore = List.of("<gray>Crea o gestiona tu party.", "<yellow>Clic derecho para abrir"); }
                case "kiteditor" -> { defMat = Material.ANVIL; defName = "<green><bold>Editor de kits"; defSlot = 6;
                    defLore = List.of("<gray>Reordena tus kits a tu gusto.", "<yellow>Clic derecho para abrir"); }
                case "spectate" -> { defMat = Material.ENDER_EYE; defName = "<aqua><bold>Espectar"; defSlot = 7;
                    defLore = List.of("<gray>Mira las partidas en curso.", "<yellow>Clic derecho para abrir"); }
                case "perfil" -> { defMat = Material.AMETHYST_SHARD; defName = "<aqua><bold>Mi panel"; defSlot = 8;
                    defLore = List.of("<gray>Tu perfil, misiones de trims,", "<gray>tienda de almas y ajustes.", "<yellow>Clic derecho para abrirlo"); }
                case "arcade" -> { defMat = Material.RED_BED; defName = "<red><bold>Volver al Arcade"; defSlot = 5;
                    defLore = List.of("<gray>Sales de Arena PvP y vuelves", "<gray>al lobby de minijuegos.", "<yellow>Clic derecho para salir"); }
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
        // v2.4.2: los items del PvP nunca se dan fuera de sus mundos (antes podian quedarte en otro lobby)
        if (!plugin.isPracticeWorld(p.getWorld())) return;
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

    /** Sale de Arena PvP al lobby de minijuegos con el comando de lobby.arcade-command (por defecto /arcade). */
    public void salirAlArcade(Player p) {
        if (plugin.matches().isInMatch(p.getUniqueId()) || plugin.ffa().isIn(p.getUniqueId())) {
            com.lostworld.practice.util.Text.error(p, "Termina o sal de la partida primero (<white>/salir</white>).");
            return;
        }
        plugin.queues().leave(p, false);
        String cmd = plugin.getConfig().getString("lobby.arcade-command", "arcade");
        if (cmd == null || cmd.isBlank()) return;
        p.performCommand(cmd.startsWith("/") ? cmd.substring(1) : cmd);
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
        if (!plugin.isPracticeWorld(p.getWorld())) return; // los items del PvP solo existen en sus mundos
        p.getInventory().clear();
        p.getInventory().setArmorContents(new ItemStack[4]);
        p.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
        boolean waiting = plugin.events().isWaiting(p.getUniqueId());
        boolean queued = plugin.queues().isQueued(p.getUniqueId()) || waiting;
        boolean inParty = plugin.parties().get(p.getUniqueId()) != null || waiting;
        for (Def d : defs.values()) {
            if (!d.enabled()) continue;
            if (d.id().equals("leavequeue") && !queued) continue;
            // en party se juega desde el menu de party: no se muestran las colas individuales
            if (inParty && (d.id().equals("unranked") || d.id().equals("ranked") || d.id().equals("ffa")
                    || d.id().equals("skywars"))) continue;
            if (d.id().equals("skywars") && !plugin.skywars().enabled()) continue;
            if (d.id().equals("perfil") && (!plugin.progress().enabled() || (queued && d.slot() == 8))) continue; // en cola, el slot 8 es "salir de la cola"
            if (d.slot() < 0 || d.slot() > 8) continue;
            p.getInventory().setItem(d.slot(), d.item().clone());
        }
        if (waiting) giveEventInfo(p);
        p.getInventory().setHeldItemSlot(0);
        p.updateInventory();
    }

    /** Lana "Informacion" para los inscritos en un evento: clic derecho = explicacion rapida en el chat. */
    private void giveEventInfo(Player p) {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("events.info-item");
        if (s != null && !s.getBoolean("enabled", true)) return;
        int slot = s == null ? 4 : s.getInt("slot", 4);
        if (slot < 0 || slot > 8) return;
        Material mat = Material.WHITE_WOOL;
        if (s != null && s.getString("material") != null) {
            Material m = Material.matchMaterial(s.getString("material"));
            if (m != null) mat = m;
        }
        String name = s == null ? "<yellow><bold>Informacion" : s.getString("name", "<yellow><bold>Informacion");
        p.getInventory().setItem(slot, Items.make(mat, name,
                List.of("<gray>De que se trata el evento,", "<gray>los equipos y sus objetivos.", "<yellow>Clic derecho para verlo en el chat"), "eventinfo"));
    }
}
