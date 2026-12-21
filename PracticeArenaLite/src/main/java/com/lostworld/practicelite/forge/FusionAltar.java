package com.lostworld.practicelite.forge;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.util.Text;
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
 * Altar de "Fusion de fragmentos": clic derecho con 5 fragmentos -> los fragmentos (resina encantada) giran,
 * se funden en una caja que se abre y salen trims de uno de los 3 patrones del servidor y un tinte.
 */
public class FusionAltar {

    final PracticePlugin plugin;
    final ForgeManager fm;
    final String id;
    final Location block;

    Player user;
    private int anim = -1;
    private final List<ItemDisplay> shards = new ArrayList<>();
    private BlockDisplay box;
    private ItemDisplay prize;
    private String prizePattern, prizeDye;
    private int prizeCount, prizeDyes;

    FusionAltar(PracticePlugin plugin, ForgeManager fm, String id, Location block) {
        this.plugin = plugin;
        this.fm = fm;
        this.id = id;
        this.block = block.clone();
    }

    private ConfigurationSection cfg() {
        ConfigurationSection c = fm.cfg().getConfigurationSection("fusion");
        return c != null ? c : fm.cfg().createSection("fusion");
    }

    int cost() { return fm.fusionCost(); }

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
        rollPrize();
        if (prizePattern == null) {
            Text.error(p, "No hay patrones configurados.");
            return;
        }
        ForgeManager.Data d = fm.get(p.getUniqueId());
        d.add("fragmento", -cost());
        d.add("trim:" + prizePattern, prizeCount);
        if (prizeDye != null && prizeDyes > 0) d.add("tinte:" + prizeDye, prizeDyes);
        fm.markDirty();   // el premio ya es suyo aunque se desconecte durante la animacion
        user = p;
        startAnim();
    }

    /** Uno de los patrones del servidor al azar, entre trims-min y trims-max trims, y tintes al azar. */
    private void rollPrize() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        List<String> pats = plugin.trims().availablePatterns(), mats = plugin.trims().availableMaterials();
        prizePattern = pats.isEmpty() ? null : pats.get(r.nextInt(pats.size()));
        int min = Math.max(1, cfg().getInt("trims-min", 1)), max = Math.max(min, cfg().getInt("trims-max", 3));
        prizeCount = min + r.nextInt(max - min + 1);
        prizeDye = mats.isEmpty() ? null : mats.get(r.nextInt(mats.size()));
        prizeDyes = Math.max(0, cfg().getInt("tintes", 1));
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
            for (ItemDisplay d : shards) if (d.isValid()) d.remove();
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
            if (box != null && box.isValid()) box.remove();
            box = null;
            Location mid = c.clone().add(0, 0.3, 0);
            w.spawnParticle(Particle.FIREWORK, mid, 50, 0.15, 0.15, 0.15, 0.2);
            w.spawnParticle(Particle.END_ROD, mid, 25, 0.1, 0.1, 0.1, 0.15);
            w.playSound(c, Sound.BLOCK_VAULT_OPEN_SHUTTER, 1f, 1f);
            w.playSound(c, Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
            if (prizeCount >= 3) w.playSound(c, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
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
        if (prize != null && prize.isValid()) prize.remove();
        prize = null;
        anim = -1;
        Player p = user;
        user = null;
        if (p == null || !p.isOnline()) return;
        String name = ForgeManager.cap(prizePattern);
        String dyeTxt = prizeDye != null && prizeDyes > 0 ? " <gray>+ <white>" + prizeDyes + " tinte " + ForgeManager.matName(prizeDye) : "";
        p.showTitle(Title.title(Text.mm("<aqua><bold>¡Caja abierta!"),
                Text.mm("<white>" + prizeCount + " trim" + (prizeCount > 1 ? "s " : " ") + "<aqua>" + name + dyeTxt),
                Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(2600), Duration.ofMillis(500))));
        Text.ok(p, "Te salieron <white>" + prizeCount + "</white> trim" + (prizeCount > 1 ? "s" : "") + " <aqua>" + name + "</aqua>" + dyeTxt
                + "<green>. Usalos en la forja.");
        if (prizeCount >= 3 && cfg().getBoolean("anunciar", true)) {
            Bukkit.broadcast(Text.mm(Text.PREFIX + "<white>" + p.getName() + " <gray>abrio una caja de fragmentos y saco <aqua>"
                    + prizeCount + " trims " + name + "<gray>!"));
        }
    }

    private Color rarityColor() {
        return prizeCount >= 3 ? Color.fromRGB(0xffaa00) : Color.fromRGB(0x55ffff);
    }

    void end() {
        for (ItemDisplay d : shards) if (d.isValid()) d.remove();
        shards.clear();
        if (box != null && box.isValid()) box.remove();
        if (prize != null && prize.isValid()) prize.remove();
        box = null;
        prize = null;
        anim = -1;
        user = null;
    }

    boolean busyWith(UUID id) { return user != null && user.getUniqueId().equals(id); }

    static String key(Location l) { return l.getWorld().getName() + ":" + l.getBlockX() + ":" + l.getBlockY() + ":" + l.getBlockZ(); }

    static String norm(String s) { return s.toLowerCase(Locale.ROOT); }
}
