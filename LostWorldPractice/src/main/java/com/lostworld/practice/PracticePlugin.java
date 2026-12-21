package com.lostworld.practice;

import com.lostworld.practice.arena.ArenaManager;
import com.lostworld.practice.board.BoardService;
import com.lostworld.practice.command.AdminCommand;
import com.lostworld.practice.command.PlayerCommands;
import com.lostworld.practice.event.EventManager;
import com.lostworld.practice.kit.KitManager;
import com.lostworld.practice.kit.LayoutManager;
import com.lostworld.practice.listener.GoldenHeadListener;
import com.lostworld.practice.listener.PracticeListener;
import com.lostworld.practice.listener.WorldListener;
import com.lostworld.practice.lobby.LobbyManager;
import com.lostworld.practice.match.ChallengeManager;
import com.lostworld.practice.match.MatchManager;
import com.lostworld.practice.party.PartyManager;
import com.lostworld.practice.queue.QueueManager;
import com.lostworld.practice.skywars.SkyWarsCommand;
import com.lostworld.practice.skywars.SkyWarsManager;
import com.lostworld.practice.stats.StatsManager;
import com.lostworld.practice.tier.PapiHook;
import com.lostworld.practice.tier.TierManager;
import com.lostworld.practice.trim.TrimManager;
import com.lostworld.practice.util.Items;
import com.lostworld.practice.util.SafeFiles;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

public class PracticePlugin extends JavaPlugin {

    private ArenaManager arenas;
    private com.lostworld.practice.arena.MundosPractica mundos;
    private KitManager kits;
    private LayoutManager layouts;
    private StatsManager stats;
    private com.lostworld.practice.stats.Leaderboards leaderboards;
    private com.lostworld.practice.board.TopHolograms holograms;
    private LobbyManager lobby;
    private PartyManager parties;
    private MatchManager matches;
    private QueueManager queues;
    private ChallengeManager challenges;
    private TierManager tiers;
    private TrimManager trims;
    private BoardService boards;
    private com.lostworld.practice.board.VidaBajoNombre vidaNombre;
    private EventManager events;
    private SkyWarsManager skywars;
    private com.lostworld.practice.listener.GunGuard guns;
    private com.lostworld.practice.ffa.FfaManager ffa;
    private com.lostworld.practice.ffa.FfaCommands ffaCommands;
    private com.lostworld.practice.progress.ProgressManager progress;
    private com.lostworld.practice.progress.PanelManager panels;
    private com.lostworld.practice.progress.WelcomeScreen welcome;
    private com.lostworld.practice.forge.ForgeManager forge;
    private com.lostworld.practice.forge.InfoBoards boardsInfo;
    private com.lostworld.practice.hunt.BallHunt ballHunt;
    private com.lostworld.practice.rank.RankManager ranks;
    private com.lostworld.practice.rank.TabService tabList;

    private String lobbyWorld = "spawn";
    private String arenaWorld = "arenas";
    private volatile java.util.Set<String> extraArenaWorlds = java.util.Set.of();
    private double lobbyVoidY = -10;

