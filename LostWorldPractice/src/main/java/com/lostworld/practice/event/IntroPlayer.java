package com.lostworld.practice.event;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.Text;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Presentacion de un evento: lleva a los jugadores (en espectador, quietos) por las escenas en orden,
 * mostrando el texto de cada una durante sus segundos. Al terminar llama a done.
 */
public class IntroPlayer {

    /** Jugadores viendo una presentacion ahora mismo (para congelarlos en el listener). */
    private static final Set<UUID> WATCHING = new HashSet<>();

    public static boolean isWatching(UUID id) { return WATCHING.contains(id); }

    private static final long PERIOD = 10L; // cada medio segundo

    private final PracticePlugin plugin;
    private final EventDef def;
    private final List<EventDef.Scene> scenes;
    private final Supplier<List<Player>> viewers;
    private final BooleanSupplier stillValid;
    private final Runnable done;
    private final boolean clearInventory;

    private final Set<UUID> mine = new HashSet<>();
    private BukkitTask task;
    private int index = -1;
    private long ticksLeft = 0;
    private boolean stopped = false;

    public IntroPlayer(PracticePlugin plugin, EventDef def, Supplier<List<Player>> viewers, BooleanSupplier stillValid,
                       Runnable done, boolean clearInventory) {
        this.plugin = plugin;
        this.def = def;
        this.scenes = def.playableScenes();
        this.viewers = viewers;
        this.stillValid = stillValid;
        this.done = done;
        this.clearInventory = clearInventory;
    }

    /** Segundos que dura toda la presentacion. */
    public static int totalSeconds(EventDef def) {
        int t = 0;
        for (EventDef.Scene s : def.playableScenes()) t += s.seconds;
        return t;
    }

    public void start() {
        if (scenes.isEmpty()) {
            done.run();
            return;
        }
        next();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSafe, PERIOD, PERIOD);
    }

    public void stop() {
        if (stopped) return;
        stopped = true;
        if (task != null) task.cancel();
        WATCHING.removeAll(mine);
        mine.clear();
    }

    private void tickSafe() {
        try {
            tick();
        } catch (Throwable t) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Error en la presentacion del evento '" + def.id + "'", t);
            finish();
        }
    }

    private void tick() {
        if (stopped) return;
        if (!stillValid.getAsBoolean()) {
            stop();
            return;
        }
        release();
        ticksLeft -= PERIOD;
        if (ticksLeft <= 0) {
            next();
            return;
        }
        EventDef.Scene s = scenes.get(index);
        Location cam = s.camera.toLocation();
        long secs = (ticksLeft + 19) / 20;
        for (Player p : viewers.get()) {
            hold(p, cam);
            p.sendActionBar(Text.mm("<gold>" + Text.escape(def.display) + "</gold> <dark_gray>|</dark_gray> <gray>Presentacion <white>"
                    + (index + 1) + "/" + scenes.size() + "</white> <dark_gray>|</dark_gray> <white>" + secs + "s"));
        }
    }

    private void next() {
        index++;
        if (index >= scenes.size()) {
            finish();
            return;
        }
        EventDef.Scene s = scenes.get(index);
        ticksLeft = s.seconds * 20L;
        Location cam = s.camera.toLocation();
        if (cam == null) { // mundo sin cargar: se salta la escena
            ticksLeft = 0;
            return;
        }
        String[] lines = s.text == null ? new String[0] : s.text.split("\\s*(\\||\\\\n)\\s*");
        Component sub = lines.length > 0 && Text.plain(Text.user(lines[0])).length() <= 60 ? Text.user(lines[0]) : Component.empty();
        Title title = Title.title(Text.mm("<gold><bold>" + Text.escape(def.display)), sub,
                Title.Times.times(Duration.ofMillis(300), Duration.ofMillis(Math.max(500, s.seconds * 1000L - 600)), Duration.ofMillis(300)));
        for (Player p : viewers.get()) {
            UUID id = p.getUniqueId();
            if (mine.add(id)) {
                WATCHING.add(id);
                if (clearInventory) {
                    p.getInventory().clear();
                    p.getInventory().setArmorContents(new ItemStack[4]);
                    p.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
                }
            }
            if (p.isInsideVehicle()) p.leaveVehicle();
            p.teleport(cam);
            p.setGameMode(GameMode.SPECTATOR); // despues del teletransporte (Multiverse puede cambiar el modo al cambiar de mundo)
            p.showTitle(title);
            p.sendMessage(Text.mm(""));
            for (String line : lines) {
                if (!line.isBlank()) p.sendMessage(Text.mm("<gold>▶</gold> ").append(Text.user(line)));
            }
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        }
    }

    /** Quien ya no esta en la presentacion (salio con /pvplobby, abandono...) deja de estar congelado. */
    private void release() {
        Set<UUID> now = new HashSet<>();
        for (Player p : viewers.get()) now.add(p.getUniqueId());
        for (UUID id : new HashSet<>(mine)) {
            if (!now.contains(id)) {
                mine.remove(id);
                WATCHING.remove(id);
            }
        }
    }

    /** Mantiene al jugador en la camara de la escena (por si algo lo movio). */
    private void hold(Player p, Location cam) {
        if (cam == null) return;
        if (p.getGameMode() != GameMode.SPECTATOR) p.setGameMode(GameMode.SPECTATOR);
        Location l = p.getLocation();
        if (l.getWorld() == null || !l.getWorld().equals(cam.getWorld()) || l.distanceSquared(cam) > 2.25) {
            Location back = cam.clone();
            back.setYaw(l.getYaw());
            back.setPitch(l.getPitch());
            p.teleport(back);
        }
    }

    private void finish() {
        if (stopped) return;
        stop();
        done.run();
    }
}
