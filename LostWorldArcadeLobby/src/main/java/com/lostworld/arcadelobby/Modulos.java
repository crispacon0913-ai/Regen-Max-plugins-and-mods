package com.lostworld.arcadelobby;

import java.util.ArrayList;
import java.util.List;

/** Lista de modulos en orden de construccion. */
public final class Modulos {
    private Modulos() {}

    public static List<Modulo> todos() {
        List<Modulo> l = new ArrayList<>();
        l.add(new ModCascaron());
        l.add(new ModFachada());
        l.add(new ModPlaza());
        l.add(new ModGabinetes());
        l.add(new ModProps());
        l.add(new ModEspera());
        l.addAll(Estatuas.modulos());
        l.add(new ModDecoracion());
        return l;
    }

    public static Modulo buscar(String clave) {
        for (Modulo m : todos()) if (m.clave().equalsIgnoreCase(clave)) return m;
        return null;
    }

    public static Lienzo construirTodo() {
        Lienzo l = new Lienzo();
        for (Modulo m : todos()) if (!m.opcional()) m.construir(l);
        return l;
    }
}
