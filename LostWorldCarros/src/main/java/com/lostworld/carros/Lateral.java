package com.lostworld.carros;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Scoreboard lateral de LostWorldCarros (v0.16.0) para lo que Carros maneja por su cuenta: carreras, partidos de Rocket League,
 * colas y el lobby/parque. Las salas de LostWorldSalas (Carros Futbol...) las dibuja el nucleo de Salas con Partida.marcador.
 * No pisa el tablero de otro plugin. config.yml > scoreboard: false lo apaga.
 */
public final class Lateral {

    private static final int MAX = 15;
    private final LostWorldCarros plugin;
    private final Map<UUID, Scoreboard> tableros = new HashMap<>();
    private final Map<UUID, List<String>> ultimo = new HashMap<>();

    public Lateral(LostWorldCarros plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
    }

    public void apagar() {
        Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        for (var e : tableros.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null && p.getScoreboard() == e.getValue()) p.setScoreboard(main);
        }
        tableros.clear();
        ultimo.clear();
    }

    private void quitar(Player p) {
        Scoreboard sb = tableros.remove(p.getUniqueId());
        ultimo.remove(p.getUniqueId());
        if (sb != null && p.getScoreboard() == sb) p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
    }

    private void tick() {
        try {
            boolean on = plugin.getConfig().getBoolean("scoreboard", true);
            tableros.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
            ultimo.keySet().removeIf(id -> !tableros.containsKey(id));
            for (Player p : Bukkit.getOnlinePlayers()) {
                List<String> l = on ? lineas(p) : null;
                if (l == null) quitar(p); else mostrar(p, l);
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("[Scoreboard] " + t);
        }
    }

    private List<String> lineas(Player p) {
        var carreras = plugin.carreras();
        var rl = plugin.rocket();
        if (carreras != null) {
            var c = carreras.carreraDe(p);
            if (c != null) {
                List<String> l = new ArrayList<>();
                l.add("&6&lCARRERAS");
                l.add("");
                l.addAll(c.lineas(p));
                l.add("");
                l.add("&e/carrera salir &7para irte");
                return l;
            }
        }
        if (rl != null) {
            var m = rl.partidoDe(p);
            if (m != null) {
                List<String> l = new ArrayList<>();
                l.add("&6&lROCKET LEAGUE");
                l.add("");
                l.addAll(m.lineas(p));
                return l;
            }
            boolean cola = rl.estaEnCola(p);
            boolean parque = rl.parque() != null && rl.parque().tiene(p);
            if (cola || parque) {
                List<String> l = new ArrayList<>();
                l.add("&6&lROCKET LEAGUE");
                l.add("");
                l.add("&fLobby: &aRocket League");
                l.add("&fModo: &eRocket League");
                if (cola) {
                    for (String modo : com.lostworld.carros.rl.RocketLeague.MODOS) {
                        // la cola donde esta: la unica con gente que incluye al jugador no se expone, mostramos todas las que tienen gente
                        int n = rl.enCola(modo);
                        if (n > 0) l.add("&fCola " + modo + ": &a" + n + "&7/" + com.lostworld.carros.rl.RocketLeague.tamano(modo) * 2);
                    }
                    l.add("&fEstado: &eBuscando partido");
                } else {
                    l.add("&fEstado: &aEntrenando en el parque");
                }
                l.add("&fPartidos activos: &a" + rl.partidosActivos());
                return l;
            }
        }
        if (carreras != null) {
            String[] cola = carreras.colaDe(p);
            if (cola != null) {
                List<String> l = new ArrayList<>();
                l.add("&6&lCARRERAS");
                l.add("");
                l.add("&fLobby: &aCarreras");
                l.add("&fModo: &eCarrera &7(" + cola[0] + ")");
                l.add("&fEstado: " + (cola[2].isEmpty() ? "&eEsperando pilotos" : "&aArranca en &f" + cola[2] + "s"));
                l.add("&fPilotos: &a" + cola[1] + "&7/&f" + cola[4] + " &7(min " + cola[3] + ")");
                l.add("");
                l.add("&e/carrera salir &7para irte");
                return l;
            }
        }
        var lobby = plugin.lobby();
        if (lobby != null && lobby.enLobby(p)) {
            List<String> l = new ArrayList<>();
            l.add("&6&lLOST WORLD CARROS");
            l.add("");
            l.add("&fLobby: &aCarros");
            l.add("&fModo: &eElige en los puestos");
            l.add("&fEstado: &aEn el lobby");
            int enCarrera = 0;
            for (Player o : Bukkit.getOnlinePlayers()) if (carreras != null && carreras.carreraDe(o) != null) enCarrera++;
            l.add("&fEn carrera: &a" + enCarrera);
            if (rl != null) l.add("&fRocket League: &a" + rl.partidosActivos() + " &7partidos");
            l.add("&fOnline: &a" + Bukkit.getOnlinePlayers().size());
            return l;
        }
        return null;
    }

    private static Component comp(String s) {
        return LegacyComponentSerializer.legacySection().deserialize(ChatColor.translateAlternateColorCodes('&', s));
    }

    private void mostrar(Player p, List<String> lines) {
        if (lines.size() > MAX + 1) lines = new ArrayList<>(lines.subList(0, MAX + 1));
        UUID u = p.getUniqueId();
        Scoreboard sb = tableros.get(u);
        Scoreboard cur = p.getScoreboard();
        Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        if (sb != null && cur != sb) {
            if (cur != main) return;
            p.setScoreboard(sb);
            ultimo.remove(u);
        }
        if (sb == null) {
            if (cur != main) return;
            sb = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective o = sb.registerNewObjective("lwcarros", Criteria.DUMMY, Component.empty());
            o.setDisplaySlot(DisplaySlot.SIDEBAR);
            try {
                o.numberFormat(NumberFormat.blank());
            } catch (Throwable ignored) { }
            tableros.put(u, sb);
            ultimo.remove(u);
            p.setScoreboard(sb);
        }
        if (lines.equals(ultimo.get(u))) return;
        ultimo.put(u, lines);
        Objective o = sb.getObjective("lwcarros");
        if (o == null) return;
        o.displayName(comp(lines.get(0)));
        int n = lines.size() - 1;
        for (int i = 0; i < MAX; i++) {
            String entry = "§" + Integer.toHexString(i) + "§r";
            if (i < n) {
                Score sc = o.getScore(entry);
                sc.setScore(n - i);
                String t = lines.get(i + 1);
                sc.customName(comp(t.isBlank() ? " " : t));
            } else {
                sb.resetScores(entry);
            }
        }
    }
}
