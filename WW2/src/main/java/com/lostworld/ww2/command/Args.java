package com.lostworld.ww2.command;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Utiles para leer argumentos de comandos. */
final class Args {
    private Args() {}

    static Player player(CommandSender s) {
        if (s instanceof Player p) return p;
        throw new IllegalArgumentException("Este comando se usa dentro del juego.");
    }

    static double num(String raw) {
        try {
            return Double.parseDouble(raw.replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + raw + "' no es un numero.");
        }
    }

    static int index(String raw) {
        try {
            return Integer.parseInt(raw) - 1;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + raw + "' no es un numero.");
        }
    }

    static void need(String[] a, int n, String usage) {
        if (a.length < n) throw new IllegalArgumentException("Uso: " + usage);
    }
}