    @Override
    public void onEnable() {
        saveDefaultConfig();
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
        leaderboards = new com.lostworld.practice.stats.Leaderboards(this);
        layouts = new LayoutManager(this);
        lobby = new LobbyManager(this);
        parties = new PartyManager(this);
        matches = new MatchManager(this);
        queues = new QueueManager(this);
        challenges = new ChallengeManager(this);
        tiers = new TierManager(this);
        trims = new TrimManager(this);
        boards = new BoardService(this);
        ranks = new com.lostworld.practice.rank.RankManager(this);
        ranks.load();
        tabList = new com.lostworld.practice.rank.TabService(this, ranks);
        ranks.onChange(tabList::refreshAll);
        holograms = new com.lostworld.practice.board.TopHolograms(this);
        events = new EventManager(this);
        skywars = new SkyWarsManager(this);
        ffa = new com.lostworld.practice.ffa.FfaManager(this);
        progress = new com.lostworld.practice.progress.ProgressManager(this);
        panels = new com.lostworld.practice.progress.PanelManager(this);
        welcome = new com.lostworld.practice.progress.WelcomeScreen(this);
        forge = new com.lostworld.practice.forge.ForgeManager(this);

        mundos = new com.lostworld.practice.arena.MundosPractica(this);
        mundos.asegurar(); // carga (o crea vacios) los mundos spawn y arenas antes de leer las arenas
        arenas.load();
        kits.load();
        stats.load();
        layouts.load();
        events.load();
        skywars.load();
        ffa.load();
        progress.load();
        lobby.reload();
        tiers.load();
        trims.load();
        holograms.load();

        Bukkit.getPluginManager().registerEvents(ranks, this);
        Bukkit.getPluginManager().registerEvents(tabList, this);
        Bukkit.getPluginManager().registerEvents(new PracticeListener(this), this);
        Bukkit.getPluginManager().registerEvents(new com.lostworld.practice.listener.StunListener(this), this);
        Bukkit.getPluginManager().registerEvents(new WorldListener(this), this);
        Bukkit.getPluginManager().registerEvents(new GoldenHeadListener(this), this);
        Bukkit.getPluginManager().registerEvents(new com.lostworld.practice.ffa.FfaListener(this), this);
        Bukkit.getPluginManager().registerEvents(panels, this);
        Bukkit.getPluginManager().registerEvents(welcome, this);
        guns = new com.lostworld.practice.listener.GunGuard(this);
        Bukkit.getPluginManager().registerEvents(guns, this);
        Bukkit.getScheduler().runTask(this, guns::reload); // en el primer tick ya cargaron las recetas de los datapacks

        AdminCommand admin = new AdminCommand(this);
        PluginCommand practice = getCommand("practice");
        if (practice != null) {
            practice.setExecutor(admin);
            practice.setTabCompleter(admin);
        }
        PlayerCommands player = new PlayerCommands(this);
        for (String name : new String[]{"duel", "party", "p", "spectate", "pvpstats", "elotop", "pvplobby", "leavequeue", "event", "salir"}) {
            PluginCommand c = getCommand(name);
            if (c != null) {
                c.setExecutor(player);
                c.setTabCompleter(player);
            }
        }

        PluginCommand rangoCmd = getCommand("rango");
        if (rangoCmd != null) {
            com.lostworld.practice.rank.RankCommand rc = new com.lostworld.practice.rank.RankCommand(this, ranks);
            rangoCmd.setExecutor(rc);
            rangoCmd.setTabCompleter(rc);
        }
        if (Bukkit.getPluginManager().getPlugin("LuckPerms") != null) {
            getLogger().warning("LuckPerms esta instalado. Para pasar todo al sistema propio: /lp export lwp y luego "
                    + "/rango importar luckperms lwp. Despues quita LuckPerms (los dos a la vez se pisan los permisos).");
        }

        PluginCommand santiCmd = getCommand("santinator");
        if (santiCmd != null) santiCmd.setExecutor(new com.lostworld.practice.command.CreatorCodes(this));
        PluginCommand perfilCmd = getCommand("perfil");
        if (perfilCmd != null) perfilCmd.setExecutor(panels);
        PluginCommand menuCmd = getCommand("bienvenida");
        if (menuCmd != null) menuCmd.setExecutor(welcome);
        ffaCommands = new com.lostworld.practice.ffa.FfaCommands(this);
        PluginCommand forjaCmd = getCommand("forja");
        if (forjaCmd != null) {
            forjaCmd.setExecutor(forge);
            forjaCmd.setTabCompleter(forge);
        }
        boardsInfo = new com.lostworld.practice.forge.InfoBoards(this);
        PluginCommand cartelCmd = getCommand("cartel");
        if (cartelCmd != null) {
            cartelCmd.setExecutor(boardsInfo);
            cartelCmd.setTabCompleter(boardsInfo);
        }
        ballHunt = new com.lostworld.practice.hunt.BallHunt(this);
        for (String c : new String[]{"balon", "balones"}) {
            PluginCommand bc = getCommand(c);
            if (bc != null) {
                bc.setExecutor(ballHunt);
                bc.setTabCompleter(ballHunt);
            }
        }
        PluginCommand ffaCmd = getCommand("ffa");
        if (ffaCmd != null) {
            ffaCmd.setExecutor(ffaCommands);
            ffaCmd.setTabCompleter(ffaCommands);
        }

        PluginCommand swCmd = getCommand("skywars");
        if (swCmd != null) {
            SkyWarsCommand sw = new SkyWarsCommand(this);
            swCmd.setExecutor(sw);
            swCmd.setTabCompleter(sw);
        }

        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) PapiHook.tryRegister(this);
        for (Player online : Bukkit.getOnlinePlayers()) ranks.apply(online); // /reload o plugman
        tiers.refreshAll();

        boards.start();
        vidaNombre = new com.lostworld.practice.board.VidaBajoNombre(this);
        vidaNombre.start();
        ranks.start();
        tabList.start();
        events.startAuto();
        queues.start();
        matches.startLeashTask();
        leaderboards.start();
        holograms.start();
        ffa.start();
        progress.start();
        panels.start();
        welcome.start();
        forge.start();
        boardsInfo.start();
        ballHunt.start();
        Bukkit.getScheduler().runTaskTimer(this, () -> stats.saveAsync(), 20L * 300, 20L * 300);
        Bukkit.getScheduler().runTaskTimer(this, () -> skywars.stats().saveAsync(), 20L * 300, 20L * 300);
        skywars.journal().recoverPending(); // mapas de SkyWars que quedaron a medias por una caida del servidor

