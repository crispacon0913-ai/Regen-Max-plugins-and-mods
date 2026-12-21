package com.lostworld.carros;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Como se ve un carro: una lista de piezas en coordenadas del carro.
 * Ejes del carro: +Z = adelante, +Y = arriba, +X = izquierda del conductor. Origen = centro del piso del carro.
 */
public final class Modelo {

    public enum Rueda { NO, DELANTERA, TRASERA }

    public static final class Pieza {
        public boolean esItem;
        public Material bloque = Material.RED_CONCRETE;
        public NamespacedKey itemModel;
        public double[] desde = {0, 0, 0};   // bloque: esquina menor
        public double[] tam = {1, 1, 1};     // bloque: tamano
        public double[] centro = {0, 0, 0};  // item: centro del modelo
        public double escala = 1.0;          // item
        public float girarY = 0;             // item: giro fijo extra (grados)
        public Rueda rueda = Rueda.NO;
        public double radio = 0.3;           // para que la rueda gire al avanzar
    }

    public final String nombre;
    public String nombreBonito;
    public double ancho = 1.8, alto = 1.3, largo = 3.2;
    public double[] asiento = {0, 0.45, -0.3};
    public double giroRuedas = 25;
    public boolean ruedasGiran = true;
    public final List<Pieza> piezas = new ArrayList<>();
    /** Materiales de los carros de bloques que cambian al pintar el carro. */
    public final List<Material> pintura = new ArrayList<>();

    public Modelo(String nombre) {
        this.nombre = nombre;
        this.nombreBonito = nombre;
    }

    public static Modelo leer(String nombre, ConfigurationSection s) {
        Modelo m = new Modelo(nombre);
        m.nombreBonito = s.getString("nombre", nombre);
        m.ancho = s.getDouble("hitbox.ancho", m.ancho);
        m.alto = s.getDouble("hitbox.alto", m.alto);
        m.largo = s.getDouble("hitbox.largo", m.largo);
        m.asiento = vec(s.getList("asiento"), m.asiento);
        m.giroRuedas = s.getDouble("giro-ruedas", m.giroRuedas);
        m.ruedasGiran = s.getBoolean("ruedas-giran", m.ruedasGiran);
        for (String t : s.getStringList("pintura")) {
            Material mp = Material.matchMaterial(t);
            if (mp != null) m.pintura.add(mp);
        }
        for (Map<?, ?> map : s.getMapList("piezas")) {
            Pieza p = new Pieza();
            Object modelo = map.get("modelo");
            if (modelo != null) {
                p.esItem = true;
                p.itemModel = NamespacedKey.fromString(String.valueOf(modelo).toLowerCase(Locale.ROOT));
                if (p.itemModel == null) continue;
                p.centro = vec(map.get("centro"), p.centro);
                p.escala = num(map.get("escala"), 1.0);
                p.girarY = (float) num(map.get("girar"), 0);
            } else {
                Material mat = Material.matchMaterial(String.valueOf(map.get("bloque")));
                if (mat == null || !mat.isBlock()) mat = Material.RED_CONCRETE;
                p.bloque = mat;
                p.desde = vec(map.get("desde"), p.desde);
                p.tam = vec(map.get("tam"), p.tam);
            }
            Object r = map.get("rueda");
            if (r != null) {
                String t = String.valueOf(r).toLowerCase(Locale.ROOT);
                p.rueda = t.startsWith("del") ? Rueda.DELANTERA : t.startsWith("tra") ? Rueda.TRASERA : Rueda.NO;
            }
            p.radio = num(map.get("radio"), p.esItem ? 0.4 : p.tam[1] / 2);
            m.piezas.add(p);
        }
        return m;
    }

    /**
     * Copia del modelo con otra pintura: en los carros de bloques cambia el material de color base;
     * en los de resource pack cambia la carroceria por la variante lwcarros:carro_pintura_carroceria.
     */
    public Modelo pintar(String pinturaId, Material bloque) {
        Modelo c = new Modelo(nombre);
        c.nombreBonito = nombreBonito;
        c.ancho = ancho; c.alto = alto; c.largo = largo;
        c.asiento = asiento.clone();
        c.giroRuedas = giroRuedas;
        c.ruedasGiran = ruedasGiran;
        c.pintura.addAll(pintura);
        for (Pieza o : piezas) {
            Pieza p = new Pieza();
            p.esItem = o.esItem; p.bloque = o.bloque; p.itemModel = o.itemModel;
            p.desde = o.desde.clone(); p.tam = o.tam.clone(); p.centro = o.centro.clone();
            p.escala = o.escala; p.girarY = o.girarY; p.rueda = o.rueda; p.radio = o.radio;
            if (p.esItem) {
                if (p.itemModel != null && p.itemModel.getKey().equals(nombre + "_carroceria"))
                    p.itemModel = new NamespacedKey(p.itemModel.getNamespace(), nombre + "_" + pinturaId + "_carroceria");
            } else if (bloque != null && pintura.contains(p.bloque)) {
                p.bloque = bloque;
            }
            c.piezas.add(p);
        }
        return c;
    }

    private static double num(Object o, double def) {
        if (o instanceof Number n) return n.doubleValue();
        try { return o == null ? def : Double.parseDouble(String.valueOf(o)); } catch (NumberFormatException e) { return def; }
    }

    private static double[] vec(Object o, double[] def) {
        if (o instanceof List<?> l && l.size() >= 3) {
            return new double[]{num(l.get(0), 0), num(l.get(1), 0), num(l.get(2), 0)};
        }
        return def.clone();
    }
}
