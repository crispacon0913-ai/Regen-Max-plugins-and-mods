package com.lostworld.practice.forge;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.progress.PlayerProgress;
import com.lostworld.practice.progress.ProgressManager;
import com.lostworld.practice.progress.Rarity;
import com.lostworld.practice.util.Text;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Altar de "Fusion de fragmentos" (v2.2): clic derecho con 5 fragmentos -> los fragmentos (resina encantada)
 * giran, se funden en una caja que se abre y sale un patron raro que el jugador no tenia, con 1-3 trims.
 */
public class FusionAltar {

    final PracticePlugin plugin;
    final ForgeManager fm;
    final String id;
    final Location block;

    Player user;
    private int anim = -1;
    private int ambientTick;
    private final List<ItemDisplay> shards = new ArrayList<>();
    private BlockDisplay box;
    private ItemDisplay prize;
    private String prizePattern;
    private int prizeCount;
    private boolean prizeNew;

    FusionAltar(PracticePlugin plugin, ForgeManager fm, String id, Location block) {
        this.plugin = plugin;
        this.fm = fm;
        this.id = id;
        this.block = block.clone();
    }

    private ConfigurationSection cfg() {
        ConfigurationSection c = plugin.progress().section("forja.fusion");
        return c != null ? c : plugin.progress().config().createSection("forja.fusion");
    }

    int cost() { return Math.max(1, cfg().getInt("fragmentos", 5)); }

    Location top() { return new Location(block.getWorld(), block.getBlockX() + 0.5, block.getBlockY() + 1.0, block.getBlockZ() + 0.5); }

    /** Item del fragmento: resina con brillo de encantamiento. */
    static ItemStack shardItem() {
        ItemStack it = new ItemStack(Material.RESIN_CLUMP);
        ItemMeta m = it.getItemMeta();
        m.setEnchantmentGlintOverride(true);
        it.setItemMeta(m);
        return it;
    }

    void use(Player p) {
        if (user != null) {
            if (!user.equals(p)) Text.error(p, "<white>" + user.getName() + "</white> esta abriendo una caja aqui. Espera un momento.");
            return;
        }
        int have = fm.fragments(p.getUniqueId());
        if (have < cost()) {
            Text.info(p, "Necesitas <light_purple>" + cost() + " fragmentos</light_purple> para abrir una caja (tienes <white>" + have
                    + "</white>). Ganas 1 cada " + fm.gamesPerFragment() + " partidas.");
            p.playSound(p.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.5f, 1.4f);
            return;
        }
        rollPrize(p);
        if (prizePattern == null) {
            Text.error(p, "No hay patrones configurados.");
            return;
        }
        PlayerProgress pp = plugin.progress().get(p.getUniqueId());
        pp.addItem("fragmento", -cost());
        if (prizeNew) pp.unlocked.add(prizePattern);
        pp.addItem("trim:" + prizePattern, prizeCount);
        plugin.progress().markDirty();   // el premio ya es suyo aunque se desconecte durante la animacion
        user = p;
        startAnim();
    }

    /** Elige la rareza por porcentaje y un patron de esa rareza que no tenga desbloqueado. */
    private void rollPrize(Player p) {
        prizePattern = null;
        prizeNew = false;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        List<Rarity> order = new ArrayList<>();
        int wr = cfg().getInt("probabilidad.raro", 60), we = cfg().getInt("probabilidad.epico", 30), wl = cfg().getInt("probabilidad.legendario", 10);
        int roll = r.nextInt(Math.max(1, wr + we + wl));
        Rarity first = roll < wr ? Rarity.RARO : roll < wr + we ? Rarity.EPICO : Rarity.LEGENDARIO;
        order.add(first);
        for (Rarity x : new Rarity[]{Rarity.RARO, Rarity.EPICO, Rarity.LEGENDARIO, Rarity.POCO_COMUN}) if (!order.contains(x)) order.add(x);
        for (Rarity x : order) {
            List<String> pool = new ArrayList<>();
            for (String pat : fm.sortedPatterns()) if (fm.rarity(pat) == x && !plugin.progress().patternAllowed(p, pat)) pool.add(pat);
            if (pool.isEmpty()) continue;
            prizePattern = pool.get(r.nextInt(pool.size()));
            prizeNew = true;
            prizeCount = countFor(x);
            return;
        }
        // ya tiene todos: trims del patron raro o mejor del que menos tenga
        String best = null;
        for (String pat : fm.sortedPatterns()) {
            if (fm.rarity(pat).ordinal() < Rarity.RARO.ordinal()) continue;
            if (best == null || fm.trims(p.getUniqueId(), pat) < fm.trims(p.getUniqueId(), best)) best = pat;
        }
        prizePattern = best;
        prizeCount = best == null ? 0 : countFor(fm.rarity(best));
    }

