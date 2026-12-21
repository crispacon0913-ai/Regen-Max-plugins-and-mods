package com.lostworld.practice.match;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.event.EventDef;
import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.util.LocRef;
import com.lostworld.practice.util.Text;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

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
 * Logica propia de un evento dentro de una partida (Match): respawns, zonas de spawn, kits por equipo,
 * bloques objetivo (con vida, barra y particulas), temporizador y condiciones de victoria.
 */
public class EventRuntime {

    private static class Obj {
        final EventDef.Objective def;
        int hpLeft;
        BossBar bar;
        boolean done;

        Obj(EventDef.Objective def) {
            this.def = def;
            this.hpLeft = def.hp;
        }
    }

    private final PracticePlugin plugin;
    private final Match match;
    private final EventDef def;

    private final Map<UUID, Integer> respawnsLeft = new HashMap<>();
    private final Set<UUID> eliminated = new HashSet<>();
    private final Set<UUID> pending = new HashSet<>();
    private final Map<UUID, Long> protectedUntil = new HashMap<>();
    private final List<Obj> objectives = new ArrayList<>();
    private final Set<UUID> viewers = new HashSet<>();
    private final Map<UUID, Long> lastHit = new HashMap<>();
    private static final long HIT_COOLDOWN_MS = 250L;

    private LandingRuntime landing;
    private BombingRuntime bombing;
    private BukkitTask ticker;
    private BukkitTask particles;
    private long endAt = 0;
    private boolean stopped = false;
    private long lastWarn = Long.MAX_VALUE;

    EventRuntime(PracticePlugin plugin, Match match, EventDef def) {
        this.plugin = plugin;
        this.match = match;
        this.def = def;
        for (EventDef.Objective o : def.objectives) {
            if (o.type == EventDef.Objective.Type.DESTROY_BLOCK && o.block != null) objectives.add(new Obj(o));
        }
    }

    EventDef def() { return def; }

    public static String fmt(long seconds) {
        long s = Math.max(0, seconds);
        return String.format("%d:%02d", s / 60, s % 60);
    }

    /** Texto con lo que tiene que lograr un equipo para ganar. */
    public static String goals(EventDef def, String teamKey) {
        List<String> parts = new ArrayList<>();
        boolean destroy = false;
        boolean eliminate = false;
        for (EventDef.Objective o : def.objectives) {
            if (!teamKey.equalsIgnoreCase(o.team)) continue;
            if (o.type == EventDef.Objective.Type.DESTROY_BLOCK && !destroy) {
                parts.add("destruir el bloque objetivo");
                destroy = true;
            }
            if (o.type == EventDef.Objective.Type.ELIMINATE && !eliminate) {
                parts.add("eliminar a todos los rivales");
                eliminate = true;
            }
        }
        if (def.timeLimit > 0 && teamKey.equalsIgnoreCase(def.onTimeout)) parts.add("resistir " + fmt(def.timeLimit));
        return parts.isEmpty() ? "sin objetivo" : String.join(" o ", parts);
    }

    private String teamKey(UUID id) {
        return match.sideOf(id) == Match.Side.A ? "blue" : "red";
    }

    String teamName(Match.Side s) {
        return s == Match.Side.A ? def.blue.name : def.red.name;
    }

    // ---------------- kits y spawns ----------------

    Kit kitFor(UUID id) {
        EventDef.Team t = def.team(teamKey(id));
        Kit k = (t == null || t.kit == null) ? null : plugin.kits().get(t.kit);
        return k != null ? k : match.kit();
    }

    Location spawnFor(UUID id) {
        EventDef.Team t = def.team(teamKey(id));
        if (t == null || t.spawns.isEmpty()) return null;
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        LocRef zone = t.spawns.get(rnd.nextInt(t.spawns.size()));
        Location l = zone.toLocation();
        if (l == null) return null;
        double ang = rnd.nextDouble(Math.PI * 2);
        double dist = Math.sqrt(rnd.nextDouble()) * def.spawnRadius;
        return l.add(Math.cos(ang) * dist, 0, Math.sin(ang) * dist);
    }

    // ---------------- inicio / fin ----------------

    void announceBriefing() {
        match.broadcast("<gold><bold>" + def.display + "</bold></gold>");
        match.broadcast("<aqua>" + def.blue.name + "</aqua> <gray>→</gray> " + goals(def, "blue"));
        match.broadcast("<red>" + def.red.name + "</red> <gray>→</gray> " + goals(def, "red"));
        match.broadcast("<gray>Respawns por jugador: <white>" + def.respawns + "</white>"
                + (def.timeLimit > 0 ? " <gray>| Tiempo: <white>" + fmt(def.timeLimit) + "</white>" : ""));
    }

