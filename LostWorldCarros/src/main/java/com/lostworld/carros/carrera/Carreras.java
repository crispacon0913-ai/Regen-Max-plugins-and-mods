package com.lostworld.carros.carrera;

import com.lostworld.carros.LostWorldCarros;
import com.lostworld.carros.Modelo;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Modo carreras: pistas generadas (previa + construir), colas y carreras. Comando /carrera. */
public final class Carreras implements TabExecutor, Listener {

    private final LostWorldCarros plugin;
    private final File archivo;
    private final Map<String, Circuito> circuitos = new LinkedHashMap<>();
    private final Map<String, Set<UUID>> colas = new LinkedHashMap<>();
    private final Map<String, Integer> esperas = new HashMap<>();
    private final List<Carrera> carreras = new ArrayList<>();
    private final Map<UUID, Previa> previas = new HashMap<>();

    // config
    private boolean activado = true;
    private int vueltasDefecto = 3, minimo = 2, maximo = 8, espera = 20, tiempoExtra = 45;
    private boolean turboPropio = false, salto = true, saltoMejorado = true;
    private String carroFijo = "";
    private Location volver;
    private List<Integer> premios = List.of(60, 40, 25, 10);
    private double minutos = 3, desnivel = 6, bps = 20, factorVelocidad = 1.0;
    private int ancho = 15, previaSegundos = 60;
    private String tema = "clasica";
    private int ticksCaja = 60, ticksTurbo = 40, ticksEscudo = 200, ticksIman = 70, ticksPlaca = 25;
    private double velTurbo = 1.75, velArranque = 1.2, velDisparo = 1.7, velMisil = 2.0;
    private final EnumMap<Poder, Boolean> poderes = new EnumMap<>(Poder.class);

    /** Pista previsualizada por un admin, lista para construir. */
    private static final class Previa {
        String mundo;
        int ox, oy, oz;
        long semilla;
        double minutos, desnivel;
        int ancho;
        String tema;
        float yaw;
        Pista pista;
        BukkitTask particulas;
    }

    public Carreras(LostWorldCarros plugin) {
        this.plugin = plugin;
        this.archivo = new File(plugin.getDataFolder(), "pistas.yml");
        cargar();
    }

    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    // ------------------------------------------------------------------ config

    public void cargar() {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("carrera");
        if (s != null) {
            activado = s.getBoolean("activado", true);
            vueltasDefecto = Math.max(1, s.getInt("vueltas", 3));
            minimo = Math.max(1, s.getInt("minimo-jugadores", 2));
            maximo = Math.max(1, Math.min(12, s.getInt("maximo-jugadores", 8)));
            espera = Math.max(0, s.getInt("espera-segundos", 20));
            tiempoExtra = Math.max(0, s.getInt("tiempo-extra-segundos", 45));
            turboPropio = s.getBoolean("turbo-propio", false);
            salto = s.getBoolean("salto", true);
            saltoMejorado = s.getBoolean("salto-mejorado", true);
            carroFijo = s.getString("carro", "");
            factorVelocidad = s.getDouble("factor-velocidad", 1.0);
            List<Integer> pr = s.getIntegerList("premios");
            if (!pr.isEmpty()) premios = pr;
            ConfigurationSection v = s.getConfigurationSection("volver");
            volver = null;
            if (v != null && !v.getString("mundo", "").isEmpty() && Bukkit.getWorld(v.getString("mundo")) != null)
                volver = new Location(Bukkit.getWorld(v.getString("mundo")), v.getDouble("x"), v.getDouble("y"), v.getDouble("z"),
                        (float) v.getDouble("yaw"), 0f);
            ConfigurationSection pi = s.getConfigurationSection("pista");
            if (pi != null) {
                minutos = Math.max(0.5, Math.min(15, pi.getDouble("minutos", 3)));
                ancho = pi.getInt("ancho", 15);
                tema = pi.getString("tema", "clasica");
                desnivel = Math.max(0, Math.min(20, pi.getDouble("desnivel", 6)));
                bps = Math.max(5, pi.getDouble("bloques-por-segundo", 20));
                previaSegundos = Math.max(5, pi.getInt("previa-segundos", 60));
            }
            ticksCaja = (int) (s.getDouble("cajas-reaparecen-segundos", 3) * 20);
            ConfigurationSection po = s.getConfigurationSection("poderes");
            for (Poder p : Poder.values()) {
                ConfigurationSection one = po == null ? null : po.getConfigurationSection(p.id);
                poderes.put(p, one == null || one.getBoolean("activado", true));
            }
            if (po != null) {
                ticksTurbo = (int) (po.getDouble("turbo.segundos", 2) * 20);
                velTurbo = po.getDouble("turbo.velocidad", 1.75);
                ticksEscudo = (int) (po.getDouble("escudo.segundos", 10) * 20);
                ticksIman = (int) (po.getDouble("iman.segundos", 3.5) * 20);
                velDisparo = po.getDouble("disparo.velocidad", 1.7);
                velMisil = po.getDouble("misil.velocidad", 2.0);
            }
            ticksPlaca = (int) (s.getDouble("placa-turbo-segundos", 1.25) * 20);
            velArranque = s.getDouble("arranque-turbo", 1.2);
        }
        circuitos.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(archivo);
        for (String k : y.getKeys(false)) {
            ConfigurationSection one = y.getConfigurationSection(k);
            if (one != null) circuitos.put(k.toLowerCase(Locale.ROOT), Circuito.leer(k.toLowerCase(Locale.ROOT), one));
        }
        for (String k : circuitos.keySet()) colas.computeIfAbsent(k, q -> new LinkedHashSet<>());
    }

