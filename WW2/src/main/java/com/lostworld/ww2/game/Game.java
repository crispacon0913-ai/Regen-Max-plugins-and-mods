package com.lostworld.ww2.game;

import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.util.Msg;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Una partida en curso: los jugadores y su equipo, vidas, reapariciones, cuenta regresiva y tiempo.
 * Cada modo (defensa, cruceros) pone su objetivo y como se gana.
 */
public abstract class Game {
    protected final WW2Plugin plugin;
    protected final GameManager gm;
    public final GameDef def;
    /** Jugadores de la partida y su equipo ("rojo" o "azul"). */
    public final Map<UUID, String> teamOf = new LinkedHashMap<>();
    final Map<UUID, Integer> livesLeft = new HashMap<>();
    final Map<UUID, Integer> kills = new HashMap<>();
    final Map<UUID, Integer> deaths = new HashMap<>();
    final Set<UUID> eliminated = new HashSet<>();
    final Map<UUID, Long> respawnAt = new HashMap<>();
    public long tick;
    int countdown;
    protected boolean started;
    boolean ended;

    protected Game(WW2Plugin plugin, GameManager gm, GameDef def) {
        this.plugin = plugin;
        this.gm = gm;
        this.def = def;
        this.countdown = Math.max(1, plugin.getConfig().getInt("eventos.cuenta-regresiva-segundos", 10)) * 20;
    }

    // ------------------------------------------------------------------ lo que pone cada modo

    /** Arranca el modo (al terminar la cuenta regresiva). */
    protected abstract void begin();

    /** Un tick de la partida ya empezada. */
    protected abstract void update();

    /** Quita todo lo del modo (enemigos, decorado, barras). */
    protected abstract void cleanup();

    /** Se acabo el tiempo: quien gana (null = empate). */
    protected abstract String timeUp();

    /** Un jugador quedo afuera (eliminado o se fue): revisar si termino. */
    protected abstract void playerOut();

    // ------------------------------------------------------------------ jugadores

    public boolean playing(UUID id) {
        return teamOf.containsKey(id);
    }

    public String team(UUID id) {
        return teamOf.get(id);
    }

    public boolean started() {
        return started;
    }

