package com.lostworld.arcadelobby;

public interface Modulo {
    String clave();
    String nombre();
    /** Dibuja el modulo en el lienzo (coordenadas relativas al origen). */
    void construir(Lienzo l);
    /** Los modulos opcionales no se incluyen en "todo". */
    default boolean opcional() { return false; }
}
