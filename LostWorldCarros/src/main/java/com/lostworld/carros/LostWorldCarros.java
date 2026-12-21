package com.lostworld.carros;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.AbstractHorse;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.RayTraceResult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class LostWorldCarros extends JavaPlugin implements Listener {

    /** Ajustes del modo montura (caballo invisible que mueve el cliente). */
    public static final class Montura {
        public double velocidad = 0.42, escalon = 1.1, salto = 0.55, escala = 0.45, turbo = 1.5, altura;
    }

    private Ajustes ajustes = new Ajustes();
    private Montura montura = new Montura();
    private final Map<String, Modelo> modelos = new LinkedHashMap<>();
    private final List<Carro> carros = new ArrayList<>();
    private final List<Balon> balones = new ArrayList<>();
    private Balon.Ajuste balon = new Balon.Ajuste();
    private Carro.Modo modoPorDefecto = Carro.Modo.SERVIDOR;
    private Packs packs;
    private com.lostworld.carros.rl.RocketLeague rocket;
    private com.lostworld.carros.lobby.Lobby lobby;
    private Lateral lateral;
    private com.lostworld.carros.carrera.Carreras carreras;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        cargar();
        getServer().getPluginManager().registerEvents(this, this);
        packs = new Packs(this);
        getServer().getPluginManager().registerEvents(packs, this);
        rocket = new com.lostworld.carros.rl.RocketLeague(this);
        getServer().getPluginManager().registerEvents(rocket, this);
        getServer().getPluginManager().registerEvents(rocket.menu(), this);
        if (getCommand("rl") != null) {
            getCommand("rl").setExecutor(rocket);
            getCommand("rl").setTabCompleter(rocket);
        }
        lobby = new com.lostworld.carros.lobby.Lobby(this);
        getServer().getPluginManager().registerEvents(lobby, this);
        if (getCommand("lobby") != null) {
            getCommand("lobby").setExecutor(lobby);
            getCommand("lobby").setTabCompleter(lobby);
        }
        carreras = new com.lostworld.carros.carrera.Carreras(this);
        getServer().getPluginManager().registerEvents(carreras, this);
        if (getCommand("carrera") != null) {
            getCommand("carrera").setExecutor(carreras);
            getCommand("carrera").setTabCompleter(carreras);
        }
        lateral = new Lateral(this);
        Obras obras = new Obras(this);
        if (getCommand("construir") != null) getCommand("construir").setExecutor(obras);
        if (!packs.activo()) getLogger().warning("[Pack] Sin resource-pack.url en config.yml: los Lamborghinis se veran como cubos morados.");
        for (World w : Bukkit.getWorlds()) for (Entity e : w.getEntities()) if (e.getScoreboardTags().contains(Carro.TAG)) e.remove();
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Carro c : new ArrayList<>(carros)) {
                try {
                    c.tick();
                } catch (Throwable t) {
                    getLogger().warning("Error moviendo un carro, se quita: " + t);
                    c.quitar();
                }
            }
            chocarCarros();
            if (rocket != null) rocket.tick();
            if (carreras != null) carreras.tick();
            balones.removeIf(b -> !b.valido());
            for (Balon b : balones) {
                try {
                    b.tick(carros);
                } catch (Throwable t) {
                    getLogger().warning("Error con un balon, se quita: " + t);
                    b.quitar();
                }
            }
        }, 1L, 1L);
        getLogger().info(modelos.size() + " modelo(s) de carro: " + modelos.keySet());
        // Minijuegos por salas (LostWorldSalas): Carros Futbol y Rocket League como modo "carros-balon"
        if (getServer().getPluginManager().getPlugin("LostWorldSalas") != null) {
            try {
                if (com.lostworld.carros.salas.PuenteSalas.registrar(this)) getLogger().info("Modo carros-balon registrado en LostWorldSalas.");
            } catch (Throwable t) {
                getLogger().warning("No pude registrarme en LostWorldSalas: " + t);
            }
        }
    }

    @Override
    public void onDisable() {
        if (lateral != null) lateral.apagar();
        if (carreras != null) carreras.apagar();
        if (rocket != null) rocket.apagar();
        if (lobby != null) lobby.borrarEntidades();
        for (Carro c : new ArrayList<>(carros)) c.quitar();
        for (Balon b : balones) b.quitar();
        balones.clear();
    }

    /** Choque simple entre carros (modo servidor): se empujan y rebotan. */
    private void chocarCarros() {
        double rebote = getConfig().getDouble("fisica.choque-carros", 0.5);
        if (rebote <= 0) return;
        for (int i = 0; i < carros.size(); i++) {
            Carro a = carros.get(i);
            if (a.modo != Carro.Modo.SERVIDOR) continue;
            for (int j = i + 1; j < carros.size(); j++) {
                Carro b = carros.get(j);
                if (b.modo != Carro.Modo.SERVIDOR) continue;
                Location pa = a.posicion(), pb = b.posicion();
                if (pa.getWorld() != pb.getWorld()) continue;
                double dx = pb.getX() - pa.getX(), dy = pb.getY() - pa.getY(), dz = pb.getZ() - pa.getZ();
                double alcance = (a.modelo.largo + b.modelo.largo) / 4 + 0.3;
                double d2 = dx * dx + dz * dz;
                if (Math.abs(dy) > 2 || d2 > alcance * alcance || d2 < 1e-6) continue;
                double d = Math.sqrt(d2);
                double nx = dx / d, nz = dz / d;
                double[] va = a.velocidad3(), vb = b.velocidad3();
                double acerc = (va[0] - vb[0]) * nx + (va[2] - vb[2]) * nz;
                double fuerza = Math.max(0.1, acerc * rebote);
                a.empujon(-nx * fuerza, -nz * fuerza);
                b.empujon(nx * fuerza, nz * fuerza);
            }
        }
    }

    /** Si el config.yml del servidor es viejo, se le agregan las claves y modelos nuevos del jar (sin tocar lo que ya hay). */
    private void completarConfig() {
        java.io.File f = new java.io.File(getDataFolder(), "config.yml");
        if (!f.isFile()) return;
        org.bukkit.configuration.file.YamlConfiguration disk = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(f);
        try (java.io.InputStream in = getResource("config.yml")) {
            if (in == null) return;
            org.bukkit.configuration.file.YamlConfiguration def = org.bukkit.configuration.file.YamlConfiguration
                    .loadConfiguration(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            boolean cambio = false;
            for (String k : def.getKeys(true)) {
                if (def.isConfigurationSection(k) || disk.isSet(k)) continue;
                disk.set(k, def.get(k));
                cambio = true;
            }
            if (cambio) {
                disk.save(f);
                getLogger().info("Agregue claves nuevas a config.yml (modelos y opciones).");
            }
        } catch (Exception ex) {
            getLogger().warning("No pude completar config.yml: " + ex.getMessage());
        }
    }

    private void cargar() {
        completarConfig();
        reloadConfig();
        ajustes = Ajustes.leer(getConfig().getConfigurationSection("fisica"));
        Montura m = new Montura();
        ConfigurationSection s = getConfig().getConfigurationSection("montura");
        if (s != null) {
            m.velocidad = s.getDouble("velocidad", m.velocidad);
            m.escalon = s.getDouble("escalon", m.escalon);
            m.salto = s.getDouble("salto", m.salto);
            m.escala = s.getDouble("escala", m.escala);
            m.turbo = s.getDouble("turbo", m.turbo);
        }
        // altura donde el caballo lleva a sus pasajeros (1.44375 bloques a escala 1)
        m.altura = 1.44375 * m.escala + (s == null ? 0 : s.getDouble("ajuste-altura", 0));
        montura = m;
        modoPorDefecto = "montura".equalsIgnoreCase(getConfig().getString("modo", "servidor")) ? Carro.Modo.MONTURA : Carro.Modo.SERVIDOR;
        ajustes.invertirGiro = getConfig().getBoolean("controles.invertir-giro", false);
        ajustes.invertirMarcha = getConfig().getBoolean("controles.invertir-marcha", false);
        balon = Balon.Ajuste.leer(getConfig().getConfigurationSection("balon"));
        modelos.clear();
        ConfigurationSection ms = getConfig().getConfigurationSection("modelos");
        if (ms != null) for (String k : ms.getKeys(false)) {
            ConfigurationSection one = ms.getConfigurationSection(k);
            if (one != null) modelos.put(k.toLowerCase(Locale.ROOT), Modelo.leer(k.toLowerCase(Locale.ROOT), one));
        }
    }

    public Ajustes ajustes() { return ajustes; }

    public Balon.Ajuste balonAjuste() { return balon; }

    public Montura montura() { return montura; }

    void olvidar(Carro c) { carros.remove(c); }

    public Carro carroDe(Entity e) {
        if (e == null || !e.getScoreboardTags().contains(Carro.TAG)) return null;
        for (Carro c : carros) if (c.esParte(e)) return c;
        return null;
    }

    public Map<String, Modelo> modelos() { return modelos; }

    public com.lostworld.carros.rl.RocketLeague rocket() { return rocket; }

    public com.lostworld.carros.lobby.Lobby lobby() { return lobby; }

    public com.lostworld.carros.carrera.Carreras carreras() { return carreras; }

    public Balon crearBalon(Location l) {
        Balon b = new Balon(this, l);
        balones.add(b);
        return b;
    }

    public void quitarBalon(Balon b) {
        if (b == null) return;
        b.quitar();
        balones.remove(b);
    }

    public Carro crear(Modelo m, Carro.Modo modo, Location l) {
        Carro c = new Carro(this, m, modo, l);
        carros.add(c);
        return c;
    }

    // ------------------------------------------------------------------ comandos

    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "ayuda" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("pack")) {
            if (sender instanceof Player p) {
                if (!packs.activo()) p.sendMessage(c("&cNo hay resource-pack.url en config.yml del plugin de carros."));
                else { packs.enviar(p); p.sendMessage(c("&eCargando texturas de los carros...")); }
            }
            return true;
        }
        if (!sub.equals("ayuda") && !sender.hasPermission("lwcarros.admin")) {
            sender.sendMessage(c("&cNo tienes permiso."));
            return true;
        }
        switch (sub) {
            case "crear", "spawn" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Solo en el juego."); return true; }
                String nombre = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : modelos.keySet().stream().findFirst().orElse("");
                Modelo m = modelos.get(nombre);
                if (m == null) { p.sendMessage(c("&cNo existe el modelo &f" + nombre + "&c. Usa &f/carro modelos")); return true; }
                Carro.Modo modo = modoPorDefecto;
                if (args.length > 2) modo = args[2].toLowerCase(Locale.ROOT).startsWith("mon") ? Carro.Modo.MONTURA : Carro.Modo.SERVIDOR;
                Location l = p.getLocation();
                Location donde = l.clone().add(l.getDirection().setY(0).normalize().multiply(m.largo / 2 + 1.5));
                donde.setY(l.getY());
                donde.setPitch(0);
                Carro carro = crear(m, modo, donde);
                p.sendMessage(c("&aCarro &f" + m.nombreBonito + " &acreado (modo &f" + modo.name().toLowerCase(Locale.ROOT) + "&a). Clic derecho para subir."));
                if (args.length > 3 && args[3].equalsIgnoreCase("subir")) carro.subir(p);
            }
            case "subir" -> {
                if (!(sender instanceof Player p)) return true;
                Carro cerca = cercano(p, 8);
                if (cerca == null) p.sendMessage(c("&cNo hay un carro libre cerca."));
                else if (!cerca.subir(p)) p.sendMessage(c("&cEse carro ya tiene conductor."));
            }
            case "quitar" -> {
                if (!(sender instanceof Player p)) return true;
                Carro carro = p.getVehicle() != null ? carroDe(p.getVehicle()) : null;
                if (carro == null) carro = mirando(p);
                if (carro == null) carro = cercano(p, 6);
                if (carro == null) { p.sendMessage(c("&cNo encontre un carro cerca.")); return true; }
                carro.quitar();
                p.sendMessage(c("&aCarro quitado."));
            }
            case "limpiar" -> {
                int n = carros.size() + balones.size();
                for (Carro carro : new ArrayList<>(carros)) carro.quitar();
                for (Balon b : balones) b.quitar();
                balones.clear();
                sender.sendMessage(c("&aQuitados &f" + n + " &acarros y balones."));
            }
            case "balon" -> {
                if (!(sender instanceof Player p)) return true;
                if (args.length > 1 && args[1].equalsIgnoreCase("quitar")) {
                    for (Balon b : balones) b.quitar();
                    balones.clear();
                    p.sendMessage(c("&aBalones quitados."));
                    return true;
                }
                Location l = p.getLocation();
                Location donde = l.clone().add(l.getDirection().setY(0).normalize().multiply(4));
                donde.setY(l.getY() + balon.radio + 0.5);
                balones.add(new Balon(this, donde));
                p.sendMessage(c("&aBalon puesto. &7Golpealo con el carro; esquinas y volteretas pegan mas fuerte."));
            }
            case "modelos", "lista" -> {
                sender.sendMessage(c("&6Modelos: &f" + String.join("&7, &f", modelos.keySet())));
                sender.sendMessage(c("&7Carros en el mundo: &f" + carros.size() + " &7| modo por defecto: &f" + modoPorDefecto.name().toLowerCase(Locale.ROOT)));
            }
            case "modo" -> {
                if (args.length < 2) { sender.sendMessage(c("&eModo actual: &f" + modoPorDefecto.name().toLowerCase(Locale.ROOT) + " &7(/carro modo servidor|montura)")); return true; }
                modoPorDefecto = args[1].toLowerCase(Locale.ROOT).startsWith("mon") ? Carro.Modo.MONTURA : Carro.Modo.SERVIDOR;
                getConfig().set("modo", modoPorDefecto.name().toLowerCase(Locale.ROOT));
                saveConfig();
                sender.sendMessage(c("&aLos carros nuevos usan el modo &f" + modoPorDefecto.name().toLowerCase(Locale.ROOT) + "&a."));
            }
            case "recargar", "reload" -> {
                int n = carros.size();
                for (Carro carro : new ArrayList<>(carros)) carro.quitar();
                for (Balon b : balones) b.quitar();
                balones.clear();
                cargar();
                if (rocket != null) rocket.cargar();
                if (lobby != null) lobby.cargar();
                if (carreras != null) carreras.cargar();
                sender.sendMessage(c("&aConfig recargada. &7(" + n + " carros quitados; crea otros para probar los cambios)"));
            }
            default -> {
                sender.sendMessage(c("&6&lCarros &7- comandos"));
                sender.sendMessage(c("&e/carro crear [modelo] [servidor|montura] &7- pone un carro delante de ti"));
                sender.sendMessage(c("&e/carro subir &7- subir al carro libre mas cercano (o clic derecho)"));
                sender.sendMessage(c("&e/carro quitar &7- quita el carro en el que vas o al que miras"));
                sender.sendMessage(c("&e/carro limpiar &7- quita todos"));
                sender.sendMessage(c("&e/carro balon [quitar] &7- balon estilo Rocket League para probar"));
                sender.sendMessage(c("&e/carro modo servidor|montura &7- forma de manejar por defecto"));
                sender.sendMessage(c("&e/carro modelos &7| &e/carro recargar &7| &e/carro pack &7(volver a cargar las texturas)"));
                sender.sendMessage(c("&7Manejo: &fW/S &7acelerar/frenar, &fA/D &7girar, &fEspacio &7saltar, &fCtrl &7turbo, &fShift &7bajarse"));
                sender.sendMessage(c("&7En el aire: &fEspacio &7otra vez + &fW/A/S/D &7= voltereta (pega mas fuerte al balon)"));
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("crear", "subir", "quitar", "limpiar", "balon", "modo", "modelos", "recargar", "pack", "ayuda"))
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("crear")) {
            for (String s : modelos.keySet()) if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("balon")) {
            out.add("quitar");
        } else if ((args.length == 3 && args[0].equalsIgnoreCase("crear")) || (args.length == 2 && args[0].equalsIgnoreCase("modo"))) {
            out.add("servidor");
            out.add("montura");
        }
        return out;
    }

    private Carro cercano(Player p, double max) {
        Carro mejor = null;
        double d = max * max;
        for (Carro carro : carros) {
            Location l = carro.posicion();
            if (l.getWorld() != p.getWorld()) continue;
            double dd = l.distanceSquared(p.getLocation());
            if (dd < d && carro.conductor() == null) { d = dd; mejor = carro; }
        }
        return mejor;
    }

    private Carro mirando(Player p) {
        RayTraceResult r = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getEyeLocation().getDirection(), 8, 0.3,
                e -> e.getScoreboardTags().contains(Carro.TAG));
        return r == null ? null : carroDe(r.getHitEntity());
    }

    // ------------------------------------------------------------------ eventos

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void alClic(PlayerInteractEntityEvent e) {
        Carro carro = carroDe(e.getRightClicked());
        if (carro == null) return;
        e.setCancelled(true);
        if (!e.getPlayer().hasPermission("lwcarros.usar")) return;
        if (carro.conductor() == e.getPlayer()) return;
        if (!carro.subir(e.getPlayer())) e.getPlayer().sendActionBar(net.kyori.adventure.text.Component.text("§cEse carro ya tiene conductor"));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void alClicAt(PlayerInteractAtEntityEvent e) {
        if (carroDe(e.getRightClicked()) != null) e.setCancelled(true);
    }

    @EventHandler
    public void alBajar(EntityDismountEvent e) {
        if (!(e.getEntity() instanceof Player p)) {
            // las piezas nunca se bajan solas
            if (e.getEntity().getScoreboardTags().contains(Carro.TAG) && carroDe(e.getDismounted()) != null && carroDe(e.getDismounted()).vivo()) e.setCancelled(true);
            return;
        }
        Carro carro = carroDe(e.getDismounted());
        if (carro == null || carro.modo != Carro.Modo.SERVIDOR) return;
        Bukkit.getScheduler().runTask(this, () -> {
            if (p.isOnline() && !p.isInsideVehicle() && carro.vivo()) p.teleport(carro.salida());
        });
    }

    @EventHandler(ignoreCancelled = true)
    public void alAbrir(InventoryOpenEvent e) {
        if (e.getInventory().getHolder() instanceof AbstractHorse h && h.getScoreboardTags().contains(Carro.TAG)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void alDano(EntityDamageEvent e) {
        if (e.getEntity().getScoreboardTags().contains(Carro.TAG)) e.setCancelled(true);
    }

    @EventHandler
    public void alSalir(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (p.getVehicle() != null && carroDe(p.getVehicle()) != null) p.leaveVehicle();
    }

    @EventHandler
    public void alCargar(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) if (en.getScoreboardTags().contains(Carro.TAG) && carroDe(en) == null) en.remove();
    }
}
