package com.lostworld.practice;

import com.lostworld.practice.arena.Arena;
import com.lostworld.practice.match.Match;
import com.lostworld.practice.match.MatchType;
import com.lostworld.practice.queue.QueueType;
import com.lostworld.practice.util.LocRef;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Partida simulada de SkyWars en un servidor de prueba en memoria (MockBukkit). */
public class SkyWarsSimTest {

    ServerMock server;
    PracticePlugin plugin;
    World spawn;
    World arenas;
    World vacio;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        spawn = server.addSimpleWorld("spawn");
        arenas = server.addSimpleWorld("arenas");
        vacio = server.addSimpleWorld("vacio");
        plugin = MockBukkit.load(PracticePlugin.class);
        plugin.arenas().setLobby(LocRef.of(new Location(spawn, 0, 70, 0)));
        plugin.getConfig().set("skywars.start-delay-seconds", 2);
        plugin.getConfig().set("skywars.cage-seconds", 3);
        plugin.getConfig().set("skywars.refill-seconds", List.of(5));
        plugin.getConfig().set("match.match-end-delay-ticks", 20);
        plugin.getConfig().set("skywars.border.enabled", false); // los tests viejos no usan borde
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    /** Mapa: centro en (ox, 100, 0), N islas en circulo de radio 20, 2 cofres por isla y 2 en el centro. */
    Arena buildMap(String name, int ox, int islands) {
        return buildMap(arenas, name, ox, islands);
    }

    Arena buildMap(World w, String name, int ox, int islands) {
        World arenas = w;
        Arena a = plugin.arenas().create(name);
        a.setSkyWars(true);
        platform(arenas, ox, 99, 0);
        a.setPoint("center", LocRef.of(new Location(arenas, ox + 0.5, 100, 0.5)));
        a.setPoint("region1", LocRef.of(new Location(arenas, ox - 40, 60, -40)));
        a.setPoint("region2", LocRef.of(new Location(arenas, ox + 40, 140, 40)));
        chest(arenas, a, ox + 2, 100, 0);
        chest(arenas, a, ox - 2, 100, 0);
        for (int i = 0; i < islands; i++) {
            double ang = Math.PI * 2 * i / islands;
            int x = ox + (int) Math.round(Math.cos(ang) * 20);
            int z = (int) Math.round(Math.sin(ang) * 20);
            platform(arenas, x, 99, z);
            a.islands().add(new LocRef(arenas.getName(), x + 0.5, 100, z + 0.5, 0f, 0f));
            chest(arenas, a, x + 2, 100, z);
        }
        plugin.arenas().save();
        return a;
    }

