package com.lostworld.ww2.ai;

/**
 * Lo que decide el piloto automatico en cada tick, en lugar de la camara y las teclas de un jugador.
 * El avion o helicoptero lo lee en su tick como si fueran los controles de un piloto.
 */
public final class Control {
    /** Hacia donde quiere mirar (grados, como la camara de Minecraft: pitch positivo = nariz abajo). */
    public float yaw, pitch;
    /** Avion: acelerar (W) o frenar (S). */
    public boolean fast, slow;
    /** Helicoptero: adelante/atras, de costado (izquierda positiva) y subir/bajar, de -1 a 1. */
    public double fwd, side, up;
}
