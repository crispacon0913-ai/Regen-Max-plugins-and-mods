package com.lostworld.ww2armas;

import org.bukkit.configuration.ConfigurationSection;

/** Definicion de un arma, leida de armas.yml. */
public final class Arma {
    public enum Clase { DISPARO, CERROJO_SEMI, COHETE, GRANADA, LLAMAS, CUERPO }

    public final String id, nombre, tipo, modo, municion, efecto;
    public final Clase clase;
    public final double dano, alcance, dispersion, dispersionApuntando, zoom, radio, velocidad, velAtaque;
    /** Apuntar: velocidad de movimiento (0 = inmovil, 1 = normal), ticks hasta apuntar bien y multiplicador de dano. */
    public final double apuntarVel, apuntarDano;
    public final int apuntarTiempo;
    /** Mira fija ("x4" en los francotiradores) o vacio. */
    public final String miraFija;
    public final int cadencia, cargador, recarga, rafaga, perdigones, mecha, duracion;

    public Arma(String id, ConfigurationSection c) {
        this.id = id;
        nombre = c.getString("nombre", id);
        tipo = c.getString("tipo", "fusil");
        modo = c.getString("modo", "semi");
        municion = c.getString("municion", "");
        efecto = c.getString("efecto", "explosiva");
        dano = c.getDouble("dano", 5);
        alcance = c.getDouble("alcance", 60);
        dispersion = c.getDouble("dispersion", 2);
        dispersionApuntando = c.getDouble("dispersion-apuntando", dispersion / 2);
        zoom = Math.max(1.0, c.getDouble("zoom", 1.0));
        radio = c.getDouble("radio", 4);
        velocidad = c.getDouble("velocidad", 1.6);
        velAtaque = c.getDouble("velocidad-ataque", 0);
        cadencia = Math.max(1, c.getInt("cadencia", 4));
        cargador = c.getInt("cargador", 10);
        recarga = Math.max(10, c.getInt("recarga", 50));
        rafaga = Math.max(1, c.getInt("rafaga", 1));
        perdigones = Math.max(1, c.getInt("perdigones", 1));
        mecha = c.getInt("mecha", 50);
        duracion = c.getInt("duracion", 100);
        double[] d = switch (tipo) {   // velocidad, dano, ticks segun el calibre
            case "pistola" -> new double[]{0.75, 1.15, 4};
            case "sub" -> new double[]{0.6, 1.2, 6};
            case "escopeta" -> new double[]{0.5, 1.2, 8};
            case "ametralladora" -> new double[]{0.25, 1.3, 12};
            case "francotirador" -> new double[]{0.1, 1.4, 14};
            case "cohete" -> new double[]{0.3, 1.0, 10};
            default -> new double[]{0.45, 1.25, 8};
        };
        apuntarVel = Math.max(0, Math.min(1, c.getDouble("apuntar-velocidad", d[0])));
        apuntarDano = Math.max(1, c.getDouble("apuntar-dano", d[1]));
        apuntarTiempo = Math.max(1, c.getInt("apuntar-tiempo", (int) d[2]));
        miraFija = c.getString("mira-fija", tipo.equals("francotirador") ? "x4" : "");
        clase = switch (tipo) {
            case "cohete" -> Clase.COHETE;
            case "granada" -> Clase.GRANADA;
            case "llamas" -> Clase.LLAMAS;
            case "cuerpo" -> Clase.CUERPO;
            default -> Clase.DISPARO;
        };
    }

    public boolean usaCargador() { return clase != Clase.GRANADA && clase != Clase.CUERPO; }
    public boolean aceptaMira() { return clase == Clase.DISPARO && miraFija.isEmpty() && !tipo.equals("pistola") && !tipo.equals("escopeta"); }
    public boolean puedeApuntar() { return clase != Clase.GRANADA && clase != Clase.CUERPO && clase != Clase.LLAMAS; }
}
