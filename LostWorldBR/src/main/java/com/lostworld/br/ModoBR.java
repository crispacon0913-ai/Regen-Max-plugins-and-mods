package com.lostworld.br;

import com.lostworld.salas.api.ContextoSala;
import com.lostworld.salas.api.Modo;
import com.lostworld.salas.api.Partida;

/** Clase "br": Battle Royale. Los datos (jugadores, ajustes del host) viven en modos/br.yml de LostWorldSalas. */
public final class ModoBR implements Modo {

    private final LostWorldBR plugin;

    public ModoBR(LostWorldBR plugin) { this.plugin = plugin; }

    @Override
    public String clase() { return "br"; }

    @Override
    public Partida crear(ContextoSala ctx) { return new PartidaBR(plugin, ctx); }
}
