package com.lostworld.skywars;

import com.lostworld.salas.api.ContextoSala;
import com.lostworld.salas.api.GeneradorMapa;
import com.lostworld.salas.api.Modo;
import com.lostworld.salas.api.Partida;

import java.util.Map;

/** Clase "skywars". Los datos (jugadores, mapas, salas simultaneas) viven en modos/skywars.yml de LostWorldSalas. */
public final class ModoSkywars implements Modo {

    private final LostWorldSkywars plugin;

    public ModoSkywars(LostWorldSkywars plugin) { this.plugin = plugin; }

    @Override
    public String clase() { return "skywars"; }

    @Override
    public Partida crear(ContextoSala ctx) { return new PartidaSky(plugin, ctx); }

    @Override
    public Map<String, GeneradorMapa> generadores() { return Map.of("skywars", new GeneradorSky()); }
}
