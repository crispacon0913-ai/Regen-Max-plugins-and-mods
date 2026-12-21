package com.lostworld.practice.match;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.arena.Arena;
import com.lostworld.practice.event.EventDef;
import com.lostworld.practice.event.IntroPlayer;
import com.lostworld.practice.kit.DeathDrops;
import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.tier.Tier;
import com.lostworld.practice.util.PlayerUtil;
import com.lostworld.practice.util.Text;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

/**
 * Una partida: cuenta regresiva -> rondas -> resultado. Equipo A = azul, equipo B = rojo.
 */
public class Match {

    public enum State { COUNTDOWN, ACTIVE, ROUND_END, ENDING }

    enum Side { A, B, NONE }

    private final PracticePlugin plugin;
    private final MatchManager manager;
    private final Arena arena;
    private final Kit kit;
    private final MatchType type;

    private final List<UUID> teamA = new ArrayList<>();
    private final List<UUID> teamB = new ArrayList<>();
    private final List<UUID> ffa = new ArrayList<>();
    private final Map<UUID, String> names = new HashMap<>();

    private final Set<UUID> alive = new HashSet<>();
    private final Set<UUID> forfeited = new HashSet<>();
    private final Set<UUID> spectators = new HashSet<>();
    private final BlockTracker tracker = new BlockTracker();

    private final int roundsToWin;
    private State state = State.COUNTDOWN;
    private int round = 0;
    private int scoreA = 0;
    private int scoreB = 0;
    private BukkitTask task;
    private final long startedAt = System.currentTimeMillis();
    private long stateSince = startedAt;

    public long startedAt() { return startedAt; }
    private boolean released = false;
    private final Set<UUID> boundaryKills = new HashSet<>();
    private EventRuntime event;
    private SkyWarsRuntime skywars;
    /** Spawn asignado a cada jugador en esta ronda: durante la cuenta regresiva se comprueba que siga ahi. */
    private final Map<UUID, Location> assignedSpawn = new HashMap<>();
    /** Presentacion del evento en curso (null = no hay o ya termino). */
    private IntroPlayer intro;

    public Match(PracticePlugin plugin, MatchManager manager, Arena arena, Kit kit, MatchType type,
                 List<UUID> a, List<UUID> b, List<UUID> ffaPlayers) {
        this(plugin, manager, arena, kit, type, a, b, ffaPlayers, null);
    }

    public Match(PracticePlugin plugin, MatchManager manager, Arena arena, Kit kit, MatchType type,
                 List<UUID> a, List<UUID> b, List<UUID> ffaPlayers, EventDef eventDef) {
        this.plugin = plugin;
        this.manager = manager;
        this.arena = arena;
        this.kit = kit;
        this.type = type;
        this.teamA.addAll(a);
        this.teamB.addAll(b);
        this.ffa.addAll(ffaPlayers);
        for (UUID id : participants()) {
            Player p = Bukkit.getPlayer(id);
            names.put(id, p != null ? p.getName() : "?");
        }
        this.roundsToWin = type == MatchType.EVENT ? 1 : type.isRanked()
                ? Math.max(1, plugin.getConfig().getInt("match.ranked-rounds-to-win", 2))
                : Math.max(1, plugin.getConfig().getInt("match.other-rounds-to-win", 1));
        if (eventDef != null) this.event = new EventRuntime(plugin, this, eventDef);
        if (type == MatchType.SKYWARS) this.skywars = new SkyWarsRuntime(plugin, this, arena);
    }

    // ---------------- getters ----------------

    public Arena arena() { return arena; }
    public Kit kit() { return kit; }
    public MatchType type() { return type; }
    public State state() { return state; }
    public BlockTracker tracker() { return tracker; }

    public List<UUID> participants() {
        List<UUID> all = new ArrayList<>(teamA);
        all.addAll(teamB);
        all.addAll(ffa);
        return all;
    }

    public boolean isParticipant(UUID id) { return teamA.contains(id) || teamB.contains(id) || ffa.contains(id); }

    /** Participante vivo y en la pelea. */
    public boolean isCombatant(UUID id) { return alive.contains(id); }

    public boolean isSpectator(UUID id) { return spectators.contains(id); }

    public boolean areTeammates(Player x, Player y) {
        if (type.isFfa()) return false;
        UUID a = x.getUniqueId();
        UUID b = y.getUniqueId();
        return (teamA.contains(a) && teamA.contains(b)) || (teamB.contains(a) && teamB.contains(b));
    }

    private String name(UUID id) { return names.getOrDefault(id, "?"); }

