package com.lostworld.practicelite;

import com.lostworld.practicelite.arena.ArenaManager;
import com.lostworld.practicelite.board.BoardService;
import com.lostworld.practicelite.command.AdminCommand;
import com.lostworld.practicelite.command.PlayerCommands;
import com.lostworld.practicelite.kit.KitManager;
import com.lostworld.practicelite.kit.LayoutManager;
import com.lostworld.practicelite.listener.GoldenHeadListener;
import com.lostworld.practicelite.listener.PracticeListener;
import com.lostworld.practicelite.listener.WorldListener;
import com.lostworld.practicelite.lobby.LobbyManager;
import com.lostworld.practicelite.match.ChallengeManager;
import com.lostworld.practicelite.match.MatchManager;
import com.lostworld.practicelite.queue.QueueManager;
import com.lostworld.practicelite.stats.StatsManager;
import com.lostworld.practicelite.tier.PapiHook;
import com.lostworld.practicelite.tier.TierManager;
import com.lostworld.practicelite.trim.TrimManager;
import com.lostworld.practicelite.util.Items;
import com.lostworld.practicelite.util.SafeFiles;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

public class PracticePlugin extends JavaPlugin {

    private ArenaManager arenas;
    private KitManager kits;
    private LayoutManager layouts;
    private StatsManager stats;
    private com.lostworld.practicelite.stats.Leaderboards leaderboards;
    private LobbyManager lobby;
    private MatchManager matches;
    private QueueManager queues;
    private ChallengeManager challenges;
    private TierManager tiers;
    private TrimManager trims;
    private BoardService boards;
    private com.lostworld.practicelite.party.PartyManager parties;
    private com.lostworld.practicelite.skywars.SkyWarsManager skywars;
    private com.lostworld.practicelite.forge.ForgeManager forge;
    private com.lostworld.practicelite.menu.MainMenu menu;
    private com.lostworld.practicelite.lite.ProUpsell pro;
    private com.lostworld.practicelite.ffa.FfaManager ffa;
    private com.lostworld.practicelite.ffa.FfaCommands ffaCommands;

    private String lobbyWorld = "spawn";
    private String arenaWorld = "arenas";
    private volatile java.util.Set<String> extraArenaWorlds = java.util.Set.of();
    private double lobbyVoidY = -10;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        stripListDefaults();
        // si tu config.yml viene de una version anterior, se le agregan las claves nuevas (no toca las que ya tienes)
        getConfig().options().copyDefaults(true);
        saveConfig();
        if (!new File(getDataFolder(), "kits.yml").exists()) saveResource("kits.yml", false);
        Items.init(this);
        SafeFiles.start();
        cacheConfig();

        arenas = new ArenaManager(this);
        kits = new KitManager(this);
        stats = new StatsManager(this);
        leaderboards = new com.lostworld.practicelite.stats.Leaderboards(this);
        layouts = new LayoutManager(this);
        lobby = new LobbyManager(this);
        matches = new MatchManager(this);
        queues = new QueueManager(this);
        challenges = new ChallengeManager(this);
        tiers = new TierManager(this);
        trims = new TrimManager(this);
        boards = new BoardService(this);
        parties = new com.lostworld.practicelite.party.PartyManager(this);
        skywars = new com.lostworld.practicelite.skywars.SkyWarsManager(this);
        forge = new com.lostworld.practicelite.forge.ForgeManager(this);
        menu = new com.lostworld.practicelite.menu.MainMenu(this);
        pro = new com.lostworld.practicelite.lite.ProUpsell(this);
        ffa = new com.lostworld.practicelite.ffa.FfaManager(this);

        arenas.load();
        kits.load();
        stats.load();
        layouts.load();
        skywars.load();
        ffa.load();
        lobby.reload();
        tiers.load();
        trims.load();

        Bukkit.getPluginManager().registerEvents(new PracticeListener(this), this);
        Bukkit.getPluginManager().registerEvents(new WorldListener(this), this);
        Bukkit.getPluginManager().registerEvents(new GoldenHeadListener(this), this);
        Bukkit.getPluginManager().registerEvents(new com.lostworld.practicelite.ffa.FfaListener(this), this);
        Bukkit.getPluginManager().registerEvents(menu, this);

