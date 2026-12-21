package com.lostworld.practice.arena;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.LocRef;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.GameRule;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.generator.ChunkGenerator;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * v2.3.0: los mundos del PvP (worlds.lobby = spawn, worlds.arenas = arenas) se cargan solos al arrancar.
 * Si no existen se crean vacios: el lobby con una plaza de rios de cristal y el de arenas con arenas de
 * rios de cristal para Axe, UHC y Netherite OP (NethPot), ya registradas con sus puntos y su grupo.
 *
 * Un mundo que ya existe NO se toca (solo se carga). Para construir a mano: /practice mundos arenas | lobby confirmar.
 */
public final class MundosPractica {

    /** Modo (grupo de arenas = nombre del kit), lado del piso y estilo. */
    private record ModoArena(String kit, int lado, String estilo, int fila, int prof, int alto, int max, String... extra) { }

    private static final List<ModoArena> MODOS = List.of(
            new ModoArena("axe", 44, "axe", 0, 0, 10, 8),
            new ModoArena("uhc", 60, "uhc", 1, 0, 10, 8, "sword"),
            new ModoArena("netheriteop", 50, "nethpot", 2, 0, 10, 8),
            // v2.7.0: Crystal grande y con piso muy hondo (los cristales hacen huecos hacia abajo); v2.8.0: 5 arenas de 100 de hondo con 5 temas, Mace/Lanza alta con pilares
            new ModoArena("crystal", 92, "axe", -1, 100, 12, 5),
            new ModoArena("mace", 56, "uhc", -2, 0, 26, 3, "spear", "lanza"));
    // 5 por modo = 15 arenas de duelo, cada una con un dibujo de rios distinto (variante 0-4)

    private static final int BASE_X = 2000, BASE_Z = 2000, PASO = 150, Y = 64;

    private record Estilo(String[] piso, String rio, String luz, String borde, String pared, String columna, String adorno, String sub) { }

    private final PracticePlugin plugin;
    private final Map<String, BlockData> cache = new HashMap<>();
    private boolean construyendo;
    private boolean mundoLimpio;

    public MundosPractica(PracticePlugin plugin) { this.plugin = plugin; }

    // =====================================================================
    //  Arranque
    // =====================================================================

    /** Antes de cargar las arenas: carga (o crea) los mundos spawn y arenas. */
    public void asegurar() {
        boolean crear = plugin.getConfig().getBoolean("mundos.crear-si-faltan", true);
        boolean lobbyNuevo = cargar(plugin.lobbyWorldName(), crear);
        boolean arenasNuevo = cargar(plugin.arenaWorldName(), crear);
        if (lobbyNuevo) Bukkit.getScheduler().runTaskLater(plugin, () -> construirLobby(Bukkit.getConsoleSender()), 40L);
        // las que falten se construyen solas (mundo nuevo, o se subio arenas-por-modo); las que ya estan no se tocan
        if ((arenasNuevo || plugin.getConfig().getBoolean("mundos.construir-faltantes", true)) && Bukkit.getWorld(plugin.arenaWorldName()) != null)
            Bukkit.getScheduler().runTaskLater(plugin, () -> construirArenas(Bukkit.getConsoleSender(), false), 80L);
    }

    /** true si el mundo se acaba de crear (no existia la carpeta). */
    private boolean cargar(String nombre, boolean crear) {
        if (nombre == null || nombre.isBlank() || Bukkit.getWorld(nombre) != null) return false;
        boolean existe = new File(Bukkit.getWorldContainer(), nombre + "/level.dat").isFile();
        if (!existe && !crear) {
            plugin.getLogger().warning("El mundo '" + nombre + "' no existe (mundos.crear-si-faltan: false).");
            return false;
        }
        WorldCreator wc = new WorldCreator(nombre).generator(new Vacio()).generateStructures(false);
        World w;
        try {
            w = wc.createWorld();
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("No pude cargar el mundo '" + nombre + "': " + ex);
            return false;
        }
        if (w == null) return false;
        if (!existe) reglas(w);
        plugin.getLogger().info("Mundo PvP '" + nombre + "' " + (existe ? "cargado." : "creado (vacio)."));
        return !existe;
    }

