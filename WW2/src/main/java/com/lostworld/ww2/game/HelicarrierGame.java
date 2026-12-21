package com.lostworld.ww2.game;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.Teams;
import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.ai.Pilot;
import com.lostworld.ww2.vehicle.Kind;
import com.lostworld.ww2.vehicle.Vehicle;
import com.lostworld.ww2.vehicle.VehicleDef;
import com.lostworld.ww2.vehicle.VehicleManager;
import com.lostworld.ww2.vehicle.kinds.HeliVehicle;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Helicarriers: dos naves quietas en el aire (rojo y azul), cada una con sus puntos clave (normalmente 3).
 * Es la guerra de cruceros con:
 * <ul>
 *   <li>los vehiculos colocados con la herramienta (torretas, aviones, helicopteros) que reaparecen en su lugar;</li>
 *   <li>bots de aviones que salen siempre (muere uno, sale otro), mas mientras mas jugadores haya;</li>
 *   <li>explosiones, fuego antiaereo y humo en el aire para que se vea viva la batalla, sin romper nada del mapa.</li>
 * </ul>
 */
final class HelicarrierGame extends CruiserGame {
    static final String AI_TEAM = DefenseGame.AI_TEAM;

    private final VehicleManager vm;
    private final ThreadLocalRandom rnd = ThreadLocalRandom.current();
    private final Consumer<Vehicle> onGone = this::vehicleGone;

    // vehiculos colocados
    private final Map<Vehicle, Integer> placedAlive = new LinkedHashMap<>();
    private final Map<Integer, Long> placedRespawnAt = new HashMap<>();
    private final Map<Vehicle, Integer> placedIdle = new HashMap<>();

    // bots
    private final Map<Vehicle, Pilot> bots = new LinkedHashMap<>();
    private final List<Long> botRespawnAt = new ArrayList<>();
    private long nextBotSpawn;
    private double aimMul = 1, rateMul = 1, hpMul = 1;

    // el mapa
    private World world;
    private Vector mid;
    private double spread, airY;
    /** Valor que tenia el ajuste de las armas que rompen bloques (para dejarlo como estaba). */
    private Integer oldBreaks;
    /** Explosiones que se ven al caer un punto: tick -> lugar. */
    private final List<Object[]> booms = new ArrayList<>();

    HelicarrierGame(WW2Plugin plugin, GameManager gm, GameDef def) {
        super(plugin, gm, def);
        this.vm = plugin.vehicles();
    }

    // ------------------------------------------------------------------ empezar y terminar

    @Override
    protected void begin() {
        super.begin();
        world = world();
        measureMap();
        switch (def.botLevel.toLowerCase(Locale.ROOT)) {
            case "facil" -> { aimMul = 2.0; rateMul = 1.6; hpMul = 0.7; }
            case "dificil" -> { aimMul = 0.6; rateMul = 0.8; hpMul = 1.3; }
            case "experto" -> { aimMul = 0.35; rateMul = 0.6; hpMul = 1.6; }
            default -> { aimMul = 1; rateMul = 1; hpMul = 1; }
        }
        vm.onDestroyed(onGone);
        for (int k = 0; k < def.placed.size(); k++) spawnPlaced(k);
        gunsKeepBlocks(true);
        nextBotSpawn = tick + 60;
        gm.broadcastGame("<gray>Destruye los <white>" + def.engines.get("rojo").size() + " " + def.pointsWord() + "</white> del "
                + def.baseWord() + " enemigo: con armas, explosivos o a golpes. <white>¡Cuidado con los aviones!</white></gray>");
    }

    @Override
    protected void cleanup() {
        vm.offDestroyed(onGone);
        for (Vehicle v : new ArrayList<>(bots.keySet())) vm.remove(v);
        bots.clear();
        for (Vehicle v : new ArrayList<>(placedAlive.keySet())) vm.remove(v);
        placedAlive.clear();
        placedRespawnAt.clear();
        gunsKeepBlocks(false);
        super.cleanup();
    }