        AdminCommand admin = new AdminCommand(this);
        PluginCommand practice = getCommand("practice");
        if (practice != null) {
            practice.setExecutor(admin);
            practice.setTabCompleter(admin);
        }
        PlayerCommands player = new PlayerCommands(this);
        for (String name : new String[]{"duel", "spectate", "pvpstats", "elotop", "pvplobby", "leavequeue", "salir", "cosmeticos", "party"}) {
            PluginCommand c = getCommand(name);
            if (c != null) {
                c.setExecutor(player);
                c.setTabCompleter(player);
            }
        }

        ffaCommands = new com.lostworld.practicelite.ffa.FfaCommands(this);
        PluginCommand swCmd = getCommand("skywars");
        if (swCmd != null) {
            com.lostworld.practicelite.skywars.SkyWarsCommand sw = new com.lostworld.practicelite.skywars.SkyWarsCommand(this);
            swCmd.setExecutor(sw);
            swCmd.setTabCompleter(sw);
        }

        PluginCommand forjaCmd = getCommand("forja");
        if (forjaCmd != null) {
            forjaCmd.setExecutor(forge);
            forjaCmd.setTabCompleter(forge);
        }
        PluginCommand menuCmd = getCommand("menu");
        if (menuCmd != null) menuCmd.setExecutor(menu);