    @SuppressWarnings("deprecation")
    private static void reglas(World w) {
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.DO_FIRE_TICK, false);
        w.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        w.setGameRule(GameRule.DO_INSOMNIA, false);
        w.setGameRule(GameRule.DO_PATROL_SPAWNING, false);
        w.setGameRule(GameRule.DO_TRADER_SPAWNING, false);
        w.setTime(6000);
        w.setStorm(false);
        w.setThundering(false);
    }

    // =====================================================================
    //  Comando /practice mundos
    // =====================================================================

    public void comando(CommandSender s, String[] args) {
        String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "info";
        switch (sub) {
            case "arenas" -> construirArenas(s, args.length > 2 && args[2].equalsIgnoreCase("rehacer"), false);
            case "ffa" -> construirArenas(s, false, true);
            case "reiniciar" -> {
                if (args.length < 3 || !args[2].equalsIgnoreCase("confirmar")) {
                    Text.info(s, "Esto saca a todos del mundo <white>" + plugin.arenaWorldName() + "</white>, lo guarda como copia vieja, crea uno vacio y construye de nuevo las arenas planas por bioma (con porcentaje).");
                    Text.info(s, "Escribe <white>/practice mundos reiniciar confirmar</white>.");
                    return;
                }
                reiniciarMundo(s);
            }
            case "lobby" -> {
                if (args.length < 3 || !args[2].equalsIgnoreCase("confirmar")) {
                    Text.info(s, "Esto construye la plaza de cristal en 0,64,0 de <white>" + plugin.lobbyWorldName()
                            + "</white> (tapa lo que haya ahi) y pone el spawn del lobby. Escribe <white>/practice mundos lobby confirmar</white>.");
                    return;
                }
                construirLobby(s);
            }
            case "ir" -> {
                if (!(s instanceof Player p)) return;
                if (args.length > 2 && args[2].equalsIgnoreCase("arenas")) {
                    // el 0,0 del mundo de arenas esta vacio: te lleva a la primera arena de cristal
                    for (Arena a : plugin.arenas().all()) {
                        if (!a.name().startsWith("cristal_") || a.centerLocation() == null) continue;
                        p.teleport(a.centerLocation());
                        return;
                    }
                    Text.error(p, "Todavia no hay arenas de cristal. Usa /practice mundos arenas.");
                    return;
                }
                org.bukkit.Location l = plugin.lobby().lobbyLocation();
                if (l == null) { Text.error(p, "El lobby PvP no esta cargado."); return; }
                p.teleport(l);
            }
            default -> {
                Text.info(s, "Lobby <white>" + plugin.lobbyWorldName() + "</white>: " + (Bukkit.getWorld(plugin.lobbyWorldName()) != null ? "<green>cargado" : "<red>no cargado"));
                Text.info(s, "Arenas <white>" + plugin.arenaWorldName() + "</white>: " + (Bukkit.getWorld(plugin.arenaWorldName()) != null ? "<green>cargado" : "<red>no cargado"));
                int n = 0;
                for (Arena a : plugin.arenas().all()) if (a.name().startsWith("cristal_")) n++;
                Text.info(s, "Arenas de cristal registradas: <white>" + n);
                Text.info(s, "<white>/practice mundos arenas [rehacer]</white> - crea las arenas de cristal que falten (15 de duelo + 2 FFA); rehacer = las vuelve a construir");
                Text.info(s, "<white>/practice mundos lobby confirmar</white> - construye la plaza de cristal del lobby");
                Text.info(s, "<white>/practice mundos ffa</white> - vuelve a construir solo las 2 arenas FFA");
                Text.info(s, "<white>/practice mundos reiniciar confirmar</white> - borra el mundo de arenas y lo construye de nuevo (arenas vanilla por bioma)");
                Text.info(s, "<white>/practice mundos ir [lobby|arenas]</white>");
            }
        }
    }

    // =====================================================================
    //  Arenas vanilla por bioma (v2.9.0): planas, tipo coliseo, con barreras invisibles
    // =====================================================================

    /** Bioma: piso, capas, grada (bloque + escalera), muro, torres y decoracion (id, por mil). */
    private record Bioma(String[] piso, String sub, String roca, String grada, String escalera, String pared, String columna,
                         String luz, boolean nether, String... decor) { }

    private static final String[] NOMBRES_OW = {"plains", "desierto", "nevado", "taiga", "badlands"};
    private static final String[] NOMBRES_NETHER = {"nether_wastes", "bosque_carmesi", "bosque_distorsionado", "valle_de_almas", "deltas_de_basalto"};

    private static Bioma bioma(boolean nether, int v) {
        String m = "minecraft:";
        if (!nether) return switch (v % 5) {
            case 0 -> new Bioma(new String[]{m + "grass_block"}, m + "dirt", m + "stone", m + "stone_bricks", m + "stone_brick_stairs",
                    m + "stone_bricks", m + "chiseled_stone_bricks", m + "lantern", false,
                    m + "short_grass", "90", m + "dandelion", "8", m + "poppy", "8", m + "azure_bluet", "4", m + "oxeye_daisy", "4", m + "cornflower", "4");
            case 1 -> new Bioma(new String[]{m + "sand"}, m + "sandstone", m + "stone", m + "sandstone", m + "sandstone_stairs",
                    m + "cut_sandstone", m + "chiseled_sandstone", m + "lantern", false, m + "dead_bush", "6");
            case 2 -> new Bioma(new String[]{m + "grass_block[snowy=true]"}, m + "dirt", m + "stone", m + "spruce_planks", m + "spruce_stairs",
                    m + "spruce_planks", m + "stripped_spruce_log", m + "lantern", false, m + "snow", "1000");
            case 3 -> new Bioma(new String[]{m + "grass_block", m + "grass_block", m + "podzol", m + "coarse_dirt"}, m + "dirt", m + "stone",
                    m + "cobblestone", m + "cobblestone_stairs", m + "mossy_cobblestone", m + "spruce_log[axis=y]", m + "lantern", false,
                    m + "fern", "50", m + "short_grass", "40");
            default -> new Bioma(new String[]{m + "red_sand"}, m + "orange_terracotta", m + "stone", m + "red_sandstone", m + "red_sandstone_stairs",
                    m + "cut_red_sandstone", m + "chiseled_red_sandstone", m + "lantern", false, m + "dead_bush", "8");
        };
        return switch (v % 5) {
            case 0 -> new Bioma(new String[]{m + "netherrack"}, m + "netherrack", m + "netherrack", m + "nether_bricks", m + "nether_brick_stairs",
                    m + "nether_bricks", m + "chiseled_nether_bricks", m + "glowstone", true);
            case 1 -> new Bioma(new String[]{m + "crimson_nylium"}, m + "netherrack", m + "netherrack", m + "crimson_planks", m + "crimson_stairs",
                    m + "crimson_planks", m + "stripped_crimson_stem[axis=y]", m + "shroomlight", true, m + "crimson_roots", "80");
            case 2 -> new Bioma(new String[]{m + "warped_nylium"}, m + "netherrack", m + "netherrack", m + "warped_planks", m + "warped_stairs",
                    m + "warped_planks", m + "stripped_warped_stem[axis=y]", m + "shroomlight", true, m + "warped_roots", "70", m + "nether_sprouts", "40");
            case 3 -> new Bioma(new String[]{m + "soul_sand", m + "soul_soil"}, m + "soul_soil", m + "netherrack", m + "polished_blackstone_bricks",
                    m + "polished_blackstone_brick_stairs", m + "polished_blackstone_bricks", m + "chiseled_polished_blackstone", m + "soul_lantern", true);
            default -> new Bioma(new String[]{m + "basalt[axis=y]", m + "blackstone", m + "smooth_basalt"}, m + "blackstone", m + "netherrack",
                    m + "blackstone", m + "blackstone_stairs", m + "polished_blackstone_bricks", m + "chiseled_polished_blackstone", m + "shroomlight", true);
        };
    }

    /** Roca de debajo: piedra (deepslate bajo y=0) con vetas como en vanilla; en el nether, netherrack con cuarzo y oro. */
    private static String roca(Bioma b, int y, Random r) {
        int n = r.nextInt(1000);
        if (b.nether()) return n < 8 ? "minecraft:nether_quartz_ore" : n < 14 ? "minecraft:nether_gold_ore" : n < 17 ? "minecraft:magma_block" : b.roca();
        boolean hondo = y < 0 || (y < 4 && r.nextBoolean());
        String p = hondo ? "deepslate_" : "";
        if (n < 14) return "minecraft:" + p + "coal_ore";
        if (n < 24) return "minecraft:" + p + "iron_ore";
        if (n < 31) return "minecraft:" + p + "copper_ore";
        if (n < 34 && y < 32) return "minecraft:" + p + "gold_ore";
        if (n < 38 && y < 16) return "minecraft:" + p + "redstone_ore";
        if (n < 40 && y < 0) return "minecraft:deepslate_lapis_ore";
        if (n < 42 && y < 0) return "minecraft:deepslate_diamond_ore";
        if (n < 52) return hondo ? "minecraft:tuff" : "minecraft:andesite";
        return hondo ? "minecraft:deepslate" : "minecraft:stone";
    }

    private static final int ANCHO_GRADA = 3;      // filas de gradas alrededor del piso
    private static final int ALTO_BARRERA = 40;

    /** Una franja (x desde..hasta) de una arena plana: piso, gradas, muro exterior, torres de esquina y barrera. */
    private void franjaVanilla(World w, int ox, int oy, int oz, int h, Bioma b, long semilla, int prof, int desde, int hasta) {
        Random rnd = new Random(semilla + desde * 977L);
        int m = h + ANCHO_GRADA + 2;              // anillo de la barrera invisible
        for (int x = desde; x <= hasta; x++)
            for (int z = -m; z <= m; z++) {
                int ax = Math.abs(x), az = Math.abs(z), d = Math.max(ax, az), bx = ox + x, bz = oz + z;
                if (!mundoLimpio && d < m) for (int y = 1; y <= ALTO_BARRERA; y++) put(w, bx, oy + y, bz, "minecraft:air");
                if (d == m) { // barrera invisible: de la superficie hacia arriba
                    for (int y = 0; y <= ALTO_BARRERA; y++) put(w, bx, oy + y, bz, "minecraft:barrier");
                    continue;
                }
                // roca hasta abajo del todo (sin huecos) y bedrock al fondo
                put(w, bx, oy - prof, bz, "minecraft:bedrock");
                if (prof > 1) put(w, bx, oy - prof + 1, bz, rnd.nextBoolean() ? "minecraft:bedrock" : b.roca());
                for (int y = oy - prof + 2; y <= oy - 4; y++) put(w, bx, y, bz, roca(b, y, rnd));
                for (int y = oy - 3; y <= oy - 1; y++) put(w, bx, y, bz, y == oy - 1 ? b.sub() : (rnd.nextInt(4) == 0 ? b.roca() : b.sub()));
                boolean esquina = ax > h && az > h;
                if (d <= h) {
                    put(w, bx, oy, bz, b.piso()[b.piso().length == 1 ? 0 : rnd.nextInt(b.piso().length)]);
                    int r = rnd.nextInt(1000), acum = 0;
                    for (int i = 0; i + 1 < b.decor().length; i += 2) {
                        acum += Integer.parseInt(b.decor()[i + 1]);
                        if (r < acum) { put(w, bx, oy + 1, bz, b.decor()[i]); break; }
                    }
                } else if (esquina && d <= h + ANCHO_GRADA + 1) {
                    // torre de esquina de 12 con la punta luminosa
                    boolean borde = ax == h + 1 || az == h + 1 || ax == h + ANCHO_GRADA + 1 || az == h + ANCHO_GRADA + 1;
                    put(w, bx, oy, bz, b.pared());
                    for (int y = 1; y <= 12; y++) put(w, bx, oy + y, bz, y == 12 && !borde ? b.luz() : (borde && y % 4 == 0 ? b.columna() : b.pared()));
                    if (borde) put(w, bx, oy + 13, bz, b.pared());
                } else if (d <= h + ANCHO_GRADA) {
                    int k = d - h; // 1..3: cada fila sube un bloque, la de arriba es escalera mirando al piso
                    put(w, bx, oy, bz, b.grada());
                    for (int y = 1; y < k; y++) put(w, bx, oy + y, bz, b.grada());
                    String dir = ax >= az ? (x > 0 ? "west" : "east") : (z > 0 ? "north" : "south");
                    put(w, bx, oy + k, bz, b.escalera() + "[facing=" + dir + "]");
                } else { // muro exterior de 6 con columnas cada 6
                    boolean col = Math.floorMod(ax >= az ? z : x, 6) == 0;
                    for (int y = 0; y <= 6; y++) put(w, bx, oy + y, bz, col || y == 6 ? b.columna() : b.pared());
                }
            }
    }

    /** Torres de salto del Mace/Lanza (se suben escalando y se cae con el mace). */
    private void torresMace(World w, int ox, int oy, int oz, int h, Bioma b, int desde, int hasta) {
        int[][] sitios = {{-1, -1, 12}, {1, 1, 12}, {-1, 1, 18}, {1, -1, 18}};
        for (int[] t : sitios) {
            int cx = (int) (t[0] * h * 0.45), cz = (int) (t[1] * h * 0.45);
            for (int dx = -2; dx <= 2; dx++) {
                if (cx + dx < desde || cx + dx > hasta) continue;
                for (int dz = -2; dz <= 2; dz++)
                    for (int y = 1; y <= t[2]; y++) {
                        boolean borde = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                        put(w, ox + cx + dx, oy + y, oz + cz + dz, y == t[2] ? b.grada() : (borde ? b.columna() : b.pared()));
                    }
            }
            for (int y = 1; y < t[2]; y += 2) if (cx + 3 >= desde && cx + 3 <= hasta) put(w, ox + cx + 3, oy + y, oz + cz, b.grada());
        }
    }

    private void registrar(World w, String nombre, String kit, int ox, int oz, int[] marca, String... extra) {
        int s = marca[0], muro = marca[1], alto = marca[2], prof = marca.length > 3 ? marca[3] : 3;
        String wn = w.getName();
        Arena a = plugin.arenas().get(nombre);
        if (a == null) a = plugin.arenas().create(nombre);
        a.setPoint("duel1", new LocRef(wn, ox - s + 0.5, Y + 1, oz + 0.5, -90f, 0f));
        a.setPoint("duel2", new LocRef(wn, ox + s + 0.5, Y + 1, oz + 0.5, 90f, 0f));
        a.setPoint("party1", new LocRef(wn, ox - s + 0.5, Y + 1, oz + 0.5, -90f, 0f));
        a.setPoint("party2", new LocRef(wn, ox + s + 0.5, Y + 1, oz + 0.5, 90f, 0f));
        a.setPoint("center", new LocRef(wn, ox + 0.5, Y + 1, oz + 0.5, 0f, 0f));
        a.setPoint("region1", new LocRef(wn, ox - muro, Y - prof, oz - muro, 0f, 0f));
        a.setPoint("region2", new LocRef(wn, ox + muro, Y + alto + 12, oz + muro, 0f, 0f));
        a.clearGroups();
        a.addGroup(kit);
        for (String g : extra) a.addGroup(g);
        a.setEnabled(true);
    }

    /** Spawns de duelo/party a cada lado; region = hasta la barrera. */
    private int[] marcaVanilla(int h, int prof) { return new int[]{h - 4, h + ANCHO_GRADA + 2, ALTO_BARRERA - 12, prof}; }

    private void registrarFfaPlano(World w, String nombre, String modo, String kit, int ox, int oz, int h) {
        var ffa = plugin.ffa();
        var a = ffa.get(nombre);
        if (a == null) a = ffa.create(nombre, com.lostworld.practice.ffa.FfaMode.parse(modo));
        String wn = w.getName();
        List<LocRef> spawns = new ArrayList<>();
        int n = 16;
        for (int i = 0; i < n; i++) {
            double ang = i * Math.PI * 2 / n;
            int sx = (int) Math.round(Math.cos(ang) * h * 0.7), sz = (int) Math.round(Math.sin(ang) * h * 0.7);
            float yaw = (float) Math.toDegrees(Math.atan2(sx, -sz)); // mirando al centro
            spawns.add(new LocRef(wn, ox + sx + 0.5, Y + 1, oz + sz + 0.5, yaw, 0f));
        }
        int m = h + ANCHO_GRADA + 2;
        a.configurar(new LocRef(wn, ox - m, Y - FFA_PROF, oz - m, 0f, 0f), new LocRef(wn, ox + m, Y + ALTO_BARRERA, oz + m, 0f, 0f),
                new LocRef(wn, ox + 0.5, Y + 1, oz + 0.5, 0f, 0f), spawns, kit);
        ffa.save();
    }

    private static final int FFA_PROF = 14;

    // =====================================================================
    //  Coliseos (v2.10.0): piso plano redondo, 8 filas de gradas, fachada con pilares
    // =====================================================================

    private record Coliseo(String[] piso, String sub, String grada, String escalera, String pasillo, String fachada,
                           String columna, String friso, String luz, int filas, int pilarCada) { }

    /** modo (kit, grupos extra), radio del piso, estilo base (nether o no) y 3 variantes de bloques por modo. */
    private record ModoColiseo(String kit, int radio, boolean nether, String... extra) { }

    private static final List<ModoColiseo> COLISEOS = List.of(
            new ModoColiseo("axe", 22, false),
            new ModoColiseo("sword", 24, false),
            new ModoColiseo("netheriteop", 25, true, "potpvp"));

    private static final int[] FILAS_V = {8, 8, 8, 9, 7, 10, 8, 9};
    private static final int[] PILAR_V = {7, 7, 7, 6, 8, 7, 9, 6};

    private static Coliseo coliseo(boolean nether, int v) {
        String m = "minecraft:";
        int f = FILAS_V[v % 8], pc = PILAR_V[v % 8];
        String[][] t = nether ? new String[][]{
            // piso[] (separado por |), sub, grada, escalera, pasillo, fachada, columna, friso, luz
            {"netherrack|netherrack|nether_wart_block", "netherrack", "nether_bricks", "nether_brick_stairs", "red_nether_bricks", "nether_bricks", "chiseled_nether_bricks", "red_nether_bricks", "glowstone"},
            {"blackstone|polished_blackstone", "blackstone", "polished_blackstone_bricks", "polished_blackstone_brick_stairs", "gilded_blackstone", "polished_blackstone_bricks", "chiseled_polished_blackstone", "gilded_blackstone", "shroomlight"},
            {"crimson_nylium", "netherrack", "crimson_planks", "crimson_stairs", "stripped_crimson_stem[axis=y]", "crimson_planks", "crimson_stem[axis=y]", "warped_planks", "shroomlight"},
            {"warped_nylium", "netherrack", "warped_planks", "warped_stairs", "stripped_warped_stem[axis=y]", "warped_planks", "warped_stem[axis=y]", "crimson_planks", "shroomlight"},
            {"basalt[axis=y]|smooth_basalt|blackstone", "blackstone", "smooth_basalt", "polished_blackstone_stairs", "polished_basalt[axis=y]", "blackstone", "chiseled_polished_blackstone", "magma_block", "shroomlight"},
            {"soul_sand|soul_soil", "soul_soil", "polished_blackstone_bricks", "polished_blackstone_brick_stairs", "soul_soil", "blackstone", "chiseled_polished_blackstone", "cracked_polished_blackstone_bricks", "soul_lantern"},
            {"smooth_quartz|quartz_block", "netherrack", "quartz_bricks", "quartz_stairs", "chiseled_quartz_block", "quartz_bricks", "quartz_pillar[axis=y]", "red_nether_bricks", "glowstone"},
            {"netherrack|blackstone", "netherrack", "red_nether_bricks", "red_nether_brick_stairs", "nether_wart_block", "cracked_nether_bricks", "chiseled_nether_bricks", "nether_wart_block", "glowstone"}
        } : new String[][]{
            {"sand|sand|coarse_dirt", "sandstone", "sandstone", "sandstone_stairs", "chiseled_sandstone", "cut_sandstone", "smooth_sandstone", "smooth_red_sandstone", "lantern"},
            {"grass_block", "dirt", "stone_bricks", "stone_brick_stairs", "mossy_stone_bricks", "stone_bricks", "polished_andesite", "mossy_cobblestone", "lantern"},
            {"polished_deepslate|deepslate_tiles", "deepslate", "deepslate_bricks", "deepslate_brick_stairs", "polished_deepslate", "deepslate_tiles", "chiseled_deepslate", "polished_blackstone_bricks", "sea_lantern"},
            {"smooth_stone|polished_diorite", "stone", "smooth_quartz", "quartz_stairs", "chiseled_quartz_block", "quartz_block", "quartz_pillar[axis=y]", "light_gray_concrete", "sea_lantern"},
            {"podzol|coarse_dirt|grass_block", "dirt", "dark_oak_planks", "dark_oak_stairs", "stripped_dark_oak_log[axis=y]", "dark_oak_planks", "dark_oak_log[axis=y]", "spruce_planks", "lantern"},
            {"red_sand", "orange_terracotta", "red_sandstone", "red_sandstone_stairs", "chiseled_red_sandstone", "cut_red_sandstone", "red_terracotta", "orange_terracotta", "lantern"},
            {"sand|smooth_sandstone", "sandstone", "prismarine_bricks", "prismarine_brick_stairs", "dark_prismarine", "prismarine_bricks", "dark_prismarine", "sea_lantern", "sea_lantern"},
            {"end_stone", "end_stone", "end_stone_bricks", "end_stone_brick_stairs", "purpur_block", "end_stone_bricks", "purpur_pillar[axis=y]", "purpur_block", "sea_lantern"}
        };
        String[] r = t[v % 8];
        String[] piso = r[0].split("\\|");
        for (int i = 0; i < piso.length; i++) piso[i] = m + piso[i];
        return new Coliseo(piso, m + r[1], m + r[2], m + r[3], m + r[4], m + r[5], m + r[6], m + r[7], m + r[8], f, pc);
    }

    private static final int FACHADA = 2, ALTO_FACHADA = 14;

    /** Una franja de un coliseo: piso plano redondo, gradas con pasillos radiales, fachada con pilares y barrera. */
    private void franjaColiseo(World w, int ox, int oy, int oz, int R, Coliseo c, int prof, int desde, int hasta) {
        Random rnd = new Random(R * 31L + desde * 977L);
        int FILAS = c.filas();
        int m = R + FILAS + FACHADA + 3;
        int nPilares = Math.max(8, (int) Math.round(2 * Math.PI * (R + FILAS + 1) / c.pilarCada()));
        for (int x = desde; x <= hasta; x++)
            for (int z = -m; z <= m; z++) {
                int d = Math.max(Math.abs(x), Math.abs(z)), bx = ox + x, bz = oz + z;
                double r = Math.sqrt((double) x * x + (double) z * z);
                if (!mundoLimpio && d < m) for (int y = 1; y <= ALTO_BARRERA; y++) put(w, bx, oy + y, bz, "minecraft:air");
                if (d == m) { for (int y = 0; y <= ALTO_BARRERA; y++) put(w, bx, oy + y, bz, "minecraft:barrier"); continue; }
                put(w, bx, oy - prof, bz, "minecraft:bedrock");
                for (int y = oy - prof + 1; y <= oy - 1; y++) put(w, bx, y, bz, c.sub());
                double ang = Math.atan2(z, x);
                if (r <= R + 0.5) {
                    put(w, bx, oy, bz, c.piso()[c.piso().length == 1 ? 0 : rnd.nextInt(c.piso().length)]);
                } else if (r <= R + FILAS + 0.5) {
                    int k = (int) Math.ceil(r - R - 0.5);            // 1..8
                    if (k < 1) k = 1;
                    // 4 pasillos radiales (cada 90 grados) y una escalera arriba de cada columna
                    double q = Math.abs(Math.sin(ang * 2)); // 0 en los ejes y diagonales... cada 45 grados
                    boolean pasillo = q < 0.07 + 0.35 / Math.max(r, 1);
                    boolean descanso = k == (FILAS + 2) / 2;                        // fila ancha de descanso
                    for (int y = 0; y < k; y++) put(w, bx, oy + y, bz, y == k - 1 && descanso ? c.pasillo() : c.grada());
                    if (pasillo) put(w, bx, oy + k, bz, c.pasillo());
                    else if (!descanso) {
                        String dir = Math.abs(x) >= Math.abs(z) ? (x > 0 ? "west" : "east") : (z > 0 ? "north" : "south");
                        put(w, bx, oy + k, bz, c.escalera() + "[facing=" + dir + "]");
                    } else put(w, bx, oy + k, bz, c.pasillo());
                } else if (r <= R + FILAS + FACHADA + 0.5) {
                    double idx = (ang + Math.PI) / (2 * Math.PI) * nPilares;
                    boolean pilar = idx - Math.floor(idx) < 0.3;
                    for (int y = 0; y <= ALTO_FACHADA; y++) {
                        String b = pilar ? c.columna() : (y >= 6 && y <= 9 ? c.friso() : c.fachada());
                        put(w, bx, oy + y, bz, b);
                    }
                    if (pilar) { put(w, bx, oy + ALTO_FACHADA + 1, bz, c.columna()); put(w, bx, oy + ALTO_FACHADA + 2, bz, c.luz()); }
                    else if (Math.floorMod((int) Math.floor(idx * 2), 2) == 0) put(w, bx, oy + ALTO_FACHADA + 1, bz, c.fachada()); // almenas
                } else {
                    // alrededor del coliseo: terreno plano del mismo piso
                    put(w, bx, oy, bz, c.piso()[0]);
                }
            }
    }

    // =====================================================================
    //  Construccion por cola con porcentaje
    // =====================================================================

    public void construirArenas(CommandSender s, boolean rehacer) { construirArenas(s, rehacer, false); }

    /** soloFfa: rehace solo las dos FFA (no toca las de duelo). */
    public void construirArenas(CommandSender s, boolean rehacer, boolean soloFfa) {
        World w = Bukkit.getWorld(plugin.arenaWorldName());
        if (w == null) { Text.error(s, "El mundo de arenas '" + plugin.arenaWorldName() + "' no esta cargado."); return; }
        if (construyendo) { Text.error(s, "Ya estoy construyendo, espera."); return; }
        int porModo = Math.max(1, Math.min(8, plugin.getConfig().getInt("mundos.arenas-por-modo", 5)));
        Deque<Runnable> cola = new ArrayDeque<>();
        int nuevas = 0;
        for (int k = 0; k < MODOS.size(); k++) {
            ModoArena m = MODOS.get(k);
            boolean nether = m.estilo().equals("nethpot");
            for (int i = 1; i <= Math.min(porModo, m.max()); i++) {
                String nombre = "cristal_" + m.kit() + "_" + i;
                Arena previa = plugin.arenas().get(nombre);
                if (soloFfa || (previa != null && (!rehacer || previa.busy()))) continue;
                int ox = BASE_X + (i - 1) * PASO, oz = BASE_Z + m.fila() * PASO;
                long semilla = nombre.hashCode() * 31L + i;
                Bioma bio = bioma(nether, i - 1);
                int h = m.lado() / 2, prof = m.prof() > 0 ? m.prof() : 8;
                int ancho = prof > 20 ? 4 : 8;
                int m2 = h + ANCHO_GRADA + 2;
                for (int x0 = -m2; x0 <= m2; x0 += ancho) {
                    int desde = x0, hasta = Math.min(m2, x0 + ancho - 1);
                    cola.add(() -> {
                        franjaVanilla(w, ox, Y, oz, h, bio, semilla, prof, desde, hasta);
                        if (m.kit().equals("mace")) torresMace(w, ox, Y, oz, h, bio, desde, hasta);
                    });
                }
                cola.add(() -> registrar(w, nombre, m.kit(), ox, oz, marcaVanilla(h, prof), m.extra()));
                nuevas++;
            }
        }
        // coliseos: 3 por modo con distintos bloques (nombre coliseo_<modo>_<n>)
        if (!soloFfa) for (ModoColiseo mc : COLISEOS) {
            for (int i = 1; i <= 8; i++) {
                String nombre = "coliseo_" + mc.kit() + "_" + i;
                Arena previa = plugin.arenas().get(nombre);
                if (previa != null && (!rehacer || previa.busy())) continue;
                int fila = -3 - COLISEOS.indexOf(mc);
                int ox = BASE_X + (i - 1) * PASO + 0, oz = BASE_Z + fila * PASO, R = mc.radio(), prof = 8;
                Coliseo col = coliseo(mc.nether(), i - 1);
                int m2 = R + col.filas() + FACHADA + 3;
                for (int x0 = -m2; x0 <= m2; x0 += 8) {
                    int desde = x0, hasta = Math.min(m2, x0 + 7);
                    cola.add(() -> franjaColiseo(w, ox, Y, oz, R, col, prof, desde, hasta));
                }
                cola.add(() -> registrar(w, nombre, mc.kit(), ox, oz, new int[]{R - 4, m2, ALTO_BARRERA - 12, prof}, mc.extra()));
                nuevas++;
            }
        }
        // arenas FFA planas (UHC en bioma overworld, NethPot en nether)
        if (plugin.getConfig().getBoolean("mundos.ffa", true) && plugin.ffa() != null) {
            int tamUhc = Math.max(60, Math.min(260, plugin.getConfig().getInt("mundos.ffa-tamano-uhc", 180)));
            int tamNeth = Math.max(60, Math.min(260, plugin.getConfig().getInt("mundos.ffa-tamano-nethpot", 160)));
            String[][] ffas = {{"ffa_cristal_uhc", "uhc", "uhc", String.valueOf(tamUhc), "0"}, {"ffa_cristal_nethpot", "nethpot", "netheriteop", String.valueOf(tamNeth), "1"}};
            int sigX = BASE_X;
            for (int i = 0; i < ffas.length; i++) {
                String nombre = ffas[i][0];
                int lado = Integer.parseInt(ffas[i][3]), h = lado / 2, m2 = h + ANCHO_GRADA + 2;
                int ox = sigX + m2, oz = BASE_Z + 3 * PASO + 30 + Math.max(tamUhc, tamNeth) / 2 + 10;
                sigX = ox + m2 + 60;
                var previa = plugin.ffa().get(nombre);
                boolean distinta = previa != null && previa.hasRegion()
                        && (previa.maxX() - previa.minX() != 2 * m2 || previa.minX() != ox - m2 || previa.minZ() != oz - m2);
                if (previa != null && !rehacer && !soloFfa && !distinta) continue;
                String modo = ffas[i][1], kit = ffas[i][2];
                Bioma bio = bioma(modo.equals("nethpot"), Integer.parseInt(ffas[i][4]) + (modo.equals("nethpot") ? 1 : 0));
                long semilla = nombre.hashCode();
                if (previa != null) {
                    cola.add(() -> { var a = plugin.ffa().get(nombre); if (a != null) plugin.ffa().kickAll(a, "<yellow>Se esta rehaciendo esta arena."); });
                    if (previa.hasRegion() && !mundoLimpio) {
                        int x1 = previa.minX(), x2 = previa.maxX(), y1 = previa.minY(), y2 = previa.maxY(), z1 = previa.minZ(), z2 = previa.maxZ();
                        for (int x0 = x1; x0 <= x2; x0 += 8) {
                            int desde = x0, hasta = Math.min(x2, x0 + 7);
                            cola.add(() -> { for (int x = desde; x <= hasta; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) put(w, x, y, z, "minecraft:air"); });
                        }
                    }
                }
                for (int x0 = -m2; x0 <= m2; x0 += 8) {
                    int desde = x0, hasta = Math.min(m2, x0 + 7);
                    cola.add(() -> franjaVanilla(w, ox, Y, oz, h, bio, semilla, FFA_PROF, desde, hasta));
                }
                cola.add(() -> registrarFfaPlano(w, nombre, modo, kit, ox, oz, h));
                nuevas++;
            }
        }
        if (nuevas == 0) { Text.ok(s, "Ya estan todas las arenas. Para volver a construirlas: /practice mundos reiniciar confirmar"); return; }
        construyendo = true;
        final int pasos = cola.size(), total = nuevas;
        int[] hecho = {0, 0};
        BossBar barra = Bukkit.createBossBar("Construyendo arenas 0%", BarColor.GREEN, BarStyle.SEGMENTED_10);
        if (s instanceof Player pl) barra.addPlayer(pl);
        Text.info(s, "Construyendo <white>" + nuevas + "</white> arenas en <white>" + w.getName() + "</white> (" + pasos + " pasos, avisa cada 10%)...");
        Runnable[] paso = new Runnable[1];
        paso[0] = () -> {
            Runnable r = cola.poll();
            if (r == null) {
                construyendo = false;
                mundoLimpio = false;
                barra.removeAll();
                plugin.arenas().save();
                if (plugin.ffa() != null) plugin.ffa().save();
                Text.ok(s, "100% - " + total + " arenas listas.");
                plugin.getLogger().info("Arenas vanilla: 100%.");
                return;
            }
            try { r.run(); } catch (RuntimeException ex) { plugin.getLogger().warning("Arena: " + ex); }
            hecho[0]++;
            int pct = hecho[0] * 100 / pasos;
            barra.setTitle("Construyendo arenas " + pct + "%");
            barra.setProgress(Math.min(1.0, hecho[0] / (double) pasos));
            if (pct / 10 > hecho[1]) {
                hecho[1] = pct / 10;
                Text.info(s, "Arenas: <white>" + pct + "%");
                plugin.getLogger().info("Arenas vanilla: " + pct + "%");
            }
            // si el servidor va justo de TPS, espera mas entre pasos
            long espera = Bukkit.getTPS()[0] < 17.5 ? 20L : 3L;
            Bukkit.getScheduler().runTaskLater(plugin, paso[0], espera);
        };
        Bukkit.getScheduler().runTask(plugin, paso[0]);
    }

    /** Borra el mundo de arenas (lo guarda renombrado como copia) y construye todas las arenas nuevas por pasos. */
    private void reiniciarMundo(CommandSender s) {
        if (construyendo) { Text.error(s, "Ya estoy construyendo, espera."); return; }
        String nombre = plugin.arenaWorldName();
        for (Arena a : plugin.arenas().all()) if (a.busy()) { Text.error(s, "Hay partidas en curso (" + a.name() + "). Espera a que terminen."); return; }
        World w = Bukkit.getWorld(nombre);
        if (w != null) {
            if (plugin.ffa() != null)
                for (var a : plugin.ffa().all()) plugin.ffa().kickAll(a, "<yellow>Se estan reconstruyendo las arenas.");
            org.bukkit.Location lob = plugin.lobby().lobbyLocation();
            for (Player p : new ArrayList<>(w.getPlayers())) if (lob != null) p.teleport(lob);
            if (!Bukkit.unloadWorld(w, false)) { Text.error(s, "No pude descargar el mundo '" + nombre + "' (quedan jugadores o cosas dentro)."); return; }
        }
        File carpeta = new File(Bukkit.getWorldContainer(), nombre);
        if (carpeta.exists()) {
            File copia = new File(Bukkit.getWorldContainer(), nombre + "_viejo_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss").format(new java.util.Date()));
            if (!carpeta.renameTo(copia)) { Text.error(s, "No pude mover la carpeta del mundo. Cargo el mundo viejo otra vez."); cargar(nombre, true); return; }
            Text.info(s, "Mundo viejo guardado como <white>" + copia.getName() + "</white> (puedes borrarlo cuando quieras).");
        }
        cargar(nombre, true);
        mundoLimpio = true;
        construirArenas(s, true, false);
    }

    // =====================================================================
    //  Lobby: plaza de cristal
    // =====================================================================

    public void construirLobby(CommandSender s) {
        World w = Bukkit.getWorld(plugin.lobbyWorldName());
        if (w == null) { Text.error(s, "El mundo de lobby '" + plugin.lobbyWorldName() + "' no esta cargado."); return; }
        int R = 30, y = Y;
        for (int x = -R - 1; x <= R + 1; x++)
            for (int z = -R - 1; z <= R + 1; z++) {
                double r = Math.sqrt(x * x + z * z);
                if (r > R + 0.5) continue;
                for (int dy = 1; dy <= 6; dy++) put(w, x, y + dy, z, "minecraft:air");
                put(w, x, y - 2, z, "minecraft:deepslate");
                boolean anillo = r >= 11 && r <= 13;
                double ang = Math.atan2(z, x);
                // cuatro rios que salen del anillo hacia el borde, ondulados
                double onda = Math.sin(r * 0.35) * 1.2;
                boolean rio = !anillo && r > 13 && r < R - 2 && (Math.abs(x - onda) <= 1.2 || Math.abs(z + onda) <= 1.2);
                if (r > R - 1.5) {
                    put(w, x, y - 1, z, "minecraft:deepslate");
                    put(w, x, y, z, "minecraft:quartz_bricks");
                    boolean poste = Math.floorMod((int) Math.round(Math.toDegrees(ang)), 30) < 4;
                    put(w, x, y + 1, z, poste ? "minecraft:quartz_pillar[axis=y]" : "minecraft:light_blue_stained_glass");
                    if (poste) put(w, x, y + 2, z, "minecraft:sea_lantern");
                } else if (anillo || rio) {
                    put(w, x, y - 1, z, "minecraft:sea_lantern");
                    put(w, x, y, z, anillo ? "minecraft:cyan_stained_glass" : "minecraft:light_blue_stained_glass");
                } else if (r < 4) {
                    put(w, x, y - 1, z, "minecraft:deepslate");
                    put(w, x, y, z, r < 2 ? "minecraft:sea_lantern" : "minecraft:quartz_block");
                } else {
                    put(w, x, y - 1, z, "minecraft:deepslate");
                    boolean orilla = r >= 10 && r <= 14;
                    put(w, x, y, z, orilla ? "minecraft:polished_andesite"
                            : Math.floorMod(x + z, 4) == 0 ? "minecraft:deepslate_tiles" : "minecraft:polished_deepslate");
                }
            }
        // pilar de cristal al centro
        for (int dy = 1; dy <= 5; dy++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++)
                    if (dx == 0 && dz == 0) put(w, 0, y + dy, 0, dy == 5 ? "minecraft:amethyst_block" : "minecraft:sea_lantern");
                    else if (Math.abs(dx) + Math.abs(dz) == 1 && dy <= 4) put(w, dx, y + dy, dz, "minecraft:cyan_stained_glass");
        put(w, 0, y + 6, 0, "minecraft:amethyst_cluster[facing=up]");
        w.setSpawnLocation(0, y + 1, 7);
        plugin.arenas().setLobby(new LocRef(w.getName(), 0.5, y + 1, 7.5, 180f, 0f));
        Text.ok(s, "Plaza de cristal lista en " + w.getName() + " y spawn del lobby PvP puesto (0, " + (y + 1) + ", 7).");
    }

    // =====================================================================

    private void put(World w, int x, int y, int z, String id) {
        BlockData d = cache.computeIfAbsent(id, Bukkit::createBlockData);
        w.getBlockAt(x, y, z).setBlockData(d, false);
    }

    /** Mundo vacio: lo que no esta construido es aire. */
    static final class Vacio extends ChunkGenerator {
        @Override public boolean shouldGenerateNoise() { return false; }
        @Override public boolean shouldGenerateSurface() { return false; }
        @Override public boolean shouldGenerateCaves() { return false; }
        @Override public boolean shouldGenerateDecorations() { return false; }
        @Override public boolean shouldGenerateMobs() { return false; }
        @Override public boolean shouldGenerateStructures() { return false; }
    }
}
