package com.lostworld.ww2.game;

import com.lostworld.ww2.Rules;
import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.ai.Pilot;
import com.lostworld.ww2.ballistics.Ballistics;
import com.lostworld.ww2.util.Msg;
import com.lostworld.ww2.vehicle.Impacts;
import com.lostworld.ww2.vehicle.Kind;
import com.lostworld.ww2.vehicle.Vehicle;
import com.lostworld.ww2.vehicle.VehicleDef;
import com.lostworld.ww2.vehicle.VehicleManager;
import com.lostworld.ww2.vehicle.kinds.HeliVehicle;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Modo defensa: los jugadores defienden un barco (una zona del mapa) de oleadas de aviones y helicopteros de la IA.
 * Las balas y bombas de la IA que pegan en el barco le bajan la vida; los kamikazes que chocan contra el, mucho mas.
 * Ganan si aguantan todas las oleadas; pierden si el barco se hunde o se quedan sin jugadores.
 */
final class DefenseGame extends Game implements Impacts, Pilot.Targets {
    static final String AI_TEAM = "ia";

    private record Spawn(VehicleDef def, Pilot.Pattern pattern, Pilot.Aim aim, double health, Location at, float yaw) {}

    private final VehicleManager vm;
    private World world;
    private BoundingBox box;
    private double hp, maxHp;
    private BossBar bar;
    private final Map<Vehicle, Pilot> pilots = new LinkedHashMap<>();
    private final Deque<Spawn> queue = new ArrayDeque<>();
    private int wave, waveTotal;
    private long waveStart, restUntil = -1, nextSpawn;
    private Scenery scenery;
    private final Consumer<Vehicle> onGone = this::vehicleGone;
    private final ThreadLocalRandom rnd = ThreadLocalRandom.current();
    private double dmgBullet, dmgBomb, dmgKamikaze, dmgCrash;
    private long lastHitSound;

    DefenseGame(WW2Plugin plugin, GameManager gm, GameDef def) {
        super(plugin, gm, def);
        this.vm = plugin.vehicles();
    }

    // ------------------------------------------------------------------ empezar y terminar

    @Override
    protected void begin() {
        Location a = def.shipA.location(), b = def.shipB.location();
        world = a.getWorld();
        box = BoundingBox.of(a.getBlock(), b.getBlock());
        maxHp = hp = Math.max(1, def.shipHealth);
        FileConfiguration c = plugin.getConfig();
        dmgBullet = c.getDouble("ia.barco.dano-bala", 4);
        dmgBomb = c.getDouble("ia.barco.dano-bomba", 120);
        dmgKamikaze = c.getDouble("ia.barco.dano-kamikaze", 350);
        dmgCrash = c.getDouble("ia.barco.dano-choque", 120);
        bar = Bukkit.createBossBar("Barco", BarColor.GREEN, BarStyle.SEGMENTED_10);
        for (Player p : players()) bar.addPlayer(p);
        vm.addImpacts(this);
        vm.onDestroyed(onGone);
        if (def.warSet != null) plugin.sets().start(def.warSet);
        scenery = new Scenery(plugin, def.decor, world, box);
        scenery.start();
        waveTotal = def.waveCount();
        restUntil = tick + 100;
        gm.broadcastGame("<gray>La primera oleada llega en 5 segundos. <white>¡A las torretas!</white></gray>");
        updateBar();
    }

    @Override
    protected void cleanup() {
        for (Vehicle v : new ArrayList<>(pilots.keySet())) vm.remove(v);
        pilots.clear();
        queue.clear();
        if (scenery != null) scenery.remove();
        if (bar != null) bar.removeAll();
        vm.removeImpacts(this);
        vm.offDestroyed(onGone);
    }

    @Override
    protected void forget(Player p) {
        if (bar != null) bar.removePlayer(p);
    }

    @Override
    protected String timeUp() {
        return hp > 0 ? "azul" : null; // aguantaron hasta el final del tiempo
    }

    @Override
    protected void playerOut() {
        if (!started || ended) return;
        if (remaining("azul") == 0) gm.end(this, null, "No quedan defensores: el barco cayo.");
    }

    // ------------------------------------------------------------------ tick