        PluginCommand ffaCmd = getCommand("ffa");
        if (ffaCmd != null) {
            ffaCmd.setExecutor(ffaCommands);
            ffaCmd.setTabCompleter(ffaCommands);
        }

        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) PapiHook.tryRegister(this);
        tiers.refreshAll();

        boards.start();
        queues.start();
        matches.startLeashTask();
        leaderboards.start();
        pro.start();
        ffa.start();
        forge.start();
        menu.start();
        Bukkit.getScheduler().runTaskTimer(this, () -> stats.saveAsync(), 20L * 300, 20L * 300);
        Bukkit.getScheduler().runTaskTimer(this, () -> skywars.stats().saveAsync(), 20L * 300, 20L * 300);
        skywars.journal().recoverPending(); // mapa de SkyWars que quedo a medias por una caida del servidor

        getLogger().info("PracticeArena Lite activo. Mundos: lobby='" + lobbyWorld + "', arenas='" + arenaWorld
                + "'. Modos: " + kits.all().size() + "/" + com.lostworld.practicelite.lite.Limits.MAX_MODES + ", arenas: "
                + com.lostworld.practicelite.lite.Limits.arenasUsed(this) + "/" + com.lostworld.practicelite.lite.Limits.MAX_ARENAS_TOTAL
                + ", trims: " + String.join("/", trims.availablePatterns())
                + ". Version Pro: /practice pro");
    }

    @Override
    public void onDisable() {
        if (menu != null) menu.shutdown();
        if (forge != null) forge.shutdown();
        if (ffa != null) ffa.shutdown(); // regenera los mapas FFA y manda a los jugadores al lobby
        if (boards != null) boards.shutdown();
        if (matches != null) matches.shutdown();
        SafeFiles.stop(); // primero terminan los guardados en curso, despues se guarda todo de una vez
        if (stats != null) stats.saveNow();
        if (skywars != null) skywars.stats().saveNow();
        if (layouts != null) layouts.saveNow();
        if (forge != null) forge.saveNow();
    }

    /** Listas libres de la config: si el admin las cambia, no deben mezclarse con las del jar. */
    private void stripListDefaults() {
        org.bukkit.configuration.Configuration defs = getConfig().getDefaults();
        if (defs != null && getConfig().contains("menu-principal.botones", true)) defs.set("menu-principal.botones", null);
    }

    private void cacheConfig() {
        lobbyWorld = getConfig().getString("worlds.lobby", "spawn");
        arenaWorld = getConfig().getString("worlds.arenas", "arenas");
        refreshArenaWorlds();
        lobbyVoidY = getConfig().getDouble("lobby.void-y", -10);
        com.lostworld.practicelite.util.Text.PREFIX = getConfig().getString("prefix", com.lostworld.practicelite.util.Text.PREFIX);
    }

    /** /practice reload. Las arenas no se recargan si hay partidas en curso (perderian su estado de ocupadas). */
    public void reloadAll() {
        reloadConfig();
        stripListDefaults();
        cacheConfig();
        kits.load();
        skywars.reload();
        trims.load();
        lobby.reload();
        tiers.load();
        tiers.refreshAll();
        boards.reload();
        pro.start();
        if (matches.all().isEmpty()) arenas.load();
        skywars.loadRotation();
    }

    // ---------------- mundos ----------------

    public String lobbyWorldName() { return lobbyWorld; }
    public String arenaWorldName() { return arenaWorld; }
    public double lobbyVoidY() { return lobbyVoidY; }

    public boolean isLobbyWorld(World w) { return w != null && w.getName().equalsIgnoreCase(lobbyWorld); }

    public boolean isArenaWorld(World w) {
        return w != null && (w.getName().equalsIgnoreCase(arenaWorld) || extraArenaWorlds.contains(w.getName().toLowerCase(java.util.Locale.ROOT)));
    }


    /** Se llama al cargar la config y cada vez que se guardan las arenas. */
    public void refreshArenaWorlds() {
        java.util.Set<String> set = new java.util.HashSet<>();
        for (String w : getConfig().getStringList("worlds.skywars")) {
            if (w != null && !w.isBlank()) set.add(w.trim().toLowerCase(java.util.Locale.ROOT));
        }
        if (arenas != null) {
            for (com.lostworld.practicelite.arena.Arena a : arenas.all()) {
                if (!a.isSkyWars()) continue;
                String w = a.regionWorld();
                if (w == null && a.getPoint("center") != null) w = a.getPoint("center").world();
                if (w != null) set.add(w.toLowerCase(java.util.Locale.ROOT));
            }
        }
        if (ffa != null) { // los mundos de las arenas FFA tambien cuentan como mundo de arenas
            for (com.lostworld.practicelite.ffa.FfaArena fa : ffa.all()) {
                String w = fa.world();
                if (w != null) set.add(w.toLowerCase(java.util.Locale.ROOT));
            }
        }
        set.remove(arenaWorld.toLowerCase(java.util.Locale.ROOT));
        set.remove(lobbyWorld.toLowerCase(java.util.Locale.ROOT));
        extraArenaWorlds = java.util.Set.copyOf(set);
    }

    /** Mundos del mapa de SkyWars: cuentan como mundo de arenas. */
    public java.util.Set<String> skyWarsWorldNames() { return extraArenaWorlds; }

    public boolean isPracticeWorld(World w) { return isLobbyWorld(w) || isArenaWorld(w); }

    /** Admin en creativo: puede construir en el lobby y las arenas. */
    public boolean isBypass(Player p) {
        return p.hasPermission("practice.admin") && p.getGameMode() == GameMode.CREATIVE;
    }

    // ---------------- servicios ----------------

    public ArenaManager arenas() { return arenas; }
    public KitManager kits() { return kits; }
    public LayoutManager layouts() { return layouts; }
    public StatsManager stats() { return stats; }
    public com.lostworld.practicelite.stats.Leaderboards leaderboards() { return leaderboards; }
    public LobbyManager lobby() { return lobby; }
    public MatchManager matches() { return matches; }
    public QueueManager queues() { return queues; }
    public ChallengeManager challenges() { return challenges; }
    public TierManager tiers() { return tiers; }
    public TrimManager trims() { return trims; }
    public BoardService boards() { return boards; }
    public com.lostworld.practicelite.party.PartyManager parties() { return parties; }
    public com.lostworld.practicelite.skywars.SkyWarsManager skywars() { return skywars; }
    public com.lostworld.practicelite.forge.ForgeManager forge() { return forge; }
    public com.lostworld.practicelite.menu.MainMenu menu() { return menu; }
    public com.lostworld.practicelite.lite.ProUpsell pro() { return pro; }
    public com.lostworld.practicelite.ffa.FfaManager ffa() { return ffa; }
    public com.lostworld.practicelite.ffa.FfaCommands ffaCommands() { return ffaCommands; }
}
