package com.lostworld.ww2.game;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Como estaba un jugador antes de entrar a la partida (inventario, lugar, modo de juego, vida...).
 * Se guarda tambien en un archivo por si el servidor se cae en medio de la partida: al volver a entrar se le devuelve.
 */
public final class PlayerState {
    final Spot from;
    final ItemStack[] items;
    final GameMode mode;
    final double health;
    final int food, level;
    final float saturation, exp;
    final boolean allowFlight;
    final Collection<PotionEffect> effects;

    private PlayerState(Spot from, ItemStack[] items, GameMode mode, double health, int food, float saturation, int level, float exp,
                        boolean allowFlight, Collection<PotionEffect> effects) {
        this.from = from;
        this.items = items;
        this.mode = mode;
        this.health = health;
        this.food = food;
        this.saturation = saturation;
        this.level = level;
        this.exp = exp;
        this.allowFlight = allowFlight;
        this.effects = effects;
    }

    public static PlayerState of(Player p) {
        ItemStack[] items = p.getInventory().getContents();
        ItemStack[] copy = new ItemStack[items.length];
        for (int k = 0; k < items.length; k++) copy[k] = items[k] == null ? null : items[k].clone();
        return new PlayerState(Spot.of(p.getLocation()), copy, p.getGameMode(), p.getHealth(), p.getFoodLevel(), p.getSaturation(),
                p.getLevel(), p.getExp(), p.getAllowFlight(), new ArrayList<>(p.getActivePotionEffects()));
    }

    /** Le devuelve todo. exit = a donde va (null = a donde estaba). */
    public void restore(Player p, Location exit) {
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setGameMode(mode);
        p.getInventory().setContents(items);
        var max = p.getAttribute(Attribute.MAX_HEALTH);
        p.setHealth(Math.max(1, Math.min(max == null ? 20 : max.getValue(), health)));
        p.setFoodLevel(food);
        p.setSaturation(saturation);
        p.setLevel(level);
        p.setExp(exp);
        p.setAllowFlight(allowFlight || mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR);
        p.addPotionEffects(effects);
        Location back = exit != null ? exit : from.location();
        if (back != null) p.teleport(back);
    }

    // ------------------------------------------------------------------ respaldo en archivo

    public void backup(File f) {
        YamlConfiguration y = new YamlConfiguration();
        y.set("desde", from.save());
        for (int k = 0; k < items.length; k++) if (items[k] != null && !items[k].getType().isAir()) y.set("items." + k, items[k]);
        y.set("modo", mode.name());
        y.set("vida", health);
        y.set("comida", food);
        y.set("saturacion", (double) saturation);
        y.set("nivel", level);
        y.set("exp", (double) exp);
        y.set("volar", allowFlight);
        y.set("efectos", new ArrayList<>(effects));
        try {
            f.getParentFile().mkdirs();
            y.save(f);
        } catch (IOException ignored) {
        }
    }

    public static PlayerState load(File f) {
        if (!f.exists()) return null;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        Spot from = Spot.load(y.get("desde"));
        if (from == null) return null;
        ItemStack[] items = new ItemStack[41];
        var sec = y.getConfigurationSection("items");
        if (sec != null) {
            for (String k : sec.getKeys(false)) {
                try {
                    int slot = Integer.parseInt(k);
                    if (slot >= 0 && slot < items.length) items[slot] = sec.getItemStack(k);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        GameMode mode;
        try {
            mode = GameMode.valueOf(y.getString("modo", "SURVIVAL"));
        } catch (IllegalArgumentException e) {
            mode = GameMode.SURVIVAL;
        }
        List<PotionEffect> effects = new ArrayList<>();
        for (Object o : y.getList("efectos", List.of())) if (o instanceof PotionEffect pe) effects.add(pe);
        return new PlayerState(from, items, mode, y.getDouble("vida", 20), y.getInt("comida", 20), (float) y.getDouble("saturacion", 5),
                y.getInt("nivel"), (float) y.getDouble("exp"), y.getBoolean("volar"), effects);
    }
}