    @Override
    protected void update() {
        Rules r = plugin.rules();
        for (Pilot p : new ArrayList<>(pilots.values())) p.think(r, tick);
        if (tick % 20 == 0) despawnLost();
        spawnQueued(r);

        if (wave > 0 && restUntil < 0 && queue.isEmpty() && pilots.isEmpty()) waveCleared();
        if (restUntil >= 0) {
            long left = (restUntil - tick + 19) / 20;
            if (tick % 20 == 0 && left > 0 && wave > 0) for (Player p : players()) gm.actionBar(p, "<gray>Siguiente oleada en <white>" + left + "</white>...</gray>");
            if (tick >= restUntil) {
                restUntil = -1;
                startWave(wave + 1);
            }
        } else if (tick - waveStart > 20L * 60 * 4 && !pilots.isEmpty()) {
            // una oleada trabada (enemigos perdidos lejos): se da por terminada
            for (Vehicle v : new ArrayList<>(pilots.keySet())) vm.remove(v);
            pilots.clear();
            queue.clear();
        }
        if (tick % 10 == 0) {
            updateBar();
            damageEffects();
        }
        if (scenery != null) scenery.tick();
    }

    @Override
    protected List<String> extraLines(Player p) {
        List<String> l = new ArrayList<>();
        l.add("<gray>Barco: <" + (hp / maxHp > 0.5 ? "green" : hp / maxHp > 0.25 ? "yellow" : "red") + ">" + (int) Math.ceil(hp) + "<gray>/" + (int) maxHp);
        l.add("<gray>Oleada: <white>" + Math.max(1, wave) + "<gray>/" + waveTotal);
        l.add("<gray>Enemigos: <red>" + (pilots.size() + queue.size()));
        return l;
    }

    private void updateBar() {
        double f = Math.max(0, Math.min(1, hp / maxHp));
        bar.setProgress(f);
        bar.setColor(f > 0.5 ? BarColor.GREEN : f > 0.25 ? BarColor.YELLOW : BarColor.RED);
        int alive = pilots.size() + queue.size();
        bar.setTitle("Barco " + (int) Math.ceil(hp) + "/" + (int) maxHp + "   |   Oleada " + Math.max(1, wave) + "/" + waveTotal
                + "   |   Enemigos " + alive + (secondsLeft() >= 0 ? "   |   " + clock(secondsLeft()) : ""));
    }

