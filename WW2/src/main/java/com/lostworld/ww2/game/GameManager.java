package com.lostworld.ww2.game;

import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.util.Msg;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Los eventos de los modos de juego: abrir inscripciones (con el mismo anuncio en el chat que los eventos de
 * LostWorldPractice), armar equipos, guardar y devolver las cosas de cada jugador, y terminar la partida.
 * Hay un solo evento a la vez.
 */
public final class GameManager {
    public enum State { NONE, REGISTERING, PLAYING, ENDING }

    private final WW2Plugin plugin;
    private final GameStore store;
    private State state = State.NONE;
    private GameDef open;
    private Game game;
    private final Set<UUID> joined = new LinkedHashSet<>();
    private final Map<UUID, PlayerState> saved = new HashMap<>();
    private long regEnd, regTotal;
    private BukkitTask regTask, tickTask, endTask;
    private final File backups;

    public GameManager(WW2Plugin plugin, GameStore store) {
        this.plugin = plugin;
        this.store = store;
        this.backups = new File(plugin.getDataFolder(), "modos/respaldos");
    }

    public GameStore store() {
        return store;
    }

    public State state() {
        return state;
    }

    public Game game() {
        return game;
    }

    public GameDef openDef() {
        return open;
    }

    /** El equipo de un jugador si esta en la partida (para que las armas sepan de que lado esta). */
    public String teamOf(Player p) {
        return game == null ? null : game.team(p.getUniqueId());
    }

    public boolean inGame(Player p) {
        return game != null && game.playing(p.getUniqueId());
    }

    // ------------------------------------------------------------------ mensajes (como los de LostWorldPractice)

    private String prefix() {
        return plugin.getConfig().getString("eventos.prefijo", "<gradient:#55ff55:#00aa00><bold>LW PvP</bold></gradient> <dark_gray>»</dark_gray> ");
    }

    void send(Player p, String mm) {
        p.sendMessage(Msg.mm(prefix() + mm));
    }

    void actionBar(Player p, String mm) {
        p.sendActionBar(Msg.mm(mm));
    }

    void broadcastAll(String mm) {
        for (Player p : Bukkit.getOnlinePlayers()) p.sendMessage(Msg.mm(prefix() + mm));
    }

    void broadcastGame(String mm) {
        if (game != null) for (Player p : game.players()) p.sendMessage(Msg.mm(prefix() + mm));
    }

    private static String fmt(long s) {
        return s >= 60 ? s / 60 + "m " + (s % 60 > 0 ? s % 60 + "s" : "") : s + "s";
    }

    // ------------------------------------------------------------------ inscripciones

    /** Abre las inscripciones. seconds = -1: lo del modo o de config. */
    public void open(GameDef d, CommandSender host, int seconds) {
        open(d, host, seconds, false);
    }

    private void open(GameDef d, CommandSender host, int seconds, boolean quiet) {
        if (state != State.NONE) throw new IllegalArgumentException("Ya hay un evento de WW2 en curso (/ww2 evento detener).");
        List<String> problems = d.problems(plugin);
        if (!problems.isEmpty()) throw new IllegalArgumentException("El modo " + d.name + " no esta listo: " + String.join("; ", problems));
        open = d;
        state = State.REGISTERING;
        joined.clear();
        regTotal = seconds > 0 ? seconds : d.registration > 0 ? d.registration : Math.max(15, plugin.getConfig().getInt("eventos.inscripcion-segundos", 120));
        regEnd = System.currentTimeMillis() + regTotal * 1000L;
        String hostName = host instanceof Player p ? p.getName() : "Automatico";
        for (Player p : quiet ? List.<Player>of() : new ArrayList<Player>(Bukkit.getOnlinePlayers())) {
            p.sendMessage(Msg.mm(""));
            p.sendMessage(Msg.mm(prefix() + "<gold><bold>¡EVENTO!</bold></gold> <white>" + Msg.esc(d.display) + "</white> <gray>(" + Msg.esc(hostName) + ")</gray>"));
            for (String t : d.playerTeams()) {
                p.sendMessage(Msg.mm("<" + GameDef.color(t) + ">" + Msg.esc(d.teamName(t)) + "</" + GameDef.color(t) + "> <gray>→</gray> " + Msg.esc(d.goal(t))));
            }
            p.sendMessage(Msg.mm("<gray>Inscripciones: <white>" + regTotal + "s</white> | Cupos: <white>" + d.maxPlayers
                    + "</white> | Vidas: <white>" + (d.lives > 0 ? d.lives : "sin limite") + "</white></gray>"));
            p.sendMessage(Msg.mm("<click:run_command:'/batalla unirse'><green><bold>[ UNIRSE AL EVENTO ]</bold></green></click> <gray>o escribe /batalla unirse</gray>"));
        }
        if (!quiet) regTask = Bukkit.getScheduler().runTaskTimer(plugin, this::registrationTick, 20L, 20L);
    }