    /** Jugadores conectados de la partida. */
    public List<Player> players() {
        List<Player> out = new ArrayList<>();
        for (UUID id : teamOf.keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) out.add(p);
        }
        return out;
    }

    /** Vivos y jugando (no eliminados ni esperando para reaparecer). */
    public List<Player> active(String team) {
        List<Player> out = new ArrayList<>();
        for (Player p : players()) {
            UUID id = p.getUniqueId();
            if (eliminated.contains(id) || (team != null && !team.equals(teamOf.get(id)))) continue;
            out.add(p);
        }
        return out;
    }

    /** Siguen en juego (no eliminados) aunque esten esperando para reaparecer. */
    protected int remaining(String team) {
        int n = 0;
        for (Player p : players()) if (!eliminated.contains(p.getUniqueId()) && team.equals(teamOf.get(p.getUniqueId()))) n++;
        return n;
    }

    public void addKill(UUID id) {
        if (id != null && playing(id)) kills.merge(id, 1, Integer::sum);
    }

    Location spawnOf(String team) {
        List<Spot> list = def.spawns.get(team);
        if (list == null || list.isEmpty()) return null;
        for (int k = 0; k < 4; k++) {
            Location l = list.get(ThreadLocalRandom.current().nextInt(list.size())).location();
            if (l != null) return l;
        }
        return null;
    }

    /** Deja al jugador listo para pelear: kit, vida y comida llenas, en supervivencia. */
    void equip(Player p) {
        String team = teamOf.get(p.getUniqueId());
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setGameMode(GameMode.SURVIVAL);
        p.getInventory().clear();
        ItemStack[] kit = def.kits.get(team);
        if (kit != null) {
            ItemStack[] copy = new ItemStack[kit.length];
            for (int k = 0; k < kit.length; k++) copy[k] = kit[k] == null ? null : kit[k].clone();
            p.getInventory().setContents(copy);
        }
        var max = p.getAttribute(Attribute.MAX_HEALTH);
        p.setHealth(max == null ? 20 : max.getValue());
        p.setFoodLevel(20);
        p.setSaturation(5);
    }

    void placeAtSpawn(Player p) {
        Location l = spawnOf(teamOf.get(p.getUniqueId()));
        if (l != null) p.teleport(l);
    }

    /** Murio en la partida. */
    void died(Player p) {
        UUID id = p.getUniqueId();
        deaths.merge(id, 1, Integer::sum);
        Player killer = p.getKiller();
        if (killer != null && killer != p && playing(killer.getUniqueId()) && !teamOf.get(id).equals(teamOf.get(killer.getUniqueId())))
            addKill(killer.getUniqueId());
        if (def.lives > 0) {
            int left = livesLeft.merge(id, -1, Integer::sum);
            if (left <= 0) eliminated.add(id);
        }
    }

    /** Ya reaparecio (en el spawn de su equipo): espera, queda afuera, o vuelve a pelear. */
    void respawned(Player p) {
        UUID id = p.getUniqueId();
        if (eliminated.contains(id)) {
            p.setGameMode(GameMode.SPECTATOR);
            gm.send(p, "<red>Te quedaste sin vidas.</red> <gray>Miras la partida como espectador hasta que termine.</gray>");
            playerOut();
            return;
        }
        if (def.lives > 0) gm.send(p, "<gray>Te quedan <white>" + livesLeft.getOrDefault(id, def.lives) + "</white> vidas.</gray>");
        if (def.respawnSeconds > 0 && started) {
            p.setGameMode(GameMode.SPECTATOR);
            respawnAt.put(id, tick + def.respawnSeconds * 20L);
        } else {
            equip(p);
        }
    }

    /** Se fue de la partida: quitarle lo que ve del modo (barras). */
    protected void forget(Player p) {
    }

    /** Se fue (salio o se desconecto): ya no cuenta. */
    void left(UUID id) {
        Player p = Bukkit.getPlayer(id);
        if (p != null) forget(p);
        teamOf.remove(id);
        respawnAt.remove(id);
        if (!ended) playerOut();
    }

    // ------------------------------------------------------------------ tick

    final void tickAll() {
        tick++;
        if (!started) {
            if (countdown % 20 == 0) {
                int s = countdown / 20;
                if (s <= 5 || s % 5 == 0) {
                    for (Player p : players()) {
                        p.showTitle(Title.title(Msg.mm("<yellow><bold>" + s), Msg.mm("<gray>" + Msg.esc(def.display)),
                                Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ZERO)));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.2f);
                    }
                }
            }
            if (--countdown <= 0) {
                started = true;
                for (Player p : players()) {
                    p.showTitle(Title.title(Msg.mm("<green><bold>¡A PELEAR!"), Msg.mm("<gray>" + Msg.esc(def.goal(teamOf.get(p.getUniqueId())))),
                            Title.Times.times(Duration.ZERO, Duration.ofMillis(1500), Duration.ofMillis(300))));
                    p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1.3f);
                }
                begin();
            }
            return;
        }
        if (!respawnAt.isEmpty()) {
            for (Map.Entry<UUID, Long> e : new ArrayList<>(respawnAt.entrySet())) {
                if (e.getValue() > tick) {
                    Player p = Bukkit.getPlayer(e.getKey());
                    if (p != null && (e.getValue() - tick) % 20 == 0) gm.actionBar(p, "<gray>Reapareces en <white>" + (e.getValue() - tick) / 20 + "</white>...</gray>");
                    continue;
                }
                respawnAt.remove(e.getKey());
                Player p = Bukkit.getPlayer(e.getKey());
                if (p == null || !playing(e.getKey())) continue;
                placeAtSpawn(p);
                equip(p);
            }
        }
        update();
        if (ended) return;
        if (def.timeLimit > 0 && tick >= countdownTicks() + def.timeLimit * 20L) {
            String w = timeUp();
            gm.end(this, w, w == null ? "Se acabo el tiempo: empate." : "Se acabo el tiempo.");
        }
    }

    private long countdownTicks() {
        return Math.max(1, plugin.getConfig().getInt("eventos.cuenta-regresiva-segundos", 10)) * 20L;
    }

    /** Segundos que quedan (o -1 sin limite). */
    protected long secondsLeft() {
        if (def.timeLimit <= 0) return -1;
        return Math.max(0, (countdownTicks() + def.timeLimit * 20L - tick) / 20);
    }

    protected static String clock(long s) {
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }

    // ------------------------------------------------------------------ scoreboard lateral

    /** Lineas propias del modo para el scoreboard (MiniMessage). */
    protected List<String> extraLines(Player p) { return List.of(); }

    /** Todo el scoreboard del jugador: lobby, modo, estado, equipo, vidas, tiempo y lo del modo (primera linea = titulo). */
    final List<String> boardLines(Player p) {
        UUID id = p.getUniqueId();
        String team = teamOf.get(id);
        List<String> l = new ArrayList<>();
        l.add("<gold><bold>WW2 · " + Msg.esc(def.display));
        l.add("");
        l.add("<gray>Lobby: <aqua>Evento WW2");
        l.add("<gray>Modo: <white>" + Msg.esc(def.display));
        l.add("<gray>Estado: " + (ended ? "<light_purple>Terminada" : !started ? "<yellow>Empieza en " + Math.max(0, countdown / 20 + 1) + "s" : eliminated.contains(id) ? "<red>Eliminado" : respawnAt.containsKey(id) ? "<yellow>Reapareciendo" : "<green>En combate"));
        long left = secondsLeft();
        if (started && left >= 0) l.add("<gray>Tiempo: <yellow>" + clock(left));
        l.add("");
        if (team != null) l.add("<gray>Equipo: <" + GameDef.color(team) + ">" + Msg.esc(def.teamName(team)));
        l.add("<gray>Jugadores: <white>" + teamOf.size());
        if (def.lives > 0) l.add("<gray>Vidas: <red>" + livesLeft.getOrDefault(id, def.lives));
        l.add("<gray>Kills: <white>" + kills.getOrDefault(id, 0) + " <dark_gray>| <gray>Muertes: <white>" + deaths.getOrDefault(id, 0));
        if (started) {
            List<String> extra = extraLines(p);
            if (!extra.isEmpty()) {
                l.add("");
                l.addAll(extra);
            }
        }
        return l.size() > 16 ? new ArrayList<>(l.subList(0, 16)) : l;
    }

    // ------------------------------------------------------------------ resumen

    /** Los que mas kills hicieron (para el mensaje final). */
    String topKills(int n) {
        List<Map.Entry<UUID, Integer>> list = new ArrayList<>(kills.entrySet());
        list.sort((a, b) -> b.getValue() - a.getValue());
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < list.size() && k < n; k++) {
            Player p = Bukkit.getPlayer(list.get(k).getKey());
            String name = p != null ? p.getName() : Bukkit.getOfflinePlayer(list.get(k).getKey()).getName();
            if (sb.length() > 0) sb.append("<gray>, </gray>");
            sb.append("<white>").append(Msg.esc(name == null ? "?" : name)).append("</white> <gray>").append(list.get(k).getValue()).append("</gray>");
        }
        return sb.toString();
    }
}