    private int countFor(Rarity x) {
        return switch (x) {
            case LEGENDARIO -> Math.max(1, cfg().getInt("trims.legendario", 1));
            case EPICO -> Math.max(1, cfg().getInt("trims.epico", 2));
            default -> Math.max(1, cfg().getInt("trims.raro", 3));
        };
    }

    // ---------------- animacion ----------------

    private void startAnim() {
        Location c = top().add(0, 0.6, 0);
        World w = c.getWorld();
        shards.clear();
        for (int i = 0; i < cost(); i++) {
            shards.add(w.spawn(c, ItemDisplay.class, d -> {
                d.setItemStack(shardItem());
                d.setPersistent(false);
                d.setBillboard(Display.Billboard.CENTER);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setTeleportDuration(2);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.45f), new Quaternionf()));
            }));
        }
        anim = 0;
        w.playSound(c, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1f, 1.0f);
    }

    void tick() {
        if (plugin.progress().config().getBoolean("forja.particulas.yunques") && (++ambientTick & 3) == 0) {
            Location c = top();
            boolean near = false;
            for (Player p : c.getWorld().getPlayers()) if (p.getLocation().distanceSquared(c) < 576) { near = true; break; }
            if (near) {
                ThreadLocalRandom r = ThreadLocalRandom.current();
                c.getWorld().spawnParticle(Particle.LAVA, c.clone().add(r.nextDouble(-0.4, 0.4), 0.05, r.nextDouble(-0.4, 0.4)), 1, 0.05, 0, 0.05, 0);
                double a = r.nextDouble(Math.PI * 2);
                c.getWorld().spawnParticle(Particle.WITCH, c.clone().add(Math.cos(a) * 0.8, -0.5, Math.sin(a) * 0.8), 1, 0.02, 0.1, 0.02, 0);
            }
        }
        if (anim < 0) return;
        Location c = top().add(0, 0.6, 0);
        World w = c.getWorld();
        int t = anim++;
        final int merge = 50, open = 75, end = 130;
        if (t < merge) {
            double k = t / (double) merge;
            double radius = 1.1 * Math.pow(1 - k, 0.7);
            double spin = t * (5 + t * 0.45);
            for (int i = 0; i < shards.size(); i++) {
                ItemDisplay d = shards.get(i);
                if (!d.isValid()) continue;
                double ang = Math.toRadians(spin + i * (360.0 / shards.size()));
                d.teleport(c.clone().add(Math.cos(ang) * radius, Math.sin(k * Math.PI) * 0.6, Math.sin(ang) * radius));
                if (t % 2 == 0) w.spawnParticle(Particle.WITCH, d.getLocation(), 2, 0.05, 0.05, 0.05, 0.0);
            }
            if (t % 8 == 0) w.playSound(c, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 0.7f + (float) k);
            return;
        }
        if (t == merge) {
            for (ItemDisplay d : shards) d.remove();
            shards.clear();
            w.spawnParticle(Particle.REVERSE_PORTAL, c, 60, 0.2, 0.2, 0.2, 0.1);
            w.playSound(c, Sound.BLOCK_VAULT_INSERT_ITEM, 1f, 0.8f);
            Material boxMat = Material.matchMaterial(cfg().getString("caja", "VAULT"));
            if (boxMat == null || !boxMat.isBlock()) boxMat = Material.CHEST;
            Material bm = boxMat;
            box = w.spawn(c.clone().add(0, -0.1, 0), BlockDisplay.class, d -> {
                d.setBlock(bm.createBlockData());
                d.setPersistent(false);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setGlowing(true);
                d.setGlowColorOverride(rarityColor());
                d.setInterpolationDuration(6);
                d.setTransformation(new Transformation(new Vector3f(-0.005f, 0, -0.005f), new Quaternionf(), new Vector3f(0.01f), new Quaternionf()));
            });
            return;
        }
        if (t == merge + 2 && box != null && box.isValid()) {
            box.setInterpolationDelay(0);
            box.setTransformation(new Transformation(new Vector3f(-0.3f, 0, -0.3f), new Quaternionf(), new Vector3f(0.6f), new Quaternionf()));
        }
        if (t > merge && t < open) {
            // la caja tiembla
            if (box != null && box.isValid() && t % 3 == 0) {
                float a = (float) Math.toRadians((t % 6 == 0 ? 1 : -1) * 6);
                box.setInterpolationDelay(0);
                box.setInterpolationDuration(3);
                box.setTransformation(new Transformation(new Vector3f(-0.3f, 0, -0.3f), new Quaternionf().rotateY(a), new Vector3f(0.6f), new Quaternionf()));
            }
            if (t % 6 == 0) w.playSound(c, Sound.BLOCK_VAULT_AMBIENT, 1f, 1.2f);
            return;
        }
        if (t == open) {
            if (box != null) box.remove();
            box = null;
            Location mid = c.clone().add(0, 0.3, 0);
            w.spawnParticle(Particle.FIREWORK, mid, 50, 0.15, 0.15, 0.15, 0.2);
            w.spawnParticle(Particle.END_ROD, mid, 25, 0.1, 0.1, 0.1, 0.15);
            w.playSound(c, Sound.BLOCK_VAULT_OPEN_SHUTTER, 1f, 1f);
            w.playSound(c, Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
            if (fm.rarity(prizePattern) == Rarity.LEGENDARIO) w.playSound(c, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            ItemStack tpl = new ItemStack(plugin.trims().patternIcon(prizePattern));
            prize = w.spawn(mid, ItemDisplay.class, d -> {
                d.setItemStack(tpl);
                d.setPersistent(false);
                d.setBillboard(Display.Billboard.FIXED);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setGlowing(true);
                d.setGlowColorOverride(rarityColor());
                d.setTeleportDuration(2);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.9f), new Quaternionf()));
            });
            return;
        }
        if (t < end) {
            if (prize != null && prize.isValid()) {
                Location l = c.clone().add(0, 0.3 + (t - open) * 0.012, 0);
                l.setYaw((float) ((t - open) * 9 % 360));
                prize.teleport(l);
                if (t % 3 == 0) w.spawnParticle(Particle.WAX_ON, l, 2, 0.3, 0.3, 0.3, 0.0);
            }
            return;
        }
        // fin
        if (prize != null) prize.remove();
        prize = null;
        anim = -1;
        Player p = user;
        user = null;
        if (p == null || !p.isOnline()) return;
        Rarity r = fm.rarity(prizePattern);
        String name = ProgressManager.cap(prizePattern);
        p.showTitle(Title.title(Text.mm(r.color() + "<bold>" + (prizeNew ? "¡Patrón " + r.display() + "!" : "¡" + r.display() + "!")),
                Text.mm("<white>" + name + " <gray>+ <aqua>" + prizeCount + " trim" + (prizeCount > 1 ? "s" : "")),
                Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(2600), Duration.ofMillis(500))));
        Text.ok(p, (prizeNew ? "Desbloqueaste el patron " : "Te salieron trims de ") + r.color() + name + " <dark_gray>[" + r.display() + "]<green> y "
                + prizeCount + " trim" + (prizeCount > 1 ? "s" : "") + ". Ya los puedes usar en la forja.");
        if (prizeNew && r.ordinal() >= Rarity.EPICO.ordinal() && cfg().getBoolean("anunciar", true)) {
            Bukkit.broadcast(Text.mm(Text.PREFIX + "<white>" + p.getName() + " <gray>abrio una caja de fragmentos y saco el patron "
                    + r.color() + r.display() + " " + name + "<gray>!"));
        }
    }

    private Color rarityColor() {
        Rarity r = prizePattern == null ? Rarity.RARO : fm.rarity(prizePattern);
        return Color.fromRGB(Integer.parseInt(r.hex().replace("#", ""), 16));
    }

    void end() {
        for (ItemDisplay d : shards) d.remove();
        shards.clear();
        if (box != null) box.remove();
        if (prize != null) prize.remove();
        box = null;
        prize = null;
        anim = -1;
        user = null;
    }

    boolean busyWith(UUID id) { return user != null && user.getUniqueId().equals(id); }

    static String key(Location l) { return l.getWorld().getName() + ":" + l.getBlockX() + ":" + l.getBlockY() + ":" + l.getBlockZ(); }

    static String norm(String s) { return s.toLowerCase(Locale.ROOT); }
}