    void onFightStart() {
        for (Obj o : objectives) {
            o.hpLeft = o.def.hp;
            o.done = false;
            o.bar = makeBar(o);
        }
        if (def.timeLimit > 0) endAt = System.currentTimeMillis() + def.timeLimit * 1000L;
        for (Player p : match.recipients()) showTo(p);
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSafe, 20L, 20L);
        if (!def.lanes.isEmpty()) {
            landing = new LandingRuntime(plugin, match, def);
            if (landing.hasLanes()) landing.start();
        }
        if (!def.bombPoints.isEmpty()) {
            bombing = new BombingRuntime(plugin, match, def, landing);
            bombing.start();
        }
        particles = Bukkit.getScheduler().runTaskTimer(plugin, this::particlesSafe, 10L, 10L);
        runCommands("start");
    }

    /** events.commands.EVENTO.start|end de config.yml, como consola (por ejemplo para el plugin WW2). */
    private void runCommands(String when) {
        for (String cmd : plugin.getConfig().getStringList("events.commands." + def.id + "." + when)) {
            String c = cmd.startsWith("/") ? cmd.substring(1) : cmd;
            try {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c.replace("{evento}", def.id));
            } catch (Exception e) {
                plugin.getLogger().warning("Comando de evento fallo (" + c + "): " + e.getMessage());
            }
        }
    }

    void stop() {
        if (stopped) return;
        stopped = true;
        if (ticker != null) ticker.cancel();
        if (particles != null) particles.cancel();
        if (landing != null) landing.stop();
        if (bombing != null) bombing.stop();
        runCommands("end");
        for (UUID id : new ArrayList<>(viewers)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            for (Obj o : objectives) if (o.bar != null) p.hideBossBar(o.bar);
        }
        viewers.clear();
        protectedUntil.clear();
    }

    // ---------------- barras de vida del objetivo ----------------

    private BossBar makeBar(Obj o) {
        boolean ownerIsRed = "blue".equalsIgnoreCase(o.def.team); // si gana el azul, el bloque es del rojo
        return BossBar.bossBar(barTitle(o), 1f, ownerIsRed ? BossBar.Color.RED : BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
    }

    private Component barTitle(Obj o) {
        String owner = "blue".equalsIgnoreCase(o.def.team) ? def.red.name : def.blue.name;
        return Text.mm("<white>Objetivo de " + owner + " <gray>-</gray> <yellow>" + o.hpLeft + "/" + o.def.hp);
    }

    private void updateBar(Obj o) {
        if (o.bar == null) return;
        o.bar.progress(Math.max(0f, Math.min(1f, (float) o.hpLeft / (float) o.def.hp)));
        o.bar.name(barTitle(o));
    }

    void showTo(Player p) {
        for (Obj o : objectives) {
            if (!o.done && o.bar != null) p.showBossBar(o.bar);
        }
        viewers.add(p.getUniqueId());
    }

    void hideFrom(Player p) {
        for (Obj o : objectives) {
            if (o.bar != null) p.hideBossBar(o.bar);
        }
        viewers.remove(p.getUniqueId());
    }

    // ---------------- temporizador y particulas ----------------

    private void tickSafe() {
        try {
            tick();
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Error en el evento '" + def.id + "'", t);
            match.emergencyEnd("Ocurrio un error interno");
        }
    }

    private void tick() {
        if (stopped || match.state() != Match.State.ACTIVE || endAt <= 0) return;
        long left = (endAt - System.currentTimeMillis() + 999) / 1000;
        if (left <= 0) {
            timeout();
            return;
        }
        if ((left == 60 || left == 30 || left == 10) && left != lastWarn) {
            lastWarn = left;
            match.broadcast("<yellow>Quedan <white>" + fmt(left) + "</white>.</yellow>");
        }
    }

    private void timeout() {
        Match.Side winner = "blue".equalsIgnoreCase(def.onTimeout) ? Match.Side.A
                : "red".equalsIgnoreCase(def.onTimeout) ? Match.Side.B : Match.Side.NONE;
        match.broadcast("<yellow>¡Se acabo el tiempo!</yellow>");
        match.endMatch(winner, null);
    }

    private void particlesSafe() {
        try {
            if (stopped || match.state() != Match.State.ACTIVE) return;
            for (Obj o : objectives) {
                if (o.done || o.def.block == null) continue;
                Location l = o.def.block.toLocation();
                if (l == null) continue;
                World w = l.getWorld();
                for (double y = 0.5; y <= 6.0; y += 0.5) {
                    w.spawnParticle(Particle.END_ROD, l.getX() + 0.5, l.getY() + y, l.getZ() + 0.5, 1, 0.1, 0.0, 0.1, 0.0, null, true);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    long timeLeft() {
        if (endAt <= 0) return -1;
        return Math.max(0, (endAt - System.currentTimeMillis() + 999) / 1000);
    }

    // ---------------- muertes y respawns ----------------

    boolean isOut(UUID id) {
        return match.forfeitedSet().contains(id) || eliminated.contains(id);
    }

    private int remaining(List<UUID> team) {
        int c = 0;
        for (UUID id : team) if (!isOut(id)) c++;
        return c;
    }

    void onDeath(Player victim) {
        UUID id = victim.getUniqueId();
        protectedUntil.remove(id);
        String key = teamKey(id);
        int left = respawnsLeft.getOrDefault(id, def.respawnsFor(key));
        if (left <= 0) {
            eliminated.add(id);
            victim.sendMessage(Text.mm(Text.PREFIX + "<red>Te quedaste sin respawns. Ahora estas espectando.</red>"));
            match.broadcast("<gray>" + Text.escape(victim.getName()) + " quedo eliminado (sin respawns).</gray>");
            return;
        }
        respawnsLeft.put(id, left - 1);
        pending.add(id);
        final int delay = Math.max(1, def.respawnDelay);
        final int remainingAfter = left - 1;
        new BukkitRunnable() {
            int seconds = delay;

            @Override
            public void run() {
                Player p = Bukkit.getPlayer(id);
                if (stopped || p == null || !p.isOnline() || match.state() == Match.State.ENDING || !pending.contains(id)) {
                    pending.remove(id);
                    cancel();
                    return;
                }
                if (seconds <= 0) {
                    cancel();
                    respawn(p, remainingAfter);
                    return;
                }
                p.sendActionBar(Text.mm("<yellow>Reapareces en <white>" + seconds + "s</white> <gray>| Respawns restantes: <white>"
                        + remainingAfter + "</white>"));
                seconds--;
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void respawn(Player p, int remainingAfter) {
        UUID id = p.getUniqueId();
        pending.remove(id);
        if (match.forfeitedSet().contains(id) || match.state() == Match.State.ENDING) return;
        match.aliveSet().add(id);
        match.prepare(p); // spawn de una zona de su equipo, kit del equipo, vida completa
        protectedUntil.put(id, System.currentTimeMillis() + def.protection * 1000L);
        p.showTitle(Title.title(Text.mm("<green><bold>¡A pelear!"), Text.mm("<gray>Respawns restantes: <white>" + remainingAfter),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1500), Duration.ofMillis(300))));
        showTo(p);
    }

    /** Sentado en una lancha (inmortal hasta bajarse). */
    boolean isSeated(UUID id) { return landing != null && landing.isSeated(id); }

    boolean landingClick(Player p, Block b, boolean right) { return landing != null && landing.handleClick(p, b, right); }

    boolean landingDismount(Player p, boolean cancellable) { return landing != null && landing.handleDismount(p, cancellable); }

    void landingLeave(Player p) {
        if (landing != null) landing.handleLeave(p);
    }

    boolean isProtected(UUID id) {
        Long until = protectedUntil.get(id);
        return until != null && until > System.currentTimeMillis();
    }

    void clearProtection(UUID id) {
        protectedUntil.remove(id);
    }

    // ---------------- condiciones de victoria ----------------

    /** Revisa los objetivos "eliminar a todos". */
    void checkWin() {
        for (EventDef.Objective o : def.objectives) {
            if (o.type != EventDef.Objective.Type.ELIMINATE) continue;
            Match.Side winner = "blue".equalsIgnoreCase(o.team) ? Match.Side.A : Match.Side.B;
            List<UUID> enemies = winner == Match.Side.A ? match.teamB() : match.teamA();
            if (remaining(enemies) == 0) {
                match.endMatch(winner, null);
                return;
            }
        }
    }

    // ---------------- bloque objetivo ----------------

    private Obj objectiveAt(Block b) {
        for (Obj o : objectives) {
            LocRef r = o.def.block;
            if (r == null || !r.world().equals(b.getWorld().getName())) continue;
            if ((int) Math.floor(r.x()) == b.getX() && (int) Math.floor(r.y()) == b.getY() && (int) Math.floor(r.z()) == b.getZ()) {
                return o;
            }
        }
        return null;
    }

    boolean isObjective(Block b) { return objectiveAt(b) != null; }

    /** true si ese bloque es un objetivo. Cada jugador puede golpearlo como maximo cada HIT_COOLDOWN_MS. */
    boolean handleObjectiveHit(Player p, Block b) {
        Obj o = objectiveAt(b);
        if (o == null) return false;
        if (o.done || match.state() != Match.State.ACTIVE) return true;
        long now = System.currentTimeMillis();
        Long last = lastHit.get(p.getUniqueId());
        if (last != null && now - last < HIT_COOLDOWN_MS) return true;
        lastHit.put(p.getUniqueId(), now);

        Match.Side winnerSide = "blue".equalsIgnoreCase(o.def.team) ? Match.Side.A : Match.Side.B;
        if (match.sideOf(p.getUniqueId()) != winnerSide) {
            p.sendActionBar(Text.mm("<red>Ese es el objetivo de tu equipo: no puedes danarlo.</red>"));
            return true;
        }
        o.hpLeft = Math.max(0, o.hpLeft - 1);
        updateBar(o);
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        b.getWorld().playSound(c, Sound.BLOCK_ANVIL_LAND, 0.6f, 1.4f);
        b.getWorld().spawnParticle(Particle.CRIT, c, 12, 0.3, 0.3, 0.3, 0.1);
        p.sendActionBar(Text.mm("<gold>Objetivo: <white>" + o.hpLeft + "/" + o.def.hp));
        if (o.hpLeft <= 0) destroy(o, b, winnerSide, p);
        return true;
    }

    private void destroy(Obj o, Block b, Match.Side winnerSide, Player breaker) {
        o.done = true;
        match.tracker().recordBefore(b); // se restaura al terminar
        b.setType(Material.AIR);
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        b.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, c, 1);
        b.getWorld().playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.8f);
        for (UUID id : new ArrayList<>(viewers)) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && o.bar != null) p.hideBossBar(o.bar);
        }
        match.broadcast("<gold><bold>¡Objetivo destruido por</bold></gold> <white>" + Text.escape(breaker.getName()) + "</white><gold>!</gold>");
        match.endMatch(winnerSide, null);
    }

    // ---------------- informacion (scoreboard / menu) ----------------

    String statusLine() {
        long t = timeLeft();
        return (t >= 0 ? fmt(t) + " | " : "") + remaining(match.teamA()) + " vs " + remaining(match.teamB());
    }

    String opponentsText(UUID id) {
        List<UUID> enemies = match.sideOf(id) == Match.Side.A ? match.teamB() : match.teamA();
        return remaining(enemies) + " rivales";
    }

    private String objectiveText() {
        List<String> parts = new ArrayList<>();
        for (Obj o : objectives) {
            if (!o.done) parts.add(o.hpLeft + "/" + o.def.hp);
        }
        return parts.isEmpty() ? "-" : String.join(" | ", parts);
    }

    Map<String, String> vars(UUID id) {
        Map<String, String> v = new HashMap<>();
        boolean player = match.isParticipant(id);
        String key = teamKey(id);
        EventDef.Team team = def.team(key);
        boolean blue = "blue".equals(key);
        v.put("%event%", def.display);
        v.put("%team%", player ? (blue ? "<aqua>" : "<red>") + team.name + (blue ? "</aqua>" : "</red>") : "-");
        int left = respawnsLeft.getOrDefault(id, def.respawnsFor(key));
        v.put("%respawns%", player ? (eliminated.contains(id) ? "0" : String.valueOf(left)) : "-");
        long t = timeLeft();
        v.put("%timer%", t < 0 ? "∞" : fmt(t));
        List<UUID> allies = (!player || blue) ? match.teamA() : match.teamB();
        List<UUID> enemies = (!player || blue) ? match.teamB() : match.teamA();
        v.put("%ally_alive%", String.valueOf(remaining(allies)));
        v.put("%enemy_alive%", String.valueOf(remaining(enemies)));
        v.put("%objective%", objectiveText());
        return v;
    }
}
