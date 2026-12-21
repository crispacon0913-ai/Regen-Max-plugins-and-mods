package com.lostworld.ww2.game;

import com.lostworld.ww2.Teams;
import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.ballistics.Ballistics;
import com.lostworld.ww2.util.Msg;
import com.lostworld.ww2.vehicle.Objective;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.BoundingBox;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Guerra de cruceros (y la base del modo helicarriers): rojo contra azul, cada equipo con su barco y sus motores (normalmente 3).
 * Los motores reciben balas, bombas, cañonazos y explosiones de los vehiculos del otro equipo, golpes y flechas.
 * Gana el primero que destruye todos los motores del otro. Si se acaba el tiempo, el que destruyo mas
 * (y si empatan, el que hizo mas dano a los motores).
 */
class CruiserGame extends Game {
    final class Engine implements Objective {
        final String team;
        final int index;
        final Location center;
        final double radius;
        final BoundingBox box;
        double hp;
        final double max;
        TextDisplay label;
        /** Entidad invisible del tamano del punto: recibe los tiros y golpes de las armas del datapack. */
        org.bukkit.entity.LivingEntity target;
        boolean dead, labelDirty = true;

        Engine(String team, int index, Location center, double radius, double hp) {
            this.team = team;
            this.index = index;
            this.center = center;
            this.radius = radius;
            this.box = BoundingBox.of(center, radius, radius, radius);
            this.hp = this.max = hp;
        }

        @Override
        public World world() {
            return center.getWorld();
        }

        @Override
        public BoundingBox hitbox() {
            return box;
        }

        @Override
        public boolean alive() {
            return !dead && !ended;
        }

        @Override
        public boolean accepts(Ballistics.Shot s) {
            return started && s.team != null && !s.team.equals(team);
        }

        @Override
        public void hit(Ballistics.Shot shot, double damage, Location at) {
            if (shot.shooter == null && botShot(shot)) {
                // los bots: hacen el dano que diga el modo y el punto cuenta para el otro equipo
                double dmg = damage * Math.max(0, def.botPointDamage);
                if (dmg > 0) damageEngine(this, dmg, null, other(team));
                return;
            }
            Player by = shot.shooter == null ? null : Bukkit.getPlayer(shot.shooter);
            damageEngine(this, damage, by, shot.team);
        }

        boolean contains(Location l) {
            return l.getWorld() == center.getWorld() && l.distanceSquared(center) <= (radius + 0.6) * (radius + 0.6);
        }

        String name() {
            String w = def.pointWord();
            return Character.toUpperCase(w.charAt(0)) + w.substring(1) + " " + (index + 1);
        }

        String text() {
            String c = GameDef.color(team);
            if (dead) return "<" + c + "><bold>" + name() + "</bold></" + c + ">\n<dark_red><bold>DESTRUIDO</bold></dark_red>";
            int bars = (int) Math.ceil(10 * hp / max);
            String fill = "<green>" + "|".repeat(Math.max(0, bars)) + "</green><dark_gray>" + "|".repeat(Math.max(0, 10 - bars)) + "</dark_gray>";
            return "<" + c + "><bold>⚙ " + name() + "</bold></" + c + ">\n" + fill + " <white>" + (int) Math.ceil(hp) + "</white>";
        }
    }

    final Map<String, List<Engine>> engines = new LinkedHashMap<>();
    private final Map<String, BossBar> bars = new LinkedHashMap<>();
    /** Mientras explota un punto destruido (esa explosion no le hace dano a los otros puntos). */
    private boolean booming;
    /** Dano a los motores enemigos que hizo cada equipo (para desempatar). */
    private final Map<String, Double> dealt = new HashMap<>();
    private final Map<UUID, Long> nextSwing = new HashMap<>();

    CruiserGame(WW2Plugin plugin, GameManager gm, GameDef def) {
        super(plugin, gm, def);
    }

