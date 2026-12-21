package com.lostworld.practicelite.skywars;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.match.BlockTracker;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Diario de recuperacion de los mapas de SkyWars. Mientras hay partida se guarda en disco el estado ORIGINAL de cada
 * bloque que cambio. Si el servidor se cae (sin apagado normal), al volver a arrancar el mapa se deja como estaba
 * antes de jugar y no se usa hasta terminar.
 */
public class RecoveryJournal {

    private final PracticePlugin plugin;
    private final File folder;
    private final Set<String> recovering = new HashSet<>();
    private final Map<String, Long> generation = new HashMap<>();

    public RecoveryJournal(PracticePlugin plugin) {
        this.plugin = plugin;
        this.folder = new File(plugin.getDataFolder(), "skywars-recovery");
    }

    private static String key(String arenaName) { return arenaName.toLowerCase(Locale.ROOT); }

    private File fileOf(String arenaName) {
        return new File(folder, key(arenaName).replaceAll("[^a-z0-9_-]", "_") + ".txt");
    }

    public boolean isRecovering(String arenaName) { return recovering.contains(key(arenaName)); }

    /** Guarda el estado original. Se arma el texto en el hilo principal; se escribe aparte salvo que sync = true. */
    public void save(String arenaName, Map<BlockTracker.Key, BlockData> originals, boolean sync) {
        StringBuilder sb = new StringBuilder("# arena=").append(arenaName).append('\n');
        for (Map.Entry<BlockTracker.Key, BlockData> e : originals.entrySet()) {
            BlockTracker.Key k = e.getKey();
            sb.append(k.world()).append(';').append(k.x()).append(';').append(k.y()).append(';').append(k.z())
                    .append(';').append(e.getValue().getAsString()).append('\n');
        }
        String content = sb.toString();
        File f = fileOf(arenaName);
        long gen;
        synchronized (this) {
            gen = generation.merge(key(arenaName), 1L, Long::sum);
        }
        if (sync) write(arenaName, f, content, gen);
        else Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> write(arenaName, f, content, gen));
    }

    private synchronized void write(String arenaName, File f, String content, long gen) {
        if (generation.getOrDefault(key(arenaName), 0L) != gen) return; // ya hay algo mas nuevo (o se borro)
        try {
            folder.mkdirs();
            File tmp = new File(f.getPath() + ".tmp");
            Files.writeString(tmp.toPath(), content, StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            plugin.getLogger().warning("SkyWars: no se pudo guardar el diario de '" + arenaName + "': " + ex.getMessage());
        }
    }

    /** El mapa ya esta restaurado: el diario sobra. */
    public synchronized void delete(String arenaName) {
        generation.merge(key(arenaName), 1L, Long::sum);
        File f = fileOf(arenaName);
        if (f.exists() && !f.delete()) plugin.getLogger().warning("SkyWars: no se pudo borrar " + f.getName());
    }

    // =====================================================================
    //  Al arrancar
    // =====================================================================

    /** Busca diarios que quedaron de una caida y restaura esos mapas (espera a que sus mundos esten cargados). */
    public void recoverPending() {
        File[] files = folder.listFiles((dir, name) -> name.endsWith(".txt"));
        if (files == null || files.length == 0) return;
        for (File f : files) {
            String arena = readArenaName(f);
            recovering.add(key(arena));
            plugin.getLogger().warning("SkyWars: el mapa '" + arena + "' quedo a medias (el servidor se cerro en plena partida). Se va a regenerar.");
            tryRecover(f, arena, 0);
        }
    }

    private String readArenaName(File f) {
        try {
            List<String> lines = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
            if (!lines.isEmpty() && lines.get(0).startsWith("# arena=")) return lines.get(0).substring(8).trim();
        } catch (IOException ignored) {
        }
        String n = f.getName();
        return n.substring(0, n.length() - 4);
    }

    private void tryRecover(File f, String arena, int attempt) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                if (recover(f, arena)) return;
            } catch (Throwable t) {
                plugin.getLogger().log(Level.SEVERE, "SkyWars: error regenerando '" + arena + "'", t);
            }
            if (attempt < 30) {
                tryRecover(f, arena, attempt + 1);
            } else {
                plugin.getLogger().severe("SkyWars: no se pudo regenerar '" + arena + "' (su mundo no carga). El mapa queda bloqueado"
                        + " hasta reiniciar; el archivo sigue en skywars-recovery.");
            }
        }, attempt == 0 ? 40L : 200L);
    }

    /** true = terminado (restaurado o archivo invalido); false = reintentar mas tarde. */
    private boolean recover(File f, String arena) throws IOException {
        List<String> lines = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
        List<String[]> rows = new ArrayList<>();
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] parts = line.split(";", 5);
            if (parts.length == 5) rows.add(parts);
        }
        for (String[] r : rows) {
            if (Bukkit.getWorld(UUID.fromString(r[0])) == null) return false; // mundo aun sin cargar
        }
        int ok = 0;
        for (String[] r : rows) {
            try {
                World w = Bukkit.getWorld(UUID.fromString(r[0]));
                BlockData data = Bukkit.createBlockData(r[4]);
                w.getBlockAt(Integer.parseInt(r[1]), Integer.parseInt(r[2]), Integer.parseInt(r[3])).setBlockData(data, false);
                ok++;
            } catch (Exception ignored) {
            }
        }
        delete(arena);
        recovering.remove(key(arena));
        plugin.getLogger().info("SkyWars: mapa '" + arena + "' regenerado (" + ok + " bloques). Ya se puede jugar.");
        return true;
    }
}