    void platform(World arenas, int x, int y, int z) {
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) arenas.getBlockAt(x + dx, y, z + dz).setType(Material.STONE);
    }

    void chest(World arenas, Arena a, int x, int y, int z) {
        arenas.getBlockAt(x, y, z).setType(Material.CHEST);
        a.chests().add(new LocRef(arenas.getName(), x, y, z, 0f, 0f));
    }

    PlayerMock lobbyPlayer(String n) {
        PlayerMock p = new PlayerMock(server, n) {
            final org.bukkit.entity.Player.Spigot spigot = new org.bukkit.entity.Player.Spigot() {
                @Override public void respawn() { if (isDead()) PlayerMockRespawn.respawn(this$0()); }
            };
            PlayerMock this$0() { return this; }
            @Override public org.bukkit.entity.Player.Spigot spigot() { return spigot; }
        };
        server.addPlayer(p);
        p.teleport(new Location(spawn, 0, 70, 0));
        server.getScheduler().performTicks(5);
        return p;
    }

    int items(Block b) {
        Chest c = (Chest) b.getState();
        int n = 0;
        for (ItemStack it : c.getBlockInventory().getContents()) if (it != null && !it.getType().isAir()) n++;
        return n;
    }

    static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { throw new RuntimeException(e); }
    }

    @Test
    void fullGame() {
        Arena map1 = buildMap("islas1", 0, 4);
        Arena map2 = buildMap("islas2", 300, 4);
        Arena map3 = buildMap("islas3", 600, 4);
        assertEquals(3, plugin.skywars().readyMaps().size(), "3 mapas listos");
        assertTrue(plugin.skywars().problems(map1).isEmpty(), plugin.skywars().problems(map1).toString());
        // un mapa de SkyWars no se usa para FFA ni duelos
        assertNull(plugin.arenas().findFree(MatchType.QUEUE_FFA, null));
        assertNull(plugin.arenas().findFree(MatchType.UNRANKED_1V1, null));

        PlayerMock a = lobbyPlayer("Ana");
        PlayerMock b = lobbyPlayer("Beto");
        PlayerMock c = lobbyPlayer("Caro");
        plugin.skywars().join(a);
        plugin.skywars().join(b);
        plugin.skywars().join(c);
        assertTrue(plugin.queues().isQueued(a.getUniqueId()), "Ana en cola");

        server.getScheduler().performTicks(40);
        assertNull(plugin.matches().get(a.getUniqueId()), "todavia esperando los 2 s");
        sleep(2200); // la espera de la cola se mide en tiempo real
        server.getScheduler().performTicks(40);
        Match m = plugin.matches().get(a.getUniqueId());
        assertNotNull(m, "la partida empezo");
        assertTrue(m.isSkyWars());
        assertEquals(3, m.participants().size());
        Arena used1 = m.arena();
        assertEquals(Match.State.COUNTDOWN, m.state());

        // cada uno en una isla distinta, con jaula
        Set<String> spots = new HashSet<>();
        for (PlayerMock p : List.of(a, b, c)) {
            Location l = p.getLocation();
            assertEquals("arenas", l.getWorld().getName());
            spots.add(l.getBlockX() + "," + l.getBlockZ());
            assertEquals(Material.GLASS, l.getBlock().getRelative(1, 0, 0).getType(), "jaula alrededor de " + p.getName());
            assertEquals(Material.GLASS, l.getBlock().getRelative(0, 2, 0).getType(), "techo de jaula");
        }
        assertEquals(3, spots.size(), "islas distintas");
        // cofres llenos
        int filled = 0;
        for (LocRef r : used1.chests()) if (items(r.toLocation().getBlock()) > 0) filled++;
        assertEquals(used1.chests().size(), filled, "todos los cofres con botin");

        // se abren las jaulas
        server.getScheduler().performTicks(20 * 5);
        assertEquals(Match.State.ACTIVE, m.state());
        Location la = a.getLocation();
        assertNotEquals(Material.GLASS, la.getBlock().getRelative(1, 0, 0).getType(), "jaula abierta");

        // Ana rompe la plataforma y pone un bloque: se tiene que regenerar
        Block broken = arenas.getBlockAt(la.getBlockX() + 2, 99, la.getBlockZ() + 2);
        assertEquals(Material.STONE, broken.getType());
        a.setGameMode(GameMode.SURVIVAL);
        assertFalse(a.simulateBlockBreak(broken).isCancelled(), "en SkyWars se puede romper");
        assertTrue(broken.getType().isAir());
        Location placeAt = new Location(arenas, la.getBlockX() + 3, 100, la.getBlockZ() + 3);
        a.getInventory().setItemInMainHand(new ItemStack(Material.OAK_PLANKS, 5));
        a.simulateBlockPlace(Material.OAK_PLANKS, placeAt);
        assertEquals(Material.OAK_PLANKS, placeAt.getBlock().getType());

        // refill a los 5 s: se vacian y se rellenan
        server.getScheduler().performTicks(20 * 6);

        // Beto cae al vacio despues de un golpe de Ana -> kill para Ana
        plugin.skywars().stats(); // existe
        m.skywarsRuntime().onHit(a, b);
        b.teleport(new Location(arenas, b.getLocation().getX(), 40, b.getLocation().getZ()));
        server.getScheduler().performTicks(10);
        assertFalse(m.isCombatant(b.getUniqueId()), "Beto murio en el vacio");
        assertEquals(1, m.skywarsRuntime().killsOf(a.getUniqueId()), "kill de Ana por el vacio");

        // Caro muere a manos de Ana: Ana gana
        m.skywarsRuntime().onHit(a, c); // en el server real lo dispara el golpe (EntityDamageByEntityEvent)
        c.damage(1000, a);
        server.getScheduler().performTicks(5);
        assertEquals(Match.State.ENDING, m.state(), "ultimo vivo gana");
        server.getScheduler().performTicks(60);
        assertNull(plugin.matches().get(a.getUniqueId()), "todos fuera de la partida");
        assertEquals("spawn", a.getLocation().getWorld().getName(), "Ana volvio al lobby");
        server.getScheduler().performTicks(20);

        // regeneracion
        assertEquals(Material.STONE, broken.getType(), "bloque roto regenerado");
        assertTrue(placeAt.getBlock().getType().isAir(), "bloque puesto quitado");
        assertFalse(used1.busy(), "mapa libre otra vez");
        File journal = new File(plugin.getDataFolder(), "skywars-recovery");
        File[] left = journal.listFiles((d, n) -> n.endsWith(".txt"));
        assertTrue(left == null || left.length == 0, "diario borrado tras regenerar");

        // estadisticas
        assertEquals(1, plugin.skywars().stats().peek(a.getUniqueId()).wins);
        assertEquals(2, plugin.skywars().stats().peek(a.getUniqueId()).kills);
        assertEquals(1, plugin.skywars().stats().peek(b.getUniqueId()).deaths);
        assertEquals(1, plugin.skywars().stats().peek(c.getUniqueId()).games);

        // segunda partida: rota a otro mapa
        for (PlayerMock p : List.of(a, b)) {
            server.getScheduler().performTicks(5);
            plugin.skywars().join(p);
        }
        server.getScheduler().performTicks(20);
        sleep(2200);
        server.getScheduler().performTicks(40);
        Match m2 = plugin.matches().get(a.getUniqueId());
        assertNotNull(m2, "segunda partida");
        assertNotEquals(used1.name(), m2.arena().name(), "rotacion de mapa");
        // abandono: Beto se desconecta -> gana Ana
        b.disconnect();
        server.getScheduler().performTicks(20 * 3);
        assertNull(plugin.matches().get(a.getUniqueId()));
        assertEquals(2, plugin.skywars().stats().peek(a.getUniqueId()).wins);
    }

    @Test
    void crashRecovery() {
        Arena map = buildMap("islas1", 0, 4);
        PlayerMock a = lobbyPlayer("Ana");
        PlayerMock b = lobbyPlayer("Beto");
        plugin.skywars().join(a);
        plugin.skywars().join(b);
        assertTrue(plugin.queues().forceStart(QueueType.SKYWARS));
        server.getScheduler().performTicks(40);
        Match m = plugin.matches().get(a.getUniqueId());
        assertNotNull(m);
        server.getScheduler().performTicks(20 * 4);
        Block broken = arenas.getBlockAt(0, 99, 0);
        a.simulateBlockBreak(broken);
        assertTrue(broken.getType().isAir());
        server.getScheduler().performTicks(20 * 11); // diario guardado (cada 10 s)
        File f = new File(plugin.getDataFolder(), "skywars-recovery/islas1.txt");
        assertTrue(f.exists(), "diario en disco");
        // "caida": se pierde la partida en memoria sin restaurar; el mapa queda roto
        // (simulamos con un diario y un arranque nuevo del gestor)
        broken.setType(Material.AIR);
        new com.lostworld.practice.skywars.RecoveryJournal(plugin).recoverPending();
        server.getScheduler().performTicks(60);
        assertEquals(Material.STONE, broken.getType(), "recuperado tras la caida");
    }

    @Test
    void otherModesUntouched() {
        // una arena normal sigue sirviendo para FFA y no para SkyWars
        Arena normal = plugin.arenas().create("normal");
        normal.setPoint("duel1", LocRef.of(new Location(arenas, 1000, 100, 0)));
        normal.setPoint("duel2", LocRef.of(new Location(arenas, 1010, 100, 0)));
        normal.setPoint("region1", LocRef.of(new Location(arenas, 990, 90, -20)));
        normal.setPoint("region2", LocRef.of(new Location(arenas, 1020, 130, 20)));
        assertNotNull(plugin.arenas().findFree(MatchType.UNRANKED_1V1, null));
        assertNull(plugin.arenas().findFree(MatchType.SKYWARS, null));
        // el kit de SkyWars no aparece entre los kits normales
        assertNull(plugin.kits().get("skywars"));
    }

    @Test
    void capacityRefillAndTimeLimit() {
        plugin.getConfig().set("skywars.time-limit-seconds", 9);
        plugin.getConfig().set("skywars.time-limit-winner", "none");
        buildMap("islas1", 0, 4);
        List<PlayerMock> ps = new ArrayList<>();
        for (String n : List.of("P1", "P2", "P3", "P4", "P5")) ps.add(lobbyPlayer(n));
        for (PlayerMock p : ps) plugin.skywars().join(p);
        server.getScheduler().performTicks(40); // mapa lleno (4 islas): arranca sin esperar
        int playing = 0;
        for (PlayerMock p : ps) if (plugin.matches().get(p.getUniqueId()) != null) playing++;
        assertEquals(4, playing, "nunca entran mas jugadores que islas");
        PlayerMock left = ps.stream().filter(p -> plugin.matches().get(p.getUniqueId()) == null).findFirst().orElseThrow();
        assertTrue(plugin.queues().isQueued(left.getUniqueId()), "el quinto sigue en cola");
        // un segundo mapa no existe: el quinto espera aunque haya otro en cola
        Match m = plugin.matches().get(ps.get(0).getUniqueId());
        server.getScheduler().performTicks(20 * 4); // se abren jaulas
        // vaciar un cofre y esperar el refill de los 5 s
        Block chestBlock = m.arena().chests().get(0).toLocation().getBlock();
        ((Chest) chestBlock.getState()).getBlockInventory().clear();
        assertEquals(0, items(chestBlock));
        sleep(5300); // el reloj de la partida es tiempo real
        server.getScheduler().performTicks(20);
        assertTrue(items(chestBlock) > 0, "refill relleno el cofre");
        // limite de tiempo (9 s): termina sin ganador y todos vuelven
        assertNotNull(plugin.matches().get(ps.get(0).getUniqueId()), "sigue antes del limite");
        sleep(4200);
        server.getScheduler().performTicks(25);
        assertEquals(Match.State.ENDING, m.state(), "se acabo el tiempo");
        server.getScheduler().performTicks(40);
        assertNull(plugin.matches().get(ps.get(0).getUniqueId()), "termino por tiempo");
        server.getScheduler().performTicks(60);
        for (PlayerMock p : ps) if (p != left) assertEquals("spawn", p.getLocation().getWorld().getName());
        for (PlayerMock p : ps) assertNotEquals(1, plugin.skywars().stats().peek(p.getUniqueId()) == null ? 0 : plugin.skywars().stats().peek(p.getUniqueId()).wins, "sin ganador");
        assertFalse(m.arena().busy(), "mapa regenerado y libre");
    }

    @Test
    void vacioWorldBorderSavedChestsAndTimeWinner() {
        plugin.getConfig().set("skywars.border.enabled", true);
        plugin.getConfig().set("skywars.border.start-after-seconds", 1);
        plugin.getConfig().set("skywars.border.shrink-seconds", 10);
        plugin.getConfig().set("skywars.border.final-size", 10);
        plugin.getConfig().set("skywars.border.damage-per-second", 4.0);
        plugin.getConfig().set("skywars.time-limit-seconds", 14);
        plugin.getConfig().set("skywars.refill-seconds", List.of());
        assertTrue(plugin.isArenaWorld(vacio), "vacio esta en worlds.skywars por defecto");
        Arena map = buildMap(vacio, "oasis", 0, 8);
        assertEquals(1, plugin.skywars().readyMaps().size());

        // cofre guardado a mano: se repone exacto en cada partida
        Block saved = map.chests().get(0).toLocation().getBlock();
        ((Chest) saved.getState()).getBlockInventory().setItem(4, new ItemStack(Material.DIAMOND_BLOCK, 5));
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        admin.teleport(new Location(vacio, 0, 101, 0));
        admin.setGameMode(GameMode.CREATIVE);
        assertTrue(admin.performCommand("practice skywars savechests oasis"));
        assertEquals(1, plugin.skywars().chests().count("oasis"), "un cofre con items guardado");
        ((Chest) saved.getState()).getBlockInventory().clear();

        PlayerMock a = lobbyPlayer("Ana");
        PlayerMock b = lobbyPlayer("Beto");
        PlayerMock c = lobbyPlayer("Caro");
        for (PlayerMock p : List.of(a, b, c)) plugin.skywars().join(p);
        assertTrue(plugin.queues().forceStart(QueueType.SKYWARS));
        server.getScheduler().performTicks(40);
        Match m = plugin.matches().get(a.getUniqueId());
        assertNotNull(m, "partida en el mundo vacio");
        assertEquals("vacio", a.getLocation().getWorld().getName());
        ItemStack it = ((Chest) saved.getState()).getBlockInventory().getItem(4);
        assertNotNull(it);
        assertEquals(Material.DIAMOND_BLOCK, it.getType(), "cofre guardado repuesto");
        assertEquals(5, it.getAmount());
        int otherFilled = 0;
        for (LocRef r : map.chests()) if (!r.toLocation().getBlock().equals(saved) && items(r.toLocation().getBlock()) > 0) otherFilled++;
        assertEquals(map.chests().size() - 1, otherFilled, "los demas cofres con botin al azar");

        server.getScheduler().performTicks(20 * 4); // se abren las jaulas
        assertEquals(Match.State.ACTIVE, m.state());
        // no lo mandan al lobby por estar en el mundo vacio
        server.getScheduler().performTicks(20);
        assertNotNull(plugin.matches().get(a.getUniqueId()));

        // Caro se queda lejos del centro: el borde (80 -> 10 en 10 s) la alcanza
        platform(vacio, 32, 99, 32);
        c.teleport(new Location(vacio, 32.5, 100, 32.5));
        a.teleport(new Location(vacio, 0.5, 100, 0.5)); // Ana y Beto al centro (las islas tambien quedan fuera del borde)
        b.teleport(new Location(vacio, 1.5, 100, 1.5));
        m.skywarsRuntime().onHit(a, c);
        double before = c.getHealth();
        sleep(7000);
        server.getScheduler().performTicks(20);
        assertTrue(c.getHealth() < before || !m.isCombatant(c.getUniqueId()), "el borde hace dano fuera");
        for (int i = 0; i < 10 && m.isCombatant(c.getUniqueId()); i++) server.getScheduler().performTicks(20);
        assertFalse(m.isCombatant(c.getUniqueId()), "el borde la elimino");
        assertEquals(1, m.skywarsRuntime().killsOf(a.getUniqueId()), "kill para el ultimo que la golpeo");
        assertTrue(m.isCombatant(a.getUniqueId()) && m.isCombatant(b.getUniqueId()), "los del centro siguen vivos");

        // se acaba el tiempo (14 s): gana el vivo con mas kills (Ana)
        sleep(7500);
        server.getScheduler().performTicks(25);
        assertEquals(Match.State.ENDING, m.state());
        server.getScheduler().performTicks(60);
        assertEquals(1, plugin.skywars().stats().peek(a.getUniqueId()).wins, "Ana gana por kills");
        assertTrue(plugin.skywars().stats().peek(b.getUniqueId()) == null || plugin.skywars().stats().peek(b.getUniqueId()).wins == 0);
        assertEquals("spawn", a.getLocation().getWorld().getName(), "vuelve al lobby");

        // rotacion guardada en disco
        File rot = new File(plugin.getDataFolder(), "skywars-rotation.yml");
        server.getScheduler().performTicks(5);
        sleep(300);
        assertTrue(rot.exists(), "rotacion guardada");
        assertTrue(org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(rot).getLong("last-used.oasis") > 0);
    }

    @Test
    void rotationAvoidsRepeatsAcrossFiveMaps() {
        for (int i = 0; i < 5; i++) buildMap(vacio, "mapa" + i, i * 200, 8);
        Set<String> used = new HashSet<>();
        for (int round = 0; round < 5; round++) {
            Arena a = plugin.arenas().findFree(MatchType.SKYWARS, null);
            assertNotNull(a);
            assertTrue(used.add(a.name()), "no se repite antes de jugar los 5: " + a.name());
            a.setBusy(true);
            a.setBusy(false);
            sleep(5);
        }
        assertEquals(5, used.size());
    }
}