    /** Humo y fuego sobre el barco cuando esta muy dañado. */
    private void damageEffects() {
        double f = hp / maxHp;
        if (f > 0.5) return;
        int n = f > 0.25 ? 1 : 3;
        for (int k = 0; k < n; k++) {
            Location l = deckPoint();
            world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, l, 2, 0.3, 0.2, 0.3, 0.02, null, true);
            if (f <= 0.25) world.spawnParticle(Particle.FLAME, l, 4, 0.3, 0.2, 0.3, 0.02);
        }
    }

    // ------------------------------------------------------------------ oleadas

    private void startWave(int n) {
        if (n > waveTotal) {
            gm.end(this, "azul", "¡Aguantaron todas las oleadas!");
            return;
        }
        wave = n;
        waveStart = tick;
        List<GameDef.Group> groups = n <= def.waves.size() && !def.waves.isEmpty() ? def.waves.get(n - 1).groups : autoWave(n);
        int total = 0;
        for (GameDef.Group g : groups) {
            VehicleDef d = plugin.defs().get(g.vehicle());
            if (d == null || d.missing() != null || (d.kind != Kind.AVION && d.kind != Kind.HELICOPTERO)) continue;
            Location base = enemySpawn();
            if (base == null) continue;
            Vector toShip = new Vector(box.getCenterX() - base.getX(), 0, box.getCenterZ() - base.getZ());
            float yaw = (float) Math.toDegrees(Math.atan2(-toShip.getX(), toShip.getZ()));
            Vector side = toShip.lengthSquared() < 1e-4 ? new Vector(1, 0, 0) : new Vector(-toShip.getZ(), 0, toShip.getX()).normalize();
            for (int k = 0; k < g.count(); k++) {
                double off = (k % 2 == 0 ? 1 : -1) * 7 * ((k + 1) / 2);
                Location at = base.clone().add(side.clone().multiply(off));
                Pilot.Pattern pat = g.pattern() != null && allowed(d, g.pattern()) ? g.pattern() : randomPattern(d, n);
                queue.add(new Spawn(d, pat, g.aim() == null ? Pilot.Aim.MIXTO : g.aim(), g.health(), at, yaw));
                total++;
            }
        }
        nextSpawn = tick;
        for (Player p : players()) {
            p.showTitle(Title.title(Msg.mm("<red><bold>OLEADA " + n), Msg.mm("<gray>" + total + " enemigos" + (n == waveTotal ? " <gold>(la ultima)</gold>" : "")),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1800), Duration.ofMillis(300))));
            p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 1f, 1f);
        }
    }

    private void waveCleared() {
        if (wave >= waveTotal) {
            gm.end(this, "azul", "¡Aguantaron todas las oleadas!");
            return;
        }
        int rest = wave - 1 < def.waves.size() && def.waves.get(wave - 1).rest >= 0 ? def.waves.get(wave - 1).rest : def.rest;
        restUntil = tick + Math.max(1, rest) * 20L;
        double heal = plugin.getConfig().getDouble("ia.barco.cura-por-oleada", 0);
        if (heal > 0) hp = Math.min(maxHp, hp + maxHp * heal);
        for (Player p : players()) {
            p.showTitle(Title.title(Msg.mm("<green><bold>Oleada " + wave + " superada"), Msg.mm("<gray>La siguiente llega en " + rest + " s"),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1800), Duration.ofMillis(300))));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
        }
    }

    /** Oleada armada sola con los vehiculos de la lista de enemigos: cada vez mas y mas variados. */
    private List<GameDef.Group> autoWave(int n) {
        List<GameDef.Group> out = new ArrayList<>();
        if (def.enemies.isEmpty()) return out;
        int count = Math.min(16, 2 + n + n / 3);
        Map<String, Integer> per = new LinkedHashMap<>();
        for (int k = 0; k < count; k++) per.merge(def.enemies.get(rnd.nextInt(def.enemies.size())), 1, Integer::sum);
        for (Map.Entry<String, Integer> e : per.entrySet()) out.add(new GameDef.Group(e.getKey(), e.getValue(), null, Pilot.Aim.MIXTO, 0));
        return out;
    }

    private static boolean allowed(VehicleDef d, Pilot.Pattern p) {
        return (d.kind == Kind.HELICOPTERO ? Pilot.Pattern.HELI : Pilot.Pattern.PLANE).contains(p);
    }

    private Pilot.Pattern randomPattern(VehicleDef d, int waveN) {
        if (d.kind == Kind.HELICOPTERO) return waveN >= 3 && rnd.nextInt(6) == 0 ? Pilot.Pattern.KAMIKAZE : Pilot.Pattern.FLOTAR;
        List<Pilot.Pattern> list = new ArrayList<>(List.of(Pilot.Pattern.PASADA, Pilot.Pattern.PASADA, Pilot.Pattern.CIRCULO, Pilot.Pattern.ZIGZAG));
        if (waveN >= 2) list.add(Pilot.Pattern.BOMBARDERO);
        if (waveN >= 3) list.add(Pilot.Pattern.KAMIKAZE);
        return list.get(rnd.nextInt(list.size()));
    }

    private Location enemySpawn() {
        List<Location> ok = new ArrayList<>();
        for (Spot s : def.enemySpawns) {
            Location l = s.location();
            if (l != null && l.getWorld() == world) ok.add(l);
        }
        return ok.isEmpty() ? null : ok.get(rnd.nextInt(ok.size()));
    }

    private void spawnQueued(Rules r) {
        if (queue.isEmpty() || tick < nextSpawn || pilots.size() >= Math.max(1, def.maxAlive)) return;
        Spawn s = queue.poll();
        nextSpawn = tick + 10;
        Location at = s.at().clone();
        at.setYaw(s.yaw());
        at.setPitch(0);
        Vehicle v = vm.spawn(s.def(), at, AI_TEAM, false, null, 0, true);
        if (v == null) return;
        v.grounded = false;
        v.drone = true;
        v.yaw = s.yaw();
        if (v instanceof HeliVehicle h) h.rotor = 1;
        else v.speed = r.cruise;
        double base = s.health() > 0 ? s.health()
                : v instanceof HeliVehicle ? (r.ai.heliHealth() > 0 ? r.ai.heliHealth() : v.maxHealth)
                : (r.ai.planeHealth() > 0 ? r.ai.planeHealth() : v.maxHealth);
        v.health = v.maxHealth = base * (1 + Math.max(0, def.hpGrowth) * (wave - 1));
        pilots.put(v, new Pilot(v, s.pattern(), s.aim(), this, vm));
    }

    /** Los que se fueron muy lejos o se cayeron del mundo no vuelven: se quitan. */
    private void despawnLost() {
        for (Vehicle v : new ArrayList<>(pilots.keySet())) {
            double dx = v.x - box.getCenterX(), dz = v.z - box.getCenterZ();
            if (v.dead || dx * dx + dz * dz > 350 * 350 || v.y < world.getMinHeight()) {
                pilots.remove(v);
                vm.remove(v);
            }
        }
    }

    // ------------------------------------------------------------------ dano al barco

    private void vehicleGone(Vehicle v) {
        Pilot p = pilots.remove(v);
        if (p == null || ended) return;
        // lo derribo un jugador
        if (v.lastDamager != null && playing(v.lastDamager)) {
            addKill(v.lastDamager);
            Player k = Bukkit.getPlayer(v.lastDamager);
            if (k != null) {
                gm.actionBar(k, "<gold>+1 derribado</gold> <gray>(" + kills.getOrDefault(k.getUniqueId(), 0) + ")</gray>");
                k.playSound(k.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.4f);
            }
        }
        // choco contra el barco
        double d = VehicleManager.distance(box, v.center());
        if (d < 4) {
            damageShip(p.pattern == Pilot.Pattern.KAMIKAZE ? dmgKamikaze : dmgCrash, v.center());
        }
    }

    @Override
    public void blockHit(Ballistics.Shot shot, Location at) {
        if (!AI_TEAM.equals(shot.team) || at.getWorld() != world || !box.clone().expand(0.6).contains(at.toVector())) return;
        damageShip(dmgBullet, at);
    }

    @Override
    public void blast(Ballistics.Shot shot, Location at, double radius) {
        if (!AI_TEAM.equals(shot.team) || at.getWorld() != world) return;
        double d = VehicleManager.distance(box, at);
        double rad = Math.max(radius, 3);
        if (d < rad) damageShip(dmgBomb * (1 - d / rad), at);
    }

    private void damageShip(double amount, Location at) {
        if (ended || amount <= 0) return;
        hp -= amount;
        world.spawnParticle(Particle.LAVA, at, 2, 0.2, 0.2, 0.2, 0);
        if (amount >= 50 && tick - lastHitSound > 5) {
            lastHitSound = tick;
            world.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.8f);
            for (Player p : players()) gm.actionBar(p, "<red>¡El barco recibio " + Math.round(amount) + " de dano!</red>");
        }
        if (hp <= 0) {
            hp = 0;
            updateBar();
            for (int k = 0; k < 10; k++) {
                Location l = deckPoint();
                world.spawnParticle(Particle.EXPLOSION_EMITTER, l, 1, 0, 0, 0, 0, null, true);
                world.spawnParticle(Particle.LARGE_SMOKE, l, 20, 1, 1, 1, 0.05, null, true);
            }
            world.playSound(box.getCenter().toLocation(world), Sound.ENTITY_GENERIC_EXPLODE, 4f, 0.5f);
            gm.end(this, null, "¡El barco fue destruido!");
        }
    }

    // ------------------------------------------------------------------ blancos para la IA

    /** Un punto sobre la cubierta: la parte de arriba de una columna al azar del barco. */
    private Location deckPoint() {
        int x1 = (int) box.getMinX(), x2 = (int) box.getMaxX() - 1, z1 = (int) box.getMinZ(), z2 = (int) box.getMaxZ() - 1;
        int y1 = (int) box.getMinY(), y2 = (int) box.getMaxY() - 1;
        for (int k = 0; k < 6; k++) {
            int x = x1 + rnd.nextInt(Math.max(1, x2 - x1 + 1)), z = z1 + rnd.nextInt(Math.max(1, z2 - z1 + 1));
            for (int y = y2; y >= y1; y--) {
                if (!world.getBlockAt(x, y, z).isPassable()) return new Location(world, x + 0.5, y + 1.1, z + 0.5);
            }
        }
        return box.getCenter().toLocation(world);
    }

    @Override
    public Location objective(Pilot p) {
        return deckPoint();
    }

    @Override
    public Player player(Location from, double range) {
        Player best = null;
        double bd = range * range;
        for (Player p : active("azul")) {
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