    private void registrationTick() {
        if (state != State.REGISTERING || open == null) return;
        long left = (regEnd - System.currentTimeMillis() + 999) / 1000;
        if (left <= 0) {
            start(false);
            return;
        }
        if (left == 60 && regTotal > 90) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (joined.contains(p.getUniqueId())) continue;
                p.sendMessage(Msg.mm(prefix() + "<yellow>Evento <white>" + Msg.esc(open.display) + "</white> empieza en 1 minuto.</yellow> "
                        + "<click:run_command:'/batalla unirse'><green><bold>[UNIRSE]</bold></green></click>"));
            }
        }
        for (UUID id : joined) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) actionBar(p, "<gold>" + Msg.esc(open.display) + "</gold> <gray>| empieza en <white>" + fmt(left)
                    + "</white> | jugadores <white>" + joined.size() + "/" + open.maxPlayers + "</white></gray>");
        }
        if (joined.size() >= open.maxPlayers && left > 10) regEnd = System.currentTimeMillis() + 10_000L;
    }

    public void join(Player p) {
        if (state == State.PLAYING && game != null && game.playing(p.getUniqueId())) throw new IllegalArgumentException("Ya estas en la partida.");
        if (state != State.REGISTERING || open == null) throw new IllegalArgumentException("No hay ningun evento de WW2 con inscripciones abiertas ahora mismo.");
        if (joined.contains(p.getUniqueId())) {
            send(p, "<gray>Ya estas inscrito en el evento.</gray>");
            return;
        }
        if (joined.size() >= open.maxPlayers) throw new IllegalArgumentException("El evento esta lleno.");
        if (plugin.vehicles().isSeated(p)) throw new IllegalArgumentException("Bajate del vehiculo antes de unirte.");
        joined.add(p.getUniqueId());
        send(p, "<green>Te inscribiste en <white>" + Msg.esc(open.display) + "</white> (" + joined.size() + "/" + open.maxPlayers
                + ").</green> <gray>Al empezar te llevamos al mapa; sales con <white>/batalla salir</white>.</gray>");
    }

    public void leave(Player p) {
        if (state == State.REGISTERING && joined.remove(p.getUniqueId())) {
            send(p, "<gray>Saliste del evento.</gray>");
            return;
        }
        if (game != null && game.playing(p.getUniqueId())) {
            removeFromGame(p, true);
            send(p, "<gray>Saliste de la partida.</gray>");
            return;
        }
        throw new IllegalArgumentException("No estas en ningun evento de WW2.");
    }

    public void info(Player p) {
        GameDef d = state == State.REGISTERING ? open : game != null ? game.def : null;
        if (d == null) throw new IllegalArgumentException("No hay ningun evento de WW2 ahora mismo.");
        p.sendMessage(Msg.mm(""));
        p.sendMessage(Msg.mm("<dark_gray>▬▬▬▬▬▬▬▬</dark_gray> <gold><bold>" + Msg.esc(d.display) + "</bold></gold> <dark_gray>▬▬▬▬▬▬▬▬</dark_gray>"));
        for (String t : d.playerTeams())
            p.sendMessage(Msg.mm("<" + GameDef.color(t) + ">" + Msg.esc(d.teamName(t)) + "</" + GameDef.color(t) + "> <gray>→</gray> <white>" + Msg.esc(d.goal(t))));
        p.sendMessage(Msg.mm("<gray>Vidas por jugador: <white>" + (d.lives > 0 ? d.lives : "sin limite") + "</white>"
                + (d.timeLimit > 0 ? " | Tiempo: <white>" + fmt(d.timeLimit) + "</white>" : "") + "</gray>"));
        if (state == State.REGISTERING) p.sendMessage(Msg.mm("<gray>Inscritos: <white>" + joined.size() + "/" + d.maxPlayers + "</white></gray>"));
        p.sendMessage(Msg.mm("<dark_gray>▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬</dark_gray>"));
    }

    // ------------------------------------------------------------------ empezar

    /** Termina las inscripciones y empieza. force = aunque falten jugadores (prueba de admin). */
    public void start(boolean force) {
        if (state != State.REGISTERING || open == null) throw new IllegalArgumentException("No hay inscripciones abiertas.");
        if (regTask != null) regTask.cancel();
        regTask = null;
        List<Player> list = new ArrayList<>();
        for (UUID id : joined) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) list.add(p);
        }
        GameDef d = open;
        if (list.isEmpty() || (!force && list.size() < d.minPlayers)) {
            broadcastAll("<red>El evento <white>" + Msg.esc(d.display) + "</white> se cancelo: no hubo suficientes jugadores ("
                    + list.size() + "/" + d.minPlayers + ").</red>");
            reset();
            return;
        }
        List<String> problems = d.problems(plugin);
        if (!problems.isEmpty()) {
            broadcastAll("<red>El evento se cancelo: " + Msg.esc(String.join("; ", problems)) + "</red>");
            reset();
            return;
        }
        game = switch (d.type) {
            case DEFENSA -> new DefenseGame(plugin, this, d);
            case CRUCEROS -> new CruiserGame(plugin, this, d);
            case HELICARRIERS -> new HelicarrierGame(plugin, this, d);
        };
        state = State.PLAYING;
        // equipos parejos: en orden aleatorio, uno para cada lado
        Collections.shuffle(list);
        List<String> teams = d.playerTeams();
        for (int k = 0; k < list.size(); k++) {
            Player p = list.get(k);
            String t = teams.get(k % teams.size());
            game.teamOf.put(p.getUniqueId(), t);
            if (d.lives > 0) game.livesLeft.put(p.getUniqueId(), d.lives);
        }
        broadcastAll("<gold>Iniciando evento</gold> <white>" + Msg.esc(d.display) + "</white> <gray>con " + list.size() + " jugadores.</gray>");
        for (Player p : list) {
            if (plugin.vehicles().isSeated(p)) plugin.vehicles().detach(p, com.lostworld.ww2.vehicle.Vehicle.Exit.DENIED, false);
            PlayerState st = PlayerState.of(p);
            saved.put(p.getUniqueId(), st);
            st.backup(backupFile(p.getUniqueId()));
            String t = game.team(p.getUniqueId());
            game.equip(p);
            game.placeAtSpawn(p);
            String c = GameDef.color(t);
            p.showTitle(Title.title(Msg.mm("<" + c + "><bold>" + Msg.esc(d.teamName(t).toUpperCase(java.util.Locale.ROOT))),
                    Msg.mm("<gray>Tu objetivo: <white>" + Msg.esc(d.goal(t))),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(3000), Duration.ofMillis(300))));
            send(p, "<gray>Eres del</gray> <" + c + "><bold>" + Msg.esc(d.teamName(t)) + "</bold></" + c + "> <dark_gray>|</dark_gray> <gray>Objetivo: <white>"
                    + Msg.esc(d.goal(t)) + "</white></gray>");
            p.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1f, 1.2f);
        }
        joined.clear();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    private final GameBoard board = new GameBoard();

    private void tick() {
        if (game == null) return;
        if (game.tick % 10 == 0 && plugin.getConfig().getBoolean("eventos.scoreboard", true)) {
            try {
                board.update(game);
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Error en el scoreboard de la partida: " + e);
            }
        }
        if (game.ended) return;
        try {
            game.tickAll();
        } catch (RuntimeException e) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Error en la partida " + game.def.name + ", se termina", e);
            end(game, null, "La partida se detuvo por un error (ver consola).");
        }
    }

    /** Prueba de admin: abre y empieza enseguida con solo quien lo pide. */
    public void test(GameDef d, Player p) {
        open(d, p, 15, true);
        joined.add(p.getUniqueId());
        start(true);
    }

    // ------------------------------------------------------------------ terminar

    /** Termina la partida. winner = equipo ganador (null = nadie). */
    public void end(Game g, String winner, String reason) {
        if (g != game || g.ended) return;
        g.ended = true;
        state = State.ENDING;
        GameDef d = g.def;
        if (reason != null) broadcastGame("<gray>" + Msg.esc(reason) + "</gray>");
        if (winner == null) broadcastAll("<gray>El evento <white>" + Msg.esc(d.display) + "</white> termino sin ganador.</gray>");
        else broadcastAll("<gold>🏆 Victoria del</gold> <" + GameDef.color(winner) + "><bold>" + Msg.esc(d.teamName(winner)) + "</bold></" + GameDef.color(winner)
                + "> <gray>en</gray> <white>" + Msg.esc(d.display) + "</white>");
        String top = g.topKills(3);
        if (!top.isEmpty()) broadcastGame("<gray>Mas kills:</gray> " + top);
        for (Player p : g.players()) {
            boolean won = winner != null && winner.equals(g.team(p.getUniqueId()));
            p.showTitle(Title.title(Msg.mm(won ? "<green><bold>¡VICTORIA!" : winner == null ? "<yellow><bold>FIN" : "<red><bold>DERROTA"),
                    Msg.mm("<gray>" + Msg.esc(d.display)), Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(2500), Duration.ofMillis(300))));
            p.playSound(p.getLocation(), won ? Sound.ENTITY_PLAYER_LEVELUP : Sound.ENTITY_WITHER_DEATH, 1f, won ? 1f : 1.4f);
        }
        long delay = Math.max(20, plugin.getConfig().getLong("eventos.espera-final-ticks", 120));
        endTask = Bukkit.getScheduler().runTaskLater(plugin, this::finish, delay);
    }

    /** Devuelve a todos, quita lo del modo y deja todo listo para otro evento. */
    private void finish() {
        Game g = game;
        if (g != null) {
            for (UUID id : new ArrayList<>(g.teamOf.keySet())) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) restore(p, g);
            }
            g.teamOf.clear();
            g.cleanup();
            if (g.def.warSet != null) plugin.sets().stop(g.def.warSet);
        }
        reset();
    }

    /** Detiene lo que haya (inscripciones o partida) y devuelve a todos ya. */
    public void stop(String reason) {
        if (state == State.REGISTERING) {
            broadcastAll("<red>El evento <white>" + Msg.esc(open.display) + "</white> se cancelo.</red>");
            reset();
            return;
        }
        if (game != null) {
            if (!game.ended) {
                game.ended = true;
                broadcastGame("<red>" + Msg.esc(reason) + "</red>");
            }
            if (endTask != null) endTask.cancel();
            finish();
        }
    }

    private void reset() {
        board.clear();
        if (regTask != null) regTask.cancel();
        if (tickTask != null) tickTask.cancel();
        if (endTask != null) endTask.cancel();
        regTask = tickTask = endTask = null;
        joined.clear();
        open = null;
        game = null;
        state = State.NONE;
    }

    // ------------------------------------------------------------------ jugadores

    private File backupFile(UUID id) {
        return new File(backups, id + ".yml");
    }

    /** Le devuelve sus cosas y lo saca del mapa. */
    private void restore(Player p, Game g) {
        UUID id = p.getUniqueId();
        if (plugin.vehicles().isSeated(p)) plugin.vehicles().detach(p, com.lostworld.ww2.vehicle.Vehicle.Exit.DENIED, false);
        if (p.isDead()) p.spigot().respawn();
        PlayerState st = saved.remove(id);
        Location exit = g.def.exit == null ? null : g.def.exit.location();
        if (st != null) st.restore(p, exit);
        else {
            p.getInventory().clear();
            p.setGameMode(GameMode.SURVIVAL);
            if (exit != null) p.teleport(exit);
        }
        File f = backupFile(id);
        if (f.exists() && !f.delete()) plugin.getLogger().warning("No se pudo borrar " + f);
    }

    private void removeFromGame(Player p, boolean notify) {
        Game g = game;
        if (g == null || !g.playing(p.getUniqueId())) return;
        restore(p, g);
        g.left(p.getUniqueId());
        if (notify) broadcastGame("<gray>" + Msg.esc(p.getName()) + " salio de la partida.</gray>");
    }

    /** Se desconecto: se le devuelven sus cosas ahora (asi no vuelve a entrar en el mapa con el kit). */
    public void quit(Player p) {
        joined.remove(p.getUniqueId());
        removeFromGame(p, true);
    }

    /** Entro al servidor: si quedo un respaldo de una partida que ya no existe (se cayo el servidor), se lo devuelve. */
    public void joinedServer(Player p) {
        File f = backupFile(p.getUniqueId());
        if (!f.exists() || (game != null && game.playing(p.getUniqueId()))) return;
        PlayerState st = PlayerState.load(f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || st == null) return;
            if (plugin.vehicles().isSeated(p)) plugin.vehicles().detach(p, com.lostworld.ww2.vehicle.Vehicle.Exit.DENIED, false);
            st.restore(p, null);
            if (!f.delete()) plugin.getLogger().warning("No se pudo borrar " + f);
            send(p, "<gray>Te devolvimos tus cosas de un evento de WW2 que se corto.</gray>");
        }, 20L);
    }

    void died(Player p) {
        if (game != null && game.playing(p.getUniqueId()) && !game.ended) game.died(p);
    }

    /** A donde reaparece (null = no es de la partida). */
    Location respawnPoint(Player p) {
        if (game == null || !game.playing(p.getUniqueId())) return null;
        return game.spawnOf(game.team(p.getUniqueId()));
    }

    void respawned(Player p) {
        if (game == null || !game.playing(p.getUniqueId())) return;
        if (game.ended) {
            p.setGameMode(GameMode.SPECTATOR);
            return;
        }
        game.respawned(p);
    }
}
