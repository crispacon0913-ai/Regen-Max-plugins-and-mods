package com.lostworld.practicelite.util;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Guardado seguro de los .yml de datos (stats, layouts, trims):
 * - un solo hilo de escritura, asi dos guardados nunca escriben el mismo archivo a la vez;
 * - se escribe a un .tmp y luego se reemplaza de golpe, asi una caida a mitad de escritura no deja el archivo roto;
 * - al cargar se guarda una copia .bak, y si el archivo esta roto se usa la copia en vez de empezar de cero.
 */
public final class SafeFiles {

    private static ExecutorService writer;

    private SafeFiles() {}

    public static synchronized void start() {
        if (writer == null || writer.isShutdown()) {
            writer = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "LostWorldPractice-saver");
                t.setDaemon(true);
                return t;
            });
        }
    }

    /** Espera a que terminen los guardados pendientes (al apagar el plugin). */
    public static synchronized void stop() {
        if (writer == null) return;
        writer.shutdown();
        try {
            writer.awaitTermination(10, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        writer = null;
    }

    /** Escribe en el hilo de guardado (el contenido ya viene serializado desde el hilo principal). */
    public static void writeAsync(Plugin plugin, File file, String content) {
        ExecutorService w;
        synchronized (SafeFiles.class) {
            w = writer;
        }
        if (w == null) {
            write(plugin, file, content);
            return;
        }
        w.execute(() -> write(plugin, file, content));
    }

    /** Escritura inmediata y atomica. */
    public static void write(Plugin plugin, File file, String content) {
        try {
            File dir = file.getParentFile();
            if (dir != null) dir.mkdirs();
            Path target = file.toPath();
            Path tmp = target.resolveSibling(file.getName() + ".tmp");
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            plugin.getLogger().severe("No se pudo guardar " + file.getName() + ": " + ex.getMessage());
        }
    }

    /**
     * Carga un .yml de datos. Si esta bien, deja una copia .bak. Si esta roto, lo aparta como
     * .roto-FECHA, avisa en consola y carga la copia .bak (asi un archivo danado no borra los datos).
     */
    public static YamlConfiguration load(Plugin plugin, File file) {
        YamlConfiguration y = new YamlConfiguration();
        if (!file.exists()) return y;
        File bak = new File(file.getParentFile(), file.getName() + ".bak");
        try {
            y.load(file);
            try {
                Files.copy(file.toPath(), bak.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
            }
            return y;
        } catch (IOException | InvalidConfigurationException ex) {
            File broken = new File(file.getParentFile(), file.getName() + ".roto-" + System.currentTimeMillis());
            plugin.getLogger().severe(file.getName() + " esta danado (" + ex.getMessage() + "). Se aparto como "
                    + broken.getName() + " y se cargara la copia " + bak.getName() + ".");
            try {
                Files.copy(file.toPath(), broken.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
            }
            YamlConfiguration backup = new YamlConfiguration();
            if (bak.exists()) {
                try {
                    backup.load(bak);
                } catch (IOException | InvalidConfigurationException ex2) {
                    plugin.getLogger().severe("La copia " + bak.getName() + " tambien esta danada: se empieza vacio.");
                }
            }
            return backup;
        }
    }
}