    private void guardarPistas() {
        YamlConfiguration y = new YamlConfiguration();
        for (Circuito c : circuitos.values()) c.guardar(y.createSection(c.nombre));
        try {
            y.save(archivo);
        } catch (IOException e) {
            plugin.getLogger().warning("No pude guardar pistas.yml: " + e.getMessage());
        }
    }

    boolean turboPropio() { return turboPropio; }
    boolean salto() { return salto; }
    boolean saltoMejorado() { return saltoMejorado; }
    int tiempoExtra() { return tiempoExtra; }
    int ticksCaja() { return ticksCaja; }
    int ticksTurbo() { return ticksTurbo; }
    int ticksEscudo() { return ticksEscudo; }
    int ticksIman() { return ticksIman; }
    int ticksPlaca() { return ticksPlaca; }
    double velocidadTurbo() { return velTurbo; }
    double velocidadArranque() { return velArranque; }
    double velocidadDisparo() { return velDisparo; }
    double velocidadMisil() { return velMisil; }
    double factorVelocidad() { return factorVelocidad; }
    Location volver() { return volver; }
    boolean poderActivo(Poder p) { return poderes.getOrDefault(p, true); }

    int premio(int lugar) {
        if (premios.isEmpty()) return 0;
        return premios.get(Math.min(lugar, premios.size()) - 1);
    }

    void darMonedas(UUID id, int n) {
        if (plugin.rocket() == null) return;
        plugin.rocket().datos().de(id).monedas += n;
    }

    void guardarMonedas() {
        if (plugin.rocket() != null) plugin.rocket().datos().guardarTodo();
    }

    Modelo modeloPara(Player p) {
        Modelo m = carroFijo == null || carroFijo.isEmpty() ? null : plugin.modelos().get(carroFijo.toLowerCase(Locale.ROOT));
        if (m == null && plugin.rocket() != null) m = plugin.rocket().modeloDe(plugin.rocket().datos().de(p));
        if (m == null) m = plugin.modelos().get("kart");
        if (m == null) m = plugin.modelos().values().stream().findFirst().orElse(null);
        return m;
    }

    // ------------------------------------------------------------- carreras

    public Carrera carreraDe(Player p) {
        for (Carrera c : carreras) if (c.activa() && c.tiene(p)) return c;
        return null;
    }

    private Carrera carreraEn(String pista) {
        for (Carrera c : carreras) if (c.activa() && c.circuito.nombre.equals(pista)) return c;
        return null;
    }

    void terminada(Carrera c) { carreras.remove(c); }

    /** {pista, apuntados, segundos que faltan o "" si falta gente} de la cola donde esta el jugador, o null. */
    public String[] colaDe(Player p) {
        for (Map.Entry<String, Set<UUID>> e : colas.entrySet()) {
            if (!e.getValue().contains(p.getUniqueId())) continue;
            boolean cuenta = esperas.containsKey(e.getKey()) && e.getValue().size() >= minimo;
            return new String[]{e.getKey(), String.valueOf(e.getValue().size()), cuenta ? String.valueOf(esperas.get(e.getKey())) : "", String.valueOf(minimo), String.valueOf(maximo)};
        }
        return null;
    }

    public void tick() {
        for (Carrera c : new ArrayList<>(carreras)) {
            try {
                c.tick();
            } catch (Throwable t) {
                plugin.getLogger().warning("[Carrera] error, se cierra la carrera: " + t);
                t.printStackTrace();
                c.cerrar();
            }
        }
        if (Bukkit.getCurrentTick() % 20 == 0) colas();
    }

