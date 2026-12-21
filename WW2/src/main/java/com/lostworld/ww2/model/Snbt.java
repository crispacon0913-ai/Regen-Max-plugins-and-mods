package com.lostworld.ww2.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lector de SNBT tolerante (el texto entre llaves de un /summon). Devuelve Compound, List,
 * String, Double o Boolean. Cada Compound guarda tambien el texto original de sus valores,
 * para poder pasar componentes de items tal cual a ItemFactory.
 */
final class Snbt {
    static final class Compound extends LinkedHashMap<String, Object> {
        final Map<String, String> raw = new LinkedHashMap<>();
    }

    private final String s;
    private int i;

    private Snbt(String s, int start) {
        this.s = s;
        this.i = start;
    }

    /** Lee el compound que empieza en start (debe ser '{'). */
    static Compound parseCompound(String text, int start) {
        Snbt p = new Snbt(text, start);
        Object v = p.value();
        if (!(v instanceof Compound c)) throw new IllegalArgumentException("se esperaba {");
        return c;
    }

    private void ws() {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
    }

    private char peek() {
        ws();
        if (i >= s.length()) throw new IllegalArgumentException("texto cortado");
        return s.charAt(i);
    }

    private Object value() {
        char c = peek();
        if (c == '{') return compound();
        if (c == '[') return list();
        if (c == '"' || c == '\'') return quoted();
        return bare();
    }

    private Compound compound() {
        i++; // {
        Compound out = new Compound();
        while (true) {
            char c = peek();
            if (c == '}') {
                i++;
                return out;
            }
            String key = (c == '"' || c == '\'') ? quoted() : key();
            if (peek() != ':') throw new IllegalArgumentException("falta ':' despues de " + key + " (posicion " + i + ")");
            i++;
            ws();
            int from = i;
            Object v = value();
            out.put(key, v);
            out.raw.put(key, s.substring(from, i).trim());
            c = peek();
            if (c == ',') i++;
            else if (c != '}') throw new IllegalArgumentException("se esperaba ',' o '}' (posicion " + i + ")");
        }
    }

    private List<Object> list() {
        i++; // [
        List<Object> out = new ArrayList<>();
        ws();
        // arreglos tipados [I; 1, 2] [B; ...] [L; ...]
        if (i + 1 < s.length() && s.charAt(i + 1) == ';' && "BIL".indexOf(s.charAt(i)) >= 0) i += 2;
        while (true) {
            char c = peek();
            if (c == ']') {
                i++;
                return out;
            }
            out.add(value());
            c = peek();
            if (c == ',') i++;
            else if (c != ']') throw new IllegalArgumentException("se esperaba ',' o ']' (posicion " + i + ")");
        }
    }

    private String quoted() {
        char q = s.charAt(i++);
        StringBuilder b = new StringBuilder();
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '\\' && i < s.length()) {
                b.append(s.charAt(i++));
            } else if (c == q) {
                return b.toString();
            } else {
                b.append(c);
            }
        }
        throw new IllegalArgumentException("comillas sin cerrar");
    }

    private String key() {
        int from = i;
        while (i < s.length() && s.charAt(i) != ':' && !Character.isWhitespace(s.charAt(i))) i++;
        return s.substring(from, i);
    }

    private Object bare() {
        int from = i;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ',' || c == '}' || c == ']' || Character.isWhitespace(c)) break;
            i++;
        }
        String t = s.substring(from, i);
        if (t.equals("true")) return Boolean.TRUE;
        if (t.equals("false")) return Boolean.FALSE;
        String n = t;
        if (!n.isEmpty() && "bBsSlLfFdD".indexOf(n.charAt(n.length() - 1)) >= 0) n = n.substring(0, n.length() - 1);
        try {
            return Double.parseDouble(n);
        } catch (NumberFormatException e) {
            return t;
        }
    }
}