    // ------------------------------------------------------------------ empezar y terminar

    @Override
    protected void begin() {
        for (String t : Teams.NAMES) {
            List<Engine> list = new ArrayList<>();
            int k = 0;
            for (GameDef.Engine e : def.engines.get(t)) {
                Location c = e.center().location();
                if (c == null) continue;
                Engine en = new Engine(t, k++, c, e.radius(), Math.max(1, def.engineHealth));
                en.label = c.getWorld().spawn(c.clone().add(0, e.radius() + 0.9, 0), TextDisplay.class, d -> {
                    d.setPersistent(false);
                    d.setBillboard(Display.Billboard.CENTER);
                    d.setAlignment(TextDisplay.TextAlignment.CENTER);
                    d.setViewRange(2f);
                });
                list.add(en);
                plugin.vehicles().addObjective(en);
                if (plugin.getConfig().getBoolean("cruceros.blanco-armas", true)) en.target = spawnTarget(c, e.radius());
            }
            engines.put(t, list);
            BossBar bar = Bukkit.createBossBar(def.teamName(t), "rojo".equals(t) ? BarColor.RED : BarColor.BLUE, BarStyle.SEGMENTED_6);
            for (Player p : players()) bar.addPlayer(p);
            bars.put(t, bar);
        }
        if (def.warSet != null) plugin.sets().start(def.warSet);
        refresh();
    }

    @Override
    protected void cleanup() {
        for (List<Engine> list : engines.values()) {
            for (Engine e : list) {
                plugin.vehicles().removeObjective(e);
                if (e.label != null) e.label.remove();
                if (e.target != null) e.target.remove();
            }
        }
        engines.clear();
        for (BossBar b : bars.values()) b.removeAll();
        bars.clear();
    }

    @Override
    protected void forget(Player p) {
        for (BossBar b : bars.values()) b.removePlayer(p);
    }