    /** Arranca las carreras de las colas que ya tienen gente suficiente. */
    private void colas() {
        for (Map.Entry<String, Set<UUID>> e : colas.entrySet()) {
            String nombre = e.getKey();
            Set<UUID> cola = e.getValue();
            cola.removeIf(id -> {
                Player p = Bukkit.getPlayer(id);
                return p == null || carreraDe(p) != null;
            });
            if (cola.isEmpty() || carreraEn(nombre) != null) {
                esperas.remove(nombre);
                continue;
            }
            if (cola.size() < minimo) {
                esperas.remove(nombre);
                continue;
            }
            int falta = esperas.getOrDefault(nombre, espera);
            if (cola.size() >= maximo) falta = 0;
            if (falta > 0) {
                if (falta == espera || falta <= 5 || falta % 10 == 0)
                    for (UUID id : cola) {
                        Player p = Bukkit.getPlayer(id);
                        if (p != null) p.sendActionBar(net.kyori.adventure.text.Component.text(c("&eCarrera en &f" + nombre + " &earranca en &f" + falta + "s &7(" + cola.size() + " pilotos)")));
                    }
                esperas.put(nombre, falta - 1);
                continue;
            }
            esperas.remove(nombre);
            empezar(circuitos.get(nombre), new ArrayList<>(cola), null);
        }
    }