    /** Centro entre las dos naves, cuanto miden y a que altura vuelan los bots. */
    private void measureMap() {
        List<Location> pts = new ArrayList<>();
        for (List<Engine> list : engines.values()) for (Engine e : list) pts.add(e.center);
        if (pts.isEmpty() || world == null) {
            mid = new Vector();
            return;
        }
        double x = 0, y = 0, z = 0;
        for (Location l : pts) {
            x += l.getX();
            y += l.getY();
            z += l.getZ();
        }
        mid = new Vector(x / pts.size(), y / pts.size(), z / pts.size());
        double far = 0;
        for (Location l : pts) far = Math.max(far, Math.hypot(l.getX() - mid.getX(), l.getZ() - mid.getZ()));
        spread = Math.max(60, far + 40);
        airY = Math.min(world.getMaxHeight() - 20, mid.getY() + 25);
    }

    /**
     * Las armas del datapack rompen bloques segun un ajuste del scoreboard (GLOBAL breaksBlocks).
     * Durante la partida se apaga y al terminar vuelve a como estaba.
     */
    private void gunsKeepBlocks(boolean on) {
        if (!plugin.getConfig().getBoolean("helicarriers.armas-no-rompen", true)) return;
        try {
            Objective o = Bukkit.getScoreboardManager().getMainScoreboard().getObjective("breaksBlocks");
            if (o == null) return;
            Score sc = o.getScore("GLOBAL");
            if (on) {
                oldBreaks = sc.isScoreSet() ? sc.getScore() : null;
                sc.setScore(0);
            } else if (oldBreaks != null) {
                sc.setScore(oldBreaks);
                oldBreaks = null;
            }
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("No se pudo cambiar el ajuste de las armas que rompen bloques: " + ex);
        }
    }

    // ------------------------------------------------------------------ tick

    @Override
    protected void update() {
        super.update();
        if (ended) return;
        Rules r = plugin.rules();
        for (Pilot p : new ArrayList<>(bots.values())) p.think(r, tick);
        if (tick % 20 == 0) {
            despawnLost();
            placedTick();
        }
        botsTick(r);
        effects();
    }

    // ------------------------------------------------------------------ vehiculos colocados

    private void spawnPlaced(int index) {
        GameDef.Placed p = def.placed.get(index);
        VehicleDef d = plugin.defs().get(p.vehicle());
        Location at = p.at().location();
        if (d == null || d.missing() != null || at == null || d.kind == Kind.BARCO) return;
        Vehicle v = vm.spawn(d, at, p.team(), false, null, index, false);
        if (v == null) return;
        v.yaw = p.at().yaw();
        v.spawned = true;
        placedAlive.put(v, index);
    }

    private int respawnOf(GameDef.Placed p) {
        if (p.respawn() >= 0) return p.respawn();
        return Math.max(0, plugin.getConfig().getInt("helicarriers.reaparicion-vehiculos", 30));
    }

    private void placedTick() {
        for (Map.Entry<Integer, Long> e : new ArrayList<>(placedRespawnAt.entrySet())) {
            if (e.getValue() > tick) continue;
            placedRespawnAt.remove(e.getKey());
            if (e.getKey() < def.placed.size()) spawnPlaced(e.getKey());
        }
        // un vehiculo abandonado lejos de su lugar vuelve solo
        int back = plugin.getConfig().getInt("helicarriers.volver-abandonados-segundos", 45);
        if (back <= 0) return;
        for (Map.Entry<Vehicle, Integer> e : new ArrayList<>(placedAlive.entrySet())) {
            Vehicle v = e.getKey();
            GameDef.Placed p = def.placed.get(e.getValue());
            Location home = p.at().location();
            boolean away = home != null && (home.getWorld() != v.world || Math.hypot(v.x - home.getX(), v.z - home.getZ()) > 20 || Math.abs(v.y - home.getY()) > 15);
            if (!v.empty() || !away) {
                placedIdle.remove(v);
                continue;
            }
            int idle = placedIdle.merge(v, 1, Integer::sum);
            if (idle < back) continue;
            placedIdle.remove(v);
            placedAlive.remove(v);
            vm.remove(v);
            spawnPlaced(e.getValue());
        }
    }

