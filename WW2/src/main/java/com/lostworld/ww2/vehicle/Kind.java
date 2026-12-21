package com.lostworld.ww2.vehicle;

import com.lostworld.ww2.util.Names;
import org.bukkit.Material;

import java.util.List;

/**
 * Los tipos de vehiculo: que piezas tienen (cada una se guarda con su hacha) y que puntos
 * (asientos, boca del arma, ejes de giro) se marcan.
 */
public enum Kind {
    AVION("avion", "Avion", Material.NETHERITE_AXE, List.of("cuerpo", "helice"), "cuerpo",
            List.of("piloto", "artillero", "boca", "helice-eje")),
    HELICOPTERO("helicoptero", "Helicoptero", Material.DIAMOND_AXE, List.of("cuerpo", "rotor", "cola"), "cuerpo",
            List.of("piloto", "pasajero", "boca", "rotor-eje", "cola-eje")),
    TANQUE("tanque", "Tanque", Material.GOLDEN_AXE, List.of("casco", "torreta", "canon"), "casco",
            List.of("conductor", "pasajero", "boca", "giro", "pivote")),
    TORRETA("torreta", "Torreta", Material.IRON_AXE, List.of("base", "cuerpo", "canon"), "canon",
            List.of("asiento", "boca", "giro", "pivote")),
    LANCHA("lancha", "Lancha", Material.STONE_AXE, List.of("casco"), "casco",
            List.of("conductor", "pasajero")),
    /**
     * Barco caminable: avanza de a un bloque y gira de 90 en 90 (como Movecraft). Se ve el casco (displays o modelo
     * del pack) y se camina sobre bloques falsos invisibles que solo ven los jugadores cerca.
     */
    BARCO("barco", "Barco", Material.COPPER_AXE, List.of("casco", "colision"), "casco", List.of("timon")),
    /** Modelo sin fisica ni asientos: islotes y rocas que pasan al lado del barco en el modo defensa. */
    DECORADO("decorado", "Decorado", Material.WOODEN_AXE, List.of("modelo"), "modelo", List.of());

    public final String key, label;
    public final Material wand;
    public final List<String> parts;
    /** La pieza sin la que el vehiculo no sirve. */
    public final String required;
    public final List<String> points;

    Kind(String key, String label, Material wand, List<String> parts, String required, List<String> points) {
        this.key = key;
        this.label = label;
        this.wand = wand;
        this.parts = parts;
        this.required = required;
        this.points = points;
    }

    public static Kind of(String s) {
        String n = Names.norm(s);
        if (n.startsWith("avion") || n.equals("plane")) return AVION;
        if (n.startsWith("heli")) return HELICOPTERO;
        if (n.startsWith("tanque") || n.equals("tank")) return TANQUE;
        if (n.startsWith("torreta") || n.equals("turret")) return TORRETA;
        if (n.startsWith("lancha") || n.equals("bote") || n.equals("barca") || n.equals("boat")) return LANCHA;
        if (n.startsWith("barco") || n.equals("ship") || n.equals("buque")) return BARCO;
        if (n.startsWith("decorado") || n.equals("islote") || n.equals("roca")) return DECORADO;
        return null;
    }

    public String part(String s) {
        String n = Names.norm(s);
        return parts.contains(n) ? n : null;
    }

    public String point(String s) {
        String n = Names.norm(s);
        if (n.equals("eje") && this == AVION) n = "helice-eje";
        return points.contains(n) ? n : null;
    }

    public String partLabel(String role) {
        return switch (role) {
            case "canon" -> "cañon";
            case "helice" -> "helice";
            default -> role;
        };
    }

    /** Que hace cada pieza, para los mensajes. */
    public String partHelp(String role) {
        return switch (this) {
            case AVION -> role.equals("helice") ? "gira sola mientras el avion anda" : "el avion entero";
            case HELICOPTERO -> switch (role) {
                case "rotor" -> "las aspas de arriba, giran solas";
                case "cola" -> "el rotor de cola, gira solo";
                default -> "el helicoptero sin las aspas";
            };
            case TANQUE -> switch (role) {
                case "torreta" -> "gira a los lados hacia donde mira el conductor";
                case "canon" -> "solo el tubo: gira con la torreta y sube y baja";
                default -> "la parte de abajo, con las orugas";
            };
            case TORRETA -> switch (role) {
                case "base" -> "queda quieta";
                case "cuerpo" -> "gira a los lados con el arma pero no se inclina";
                default -> "solo el tubo: gira y sube y baja";
            };
            case LANCHA -> "la lancha entera (flota en el agua)";
            case BARCO -> role.equals("colision")
                    ? "por donde se camina, no se ve (si no la guardas se calcula sola desde el casco)"
                    : "el barco entero, lo que se ve";
            case DECORADO -> "el islote o la roca entera";
        };
    }

    public String pointHelp(String point) {
        return switch (point) {
            case "piloto", "conductor" -> "donde se sienta quien maneja (shift + clic derecho = tus pies)";
            case "artillero" -> "donde se sienta el artillero de atras";
            case "asiento" -> "donde se sienta quien la maneja, al costado como en un timon";
            case "timon" -> "donde se para quien maneja el barco (clic derecho ahi para tomar el timon)";
            case "pasajero" -> "agrega un asiento de pasajero (borrar: /ww2 set NOMBRE pasajero borrar)";
            case "boca" -> "por donde salen los disparos (clic derecho en la punta del tubo)";
            case "giro" -> "el eje vertical donde gira a los lados";
            case "pivote" -> "el punto donde el tubo sube y baja";
            case "rotor-eje", "cola-eje", "helice-eje" -> "el centro donde gira esa pieza";
            default -> point;
        };
    }
}
