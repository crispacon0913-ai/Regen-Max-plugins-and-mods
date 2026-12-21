package com.lostworld.futbol.temprano;

/** Valores de la fisica y del regate (los mismos que traia futbol.yml en las primeras versiones). */
final class Ajustes {
    // balon
    double radius = 0.35;
    String texture = "";
    double headAdjustY = 0.25;
    double spinScale = 0.45, spinMaxDeg = 15;

    // fisica
    double gravity = 0.04;
    double airDrag = 0.98;
    double groundFriction = 0.94;
    double bounceGround = 0.55;
    double bounceWall = 0.65;

    // regate: el balon va un poco por delante del pie, hacia donde corres
    double dribbleDist = 0.85;
    double controlRange = 1.25;
    double controlSpeed = 0.55;
    double dribbleSpring = 0.32;
}