    private void empezar(Circuito c, List<UUID> ids, CommandSender quien) {
        if (c == null) return;
        World w = c.world();
        if (w == null) {
            if (quien != null) quien.sendMessage(c("&cEl mundo de la pista no esta cargado: " + c.mundo));
            return;
        }
        List<Player> jug = new ArrayList<>();
        for (UUID id : ids) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || carreraDe(p) != null) continue;
            if (plugin.rocket() != null && plugin.rocket().partidoDe(p) != null) continue;
            if (jug.size() >= maximo) break;
            jug.add(p);
        }
        Set<UUID> cola = colas.get(c.nombre);
        if (cola != null) for (Player p : jug) cola.remove(p.getUniqueId());
        if (jug.isEmpty()) {
            if (quien != null) quien.sendMessage(c("&cNo hay nadie para correr."));
            return;
        }
        carreras.add(new Carrera(plugin, this, c, jug));
    }

    public void apagar() {
        for (Carrera c : new ArrayList<>(carreras)) c.cerrar();
        carreras.clear();
        for (Previa p : previas.values()) if (p.particulas != null) p.particulas.cancel();
        previas.clear();
        Obra.cancelarTodo();
    }

    // ------------------------------------------------------------------ previa

    private void ver(Player p, Location l, double min, int an, String te, double des, Long semilla) {
        Previa pv = new Previa();
        pv.mundo = l.getWorld().getName();
        pv.ox = l.getBlockX();
        pv.oy = l.getBlockY();
        pv.oz = l.getBlockZ();
        pv.yaw = Math.round(l.getYaw());
        pv.semilla = semilla != null ? semilla : new java.util.Random().nextLong() & 0xffffffffL;
        pv.minutos = min;
        pv.ancho = an;
        pv.tema = Pista.tema(te).id();
        pv.desnivel = des;
        p.sendMessage(c("&7Generando la pista..."));
        final double bloques = bps;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Pista pista = Pista.generar(pv.semilla, pv.minutos, pv.ancho, pv.tema, bloques, pv.yaw, pv.desnivel);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!p.isOnline()) return;
                pv.pista = pista;
                Previa vieja = previas.put(p.getUniqueId(), pv);
                if (vieja != null && vieja.particulas != null) vieja.particulas.cancel();
                p.sendMessage(c("&6&lPista previa &7(semilla &f" + pv.semilla + "&7, tema &f" + pista.tema.nombre() + "&7)"));
                p.sendMessage(c("&7" + pista.resumen(bps)));
                p.sendMessage(c("&7Arranca &fdonde estas parado&7 y sale hacia donde miras. Te di un &fmapa &7con el dibujo."));
                p.sendMessage(c("&7Las particulas marcan los bordes cerca tuyo durante &f" + previaSegundos + "s&7."));
                p.sendMessage(c("&a/carrera pista generar <nombre> &7la construye. &e/carrera pista otra &7cambia la semilla."));
                darMapa(p, pista);
                particulas(p, pv);
            });
        });
    }

    private void darMapa(Player p, Pista pista) {
        MapView vista = Bukkit.createMap(p.getWorld());
        for (MapRenderer r : new ArrayList<>(vista.getRenderers())) vista.removeRenderer(r);
        vista.setTrackingPosition(false);
        vista.addRenderer(new Dibujo(pista));
        ItemStack mapa = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) mapa.getItemMeta();
        meta.setMapView(vista);
        meta.displayName(net.kyori.adventure.text.Component.text(c("&6Pista semilla " + pista.semilla)));
        mapa.setItemMeta(meta);
        Map<Integer, ItemStack> sobra = p.getInventory().addItem(mapa);
        if (!sobra.isEmpty()) p.getWorld().dropItem(p.getLocation(), mapa);
    }

    /** Dibuja la pista entera en un mapa (128x128). */
    private static final class Dibujo extends MapRenderer {
        private final Pista pista;
        private boolean hecho;

        Dibujo(Pista pista) {
            super(false);
            this.pista = pista;
        }

        @Override
        public void render(MapView map, MapCanvas canvas, Player player) {
            if (hecho) return;
            hecho = true;
            double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
            for (int i = 0; i < pista.n; i++) {
                minX = Math.min(minX, pista.x[i]);
                maxX = Math.max(maxX, pista.x[i]);
                minZ = Math.min(minZ, pista.z[i]);
                maxZ = Math.max(maxZ, pista.z[i]);
            }
            double esc = 116.0 / Math.max(maxX - minX, maxZ - minZ);
            double offX = 64 - (minX + maxX) / 2 * esc, offZ = 64 - (minZ + maxZ) / 2 * esc;
            java.awt.Color fondo = new java.awt.Color(120, 170, 90);
            for (int a = 0; a < 128; a++) for (int b = 0; b < 128; b++) canvas.setPixelColor(a, b, fondo);
            double hmax = 1;
            for (double v : pista.h) hmax = Math.max(hmax, v);
            for (int i = 0; i < pista.n; i++) {
                int px = (int) Math.round(pista.x[i] * esc + offX), pz = (int) Math.round(pista.z[i] * esc + offZ);
                int g = (int) (50 + 90 * pista.h[i] / hmax);
                java.awt.Color col = new java.awt.Color(g, g, g + 10);
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) punto(canvas, px + dx, pz + dz, col);
            }
            for (Pista.Turbo t : pista.turbos) {
                int px = (int) Math.round(pista.x[t.desde()] * esc + offX), pz = (int) Math.round(pista.z[t.desde()] * esc + offZ);
                punto(canvas, px, pz, new java.awt.Color(230, 60, 220));
            }
            for (int f : pista.cajas) {
                int px = (int) Math.round(pista.x[f] * esc + offX), pz = (int) Math.round(pista.z[f] * esc + offZ);
                punto(canvas, px, pz, new java.awt.Color(255, 210, 0));
            }
            int sx = (int) Math.round(pista.x[0] * esc + offX), sz = (int) Math.round(pista.z[0] * esc + offZ);
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
                punto(canvas, sx + dx, sz + dz, (dx + dz) % 2 == 0 ? java.awt.Color.WHITE : java.awt.Color.BLACK);
            // flecha de sentido junto a la meta
            int i2 = pista.mod(25);
            punto(canvas, (int) Math.round(pista.x[i2] * esc + offX), (int) Math.round(pista.z[i2] * esc + offZ), java.awt.Color.RED);
        }

        private static void punto(MapCanvas c, int x, int y, java.awt.Color col) {
            if (x >= 0 && y >= 0 && x < 128 && y < 128) c.setPixelColor(x, y, col);
        }
    }

    /** Bordes, centro, cajas y turbos con particulas (solo los ve el admin, cerca suyo). */
    private void particulas(Player p, Previa pv) {
        Pista pista = pv.pista;
        World w = Bukkit.getWorld(pv.mundo);
        if (w == null) return;
        Particle.DustOptions borde = new Particle.DustOptions(Color.fromRGB(255, 255, 255), 1.6f);
        Particle.DustOptions centro = new Particle.DustOptions(Color.fromRGB(255, 220, 40), 1.4f);
        Particle.DustOptions caja = new Particle.DustOptions(Color.fromRGB(255, 140, 0), 2.2f);
        Particle.DustOptions turbo = new Particle.DustOptions(Color.fromRGB(230, 60, 220), 2.0f);
        int[] vueltas = {0};
        int veces = previaSegundos * 2;
        double hr = pista.ancho / 2.0;
        pv.particulas = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || p.getWorld() != w || ++vueltas[0] > veces) {
                if (pv.particulas != null) pv.particulas.cancel();
                return;
            }
            Location yo = p.getLocation();
            double lx = yo.getX() - pv.ox - 0.5, lz = yo.getZ() - pv.oz - 0.5;
            for (int i = 0; i < pista.n; i += 2) {
                double dx = pista.x[i] - lx, dz = pista.z[i] - lz;
                if (dx * dx + dz * dz > 90 * 90) continue;
                double y = pv.oy + pista.h[i] + 0.3;
                for (int lado = -1; lado <= 1; lado += 2) {
                    double bx = pista.x[i] + pista.nx(i) * hr * lado, bz = pista.z[i] + pista.nz(i) * hr * lado;
                    p.spawnParticle(Particle.DUST, pv.ox + 0.5 + bx, y, pv.oz + 0.5 + bz, 1, borde);
                }
                if (i % 6 == 0) p.spawnParticle(Particle.DUST, pv.ox + 0.5 + pista.x[i], y, pv.oz + 0.5 + pista.z[i], 1, centro);
            }
            for (int f : pista.cajas) {
                double dx = pista.x[f] - lx, dz = pista.z[f] - lz;
                if (dx * dx + dz * dz > 90 * 90) continue;
                for (double lat : pista.lateralesCajas())
                    p.spawnParticle(Particle.DUST, pv.ox + 0.5 + pista.x[f] + pista.nx(f) * lat, pv.oy + pista.h[f] + 1.3,
                            pv.oz + 0.5 + pista.z[f] + pista.nz(f) * lat, 3, 0.2, 0.2, 0.2, caja);
            }
            for (Pista.Turbo t : pista.turbos) {
                double dx = pista.x[t.desde()] - lx, dz = pista.z[t.desde()] - lz;
                if (dx * dx + dz * dz > 90 * 90) continue;
                for (int i = t.desde(); i <= t.hasta(); i++)
                    p.spawnParticle(Particle.DUST, pv.ox + 0.5 + pista.x[i] + pista.nx(i) * t.lateral(), pv.oy + pista.h[i] + 0.3,
                            pv.oz + 0.5 + pista.z[i] + pista.nz(i) * t.lateral(), 2, 0.5, 0, 0.5, turbo);
            }
            // meta
            if (lx * lx + lz * lz < 90 * 90)
                for (double lat = -hr; lat <= hr; lat += 1)
                    p.spawnParticle(Particle.END_ROD, pv.ox + 0.5 + pista.nx(0) * lat, pv.oy + 0.5, pv.oz + 0.5 + pista.nz(0) * lat, 1, 0, 0, 0, 0);
        }, 1L, 10L);
    }

    // ---------------------------------------------------------------- comandos

    private static double num(String[] a, int i, double def) {
        if (a.length <= i) return def;
        try {
            return Double.parseDouble(a[i].replace(',', '.'));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private boolean admin(CommandSender s) {
        if (s.hasPermission("lwcarros.admin")) return true;
        s.sendMessage(c("&cNo tienes permiso."));
        return false;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "ayuda" : args[0].toLowerCase(Locale.ROOT);
        if (!activado && !sub.equals("pista") && !sender.hasPermission("lwcarros.admin")) {
            sender.sendMessage(c("&cLas carreras estan apagadas."));
            return true;
        }
        switch (sub) {
            case "jugar", "unirse", "entrar" -> {
                if (!(sender instanceof Player p)) return true;
                if (carreraDe(p) != null) { p.sendMessage(c("&cYa estas en una carrera.")); return true; }
                if (plugin.rocket() != null && plugin.rocket().partidoDe(p) != null) { p.sendMessage(c("&cEstas en un partido de Rocket League.")); return true; }
                String nombre = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : circuitos.keySet().stream().findFirst().orElse(null);
                Circuito ci = nombre == null ? null : circuitos.get(nombre);
                if (ci == null) { p.sendMessage(c("&cNo hay esa pista. &7Pistas: &f" + String.join(", ", circuitos.keySet()))); return true; }
                for (Set<UUID> s : colas.values()) s.remove(p.getUniqueId());
                Set<UUID> cola = colas.computeIfAbsent(ci.nombre, k -> new LinkedHashSet<>());
                cola.add(p.getUniqueId());
                p.sendMessage(c("&aEntraste a la cola de &f" + ci.nombre + " &7(" + cola.size() + "/" + minimo + " para arrancar). &f/carrera salir &7para salir."));
                if (carreraEn(ci.nombre) != null) p.sendMessage(c("&7Hay una carrera en curso; entras en la siguiente."));
            }
            case "salir" -> {
                if (!(sender instanceof Player p)) return true;
                Carrera ca = carreraDe(p);
                if (ca != null) { ca.salir(p, true); p.sendMessage(c("&eSaliste de la carrera.")); return true; }
                boolean estaba = false;
                for (Set<UUID> s : colas.values()) estaba |= s.remove(p.getUniqueId());
                p.sendMessage(c(estaba ? "&eSaliste de la cola." : "&7No estabas en ninguna carrera."));
            }
            case "reaparecer", "volver" -> {
                if (!(sender instanceof Player p)) return true;
                Carrera ca = carreraDe(p);
                if (ca != null) ca.pedirReaparecer(p);
            }
            case "lista", "pistas" -> {
                if (circuitos.isEmpty()) { sender.sendMessage(c("&7No hay pistas. Un admin las hace con &f/carrera pista ver")); return true; }
                sender.sendMessage(c("&6&lPistas"));
                for (Circuito ci : circuitos.values()) {
                    Set<UUID> cola = colas.get(ci.nombre);
                    String estado = carreraEn(ci.nombre) != null ? "&ccorriendo" : "&a" + (cola == null ? 0 : cola.size()) + " en cola";
                    sender.sendMessage(c("&e" + ci.nombre + " &7- " + ci.vueltas + " vueltas, " + Pista.tema(ci.tema).nombre() + " &8| " + estado));
                }
            }
            case "empezar", "forzar" -> {
                if (!admin(sender)) return true;
                String nombre = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : circuitos.keySet().stream().findFirst().orElse(null);
                Circuito ci = nombre == null ? null : circuitos.get(nombre);
                if (ci == null) { sender.sendMessage(c("&cNo existe esa pista.")); return true; }
                if (carreraEn(ci.nombre) != null) { sender.sendMessage(c("&cYa hay una carrera en esa pista.")); return true; }
                List<UUID> ids = new ArrayList<>(colas.getOrDefault(ci.nombre, Set.of()));
                if (sender instanceof Player p && !ids.contains(p.getUniqueId()) && carreraDe(p) == null) ids.add(0, p.getUniqueId());
                empezar(ci, ids, sender);
            }
            case "parar" -> {
                if (!admin(sender)) return true;
                int n = 0;
                for (Carrera ca : new ArrayList<>(carreras)) {
                    if (args.length > 1 && !ca.circuito.nombre.equalsIgnoreCase(args[1])) continue;
                    ca.cerrar();
                    n++;
                }
                sender.sendMessage(c("&eCarreras paradas: &f" + n));
            }
            case "volverlobby", "fin" -> {
                if (!admin(sender) || !(sender instanceof Player p)) return true;
                if (args.length > 1 && args[1].equalsIgnoreCase("quitar")) {
                    plugin.getConfig().set("carrera.volver.mundo", "");
                    volver = null;
                    p.sendMessage(c("&eAl terminar, cada piloto vuelve a donde estaba antes."));
                } else {
                    Location l = p.getLocation();
                    plugin.getConfig().set("carrera.volver.mundo", l.getWorld().getName());
                    plugin.getConfig().set("carrera.volver.x", l.getX());
                    plugin.getConfig().set("carrera.volver.y", l.getY());
                    plugin.getConfig().set("carrera.volver.z", l.getZ());
                    plugin.getConfig().set("carrera.volver.yaw", (double) l.getYaw());
                    volver = l.clone();
                    p.sendMessage(c("&aAl terminar la carrera, los pilotos vuelven aqui."));
                }
                plugin.saveConfig();
            }
            case "pista" -> pista(sender, args);
            default -> ayuda(sender);
        }
        return true;
    }

    private void ayuda(CommandSender s) {
        s.sendMessage(c("&6&lCarreras &7- comandos"));
        s.sendMessage(c("&e/carrera jugar [pista] &7- entrar a la cola | &e/carrera salir"));
        s.sendMessage(c("&e/carrera lista &7- pistas | &e/carrera reaparecer &7- volver a la pista si te trabaste"));
        if (s.hasPermission("lwcarros.admin")) {
            s.sendMessage(c("&e/carrera pista ver [minutos ancho tema desnivel semilla] &7- previsualiza una pista nueva aqui"));
            s.sendMessage(c("&e/carrera pista otra &7- otra semilla | &e/carrera pista generar <nombre> &7- construye la previa"));
            s.sendMessage(c("&e/carrera pista tp|info|mapa|vueltas|borrar <nombre> &7| &e/carrera pista deshacer"));
            s.sendMessage(c("&e/carrera empezar [pista] &7- arranca ya (aunque seas solo tu) | &e/carrera parar [pista]"));
            s.sendMessage(c("&e/carrera volverlobby [quitar] &7- a donde vuelven al terminar (opcional)"));
            s.sendMessage(c("&7Temas: &f" + String.join(", ", Pista.TEMAS.keySet())));
        }
    }

    private void pista(CommandSender sender, String[] args) {
        if (!admin(sender)) return;
        String sub = args.length < 2 ? "ayuda" : args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "ver", "previa", "nueva" -> {
                if (!(sender instanceof Player p)) return;
                double min = num(args, 2, minutos);
                int an = (int) num(args, 3, ancho);
                String te = args.length > 4 ? args[4] : tema;
                double des = num(args, 5, desnivel);
                Long sem = args.length > 6 ? (long) num(args, 6, 0) : null;
                ver(p, p.getLocation(), Math.max(0.5, Math.min(15, min)), an, te, Math.max(0, Math.min(20, des)), sem);
            }
            case "otra" -> {
                if (!(sender instanceof Player p)) return;
                Previa pv = previas.get(p.getUniqueId());
                if (pv == null) { p.sendMessage(c("&cPrimero usa &f/carrera pista ver")); return; }
                // misma salida y numeros, otra semilla
                Location l = new Location(Bukkit.getWorld(pv.mundo), pv.ox + 0.5, pv.oy, pv.oz + 0.5, pv.yaw, 0);
                ver(p, l, pv.minutos, pv.ancho, pv.tema, pv.desnivel, null);
            }
            case "generar", "construir" -> {
                if (!(sender instanceof Player p)) return;
                if (args.length < 3) { p.sendMessage(c("&c/carrera pista generar <nombre>")); return; }
                Previa pv = previas.get(p.getUniqueId());
                if (pv == null || pv.pista == null) { p.sendMessage(c("&cPrimero mira una pista con &f/carrera pista ver")); return; }
                if (Obra.ocupado()) { p.sendMessage(c("&cYa se esta construyendo otra pista, espera.")); return; }
                String nombre = args[2].toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
                if (nombre.isEmpty()) { p.sendMessage(c("&cNombre invalido.")); return; }
                if (circuitos.containsKey(nombre) && !(args.length > 3 && args[3].equalsIgnoreCase("reemplazar"))) {
                    p.sendMessage(c("&cYa existe &f" + nombre + "&c. Agrega &freemplazar &cal final para pisarla."));
                    return;
                }
                World w = Bukkit.getWorld(pv.mundo);
                if (w == null) return;
                Circuito ci = new Circuito(nombre, pv.mundo, pv.ox, pv.oy, pv.oz, pv.semilla, pv.minutos, pv.ancho, pv.tema,
                        pv.yaw, pv.desnivel, bps, vueltasDefecto);
                ci.usar(pv.pista);
                if (pv.particulas != null) pv.particulas.cancel();
                previas.remove(p.getUniqueId());
                Obra.construir(plugin, w, pv.ox, pv.oy, pv.oz, pv.pista, nombre, p, () -> {
                    ci.construida = true;
                    circuitos.put(nombre, ci);
                    colas.computeIfAbsent(nombre, k -> new LinkedHashSet<>());
                    guardarPistas();
                    if (p.isOnline()) {
                        p.teleport(ci.punto(-12, 0, 0.2));
                        p.sendMessage(c("&aLista para correr: &f/carrera jugar " + nombre + " &7(o &f/carrera empezar " + nombre + "&7 para probar solo)"));
                    }
                });
            }
            case "deshacer" -> {
                if (!Obra.deshacer(sender)) sender.sendMessage(c("&cNo hay ninguna pista para deshacer (solo las construidas desde el ultimo reinicio)."));
            }
            case "tp", "ir" -> {
                if (!(sender instanceof Player p)) return;
                Circuito ci = args.length > 2 ? circuitos.get(args[2].toLowerCase(Locale.ROOT)) : null;
                if (ci == null) { p.sendMessage(c("&cNo existe esa pista.")); return; }
                p.teleport(ci.punto(-12, 0, 0.2));
            }
            case "info", "mapa" -> {
                Circuito ci = args.length > 2 ? circuitos.get(args[2].toLowerCase(Locale.ROOT)) : null;
                if (ci == null) { sender.sendMessage(c("&cNo existe esa pista.")); return; }
                Pista pi = ci.pista();
                sender.sendMessage(c("&6" + ci.nombre + " &7(semilla " + ci.semilla + ", " + ci.mundo + " " + ci.ox + " " + ci.oy + " " + ci.oz + ")"));
                sender.sendMessage(c("&7" + pi.resumen(ci.bps) + ", &f" + ci.vueltas + " vueltas"));
                if (sub.equals("mapa") && sender instanceof Player p) darMapa(p, pi);
            }
            case "vueltas" -> {
                Circuito ci = args.length > 2 ? circuitos.get(args[2].toLowerCase(Locale.ROOT)) : null;
                if (ci == null || args.length < 4) { sender.sendMessage(c("&c/carrera pista vueltas <pista> <numero>")); return; }
                ci.vueltas = Math.max(1, Math.min(20, (int) num(args, 3, 3)));
                guardarPistas();
                sender.sendMessage(c("&a" + ci.nombre + " ahora es a &f" + ci.vueltas + " &avueltas."));
            }
            case "borrar" -> {
                Circuito ci = args.length > 2 ? circuitos.remove(args[2].toLowerCase(Locale.ROOT)) : null;
                if (ci == null) { sender.sendMessage(c("&cNo existe esa pista.")); return; }
                colas.remove(ci.nombre);
                guardarPistas();
                sender.sendMessage(c("&eBorre &f" + ci.nombre + " &ede la lista. &7(Los bloques siguen en el mundo.)"));
            }
            default -> ayuda(sender);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        List<String> op;
        if (args.length == 1) {
            op = new ArrayList<>(List.of("jugar", "salir", "lista", "reaparecer"));
            if (sender.hasPermission("lwcarros.admin")) op.addAll(List.of("pista", "empezar", "parar", "volverlobby"));
        } else if (args.length == 2 && args[0].equalsIgnoreCase("pista")) {
            op = List.of("ver", "otra", "generar", "deshacer", "tp", "info", "mapa", "vueltas", "borrar");
        } else if (args.length == 2 && List.of("jugar", "empezar", "parar").contains(args[0].toLowerCase(Locale.ROOT))) {
            op = new ArrayList<>(circuitos.keySet());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("pista") && List.of("tp", "info", "mapa", "vueltas", "borrar").contains(args[1].toLowerCase(Locale.ROOT))) {
            op = new ArrayList<>(circuitos.keySet());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("pista") && args[1].equalsIgnoreCase("ver")) {
            op = List.of("3", "2", "1");
        } else if (args.length == 4 && args[0].equalsIgnoreCase("pista") && args[1].equalsIgnoreCase("ver")) {
            op = List.of("15", "13", "17");
        } else if (args.length == 5 && args[0].equalsIgnoreCase("pista") && args[1].equalsIgnoreCase("ver")) {
            op = new ArrayList<>(Pista.TEMAS.keySet());
        } else {
            op = List.of();
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        for (String s : op) if (s.startsWith(last)) out.add(s);
        return out;
    }

    // ------------------------------------------------------------------ eventos

    @EventHandler(priority = EventPriority.LOWEST)
    public void alCambiarMano(PlayerSwapHandItemsEvent e) {
        Carrera ca = carreraDe(e.getPlayer());
        if (ca == null) return;
        e.setCancelled(true);
        ca.usar(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void alClic(PlayerInteractEvent e) {
        Carrera ca = carreraDe(e.getPlayer());
        if (ca == null) return;
        e.setCancelled(true);
        ItemStack it = e.getItem();
        if (it != null && it.getType() == Material.RECOVERY_COMPASS && (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK)) {
            ca.pedirReaparecer(e.getPlayer());
            return;
        }
        ca.usar(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void alClicEntidad(PlayerInteractEntityEvent e) {
        Carrera ca = carreraDe(e.getPlayer());
        if (ca == null) return;
        e.setCancelled(true);
        ca.usar(e.getPlayer());
    }

    @EventHandler
    public void alGolpearAire(PlayerAnimationEvent e) {
        Carrera ca = carreraDe(e.getPlayer());
        if (ca != null) ca.usar(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void alBajarse(EntityDismountEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Carrera ca = carreraDe(p);
        if (ca != null && ca.estado != Carrera.Estado.FIN) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void alTirar(PlayerDropItemEvent e) {
        if (carreraDe(e.getPlayer()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void alMoverItem(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p && carreraDe(p) != null) e.setCancelled(true);
    }

    @EventHandler
    public void alSalir(PlayerQuitEvent e) {
        for (Set<UUID> s : colas.values()) s.remove(e.getPlayer().getUniqueId());
        Carrera ca = carreraDe(e.getPlayer());
        if (ca != null) ca.salir(e.getPlayer(), true);
        Previa pv = previas.remove(e.getPlayer().getUniqueId());
        if (pv != null && pv.particulas != null) pv.particulas.cancel();
    }

    @EventHandler
    public void alCambiarMundo(PlayerChangedWorldEvent e) {
        Carrera ca = carreraDe(e.getPlayer());
        if (ca != null && ca.circuito.world() != e.getPlayer().getWorld()) ca.salir(e.getPlayer(), true);
    }
}
