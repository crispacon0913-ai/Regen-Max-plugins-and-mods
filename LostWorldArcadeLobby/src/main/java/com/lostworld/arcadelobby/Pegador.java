package com.lostworld.arcadelobby;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

/** Pega un lienzo en el mundo por tandas y guarda lo anterior para poder deshacer. */
public final class Pegador {
    private static final int POR_TICK = 2500;
    private final Plugin plugin;
    private final Map<String, BlockData> cache = new HashMap<>();
    private final Deque<Deshacer> pila = new ArrayDeque<>();
    private boolean ocupado;

    private record Anterior(int x, int y, int z, BlockData datos) {}
    private record Deshacer(World mundo, String nombre, List<Anterior> bloques) {}

    public Pegador(Plugin plugin) { this.plugin = plugin; }

    public boolean ocupado() { return ocupado; }

    private BlockData datos(String s) {
        return cache.computeIfAbsent(s, k -> Bukkit.createBlockData(k.contains(":") ? k : "minecraft:" + k));
    }

    /** origen = bloque bajo los pies = piso del lobby (y relativa 0). */
    public void pegar(CommandSender quien, Lienzo lienzo, Location origen, String nombre) {
        if (ocupado) { quien.sendMessage("Ya hay una construccion en curso."); return; }
        World w = origen.getWorld();
        int ox = origen.getBlockX(), oy = origen.getBlockY(), oz = origen.getBlockZ();
        if (oy + Lienzo.Y0 < w.getMinHeight() || oy + Lienzo.Y1 >= w.getMaxHeight()) {
            quien.sendMessage("No cabe en altura aqui (necesita de y" + (oy + Lienzo.Y0) + " a y" + (oy + Lienzo.Y1) + ").");
            return;
        }
        List<Lienzo.Entrada> lista = new ArrayList<>();
        lienzo.paraCada(lista::add);
        List<Anterior> previos = new ArrayList<>(lista.size());
        ocupado = true;
        quien.sendMessage("Construyendo " + nombre + ": " + lista.size() + " bloques...");
        new BukkitRunnable() {
            int i = 0;
            public void run() {
                int fin = Math.min(lista.size(), i + POR_TICK);
                for (; i < fin; i++) {
                    Lienzo.Entrada e = lista.get(i);
                    Block b = w.getBlockAt(ox + e.x(), oy + e.y(), oz + e.z());
                    previos.add(new Anterior(b.getX(), b.getY(), b.getZ(), b.getBlockData()));
                    b.setBlockData(datos(e.bloque()), false);
                }
                if (i >= lista.size()) {
                    cancel();
                    ocupado = false;
                    pila.push(new Deshacer(w, nombre, previos));
                    while (pila.size() > 3) pila.removeLast();
                    quien.sendMessage("Listo: " + nombre + ". Usa /arcadelobby deshacer para revertir.");
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    public void deshacer(CommandSender quien) {
        if (ocupado) { quien.sendMessage("Espera a que termine la construccion."); return; }
        Deshacer d = pila.poll();
        if (d == null) { quien.sendMessage("No hay nada que deshacer."); return; }
        ocupado = true;
        List<Anterior> l = d.bloques();
        new BukkitRunnable() {
            int i = l.size() - 1;
            public void run() {
                int fin = Math.max(-1, i - POR_TICK);
                for (; i > fin; i--) {
                    Anterior a = l.get(i);
                    d.mundo().getBlockAt(a.x(), a.y(), a.z()).setBlockData(a.datos(), false);
                }
                if (i < 0) {
                    cancel();
                    ocupado = false;
                    quien.sendMessage("Deshecho: " + d.nombre());
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }
}
