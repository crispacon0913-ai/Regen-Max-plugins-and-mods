package com.lostworld.ww2.util;

import java.text.Normalizer;
import java.util.Locale;

public final class Names {
    private Names() {}

    /** minusculas sin tildes ni enies: "Cañón" -> "canon". */
    public static String norm(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.trim();
    }

    /** Nombre valido para un vehiculo o set (letras, numeros, - y _). */
    public static String id(String s) {
        String n = norm(s);
        if (!n.matches("[a-z0-9_-]{1,32}")) throw new IllegalArgumentException("Nombre invalido: usa letras, numeros, - o _ (maximo 32).");
        return n;
    }
}
