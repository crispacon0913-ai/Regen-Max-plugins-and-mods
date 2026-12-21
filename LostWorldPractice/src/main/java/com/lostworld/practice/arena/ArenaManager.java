package com.lostworld.practice.arena;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.SafeFiles;
import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.match.MatchType;
import com.lostworld.practice.util.LocRef;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public class ArenaManager {

    private final PracticePlugin plugin;
    private final File file;
    private final Map<String, Arena> arenas = new LinkedHashMap<>();
    private LocRef lobby;

    public ArenaManager(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "arenas.yml");
    }

    public void load() {
        arenas.clear();
        lobby = null;
        if (!file.exists()) return;
        YamlConfiguration y = SafeFiles.load(plugin, file);
        lobby = LocRef.load(y.getConfigurationSection("lobby"));
        ConfigurationSection root = y.getConfigurationSection("arenas");
        if (root == null) return;
        for (String name : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(name);
            if (s != null) arenas.put(name.toLowerCase(), Arena.load(name, s));
        }
        plugin.refreshArenaWorlds();
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        if (lobby != null) lobby.save(y.createSection("lobby"));
        ConfigurationSection root = y.createSection("arenas");
        for (Arena a : arenas.values()) {
            a.save(root.createSection(a.name()));
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("No se pudo guardar arenas.yml: " + e.getMessage());
        }
        plugin.refreshArenaWorlds();
    }

    public LocRef lobbyRef() { return lobby; }

    public void setLobby(LocRef ref) {
        this.lobby = ref;
        save();
    }

    public Arena get(String name) { return arenas.get(name.toLowerCase()); }

    public Arena create(String name) {
        Arena a = new Arena(name);
        arenas.put(name.toLowerCase(), a);
        save();
        return a;
    }

    public boolean delete(String name) {
        Arena a = arenas.get(name.toLowerCase());
        if (a == null || a.busy()) return false;
        arenas.remove(name.toLowerCase());
        save();
        return true;
    }

    public Collection<Arena> all() { return arenas.values(); }

    /** Si es true (por defecto), una arena sin sus dos esquinas (region1/region2) no se usa. */
    public boolean requireRegion() {
        return plugin.getConfig().getBoolean("arenas.require-region", true);
    }

    /** La arena tiene todo lo que necesita ese modo (puntos, mundo cargado y cuboide si se exige). */
    public boolean usable(Arena a, MatchType type) {
        return a.enabled() && a.supports(type, requireRegion()) && a.spawnProblem(type, plugin.lobbyWorldName()) == null;
    }

    /** Grupo de arenas que usa un kit: su arena-group, o su propio nombre si no tiene. */
    public static String groupOf(Kit kit) {
        if (kit == null) return null;
        String g = kit.arenaGroup();
        return (g == null || g.isBlank()) ? kit.name().toLowerCase(Locale.ROOT) : g.toLowerCase(Locale.ROOT);
    }

    /** Hay al menos una arena (libre u ocupada) marcada con ese grupo. */
    public boolean anyTagged(String group) {
        for (Arena a : arenas.values()) if (a.hasGroup(group)) return true;
        return false;
    }

    /**
     * Arenas que puede usar ese kit: las marcadas con su grupo. Si ninguna arena tiene ese grupo,
     * usa las arenas generales (sin grupo). kit == null: cualquier arena.
     */
    public boolean allowsKit(Arena a, Kit kit) {
        if (kit == null) return true;
        String group = groupOf(kit);
        if (anyTagged(group)) return a.hasGroup(group);
        return a.isGeneral();
    }

    private boolean reservedForEvent(Arena a) {
        return plugin.events() != null && plugin.events().usesArena(a.name());
    }

    /** Arena libre y compatible con el tipo de partida y el kit (al azar entre las disponibles). */
    public Arena findFree(MatchType type, Kit kit) {
        List<Arena> free = new ArrayList<>();
        for (Arena a : arenas.values()) {
            if (!a.busy() && usable(a, type) && (type == MatchType.SKYWARS || allowsKit(a, kit)) && !reservedForEvent(a)
                    && !(plugin.skywars() != null && plugin.skywars().isRecovering(a.name()))) free.add(a);
        }
        if (free.isEmpty()) return null;
        if (type == MatchType.SKYWARS) {
            // rotacion: el mapa que hace mas tiempo no se juega (empates al azar)
            Collections.shuffle(free);
            free.sort(Comparator.comparingLong(Arena::lastUsedAt));
            return free.get(0);
        }
        return free.get(ThreadLocalRandom.current().nextInt(free.size()));
    }

    /** Muestra con particulas los bordes del cuboide durante unos segundos (solo para ese jugador). */
    public void showOutline(Player p, Arena a, int seconds) {
        if (!a.hasRegion()) return;
        World w = Bukkit.getWorld(a.regionWorld());
        if (w == null || !w.equals(p.getWorld())) return;
        final double x1 = a.minX();
        final double x2 = a.maxX() + 1;
        final double z1 = a.minZ();
        final double z2 = a.maxZ() + 1;
        final double y1 = a.is3D() ? a.minY() : p.getLocation().getBlockY();
        final double y2 = a.is3D() ? a.maxY() + 1 : y1 + 3;
        final double step = Math.max(1.0, Math.max(x2 - x1, z2 - z1) / 60.0);
        final Particle.DustOptions dust = new Particle.DustOptions(Color.LIME, 1.5f);
        new BukkitRunnable() {
            int left = Math.max(1, seconds) * 2;

            @Override
            public void run() {
                if (!p.isOnline() || left-- <= 0) {
                    cancel();
                    return;
                }
                for (double y : new double[]{y1, y2}) {
                    for (double x = x1; x <= x2; x += step) {
                        p.spawnParticle(Particle.DUST, x, y, z1, 1, dust);
                        p.spawnParticle(Particle.DUST, x, y, z2, 1, dust);
                    }
                    for (double z = z1; z <= z2; z += step) {
                        p.spawnParticle(Particle.DUST, x1, y, z, 1, dust);
                        p.spawnParticle(Particle.DUST, x2, y, z, 1, dust);
                    }
                }
                for (double y = y1; y <= y2; y += step) {
                    p.spawnParticle(Particle.DUST, x1, y, z1, 1, dust);
                    p.spawnParticle(Particle.DUST, x2, y, z1, 1, dust);
                    p.spawnParticle(Particle.DUST, x1, y, z2, 1, dust);
                    p.spawnParticle(Particle.DUST, x2, y, z2, 1, dust);
                }
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }
}