    // ------------------------------------------------------------------ bots

    /** Cuantos bots tiene que haber ahora. */
    private int botTarget() {
        if (def.enemies.isEmpty()) return 0;
        int n = (int) Math.round(def.botBase + def.botPerPlayer * players().size());
        return Math.max(0, Math.min(Math.max(0, def.botMax), n));
    }

    private void botsTick(Rules r) {
        int want = botTarget();
        if (want <= 0 || tick < nextBotSpawn) return;
        botRespawnAt.removeIf(t -> t <= tick);
        // los que murieron hace poco cuentan hasta que pase su tiempo de reaparicion
        if (bots.size() + botRespawnAt.size() >= want) return;
        nextBotSpawn = tick + 10;
        spawnBot(r);
    }

    private String botTeam() {
        if (!"equipos".equalsIgnoreCase(def.botSide)) return AI_TEAM;
        int red = 0, blue = 0;
        for (Vehicle v : bots.keySet()) {
            if ("rojo".equals(v.team)) red++;
            else if ("azul".equals(v.team)) blue++;
        }
        return red <= blue ? "rojo" : "azul";
    }

    private void spawnBot(Rules r) {
        VehicleDef d = plugin.defs().get(def.enemies.get(rnd.nextInt(def.enemies.size())));
        if (d == null || d.missing() != null || (d.kind != Kind.AVION && d.kind != Kind.HELICOPTERO)) return;
        String team = botTeam();
        Location at = botSpawn(team);
        if (at == null) return;
        Vehicle v = vm.spawn(d, at, team, false, null, 0, true);
        if (v == null) return;
        v.grounded = false;
        v.drone = true;
        v.yaw = at.getYaw();
        if (v instanceof HeliVehicle h) h.rotor = 1;
        else v.speed = r.cruise;
        double base = v instanceof HeliVehicle ? (r.ai.heliHealth() > 0 ? r.ai.heliHealth() : v.maxHealth)
                : (r.ai.planeHealth() > 0 ? r.ai.planeHealth() : v.maxHealth);
        v.health = v.maxHealth = base * hpMul;
        Pilot.Pattern pat;
        if (d.kind == Kind.HELICOPTERO) pat = Pilot.Pattern.FLOTAR;
        else {
            List<Pilot.Pattern> list = List.of(Pilot.Pattern.PASADA, Pilot.Pattern.PASADA, Pilot.Pattern.CIRCULO, Pilot.Pattern.ZIGZAG, Pilot.Pattern.BOMBARDERO);
            pat = list.get(rnd.nextInt(list.size()));
        }
        Pilot p = new Pilot(v, pat, Pilot.Aim.MIXTO, new BotTargets(team), vm);
        p.aimMul = aimMul;
        p.rateMul = rateMul;
        bots.put(v, p);
    }

    /** Una aparicion marcada, o un punto al azar en un circulo alrededor de las dos naves. */
    private Location botSpawn(String team) {
        List<Location> ok = new ArrayList<>();
        for (Spot s : def.enemySpawns) {
            Location l = s.location();
            if (l != null && l.getWorld() == world) ok.add(l);
        }
        Location at;
        if (!ok.isEmpty()) at = ok.get(rnd.nextInt(ok.size())).clone();
        else {
            if (world == null) return null;
            double a = rnd.nextDouble() * Math.PI * 2, rad = spread + 60;
            at = new Location(world, mid.getX() + Math.cos(a) * rad, airY + rnd.nextDouble(-5, 10), mid.getZ() + Math.sin(a) * rad);
        }
        double dx = mid.getX() - at.getX(), dz = mid.getZ() - at.getZ();
        at.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
        at.setPitch(0);
        return at;
    }

