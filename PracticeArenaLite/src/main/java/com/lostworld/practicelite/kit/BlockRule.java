package com.lostworld.practicelite.kit;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Regla de bloques de un kit (rompibles / explotables). */
public final class BlockRule {

    public enum Mode { NONE, ALL, PLACED, LIST }

    public static final BlockRule NONE = new BlockRule(Mode.NONE, EnumSet.noneOf(Material.class));
    public static final BlockRule ALL = new BlockRule(Mode.ALL, EnumSet.noneOf(Material.class));
    public static final BlockRule PLACED = new BlockRule(Mode.PLACED, EnumSet.noneOf(Material.class));

    private final Mode mode;
    private final Set<Material> materials;

    private BlockRule(Mode mode, Set<Material> materials) {
        this.mode = mode;
        this.materials = materials;
    }

    public Mode mode() { return mode; }

    public boolean isNone() { return mode == Mode.NONE; }

    public static BlockRule fromObject(Object o) {
        if (o == null) return NONE;
        if (o instanceof Collection<?> c) {
            Set<Material> set = EnumSet.noneOf(Material.class);
            for (Object x : c) {
                Material m = Material.matchMaterial(String.valueOf(x));
                if (m != null) set.add(m);
            }
            return set.isEmpty() ? NONE : new BlockRule(Mode.LIST, set);
        }
        return fromString(String.valueOf(o));
    }

    /** "NONE", "ALL", "PLACED" o "COBWEB,OAK_PLANKS". */
    public static BlockRule fromString(String raw) {
        String t = raw.trim().toUpperCase(Locale.ROOT);
        switch (t) {
            case "", "NONE", "FALSE" -> { return NONE; }
            case "ALL", "TRUE" -> { return ALL; }
            case "PLACED" -> { return PLACED; }
            default -> {
                Set<Material> set = EnumSet.noneOf(Material.class);
                for (String part : t.split(",")) {
                    Material m = Material.matchMaterial(part.trim());
                    if (m != null) set.add(m);
                }
                return set.isEmpty() ? NONE : new BlockRule(Mode.LIST, set);
            }
        }
    }

    public boolean allows(Material material, boolean placedByPlayer) {
        return switch (mode) {
            case NONE -> false;
            case ALL -> true;
            case PLACED -> placedByPlayer;
            case LIST -> materials.contains(material);
        };
    }

    /** Valor para guardar en YAML. */
    public Object toYaml() {
        return switch (mode) {
            case NONE -> "NONE";
            case ALL -> "ALL";
            case PLACED -> "PLACED";
            case LIST -> {
                List<String> names = new ArrayList<>();
                for (Material m : materials) names.add(m.name());
                yield names;
            }
        };
    }

    public String describe() {
        if (mode == Mode.LIST) return materials.size() + " materiales";
        return mode.name();
    }
}