        getLogger().info("LostWorldPractice activo. Mundos: lobby='" + lobbyWorld + "', arenas='" + arenaWorld
                + "'. Kits: " + kits.all().size() + ", arenas: " + arenas.all().size() + ", arenas FFA: " + ffa.all().size());
    }

    @Override
    public void onDisable() {
        if (events != null) events.shutdown();
        if (ffa != null) ffa.shutdown(); // regenera los mapas FFA y manda a los jugadores al lobby
        if (welcome != null) welcome.shutdown();
        if (forge != null) forge.shutdown();
        if (boardsInfo != null) boardsInfo.shutdown();
        if (panels != null) panels.shutdown();
        if (progress != null) progress.saveNow();
        if (vidaNombre != null) vidaNombre.shutdown();
        if (boards != null) boards.shutdown();
        if (ranks != null) ranks.shutdown();
        if (holograms != null) holograms.shutdown();
        if (matches != null) matches.shutdown();
        SafeFiles.stop(); // primero terminan los guardados en curso, despues se guarda todo de una vez
        if (stats != null) stats.saveNow();
        if (skywars != null) skywars.stats().saveNow();
        if (layouts != null) layouts.saveNow();
        if (trims != null) trims.saveNow();
    }

    private void cacheConfig() {
        lobbyWorld = getConfig().getString("worlds.lobby", "spawn");
        arenaWorld = getConfig().getString("worlds.arenas", "arenas");
        refreshArenaWorlds();
        lobbyVoidY = getConfig().getDouble("lobby.void-y", -10);
    }

    /** /practice reload. Las arenas no se recargan si hay partidas en curso (perderian su estado de ocupadas). */
    public void reloadAll() {
        reloadConfig();
        cacheConfig();
        kits.load();
        progress.loadConfig();
        forge.load();
        if (ballHunt != null) ballHunt.load();
        skywars.reload();
        lobby.reload();
        tiers.load();
        tabList.reload();
        tiers.refreshAll();
        boards.reload();
        holograms.reload();
        guns.reload();
        if (events.state() == EventManager.State.IDLE) events.load();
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

    /** Mundos de mapas de SkyWars (worlds.skywars + los mundos donde ya hay mapas de SkyWars): cuentan como mundo de arenas. */
    public java.util.Set<String> skyWarsWorldNames() { return extraArenaWorlds; }

    /** Se llama al cargar la config y cada vez que se guardan las arenas. */
    public void refreshArenaWorlds() {
        java.util.Set<String> set = new java.util.HashSet<>();
        for (String w : getConfig().getStringList("worlds.skywars")) {
            if (w != null && !w.isBlank()) set.add(w.trim().toLowerCase(java.util.Locale.ROOT));
        }
        if (arenas != null) {
            for (com.lostworld.practice.arena.Arena a : arenas.all()) {
                if (!a.isSkyWars()) continue;
                String w = a.regionWorld();
                if (w == null && a.getPoint("center") != null) w = a.getPoint("center").world();
                if (w != null) set.add(w.toLowerCase(java.util.Locale.ROOT));
            }
        }
        if (ffa != null) { // los mundos de las arenas FFA tambien cuentan como mundo de arenas
            for (com.lostworld.practice.ffa.FfaArena fa : ffa.all()) {
                String w = fa.world();
                if (w != null) set.add(w.toLowerCase(java.util.Locale.ROOT));
            }
        }
        set.remove(arenaWorld.toLowerCase(java.util.Locale.ROOT));
        set.remove(lobbyWorld.toLowerCase(java.util.Locale.ROOT));
        extraArenaWorlds = java.util.Set.copyOf(set);
    }

    public boolean isPracticeWorld(World w) { return isLobbyWorld(w) || isArenaWorld(w); }

    /** Admin en creativo: puede construir en el lobby y las arenas. */
    public boolean isBypass(Player p) {
        return p.hasPermission("practice.admin") && p.getGameMode() == GameMode.CREATIVE;
    }

    // ---------------- servicios ----------------

    public ArenaManager arenas() { return arenas; }
    public com.lostworld.practice.arena.MundosPractica mundos() { return mundos; }
    public KitManager kits() { return kits; }
    public LayoutManager layouts() { return layouts; }
    public StatsManager stats() { return stats; }
    public com.lostworld.practice.stats.Leaderboards leaderboards() { return leaderboards; }
    public com.lostworld.practice.board.TopHolograms holograms() { return holograms; }
    public LobbyManager lobby() { return lobby; }
    public PartyManager parties() { return parties; }
    public MatchManager matches() { return matches; }
    public QueueManager queues() { return queues; }
    public ChallengeManager challenges() { return challenges; }
    public TierManager tiers() { return tiers; }
    public TrimManager trims() { return trims; }
    public BoardService boards() { return boards; }

    public com.lostworld.practice.rank.RankManager ranks() { return ranks; }

    public com.lostworld.practice.rank.TabService tabList() { return tabList; }
    public EventManager events() { return events; }
    public SkyWarsManager skywars() { return skywars; }
    public com.lostworld.practice.listener.GunGuard guns() { return guns; }
    public com.lostworld.practice.ffa.FfaManager ffa() { return ffa; }
    public com.lostworld.practice.ffa.FfaCommands ffaCommands() { return ffaCommands; }
    public com.lostworld.practice.progress.ProgressManager progress() { return progress; }
    public com.lostworld.practice.progress.PanelManager panels() { return panels; }
    public com.lostworld.practice.progress.WelcomeScreen welcome() { return welcome; }
    public com.lostworld.practice.forge.ForgeManager forge() { return forge; }
    public com.lostworld.practice.hunt.BallHunt ballHunt() { return ballHunt; }
}