    private void despawnLost() {
        if (world == null) return;
        double max = spread + 300;
        for (Vehicle v : new ArrayList<>(bots.keySet())) {
            double dx = v.x - mid.getX(), dz = v.z - mid.getZ();
            if (v.dead || dx * dx + dz * dz > max * max || v.y < world.getMinHeight()) {
                bots.remove(v);
                vm.remove(v);
            }
        }
    }

    private void vehicleGone(Vehicle v) {
        Integer idx = placedAlive.remove(v);
        if (idx != null) {
            placedIdle.remove(v);
            if (!ended && idx < def.placed.size()) placedRespawnAt.put(idx, tick + respawnOf(def.placed.get(idx)) * 20L);
            return;
        }
        Pilot p = bots.remove(v);
        if (p == null || ended) return;
        botRespawnAt.add(tick + Math.max(0, def.botRespawn) * 20L);
        if (v.lastDamager != null && playing(v.lastDamager)) {
            addKill(v.lastDamager);
            Player k = Bukkit.getPlayer(v.lastDamager);
            if (k != null) {
                gm.actionBar(k, "<gold>+1 avion derribado</gold> <gray>(" + kills.getOrDefault(k.getUniqueId(), 0) + ")</gray>");
                k.playSound(k.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.4f);
            }
        }
    }

    /** A quien atacan los bots de un bando. */
    private final class BotTargets implements Pilot.Targets {
        final String team;

        BotTargets(String team) {
            this.team = team;
        }

        /** Un lugar de una nave enemiga (de las dos si son de la IA), sobre o al lado de uno de sus puntos. */
        @Override
        public Location objective(Pilot p) {
            List<Engine> pool = new ArrayList<>();
            for (Map.Entry<String, List<Engine>> e : engines.entrySet()) {
                if (team.equals(e.getKey())) continue;
                pool.addAll(e.getValue());
            }
            if (pool.isEmpty()) return null;
            Engine e = pool.get(rnd.nextInt(pool.size()));
            return e.center.clone().add(rnd.nextDouble(-12, 12), rnd.nextDouble(0, 4), rnd.nextDouble(-12, 12));
        }

        @Override
        public Player player(Location from, double range) {
            Player best = null;
            double bd = range * range;
            for (Player p : active(null)) {
                if (team.equals(team(p.getUniqueId()))) continue;
                if (p.getWorld() != from.getWorld() || p.isDead() || p.getGameMode() == GameMode.SPECTATOR) continue;
                double d = p.getLocation().distanceSquared(from);
                if (d < bd) {
                    bd = d;
                    best = p;
                }
            }
            return best;
        }
    }

    @Override
    protected boolean botShot(com.lostworld.ww2.ballistics.Ballistics.Shot s) {
        return s.source instanceof Vehicle v && bots.containsKey(v);
    }

    // ------------------------------------------------------------------ efectos (solo particulas y sonidos)

    @Override
    protected void pointDestroyed(Engine e) {
        // una cadena de explosiones durante unos segundos, sin romper nada
        for (int k = 0; k < 8; k++) {
            Location l = e.center.clone().add(rnd.nextDouble(-6, 6), rnd.nextDouble(-2, 5), rnd.nextDouble(-6, 6));
            booms.add(new Object[]{tick + 5 + k * 6L + rnd.nextInt(5), l});
        }
    }

    private void effects() {
        if (world == null) return;
        if (!booms.isEmpty()) {
            for (Object[] b : new ArrayList<>(booms)) {
                if ((long) b[0] > tick) continue;
                booms.remove(b);
                Location l = (Location) b[1];
                world.spawnParticle(Particle.EXPLOSION_EMITTER, l, 1, 0, 0, 0, 0, null, true);
                world.spawnParticle(Particle.FLAME, l, 25, 1.2, 1.2, 1.2, 0.08, null, true);
                world.spawnParticle(Particle.LARGE_SMOKE, l, 20, 1, 1, 1, 0.05, null, true);
                world.playSound(l, Sound.ENTITY_GENERIC_EXPLODE, 4f, 0.6f + rnd.nextFloat() * 0.3f);
            }
        }
        if (def.effects <= 0) return;
        // mas jugadores = mas cosas pasando en el cielo
        double rate = def.effects * (0.6 + 0.08 * Math.min(40, players().size()));
        if (rnd.nextDouble() < 0.06 * rate) flak();
        if (rnd.nextDouble() < 0.015 * rate) farBlast();
        if (rnd.nextDouble() < 0.03 * rate) tracers();
    }