    List<Player> recipients() {
        List<Player> list = new ArrayList<>();
        for (UUID id : participants()) {
            if (forfeited.contains(id)) continue;
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) list.add(p);
        }
        for (UUID id : spectators) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) list.add(p);
        }
        return list;
    }

    public void broadcast(String mm) {
        for (Player p : recipients()) p.sendMessage(Text.mm(Text.PREFIX + mm));
    }

    private void title(String main, String sub) {
        Title t = Title.title(Text.mm(main), Text.mm(sub),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1000), Duration.ofMillis(200)));
        for (Player p : recipients()) p.showTitle(t);
    }

    /** Como title(), pero en partidas por equipos el subtitulo de cada jugador dice su equipo. */
    private void countdownTitle(String main, String sub) {
        boolean teams = teamColored() && !type.isDuel1v1();
        Title.Times times = Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1000), Duration.ofMillis(200));
        for (Player p : recipients()) {
            String label = teams ? teamLabel(p.getUniqueId()) : "";
            p.showTitle(Title.title(Text.mm(main), Text.mm(label.isEmpty() ? sub : label), times));
        }
    }

    private void sound(Sound s, float pitch) {
        for (Player p : recipients()) p.playSound(p.getLocation(), s, 1f, pitch);
    }

    // ---------------- flujo ----------------

    public void start() {
        guard(() -> {
            manager.evictIntruders();
            announceFound();
            announceMatchup();
            applyTeamColors();
            if (skywars != null) skywars.prepareMap();
            if (event != null && !event.def().playableScenes().isEmpty()) {
                intro = new IntroPlayer(plugin, event.def(), this::introViewers,
                        () -> state != State.ENDING && !released,
                        () -> guard(() -> {
                            intro = null;
                            if (state == State.COUNTDOWN && round == 0) nextRound();
                        }), true);
                intro.start();
            } else {
                nextRound();
            }
        });
    }

    /** Presentacion del evento corriendo (todos en espectador viendo las escenas). */
    public boolean inIntro() { return intro != null; }

    private List<Player> introViewers() {
        List<Player> list = new ArrayList<>();
        for (UUID id : participants()) {
            if (forfeited.contains(id) || manager.get(id) != this) continue;
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) list.add(p);
        }
        return list;
    }

    /** Eventos: al empezar la cuenta regresiva cada jugador ve en grande de que equipo es y su objetivo. */
    private void revealTeams(int seconds) {
        Title.Times times = Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(seconds * 1000L), Duration.ofMillis(300));
        for (Player p : recipients()) {
            UUID id = p.getUniqueId();
            if (!isParticipant(id)) continue;
            boolean a = teamA.contains(id);
            String color = a ? "aqua" : "red";
            String name = event.teamName(a ? Side.A : Side.B);
            String goal = EventRuntime.goals(event.def(), a ? "blue" : "red");
            p.showTitle(Title.title(Text.mm("<" + color + "><bold>" + Text.escape(name.toUpperCase(java.util.Locale.ROOT))),
                    Text.mm("<gray>Tu objetivo: <white>" + goal), times));
            p.sendMessage(Text.mm(Text.PREFIX + "<gray>Eres del</gray> <" + color + "><bold>" + Text.escape(name) + "</bold></" + color
                    + "> <dark_gray>|</dark_gray> <gray>Objetivo: <white>" + goal));
            p.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1f, 1.2f);
        }
    }

    private void announceFound() {
        if (type != MatchType.UNRANKED_1V1 && type != MatchType.RANKED_1V1 && type != MatchType.QUEUE_FFA
                && type != MatchType.SKYWARS) return;
        broadcast("<green><bold>¡Partida encontrada!</bold></green>");
        sound(Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f);
    }

    private void announceMatchup() {
        if (event != null) {
            event.announceBriefing();
            return;
        }
        if (skywars != null) {
            skywars.announceBriefing();
            return;
        }
        if (type.isFfa()) {
            broadcast("<gold>" + type.display() + "</gold> <gray>| Kit:</gray> <white>" + kit.display()
                    + "</white> <gray>| Jugadores:</gray> <white>" + ffa.size());
        } else {
            broadcast("<gold>" + type.display() + "</gold> <gray>| Kit:</gray> <white>" + kit.display() + "</white>");
            broadcast("<aqua>" + joinNamesTier(teamA) + "</aqua> <gray>vs</gray> <red>" + joinNamesTier(teamB) + "</red>"
                    + (roundsToWin > 1 ? " <gray>(mejor de " + (roundsToWin * 2 - 1) + ")</gray>" : ""));
        }
        announceTeams();
    }

    /** Partidas por equipos: los nombres se pintan de azul / rojo. */
    private boolean teamColored() {
        return !type.isFfa();
    }

    /** "<aqua>Equipo Azul</aqua>" o "<red>Equipo Rojo</red>" segun el jugador (vacio en FFA). */
    private String teamLabel(UUID id) {
        if (!teamColored() || !isParticipant(id)) return "";
        boolean a = teamA.contains(id);
        String name = event != null ? event.teamName(a ? Side.A : Side.B) : (a ? "Equipo Azul" : "Equipo Rojo");
        return a ? "<aqua><bold>" + name + "</bold></aqua>" : "<red><bold>" + name + "</bold></red>";
    }

    /** Cada jugador de una partida por equipos recibe en el chat de que equipo es. */
    private void announceTeams() {
        if (!teamColored() || type.isDuel1v1()) return;
        for (UUID id : participants()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.sendMessage(Text.mm(Text.PREFIX + "<gray>Tu equipo:</gray> " + teamLabel(id)
                    + " <gray>(tus aliados tienen el nombre del mismo color)</gray>"));
        }
    }

    private String joinNames(List<UUID> ids) {
        List<String> list = new ArrayList<>();
        for (UUID id : ids) list.add(name(id));
        return String.join(", ", list);
    }

    /** En duelos 1v1 muestra el tier (segun el ELO del kit) despues de cada nombre. */
    private String joinNamesTier(List<UUID> ids) {
        if (!type.isDuel1v1()) return joinNames(ids);
        List<String> list = new ArrayList<>();
        for (UUID id : ids) list.add(name(id) + " " + plugin.tiers().tierForKit(id, kit.name()).mini());
        return String.join(", ", list);
    }

    private void nextRound() {
        round++;
        setState(State.COUNTDOWN);
        alive.clear();
        for (UUID id : participants()) {
            if (forfeited.contains(id)) continue;
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline()) {
                forfeited.add(id);
                continue;
            }
            alive.add(id);
            prepare(p);
        }
        if (checkForfeitWin()) return;
        startCountdown();
    }

    private float startSaturation() {
        return (float) plugin.getConfig().getDouble("match.start-saturation", 0.0);
    }

    void prepare(Player p) {
        UUID id = p.getUniqueId();
        Kit k = kitOf(id);
        Location spawn = spawnFor(id);
        if (spawn != null) {
            assignedSpawn.put(id, spawn.clone());
            if (!moveTo(p, spawn)) {
                // otro plugin cancelo el teletransporte o el jugador no se podia mover: se reintenta al tick siguiente
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (p.isOnline() && state != State.ENDING && alive.contains(id) && !atSpawn(p)) moveTo(p, spawn);
                });
            }
        } else {
            assignedSpawn.remove(id);
            plugin.getLogger().warning("La arena '" + arena.name() + "' no tiene un spawn valido para " + p.getName()
                    + " (" + type.display() + "): revisa sus puntos con /practice arena info " + arena.name());
        }
        p.setGameMode(k.gamemode()); // despues del teletransporte (Multiverse puede cambiarlo al cambiar de mundo)
        // IMPORTANTE: el reinicio va DESPUES del teletransporte: Multiverse-Inventories puede restaurar la vida/hambre
        // guardada en el perfil de ese mundo y pisar lo que pongamos antes.
        PlayerUtil.reset(p, startSaturation());
        plugin.kits().applyKit(p, k);
        p.getInventory().setHeldItemSlot(0);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && state != State.ENDING && alive.contains(id)) {
                p.setGameMode(k.gamemode());
                PlayerUtil.vitals(p, startSaturation());
            }
        }, 2L);
    }

    /** Teletransporta de forma segura: baja de monturas, suelta pasajeros y cierra menus antes. */
    private boolean moveTo(Player p, Location to) {
        if (p.isDead()) return false;
        if (p.isInsideVehicle()) p.leaveVehicle();
        if (!p.getPassengers().isEmpty()) p.eject();
        p.closeInventory();
        p.setFallDistance(0f);
        return p.teleport(to);
    }

    /** El jugador esta en el mundo de su spawn y a menos de 3 bloques de el. */
    private boolean atSpawn(Player p) {
        Location s = assignedSpawn.get(p.getUniqueId());
        if (s == null || s.getWorld() == null) return false;
        Location l = p.getLocation();
        return l.getWorld() != null && l.getWorld().equals(s.getWorld()) && l.distanceSquared(s) <= 9.0;
    }

    /**
     * Cada segundo de la cuenta regresiva: quien no esta en su spawn (un teletransporte cancelado por otro plugin,
     * un plugin que lo devolvio al spawn del mundo, etc.) vuelve a su lugar. Con final = true, a quien sigue
     * sin estar en la arena se le saca de la partida para que nadie pelee solo ni quede congelado en el lobby.
     * Devuelve true si la partida termino por eso.
     */
    private boolean enforceSpawns(boolean last) {
        List<Player> stuck = new ArrayList<>();
        for (UUID id : new ArrayList<>(alive)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline() || atSpawn(p)) continue;
            Location s = assignedSpawn.get(id);
            if (s != null && moveTo(p, s) && atSpawn(p)) continue;
            if (last) stuck.add(p);
        }
        if (stuck.isEmpty()) return false;
        for (Player p : stuck) {
            UUID id = p.getUniqueId();
            plugin.getLogger().warning("No se pudo llevar a " + p.getName() + " a la arena '" + arena.name() + "' (esta en "
                    + p.getWorld().getName() + " " + p.getLocation().getBlockX() + "," + p.getLocation().getBlockY() + ","
                    + p.getLocation().getBlockZ() + "). Otro plugin pudo cancelar el teletransporte"
                    + " (por ejemplo Multiverse sin el permiso multiverse.access." + (arena.world() != null ? arena.world().getName() : "?") + ").");
            forfeited.add(id);
            alive.remove(id);
            manager.detachPlayer(id);
            removeTeamColor(p);
            if (event != null) event.hideFrom(p);
            Text.error(p, "No se pudo llevarte a la arena, asi que saliste de la partida. Avisale a un administrador.");
            plugin.lobby().sendToLobby(p);
            broadcast("<yellow>" + p.getName() + "</yellow> <gray>no pudo entrar a la arena y quedo fuera de la partida.</gray>");
        }
        if (!enoughToPlay()) {
            // nadie gana ni pierde ELO por un fallo de teletransporte
            emergencyEnd("No todos los jugadores pudieron entrar a la arena");
            return true;
        }
        return false;
    }

    /** Quedan jugadores suficientes para que la partida tenga sentido. */
    private boolean enoughToPlay() {
        if (type.isFfa()) {
            int n = 0;
            for (UUID id : ffa) if (!forfeited.contains(id)) n++;
            return n >= 2;
        }
        return activeCount(teamA) > 0 && activeCount(teamB) > 0;
    }

    /** Durante la cuenta regresiva (todos congelados e invulnerables) se reafirma el estado completo. */
    private void resetVitalsAlive() {
        for (UUID id : alive) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) PlayerUtil.vitals(p, startSaturation());
        }
    }

    private Location spawnFor(UUID id) {
        if (event != null) return event.spawnFor(id);
        if (skywars != null) return skywars.spawnFor(id);
        if (type.isFfa()) {
            Location c = arena.centerLocation();
            if (c == null) return null;
            double r = plugin.getConfig().getDouble("match.ffa-spread-radius", 4.0);
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            double ang = rnd.nextDouble(Math.PI * 2);
            double dist = Math.sqrt(rnd.nextDouble()) * r;
            Location l = c.clone().add(Math.cos(ang) * dist, 0, Math.sin(ang) * dist);
            l.setYaw((float) rnd.nextDouble(360));
            l.setPitch(0f);
            return l;
        }
        boolean a = teamA.contains(id);
        if (type == MatchType.PARTY_SPLIT) return a ? arena.partyA() : arena.partyB();
        return a ? arena.duelA() : arena.duelB();
    }

    private void startCountdown() {
        cancelTask();
        final int reveal = event != null ? Math.max(0, plugin.getConfig().getInt("events.team-reveal-seconds", 3)) : 0;
        final int[] elapsed = {0};
        final int[] n = {Math.max(1, event != null
                ? plugin.getConfig().getInt("events.countdown-seconds", 10)
                : skywars != null ? skywars.cageSeconds()
                : plugin.getConfig().getInt("match.countdown-seconds", 5))};
        task = new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    tick();
                } catch (Throwable t) {
                    cancel();
                    fail(t);
                }
            }

            private void tick() {
                if (state != State.COUNTDOWN) {
                    cancel();
                    return;
                }
                if (enforceSpawns(n[0] <= 0)) {
                    cancel();
                    return;
                }
                resetVitalsAlive();
                if (n[0] > 0) {
                    if (elapsed[0] == 0 && reveal > 0) revealTeams(reveal);
                    if (elapsed[0]++ >= reveal) countdownTitle("<yellow><bold>" + n[0], "<gray>" + subtitleName() + " <dark_gray>| <gray>" + roundLabel());
                    sound(Sound.BLOCK_NOTE_BLOCK_HAT, 1f);
                    n[0]--;
                } else {
                    setState(State.ACTIVE);
                    if (event != null) event.onFightStart();
                    if (skywars != null) skywars.onFightStart();
                    title("<red><bold>¡PELEA!", "<gray>" + roundLabel());
                    sound(Sound.ENTITY_ENDER_DRAGON_GROWL, 1.3f);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private String roundLabel() {
        if (event != null) return "Evento";
        if (skywars != null) return "SkyWars";
        if (type.isFfa()) return "FFA";
        if (roundsToWin <= 1) return "Ronda unica";
        return "Ronda " + round + " <dark_gray>|</dark_gray> <aqua>" + scoreA + "</aqua>-<red>" + scoreB + "</red>";
    }

    // ---------------- eventos de jugadores ----------------

    public void handleDeath(Player victim, Player killer) {
        guard(() -> handleDeathInner(victim, killer));
    }

    private void handleDeathInner(Player victim, Player killer) {
        UUID id = victim.getUniqueId();
        if (!alive.remove(id)) return;
        plugin.progress().onDeath(victim);
        if (killer != null && !killer.equals(victim) && isParticipant(killer.getUniqueId())) plugin.progress().onMatchKill(killer, victim);
        if (skywars != null) {
            skywars.onDeath(victim, killer, boundaryKills.remove(id));
        } else if (boundaryKills.remove(id)) {
            broadcast("<red>☠</red> <white>" + victim.getName() + "</white> <gray>murio por salirse del limite de la arena</gray>");
        } else if (killer != null && !killer.equals(victim)) {
            broadcast("<red>☠</red> <white>" + victim.getName() + "</white> <gray>fue eliminado por</gray> <white>"
                    + killer.getName() + "</white>");
        } else {
            broadcast("<red>☠</red> <white>" + victim.getName() + "</white> <gray>murio</gray>");
        }
        if (event != null) event.onDeath(victim);
        offerLeaveAfterDeath(victim);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!victim.isOnline() || alive.contains(id) || forfeited.contains(id) || !isParticipant(id)) return;
            if (manager.get(id) != this) return;
            victim.getInventory().clear();
            victim.setGameMode(GameMode.SPECTATOR);
        }, 3L);
        checkRound();
    }

    /** Si al morir el jugador ya no vuelve a pelear, se le ofrece salir al lobby (clic o /salir). */
    private void offerLeaveAfterDeath(Player victim) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!victim.isOnline() || manager.get(victim.getUniqueId()) != this || state == State.ENDING) return;
            if (leaveBlockReason(victim.getUniqueId()) != null) return;
            victim.sendMessage(Text.mm(Text.PREFIX + "<gray>Quedaste eliminado. Puedes seguir mirando o </gray>"
                    + "<click:run_command:'/salir'><hover:show_text:'<gray>Volver al lobby PvP'><green><bold>[SALIR AL LOBBY]</bold></green></hover></click>"
                    + " <gray>(o escribe /salir)</gray>"));
        }, 5L);
    }

    /** Eliminado que mira la partida (murio y no vuelve en esta ronda). */
    public boolean isDeadWatcher(UUID id) {
        return isParticipant(id) && !alive.contains(id) && !forfeited.contains(id);
    }

    /**
     * Motivo por el que /salir no se permite (null = puede salir sin abandonar a su equipo):
     * sigue vivo, faltan rondas (ranked) o va a reaparecer (eventos).
     */
    public String leaveBlockReason(UUID id) {
        if (spectators.contains(id) || !isParticipant(id) || forfeited.contains(id) || state == State.ENDING) return null;
        if (alive.contains(id)) return "Sigues vivo en la partida. Si quieres abandonarla usa <white>/pvplobby</white>.";
        if (event != null && !event.isOut(id)) return "Vas a reaparecer en unos segundos.";
        if (roundsToWin > 1) return "La partida sigue con mas rondas. Si quieres abandonarla usa <white>/pvplobby</white>.";
        return null;
    }

    /** Abandono: desconexion, /pvplobby o salir de los mundos de practica. */
    public void handleLeave(Player p) {
        guard(() -> handleLeaveInner(p, false));
    }

    /** /salir: el jugador ya estaba eliminado, sale sin anunciarse como abandono. */
    public void leaveAfterDeath(Player p) {
        guard(() -> handleLeaveInner(p, true));
    }

    private void handleLeaveInner(Player p, boolean quiet) {
        UUID id = p.getUniqueId();
        if (spectators.remove(id)) {
            if (event != null) event.hideFrom(p);
            manager.detachPlayer(id);
            return;
        }
        if (!isParticipant(id) || forfeited.contains(id)) return;
        if (event != null) event.landingLeave(p);
        boolean fleeing = !quiet && state == State.ACTIVE && alive.contains(id)
                && p.getWorld().equals(arena.world());
        if (fleeing) {
            try {
                if (skywars != null) skywars.onAbandon(p);
                if (skywars != null || dropsOnDeath(id)) dropInventory(p);
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "No se pudo soltar el inventario de " + p.getName(), t);
            }
        }
        forfeited.add(id);
        alive.remove(id);
        manager.detachPlayer(id);
        removeTeamColor(p);
        if (event != null) event.hideFrom(p);
        if (state != State.ENDING) {
            broadcast(quiet ? "<gray>" + p.getName() + " salio de la partida (ya estaba eliminado).</gray>"
                    : "<yellow>" + p.getName() + "</yellow> <gray>abandono la partida.</gray>");
            if (checkForfeitWin()) return;
            checkRound();
        }
    }

    private void applySpectatorState(Player p) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(new ItemStack[4]);
        p.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
        p.setGameMode(GameMode.SPECTATOR);
    }

    public void addSpectator(Player p) {
        UUID id = p.getUniqueId();
        spectators.add(id);
        manager.attach(id, this);
        plugin.queues().leave(p, false);
        Location c = arena.centerLocation();
        if (c != null) p.teleport(c);
        // IMPORTANTE: el estado se aplica DESPUES del teletransporte. Multiverse (modo de juego del mundo y perfil de
        // inventario) actua al cambiar de mundo y pisaria lo que pongamos antes. Se reafirma por si reacciona tarde.
        applySpectatorState(p);
        if (event != null) event.showTo(p);
        for (long delay : new long[]{2L, 10L, 40L}) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && spectators.contains(id)) applySpectatorState(p);
            }, delay);
        }
        Text.info(p, "Estas espectando <white>" + type.display() + "</white>. Usa <white>/pvplobby</white> para salir.");
    }

    // ---------------- rondas ----------------

    private boolean anyAlive(List<UUID> team) {
        for (UUID id : team) if (alive.contains(id)) return true;
        return false;
    }

    private int activeCount(List<UUID> team) {
        int c = 0;
        for (UUID id : team) if (!forfeited.contains(id)) c++;
        return c;
    }

    /** Si por abandonos ya no hay contra quien pelear, termina la partida. */
    private boolean checkForfeitWin() {
        if (state == State.ENDING) return true;
        if (type.isFfa()) {
            List<UUID> active = new ArrayList<>();
            for (UUID id : ffa) if (!forfeited.contains(id)) active.add(id);
            if (active.size() <= 1) {
                endMatch(Side.NONE, active.isEmpty() ? null : active.get(0));
                return true;
            }
            return false;
        }
        int a = activeCount(teamA);
        int b = activeCount(teamB);
        if (a == 0 && b == 0) {
            endMatch(Side.NONE, null);
            return true;
        }
        if (a == 0) {
            endMatch(Side.B, null);
            return true;
        }
        if (b == 0) {
            endMatch(Side.A, null);
            return true;
        }
        return false;
    }

    private void checkRound() {
        if (state != State.ACTIVE) return;
        if (event != null) {
            event.checkWin();
            return;
        }
        if (type.isFfa()) {
            if (alive.size() <= 1) endRound(Side.NONE, alive.stream().findFirst().orElse(null));
            return;
        }
        boolean a = anyAlive(teamA);
        boolean b = anyAlive(teamB);
        if (a && b) return;
        if (!a && !b) endRound(Side.NONE, null);
        else endRound(a ? Side.A : Side.B, null);
    }

    private void endRound(Side winner, UUID ffaWinner) {
        setState(State.ROUND_END);
        cancelTask();

        if (type.isFfa()) {
            if (ffaWinner != null) {
                endMatch(Side.NONE, ffaWinner);
            } else if (skywars != null) {
                endMatch(Side.NONE, null); // en SkyWars no se repite: sin ganador
            } else {
                broadcast("<gray>Empate. Se repite la ronda.</gray>");
                scheduleNextRound(true);
            }
            return;
        }
        if (winner == Side.NONE) {
            broadcast("<gray>Empate. Se repite la ronda.</gray>");
            scheduleNextRound(true);
            return;
        }
        if (winner == Side.A) scoreA++;
        else scoreB++;

        if (roundsToWin > 1) {
            broadcast("<gray>Ronda para</gray> " + sideName(winner) + " <dark_gray>|</dark_gray> <aqua>" + scoreA
                    + "</aqua> <gray>-</gray> <red>" + scoreB + "</red>");
        }
        if (scoreA >= roundsToWin) endMatch(Side.A, null);
        else if (scoreB >= roundsToWin) endMatch(Side.B, null);
        else scheduleNextRound(false);
    }

    private String sideName(Side s) {
        if (event != null) {
            return (s == Side.A ? "<aqua>" : "<red>") + event.teamName(s) + (s == Side.A ? "</aqua>" : "</red>");
        }
        if (type == MatchType.PARTY_SPLIT) return s == Side.A ? "<aqua>Equipo Azul</aqua>" : "<red>Equipo Rojo</red>";
        List<UUID> team = s == Side.A ? teamA : teamB;
        return (s == Side.A ? "<aqua>" : "<red>") + joinNames(team) + (s == Side.A ? "</aqua>" : "</red>");
    }

    private void scheduleNextRound(boolean replay) {
        if (replay) round--;
        long delay = plugin.getConfig().getLong("match.round-end-delay-ticks", 60L);
        cancelTask();
        task = Bukkit.getScheduler().runTaskLater(plugin, () -> guard(() -> {
            if (state != State.ROUND_END) return;
            cleanEntities();
            tracker.restore(plugin, () -> guard(() -> {
                if (state == State.ROUND_END) nextRound();
            }));
        }), delay);
    }

    // ---------------- final ----------------

    void endMatch(Side side, UUID ffaWinner) {
        if (state == State.ENDING) return;
        setState(State.ENDING);
        cancelTask();
        if (event != null) event.stop();
        if (skywars != null) skywars.stop();

        List<UUID> winners = new ArrayList<>();
        if (type.isFfa()) {
            if (ffaWinner != null) winners.add(ffaWinner);
        } else if (side == Side.A) {
            winners.addAll(teamA);
        } else if (side == Side.B) {
            winners.addAll(teamB);
        }

        if (winners.isEmpty()) {
            broadcast("<gray>La partida termino sin ganador.</gray>");
        } else if (type == MatchType.PARTY_SPLIT || event != null) {
            broadcast("<gold>🏆 Victoria del</gold> " + sideName(side));
        } else {
            broadcast("<gold>🏆 Ganador:</gold> <white>" + joinNames(winners) + "</white>");
        }

        for (Player p : recipients()) {
            UUID id = p.getUniqueId();
            if (!isParticipant(id)) continue;
            if (winners.contains(id)) {
                p.showTitle(Title.title(Text.mm("<green><bold>¡VICTORIA!"), Text.mm("<gray>" + subtitleName()),
                        Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(2000), Duration.ofMillis(300))));
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
            } else {
                p.showTitle(Title.title(Text.mm("<red><bold>DERROTA"), Text.mm("<gray>" + subtitleName()),
                        Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(2000), Duration.ofMillis(300))));
            }
        }

        recordStats(side, ffaWinner);
        try {
            plugin.progress().onMatchEnd(this, winners); // almas y misiones
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Error al dar almas/misiones", t);
        }

        long delay = plugin.getConfig().getLong("match.match-end-delay-ticks", 80L);
        task = Bukkit.getScheduler().runTaskLater(plugin, () -> guard(this::finish), delay);
    }

    private void recordStats(Side side, UUID ffaWinner) {
        if (type.isDuel1v1() && side != Side.NONE && teamA.size() == 1 && teamB.size() == 1) {
            UUID w = side == Side.A ? teamA.get(0) : teamB.get(0);
            UUID l = side == Side.A ? teamB.get(0) : teamA.get(0);
            int oldW = plugin.stats().elo(w, kit.name());
            int oldL = plugin.stats().elo(l, kit.name());
            int delta = plugin.stats().recordResult(w, name(w), l, name(l), kit.name(), type.isRanked());
            if (type.isRanked()) {
                int newW = plugin.stats().elo(w, kit.name());
                int newL = plugin.stats().elo(l, kit.name());
                Player pw = Bukkit.getPlayer(w);
                Player pl = Bukkit.getPlayer(l);
                if (pw != null) {
                    pw.sendMessage(Text.mm(Text.PREFIX + "<green>+" + delta + " ELO</green> <gray>(ahora " + newW + ")</gray>"));
                    tierChange(pw, oldW, newW);
                    plugin.tiers().refresh(pw, null);
                }
                if (pl != null) {
                    pl.sendMessage(Text.mm(Text.PREFIX + "<red>-" + delta + " ELO</red> <gray>(ahora " + newL + ")</gray>"));
                    tierChange(pl, oldL, newL);
                    plugin.tiers().refresh(pl, null);
                }
            }
            plugin.stats().saveAsync();
        } else if (type == MatchType.QUEUE_FFA && ffaWinner != null) {
            plugin.stats().addWin(ffaWinner, name(ffaWinner));
            plugin.stats().saveAsync();
        } else if (skywars != null) {
            skywars.recordResult(ffaWinner);
        }
    }

    private void tierChange(Player p, int oldElo, int newElo) {
        Tier before = plugin.tiers().forElo(oldElo);
        Tier after = plugin.tiers().forElo(newElo);
        if (before.id().equals(after.id())) return;
        boolean up = newElo > oldElo;
        p.sendMessage(Text.mm(Text.PREFIX + (up ? "<green>¡Subiste de rango!</green> " : "<red>Bajaste de rango.</red> ")
                + "<gray>Ahora eres</gray> " + after.mini() + " <white>" + after.name()));
    }

    private void finish() {
        cancelTask();
        List<UUID> everyone = stillHere();
        manager.detachAll(this);
        removeAllTeamColors();
        for (UUID id : everyone) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) plugin.lobby().sendToLobby(p);
        }
        cleanEntities();
        tracker.restore(plugin, () -> guard(() -> {
            cleanEntities();
            if (skywars != null) skywars.restored();
            releaseOnce();
        }));
    }

    /** Jugadores que hay que devolver al lobby: participantes que no abandonaron + espectadores. */
    private List<UUID> stillHere() {
        List<UUID> list = new ArrayList<>();
        for (UUID id : participants()) if (!forfeited.contains(id)) list.add(id);
        list.addAll(spectators);
        return list;
    }

    /** Terminacion forzada por un admin (sin estadisticas). */
    public void abort() {
        if (state == State.ENDING) return;
        setState(State.ENDING);
        cancelTask();
        if (event != null) event.stop();
        if (skywars != null) skywars.stop();
        broadcast("<red>La partida fue cancelada por un administrador.</red>");
        finish();
    }

    /** Apagado del servidor: todo inmediato. */
    public void shutdown() {
        cancelTask();
        setState(State.ENDING);
        if (event != null) event.stop();
        if (skywars != null) skywars.stop();
        List<UUID> everyone = stillHere();
        manager.detachAll(this);
        removeAllTeamColors();
        for (UUID id : everyone) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) plugin.lobby().sendToLobby(p);
        }
        tracker.restoreNow();
        cleanEntities();
        if (skywars != null) skywars.restored();
        released = true;
        arena.setBusy(false);
    }

    // ---------------- eventos ----------------

    public boolean isEvent() { return event != null; }

    public boolean isSkyWars() { return skywars != null; }

    /** Logica de SkyWars de esta partida (null si no es SkyWars). */
    public SkyWarsRuntime skywarsRuntime() { return skywars; }

    /** Nombre de un participante (aunque se haya desconectado). */
    String nameOf(UUID id) { return name(id); }

    List<UUID> ffaPlayers() { return ffa; }

    Set<UUID> spectatorSet() { return spectators; }

    boolean isReleased() { return released; }

    /** Nombre del modo para mostrar (el del evento, o el tipo de partida). */
    public String modeName() {
        if (event != null) return event.def().display;
        if (skywars != null) return type.display() + " - " + arena.name();
        return type.display();
    }

    private String subtitleName() { return event != null ? event.def().display : kit.display(); }

    private Kit kitOf(UUID id) { return event != null ? event.kitFor(id) : kit; }

    /** Si ese jugador suelta sus items al morir: la regla de la arena, o si no tiene, la del modo (kit). */
    public boolean dropsOnDeath(UUID id) {
        DeathDrops rule = arena.deathDrops() != null ? arena.deathDrops() : kitOf(id).deathDrops();
        return rule.applies(type);
    }

    /**
     * Suelta copias de todo lo que lleva el jugador y le vacia el inventario. Si murio fuera de la arena
     * (vacio, borde) se suelta en el centro, asi los demas pueden recoger sus cosas.
     */
    public void dropInventory(Player p) {
        Location at = p.getLocation();
        if (arena.hasRegion() ? !arena.inRegion(at) || arena.outOfBounds(at) : !arena.contains(at, 60.0)) {
            Location c = arena.centerLocation();
            if (c != null) at = c;
        }
        if (at.getWorld() == null) return;
        for (ItemStack it : p.getInventory().getContents()) {
            if (it != null && !it.getType().isAir()) at.getWorld().dropItemNaturally(at, it.clone());
        }
        p.getInventory().clear();
    }

    /** Kit que usa ese jugador (en eventos depende del equipo). */
    public Kit kitFor(UUID id) { return kitOf(id); }

    public boolean isProtected(UUID id) { return event != null && (event.isProtected(id) || event.isSeated(id)); }

    /** Sentado en una lancha de desembarco. */
    public boolean isSeated(UUID id) { return event != null && event.isSeated(id); }

    /** Clic en un asiento o boton de lancha. true = se cancela el clic. */
    public boolean landingClick(Player p, Block b, boolean right) { return event != null && event.landingClick(p, b, right); }

    /** true = no se deja bajar de la lancha. */
    public boolean landingDismount(Player p, boolean cancellable) { return event != null && event.landingDismount(p, cancellable); }

    public void clearProtection(UUID id) {
        if (event != null) event.clearProtection(id);
    }

    public boolean isObjective(Block b) { return event != null && event.isObjective(b); }

    /** true si el bloque es un objetivo del evento (el golpe se consume). */
    public boolean handleObjectiveHit(Player p, Block b) {
        return event != null && event.handleObjectiveHit(p, b);
    }

    // Reglas de bloques: en eventos NO se rompe, pone ni explota nada (solo el bloque objetivo, que se maneja aparte).
    public boolean allowBreak(Block b) {
        if (event != null || !editable(b)) return false;
        return kit.breakable().allows(b.getType(), tracker.isPlaced(b));
    }

    /** Poner bloques: el kit lo permite y el bloque queda dentro del cuboide. */
    public boolean allowPlace(Block b) {
        if (event != null || !kit.canPlace()) return false;
        return !arena.hasRegion() || arena.inRegion(b);
    }

    public boolean allowExplode(Block b) {
        if (event != null || !editable(b)) return false;
        return kit.explodable().allows(b.getType(), tracker.isPlaced(b));
    }

    /**
     * Zona editable: dentro del cuboide, fuera del borde (si el kit protege el borde) y que no sea un
     * material irrompible del kit (bedrock, barrier...). Lo que pusieron los jugadores siempre se puede quitar.
     */
    private boolean editable(Block b) {
        if (tracker.isPlaced(b)) return !arena.hasRegion() || arena.inRegion(b);
        if (kit.unbreakable().contains(b.getType())) return false;
        if (!arena.hasRegion()) return true;
        if (!arena.inRegion(b)) return false;
        int thickness = plugin.getConfig().getInt("arenas.border-thickness", 1);
        return !(kit.protectBorder() && arena.isBorder(b, thickness));
    }

    public boolean hunger() { return event != null ? event.def().hunger : kit.hunger(); }

    public boolean naturalRegen() { return event != null ? event.def().naturalRegen : kit.naturalRegen(); }

    public Map<String, String> eventVars(UUID id) { return event == null ? Map.of() : event.vars(id); }

    /** Equipo del jugador para el scoreboard (%team%). */
    public String teamText(UUID id) {
        String t = teamLabel(id);
        return t.isEmpty() ? "-" : t;
    }

    Set<UUID> aliveSet() { return alive; }

    Set<UUID> forfeitedSet() { return forfeited; }

    List<UUID> teamA() { return teamA; }

    List<UUID> teamB() { return teamB; }

    Side sideOf(UUID id) { return teamA.contains(id) ? Side.A : Side.B; }

    // ---------------- seguridad: errores, tiempo maximo, estado trabado ----------------

    private void setState(State s) {
        this.state = s;
        this.stateSince = System.currentTimeMillis();
    }

    private void guard(Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            fail(t);
        }
    }

    private void fail(Throwable t) {
        plugin.getLogger().log(Level.SEVERE, "Error interno en la partida de la arena '" + arena.name() + "'", t);
        emergencyEnd("Ocurrio un error interno");
    }

    private void releaseOnce() {
        if (released) return;
        released = true;
        manager.release(this);
    }

    /** Cierra la partida de forma segura pase lo que pase: jugadores al lobby, bloques restaurados, arena libre. */
    public void emergencyEnd(String reason) {
        if (released) return;
        cancelTask();
        setState(State.ENDING);
        if (event != null) event.stop();
        if (skywars != null) {
            try {
                skywars.stop();
            } catch (Throwable ignored) {
            }
        }
        try {
            broadcast("<red>" + reason + ". La partida fue cancelada.</red>");
        } catch (Throwable ignored) {
        }
        List<UUID> everyone = stillHere();
        manager.detachAll(this);
        try {
            removeAllTeamColors();
        } catch (Throwable ignored) {
        }
        for (UUID id : everyone) {
            try {
                Player p = Bukkit.getPlayer(id);
                if (p != null && p.isOnline()) plugin.lobby().sendToLobby(p);
            } catch (Throwable ignored) {
            }
        }
        try {
            tracker.restoreNow();
            cleanEntities();
            if (skywars != null) skywars.restored();
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "No se pudo restaurar la arena '" + arena.name() + "'", t);
        }
        releaseOnce();
    }

    /** Lo llama el MatchManager cada segundo: tiempo maximo, estados trabados y partidas sin jugadores. */
    public void watchdog(long now, long maxMillis) {
        if (released) return;
        if (state == State.ENDING) {
            if (now - stateSince > 120_000L) {
                plugin.getLogger().warning("Partida trabada terminando en '" + arena.name() + "': forzando cierre.");
                emergencyEnd("La partida se quedo trabada");
            }
            return;
        }
        boolean anyOnline = false;
        for (UUID id : participants()) {
            if (!forfeited.contains(id) && Bukkit.getPlayer(id) != null) {
                anyOnline = true;
                break;
            }
        }
        if (!anyOnline) {
            emergencyEnd("No quedaron jugadores");
            return;
        }
        long limit = event != null ? plugin.getConfig().getLong("events.max-duration-seconds", 3600L) * 1000L
                : skywars != null ? skywars.maxMillis() : maxMillis;
        if (limit > 0 && now - startedAt > limit) {
            broadcast("<red>Se alcanzo el tiempo maximo de partida.</red>");
            abort();
            return;
        }
        if (state == State.ROUND_END && now - stateSince > 120_000L) {
            plugin.getLogger().warning("Ronda trabada en '" + arena.name() + "': forzando cierre.");
            emergencyEnd("La ronda se quedo trabada");
        }
    }

    // ---------------- informacion para el menu de espectar ----------------

    public String statusLine() {
        if (intro != null) return "Presentacion";
        if (state == State.COUNTDOWN) return "Empezando (ronda " + round + ")";
        if (state == State.ENDING) return "Terminando";
        if (event != null) return event.statusLine();
        if (skywars != null) return skywars.statusLine();
        if (type.isFfa()) return "FFA, " + alive.size() + " vivos";
        return roundLabel();
    }

    public int spectatorCount() { return spectators.size(); }

    /** Muerte por salirse del limite de la arena: titulo al jugador y aviso a toda la partida. */
    public void killForBoundary(Player p) {
        boundaryKills.add(p.getUniqueId());
        p.showTitle(Title.title(Text.mm("<red><bold>FUERA DE LA ARENA"), Text.mm("<gray>Moriste por salirte del limite"),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(2000), Duration.ofMillis(300))));
        p.setHealth(0.0);
    }

    /** El rival en un duelo 1v1, o null si no es 1v1. */
    public UUID duelOpponent(UUID id) {
        if (event != null || !type.isDuel1v1()) return null;
        List<UUID> others = teamA.contains(id) ? teamB : teamA;
        return others.size() == 1 ? others.get(0) : null;
    }

    /** Rival(es) vistos por ese jugador (para el scoreboard). */
    public String opponentsText(UUID id) {
        if (event != null) return event.opponentsText(id);
        if (type.isFfa()) return alive.size() + " vivos";
        List<UUID> others = teamA.contains(id) ? teamB : teamA;
        if (type.isDuel1v1() && others.size() == 1) {
            UUID o = others.get(0);
            return Text.escape(name(o)) + " " + plugin.tiers().tierForKit(o, kit.name()).mini();
        }
        return others.size() + " rivales";
    }

    public List<String> participantNames() {
        List<String> list = new ArrayList<>();
        for (UUID id : participants()) list.add(name(id));
        return list;
    }

    private void cancelTask() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    // ---------------- limpieza ----------------

    private void cleanEntities() {
        World w = arena.world();
        if (w == null) return;
        double radius = plugin.getConfig().getDouble("match.cleanup-radius", 60.0);
        for (Entity en : w.getEntities()) {
            if (en instanceof Player) continue;
            boolean trash = en instanceof Item || en instanceof Projectile || en instanceof ExperienceOrb
                    || en instanceof AreaEffectCloud || en instanceof TNTPrimed || en instanceof EnderCrystal
                    || en instanceof FallingBlock;
            if (trash && arena.containsLoose(en.getLocation(), radius)) en.remove();
        }
    }

    /** Espectadores y eliminados no pueden alejarse de la arena. */
    public void keepSpectatorsInside(double radius) {
        if (intro != null) return; // durante la presentacion la camara manda
        Location c = arena.centerLocation();
        if (c == null) return;
        List<UUID> watchers = new ArrayList<>(spectators);
        for (UUID id : participants()) {
            if (!alive.contains(id) && !forfeited.contains(id)) watchers.add(id);
        }
        for (UUID id : watchers) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || p.isDead()) continue;
            if (p.getGameMode() != GameMode.SPECTATOR) applySpectatorState(p); // algo lo cambio: se corrige
            if (!p.getWorld().equals(c.getWorld()) || !arena.contains(p.getLocation(), radius)) p.teleport(c);
        }
    }

    // ---------------- colores de equipo (Party Split) ----------------

    private void applyTeamColors() {
        if (!teamColored()) return;
        for (UUID id : teamA) colorPlayer(id, NamedTextColor.AQUA);
        for (UUID id : teamB) colorPlayer(id, NamedTextColor.RED);
    }

    private void colorPlayer(UUID id, NamedTextColor color) {
        Player p = Bukkit.getPlayer(id);
        if (p == null) return;
        plugin.boards().setTeamColor(p.getName(), color);
        plugin.tiers().refresh(p, color);
    }

    private void removeTeamColor(Player p) {
        if (!teamColored()) return;
        plugin.boards().clearTeamColor(p.getName());
        plugin.tiers().refresh(p, null);
    }

    private void removeAllTeamColors() {
        if (!teamColored()) return;
        for (UUID id : participants()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) removeTeamColor(p);
        }
    }
}