    /**
     * La entidad que recibe las armas del datapack: invisible, quieta, sin sonido, del tamano del punto.
     * Las armas de los vehiculos no la ven (pegan en la caja del punto).
     */
    private org.bukkit.entity.LivingEntity spawnTarget(Location c, double radius) {
        // un animal (no desaparece en pacifico ni lo quitan los plugins de monstruos), agrandado con la escala
        double scale = Math.max(1, Math.min(16, 2 * radius / 0.9));
        double h = 0.9 * scale;
        Location at = c.clone().add(0, -h / 2, 0);
        at.setYaw(0);
        at.setPitch(0);
        org.bukkit.entity.Pig pig = c.getWorld().spawn(at, org.bukkit.entity.Pig.class, e -> {
            e.setPersistent(false);
            e.setAI(false);
            e.setSilent(true);
            e.setGravity(false);
            e.setCollidable(false);
            e.setRemoveWhenFarAway(false);
            e.setInvisible(true);
            e.setAdult();
            e.setAgeLock(true);
            e.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY,
                    org.bukkit.potion.PotionEffect.INFINITE_DURATION, 0, false, false, false));
            var sc = e.getAttribute(Attribute.SCALE);
            if (sc != null) sc.setBaseValue(scale);
            e.addScoreboardTag(com.lostworld.ww2.vehicle.VehicleManager.TARGET_TAG);
        });
        if (!pig.isValid()) plugin.getLogger().warning("No se pudo poner el blanco de un punto en " + c.getBlockX() + " " + c.getBlockY() + " " + c.getBlockZ()
                + " (algun plugin no deja aparecer animales ahi): las armas del datapack no le van a pegar.");
        return pig;
    }

    /** El punto de esa entidad (o null). */
    Engine engineOf(org.bukkit.entity.Entity e) {
        for (List<Engine> list : engines.values()) for (Engine en : list) if (en.target != null && en.target.equals(e)) return en;
        return null;
    }

    /**
     * Le pegaron a la entidad de un punto: tiros, golpes y explosiones de las armas del datapack.
     * Las flechas y las armas de los vehiculos ya se cuentan por otro lado.
     */
    void targetHit(Engine en, org.bukkit.event.entity.EntityDamageEvent ev) {
        if (en.dead || ended || !started || booming || plugin.vehicles().exploding()) return;
        org.bukkit.entity.Entity cause = ev.getDamageSource().getCausingEntity();
        if (cause == null && ev instanceof org.bukkit.event.entity.EntityDamageByEntityEvent be) cause = be.getDamager();
        if (cause instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof org.bukkit.entity.Entity sh) {
            if (pr instanceof org.bukkit.entity.AbstractArrow) return; // las flechas van por projectile()
            cause = sh;
        }
        Player by = cause instanceof Player p && playing(p.getUniqueId()) ? p : null;
        if (by != null && en.team.equals(team(by.getUniqueId()))) return;
        var why = ev.getCause();
        if (by != null && why == org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK && ev.getDamageSource().getDirectEntity() == by) {
            melee(by, en);
            return;
        }
        String attacker;
        if (by != null) attacker = team(by.getUniqueId());
        else if (why == org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_EXPLOSION || why == org.bukkit.event.entity.EntityDamageEvent.DamageCause.BLOCK_EXPLOSION)
            attacker = other(en.team); // granadas del datapack: no se sabe quien la tiro, se cuenta para el otro equipo
        else return;
        double amount = ev.getDamage() * plugin.getConfig().getDouble("cruceros.dano-armas", 1.0);
        damageEngine(en, amount, by, attacker);
    }

    @Override
    protected List<String> extraLines(Player p) {
        List<String> l = new ArrayList<>();
        String t = team(p.getUniqueId());
        if (t == null) return l;
        String o = other(t);
        String w = Character.toUpperCase(def.pointsWord().charAt(0)) + def.pointsWord().substring(1);
        l.add("<gray>" + w + " enemigos: <gold>" + destroyed(o) + "<gray>/" + engines.getOrDefault(o, List.of()).size());
        l.add("<gray>" + w + " propios: <green>" + (engines.getOrDefault(t, List.of()).size() - destroyed(t)) + "<gray>/" + engines.getOrDefault(t, List.of()).size());
        return l;
    }

    private int destroyed(String team) {
        int n = 0;
        for (Engine e : engines.getOrDefault(team, List.of())) if (e.dead) n++;
        return n;
    }

    /** El mundo de los puntos (null antes de empezar). */
    World world() {
        for (List<Engine> list : engines.values()) for (Engine e : list) return e.center.getWorld();
        return null;
    }

    static String other(String team) {
        return "rojo".equals(team) ? "azul" : "rojo";
    }

    @Override
    protected String timeUp() {
        int destroyedByBlue = destroyed("rojo"), destroyedByRed = destroyed("azul");
        if (destroyedByBlue != destroyedByRed) return destroyedByBlue > destroyedByRed ? "azul" : "rojo";
        double b = dealt.getOrDefault("azul", 0.0), r = dealt.getOrDefault("rojo", 0.0);
        if (Math.abs(b - r) < 1) return null;
        return b > r ? "azul" : "rojo";
    }

    @Override
    protected void playerOut() {
        if (!started || ended) return;
        int red = remaining("rojo"), blue = remaining("azul");
        if (red == 0 && blue == 0) gm.end(this, null, "No quedan jugadores.");
        else if (red == 0) gm.end(this, "azul", "El equipo " + def.teamName("rojo") + " se quedo sin jugadores.");
        else if (blue == 0) gm.end(this, "rojo", "El equipo " + def.teamName("azul") + " se quedo sin jugadores.");
    }

    // ------------------------------------------------------------------ tick

    @Override
    protected void update() {
        if (tick % 5 == 0) refresh();
        if (tick % 100 == 0 && plugin.getConfig().getBoolean("cruceros.blanco-armas", true)) {
            // el blanco se pierde si su chunk se descarga: se vuelve a poner
            for (List<Engine> list : engines.values()) {
                for (Engine e : list) {
                    if (e.dead || (e.target != null && e.target.isValid())) continue;
                    if (!e.center.getWorld().isChunkLoaded(e.center.getBlockX() >> 4, e.center.getBlockZ() >> 4)) continue;
                    if (e.target != null) e.target.remove();
                    e.target = spawnTarget(e.center, e.radius);
                }
            }
        }
        if (tick % 10 == 0) {
            for (List<Engine> list : engines.values()) {
                for (Engine e : list) {
                    World w = e.center.getWorld();
                    if (e.dead) {
                        w.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, e.center, 2, 0.4, 0.3, 0.4, 0.01, null, true);
                        w.spawnParticle(Particle.FLAME, e.center, 6, e.radius * 0.4, 0.3, e.radius * 0.4, 0.02);
                    } else if (e.hp < e.max * 0.5) {
                        w.spawnParticle(Particle.LARGE_SMOKE, e.center, 3, 0.4, 0.3, 0.4, 0.02);
                    }
                }
            }
        }
        if (tick % 20 == 0) {
            long left = secondsLeft();
            for (Player p : players()) {
                String t = team(p.getUniqueId());
                if (t == null) continue;
                String o = other(t);
                gm.actionBar(p, (left >= 0 ? "<gray>Tiempo <white>" + clock(left) + "</white> | </gray>" : "")
                        + "<gray>" + Character.toUpperCase(def.pointsWord().charAt(0)) + def.pointsWord().substring(1) + " enemigos destruidos: <gold>" + destroyed(o) + "/" + engines.getOrDefault(o, List.of()).size() + "</gold></gray>");
            }
        }
    }

    private void refresh() {
        for (Map.Entry<String, List<Engine>> en : engines.entrySet()) {
            double hp = 0, max = 0;
            int alive = 0;
            for (Engine e : en.getValue()) {
                hp += Math.max(0, e.hp);
                max += e.max;
                if (!e.dead) alive++;
                if (e.labelDirty && e.label != null && e.label.isValid()) {
                    e.label.text(Msg.mm(e.text()));
                    e.labelDirty = false;
                }
            }
            BossBar b = bars.get(en.getKey());
            if (b == null) continue;
            b.setProgress(max <= 0 ? 0 : Math.max(0, Math.min(1, hp / max)));
            String base = def.baseWord();
            b.setTitle(Character.toUpperCase(base.charAt(0)) + base.substring(1) + " " + def.teamName(en.getKey()) + "  -  " + def.pointsWord() + " " + alive + "/" + en.getValue().size());
        }
    }

    // ------------------------------------------------------------------ dano a los motores

    void damageEngine(Engine e, double amount, Player by, String byTeam) {
        if (e.dead || ended || !started || amount <= 0) return;
        String attacker = by != null && playing(by.getUniqueId()) ? team(by.getUniqueId()) : byTeam;
        if (attacker == null || attacker.equals(e.team)) return;
        if (!com.lostworld.ww2.Teams.NAMES.contains(attacker)) return;
        e.hp -= amount;
        e.labelDirty = true;
        dealt.merge(attacker, Math.min(amount, e.hp + amount), Double::sum);
        World w = e.center.getWorld();
        w.spawnParticle(Particle.CRIT, e.center, 8, e.radius * 0.5, e.radius * 0.5, e.radius * 0.5, 0.2);
        if (e.hp > 0) return;
        e.hp = 0;
        e.dead = true;
        if (e.target != null) {
            e.target.remove();
            e.target = null;
        }
        booming = true;
        try {
            w.createExplosion(e.center, 4f, false, false);
        } finally {
            booming = false;
        }
        pointDestroyed(e);
        w.spawnParticle(Particle.EXPLOSION_EMITTER, e.center, 2, 0.5, 0.5, 0.5, 0, null, true);
        w.spawnParticle(Particle.LAVA, e.center, 30, 1, 1, 1, 0);
        if (by != null) addKill(by.getUniqueId());
        int done = destroyed(e.team), total = engines.get(e.team).size();
        String ac = GameDef.color(attacker), vc = GameDef.color(e.team);
        gm.broadcastGame("<" + ac + "><bold>" + Msg.esc(def.teamName(attacker)) + "</bold></" + ac + "> <gray>destruyo el</gray> <white>" + def.pointWord() + " "
                + (e.index + 1) + "</white> <gray>del " + def.baseWord() + "</gray> <" + vc + ">" + Msg.esc(def.teamName(e.team)) + "</" + vc + "> <gold>("
                + done + "/" + total + ")</gold>" + (by != null ? " <gray>- " + Msg.esc(by.getName()) + "</gray>" : ""));
        for (Player p : players()) {
            boolean mine = e.team.equals(team(p.getUniqueId()));
            String pw = def.pointWord().toUpperCase(java.util.Locale.ROOT);
            p.showTitle(Title.title(Msg.mm(mine ? "<red><bold>¡PERDIMOS UN " + pw + "!" : "<green><bold>¡" + pw + " DESTRUIDO!"),
                    Msg.mm("<gray>" + done + "/" + total + " " + def.pointsWord() + " del " + def.baseWord() + " " + Msg.esc(def.teamName(e.team))),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1500), Duration.ofMillis(300))));
            p.playSound(p.getLocation(), mine ? Sound.ENTITY_WITHER_HURT : Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        }
        refresh();
        if (done >= total) gm.end(this, attacker, "Todos los " + def.pointsWord() + " del " + def.baseWord() + " " + def.teamName(e.team) + " fueron destruidos.");
    }

    /** true = el disparo es de un bot del modo (helicarriers). */
    protected boolean botShot(Ballistics.Shot s) {
        return false;
    }

    /** Para que el modo ponga mas efectos cuando cae un punto. */
    protected void pointDestroyed(Engine e) {
    }

    private Engine engineAt(Location l, String notTeam) {
        for (Map.Entry<String, List<Engine>> en : engines.entrySet()) {
            if (en.getKey().equals(notTeam)) continue;
            for (Engine e : en.getValue()) if (!e.dead && e.contains(l)) return e;
        }
        return null;
    }

    /** Golpe con la mano o un arma a un bloque del motor. */
    void swing(Player p, Block target) {
        if (!started || target == null) return;
        String t = team(p.getUniqueId());
        Engine e = engineAt(target.getLocation().add(0.5, 0.5, 0.5), t);
        if (e == null) return;
        melee(p, e);
    }

    /** Golpe con la mano o un arma (a un bloque del punto o a su entidad); uno cada 8 ticks por jugador. */
    void melee(Player p, Engine e) {
        long now = tick;
        if (nextSwing.getOrDefault(p.getUniqueId(), 0L) > now) return;
        nextSwing.put(p.getUniqueId(), now + 8);
        var attr = p.getAttribute(Attribute.ATTACK_DAMAGE);
        double base = attr == null ? 1 : attr.getValue();
        double dmg = Math.max(1, base) * plugin.getConfig().getDouble("cruceros.dano-golpe", 2.0);
        damageEngine(e, dmg, p, team(p.getUniqueId()));
        p.playSound(e.center, Sound.BLOCK_ANVIL_LAND, 0.4f, 1.6f);
    }

    /** Flecha o tridente que pego cerca de un motor. */
    void projectile(Player shooter, Location at) {
        if (!started || at == null) return;
        String t = team(shooter.getUniqueId());
        Engine e = engineAt(at, t);
        if (e != null) damageEngine(e, plugin.getConfig().getDouble("cruceros.dano-flecha", 20), shooter, t);
    }
}
