package com.lostworld.carros;

import org.bukkit.configuration.ConfigurationSection;

/** Numeros de la fisica del carro (seccion "fisica" de config.yml). Velocidades en bloques por tick. */
public final class Ajustes {
    public double velocidadMax = 1.1;
    public double aceleracion = 0.04;
    public double freno = 0.07;
    public double reversaMax = 0.35;
    public double friccion = 0.985;
    public double giroMax = 5.5;
    public double giroVelocidadPlena = 0.3;
    public double giroAltaVelocidad = 0.6;
    public double agarre = 0.5;
    public double agarreDerrape = 0.07;
    public double controlAire = 0.35;
    public double gravedad = 0.08;
    public double salto = 0.6;
    public double escalon = 1.0;
    public double turboAceleracion = 0.08;
    public double turboVelocidadMax = 1.7;
    public double turboGasto = 0.012;
    public double turboRecarga = 0.003;
    public double rebotePared = 0.3;
    public boolean espacioDerrape = false;
    public int suavizado = 2;
    public double empujar = 0.9;
    public double volteretaImpulso = 0.5;
    public boolean paredActivado = true;
    public double paredSubirMin = 0.55;
    public double paredGravedad = 0.45;
    public double paredDespegarMin = 0.22;
    public double paredSalto = 0.55;
    // salto del modo carreras (el de los otros modos no cambia)
    public double carreraSalto = 0.68;          // empuje vertical al saltar (0.6 = salto viejo, 2 bloques)
    public double carreraSaltoVelocidad = 0.10; // extra por ir rapido
    public double carreraMantener = 0.6;        // con el boton apretado la gravedad pesa menos (0.5 = la mitad)
    public int carreraMantenerTicks = 8;        // cuantos ticks sube mas alto si sigues apretando
    public double carreraSaltoPlaca = 0.85;     // empuje de las placas de salto de la pista
    public double carreraVelocidadPlaca = 0.85; // velocidad minima hacia adelante al despegar de una placa
    public int carreraCoyote = 5;               // ticks despues de dejar el piso en que aun se puede saltar
    public int carreraBuffer = 5;               // ticks antes de tocar el piso en que el salto apretado queda guardado
    public boolean invertirGiro = false;
    public boolean invertirMarcha = false;

    public static Ajustes leer(ConfigurationSection s) {
        Ajustes a = new Ajustes();
        if (s == null) return a;
        a.velocidadMax = s.getDouble("velocidad-max", a.velocidadMax);
        a.aceleracion = s.getDouble("aceleracion", a.aceleracion);
        a.freno = s.getDouble("freno", a.freno);
        a.reversaMax = s.getDouble("reversa-max", a.reversaMax);
        a.friccion = s.getDouble("friccion", a.friccion);
        a.giroMax = s.getDouble("giro-max", a.giroMax);
        a.giroVelocidadPlena = Math.max(0.01, s.getDouble("giro-velocidad-plena", a.giroVelocidadPlena));
        a.giroAltaVelocidad = s.getDouble("giro-alta-velocidad", a.giroAltaVelocidad);
        a.agarre = s.getDouble("agarre", a.agarre);
        a.agarreDerrape = s.getDouble("agarre-derrape", a.agarreDerrape);
        a.controlAire = s.getDouble("control-aire", a.controlAire);
        a.gravedad = s.getDouble("gravedad", a.gravedad);
        a.salto = s.getDouble("salto", a.salto);
        a.escalon = s.getDouble("escalon", a.escalon);
        a.turboAceleracion = s.getDouble("turbo.aceleracion", a.turboAceleracion);
        a.turboVelocidadMax = s.getDouble("turbo.velocidad-max", a.turboVelocidadMax);
        a.turboGasto = s.getDouble("turbo.gasto", a.turboGasto);
        a.turboRecarga = s.getDouble("turbo.recarga", a.turboRecarga);
        a.rebotePared = s.getDouble("rebote-pared", a.rebotePared);
        a.espacioDerrape = "derrape".equalsIgnoreCase(s.getString("espacio", "salto"));
        a.suavizado = Math.max(1, Math.min(5, s.getInt("suavizado", a.suavizado)));
        a.empujar = s.getDouble("empujar", a.empujar);
        a.volteretaImpulso = s.getDouble("voltereta-impulso", a.volteretaImpulso);
        a.paredActivado = s.getBoolean("pared.activado", a.paredActivado);
        a.paredSubirMin = s.getDouble("pared.subir-min", a.paredSubirMin);
        a.paredGravedad = s.getDouble("pared.gravedad", a.paredGravedad);
        a.paredDespegarMin = s.getDouble("pared.despegar-min", a.paredDespegarMin);
        a.paredSalto = s.getDouble("pared.salto", a.paredSalto);
        a.carreraSalto = s.getDouble("carrera.salto", a.carreraSalto);
        a.carreraSaltoVelocidad = s.getDouble("carrera.salto-velocidad", a.carreraSaltoVelocidad);
        a.carreraMantener = s.getDouble("carrera.mantener", a.carreraMantener);
        a.carreraMantenerTicks = s.getInt("carrera.mantener-ticks", a.carreraMantenerTicks);
        a.carreraSaltoPlaca = s.getDouble("carrera.salto-placa", a.carreraSaltoPlaca);
        a.carreraVelocidadPlaca = s.getDouble("carrera.velocidad-placa", a.carreraVelocidadPlaca);
        a.carreraCoyote = s.getInt("carrera.coyote", a.carreraCoyote);
        a.carreraBuffer = s.getInt("carrera.buffer", a.carreraBuffer);

        return a;
    }
}