    /** Un punto al azar del cielo de la batalla (entre y alrededor de las dos naves). */
    private Location skyPoint(double extra) {
        double a = rnd.nextDouble() * Math.PI * 2, rad = rnd.nextDouble() * (spread + extra);
        return new Location(world, mid.getX() + Math.cos(a) * rad, mid.getY() + rnd.nextDouble(8, 45), mid.getZ() + Math.sin(a) * rad);
    }

    /** Fuego antiaereo: estallidos negros en el aire. */
    private void flak() {
        Location c = skyPoint(40);
        int n = 1 + rnd.nextInt(3);
        for (int k = 0; k < n; k++) {
            Location l = c.clone().add(rnd.nextDouble(-6, 6), rnd.nextDouble(-3, 3), rnd.nextDouble(-6, 6));
            world.spawnParticle(Particle.EXPLOSION, l, 1, 0, 0, 0, 0, null, true);
            world.spawnParticle(Particle.LARGE_SMOKE, l, 8, 0.5, 0.5, 0.5, 0.01, null, true);
            world.spawnParticle(Particle.SQUID_INK, l, 6, 0.4, 0.4, 0.4, 0.02, null, true);
        }
        world.playSound(c, Sound.ENTITY_FIREWORK_ROCKET_BLAST_FAR, 3f, 0.5f);
    }

    /** Una explosion grande a lo lejos (un avion que cae en otra parte de la batalla). */
    private void farBlast() {
        Location l = skyPoint(120);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, l, 1, 0, 0, 0, 0, null, true);
        world.spawnParticle(Particle.FLAME, l, 30, 1.5, 1.5, 1.5, 0.1, null, true);
        world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, l, 6, 1, 1, 1, 0.02, null, true);
        world.playSound(l, Sound.ENTITY_GENERIC_EXPLODE, 6f, 0.5f);
        // humo cayendo
        for (int k = 1; k <= 6; k++) {
            world.spawnParticle(Particle.LARGE_SMOKE, l.clone().add(rnd.nextDouble(-1, 1), -k * 1.5, rnd.nextDouble(-1, 1)), 3, 0.3, 0.3, 0.3, 0.01, null, true);
        }
    }

    /** Rafagas trazadoras desde una nave hacia el cielo. */
    private void tracers() {
        List<Engine> all = new ArrayList<>();
        for (List<Engine> list : engines.values()) all.addAll(list);
        if (all.isEmpty()) return;
        Engine e = all.get(rnd.nextInt(all.size()));
        Location from = e.center.clone().add(rnd.nextDouble(-20, 20), rnd.nextDouble(4, 10), rnd.nextDouble(-20, 20));
        Location to = skyPoint(60);
        Vector dir = to.toVector().subtract(from.toVector());
        double len = dir.length();
        if (len < 1) return;
        dir.multiply(1 / len);
        Particle.DustOptions dust = new Particle.DustOptions(Teams.NAMES.get(0).equals(e.team) ? org.bukkit.Color.fromRGB(255, 120, 60) : org.bukkit.Color.fromRGB(120, 220, 255), 1.3f);
        for (double t = 0; t < Math.min(len, 60); t += 1.5) {
            world.spawnParticle(Particle.DUST, from.clone().add(dir.clone().multiply(t)), 1, 0, 0, 0, 0, dust, true);
        }
        world.playSound(from, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 2f);
    }
}
