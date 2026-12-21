package com.lostworld.carros.rl;

import com.lostworld.carros.LostWorldCarros;
import com.lostworld.carros.Modelo;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Todo el modo Rocket League: arenas, colas, partidos, tienda y menu. */
public final class RocketLeague implements TabExecutor, Listener {

    private final LostWorldCarros plugin;
    private final Datos datos;
    private final Menu menu;

    private final Map<String, ArenaRL> arenas = new LinkedHashMap<>();
    private final Map<String, Efecto> efectos = new LinkedHashMap<>();
    private final Map<String, Pintura> pinturas = new LinkedHashMap<>();
    private final Map<String, Modelo> pintados = new java.util.HashMap<>();
    private final Map<String, Integer> precios = new LinkedHashMap<>();
    private final Map<String, Set<UUID>> colas = new LinkedHashMap<>();
    private final List<PartidoRL> partidos = new ArrayList<>();

    private int minutos = 5, golesParaGanar = 0;
    private int monedasGol = 25, monedasVictoria = 100, monedasPartido = 25, precioDefecto = 1200;
    private Location lobby;
    private boolean itemActivo = true;
    private String itemMaterial = "MINECART";
    private String itemNombre = "&b&lRocket League";
    private int itemRanura = 5;
    private final List<String> itemMundos = new ArrayList<>();
    private NamespacedKey llaveItem;

    public static final List<String> MODOS = List.of("1v1", "2v2", "3v3", "4v4", "5v5");
    private final ParqueRL parque;
    private int monedasParque = 10;

    public RocketLeague(LostWorldCarros plugin) {
        this.plugin = plugin;
        this.datos = new Datos(plugin);
        this.menu = new Menu(plugin, this);
        this.parque = new ParqueRL(plugin, this);
        for (String m : MODOS) colas.put(m, new LinkedHashSet<>());
        cargar();
    }

    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    // ------------------------------------------------------------------ config

    public void cargar() {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("rocket");
        if (s != null) {
            minutos = s.getInt("minutos", 5);
            golesParaGanar = s.getInt("goles-para-ganar", 0);
            monedasGol = s.getInt("monedas-gol", 25);
            monedasVictoria = s.getInt("monedas-victoria", 100);
            monedasPartido = s.getInt("monedas-partido", 25);
            monedasParque = s.getInt("parque.monedas-gol", 10);
            precioDefecto = s.getInt("precio-por-defecto", 1200);
            precios.clear();
            ConfigurationSection pr = s.getConfigurationSection("precios");
            if (pr != null) for (String k : pr.getKeys(false)) precios.put(k.toLowerCase(Locale.ROOT), pr.getInt(k));
            String mundo = s.getString("lobby.mundo", "");
            if (!mundo.isBlank() && Bukkit.getWorld(mundo) != null)
                lobby = new Location(Bukkit.getWorld(mundo), s.getDouble("lobby.x"), s.getDouble("lobby.y"),
                        s.getDouble("lobby.z"), (float) s.getDouble("lobby.yaw"), 0f);
        }
        if (s != null) {
            itemActivo = s.getBoolean("item.activado", true);
            itemMaterial = s.getString("item.material", "MINECART");
            itemNombre = s.getString("item.nombre", "&b&lRocket League");
            itemRanura = s.getInt("item.ranura", 5);
            itemMundos.clear();
            itemMundos.addAll(s.getStringList("item.mundos"));
        }
        if (llaveItem == null) llaveItem = new NamespacedKey(plugin, "item_rl");
        datos.configurar(s);
        efectos.clear();
        efectos.putAll(Efecto.leer(s == null ? null : s.getConfigurationSection("efectos")));
        pinturas.clear();
        pintados.clear();
        pinturas.putAll(Pintura.leer(s == null ? null : s.getConfigurationSection("pinturas")));
        arenas.clear();
        CanchasGrandes.cargarSiExiste();
        File f = new File(plugin.getDataFolder(), "arenas.yml");
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(f);
        for (String k : yml.getKeys(false)) {
            ConfigurationSection one = yml.getConfigurationSection(k);
            if (one != null) arenas.put(k.toLowerCase(Locale.ROOT), ArenaRL.leer(k.toLowerCase(Locale.ROOT), one));
        }
        // un poco despues de arrancar (cuando ya cargaron los mundos): si faltan los estadios, se construyen solos
        Bukkit.getScheduler().runTaskLater(plugin, this::autoGenerar, 100L);
    }

    /** Si todavia no existen los estadios grandes (o quedaron a medias), los construye. */
    private void autoGenerar() {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("rocket.estadios");
        if (s == null || !s.getBoolean("auto", true) || CanchasGrandes.trabajando()) return;
        int cuantas = Math.max(1, Math.min(10, s.getInt("cantidad", 8)));
        int largo = s.getInt("largo", 128), ancho = s.getInt("ancho", 128), alto = s.getInt("alto", 60);
        int hay = 0;
        for (ArenaRL a : arenas.values()) if (a.nombre.startsWith("estadio") && a.lista() && a.largo == largo && a.ancho == ancho && a.alto == alto) hay++;
        ArenaRL pq = arenas.get("parque");
        if (hay >= cuantas && pq != null && pq.lista()) return;
        generarEstadios(Bukkit.getConsoleSender(), cuantas, largo, ancho, alto);
    }

    private void generarEstadios(CommandSender quien, int cuantas, int largo, int ancho, int alto) {
        if (CanchasGrandes.trabajando()) { quien.sendMessage(c("&eYa estoy construyendo, espera.")); return; }
        // las arenas viejas (canchas chicas, "grande*", estadios de otra medida o a medias) ya no sirven: se reemplazan
        for (PartidoRL m : new ArrayList<>(partidos)) m.terminar(null, true);
        parque.cerrar();
        arenas.keySet().removeIf(k -> k.startsWith("grande") || k.startsWith("estadio") || k.equals("parque"));
        guardarArenas();
        ConfigurationSection ps = plugin.getConfig().getConfigurationSection("rocket.parque");
        int[] medidasParque = {ps == null ? 160 : ps.getInt("largo", 160), ps == null ? 128 : ps.getInt("ancho", 128), ps == null ? 60 : ps.getInt("alto", 60)};
        CanchasGrandes.generar(plugin, quien, cuantas, largo, ancho, alto, true, medidasParque, a -> {
            arenas.put(a.nombre, a);
            guardarArenas();
        }, null);
    }

    private void guardarArenas() {
        YamlConfiguration yml = new YamlConfiguration();
        for (ArenaRL a : arenas.values()) a.guardar(yml.createSection(a.nombre));
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            yml.save(new File(plugin.getDataFolder(), "arenas.yml"));
        } catch (IOException e) {
            plugin.getLogger().warning("No pude guardar arenas.yml: " + e.getMessage());
        }
    }

    public void apagar() {
        for (PartidoRL p : new ArrayList<>(partidos)) p.terminar(null, true);
        parque.cerrar();
        datos.guardarTodo();
    }

    // ---------------------------------------------------------------- consultas

    public Datos datos() { return datos; }

    public ParqueRL parque() { return parque; }

    int monedasParque() { return monedasParque; }

    public int partidosActivos() { return partidos.size(); }

    public int estadiosTotales() {
        int n = 0;
        for (ArenaRL a : arenas.values()) if (a.nombre.startsWith("estadio") && a.lista()) n++;
        return n;
    }

    public Menu menu() { return menu; }

    public int minutos() { return minutos; }

    public int golesParaGanar() { return golesParaGanar; }

    public int monedasGol() { return monedasGol; }

    public int monedasVictoria() { return monedasVictoria; }

    public int monedasPartido() { return monedasPartido; }

    public Location lobby() { return lobby; }

    public Map<String, Efecto> efectos() { return efectos; }

    public Efecto efecto(String id) { return id == null ? null : efectos.get(id); }

    public Map<String, Pintura> pinturas() { return pinturas; }

    /** El carro equipado del jugador, ya con la pintura que tenga puesta (o el diseno original). */
    public Modelo modeloDe(Datos.Perfil pf) {
        Modelo base = plugin.modelos().get(pf.carro);
        return base == null ? null : conPintura(base, pf.pintado.get(base.nombre));
    }

    /** El modelo con la pintura dada; null o inexistente = el original. Se guarda en cache. */
    public Modelo conPintura(Modelo base, String pinturaId) {
        Pintura pt = pinturaId == null || pinturaId.isEmpty() ? null : pinturas.get(pinturaId);
        if (pt == null) return base;
        return pintados.computeIfAbsent(base.nombre + ":" + pt.id, k -> base.pintar(pt.id, pt.bloque));
    }

    public Map<String, ArenaRL> arenas() { return arenas; }

    public int precio(String modelo) {
        if (datos.carrosGratis().contains(modelo)) return 0;
        return precios.getOrDefault(modelo, precioDefecto);
    }

    public PartidoRL partidoDe(Player p) {
        for (PartidoRL m : partidos) if (m.tiene(p)) return m;
        return null;
    }

    public int enCola(String modo) {
        Set<UUID> s = colas.get(modo);
        return s == null ? 0 : s.size();
    }

    public boolean estaEnCola(Player p) {
        for (Set<UUID> s : colas.values()) if (s.contains(p.getUniqueId())) return true;
        return false;
    }

    void terminado(PartidoRL p) { partidos.remove(p); }

    // ------------------------------------------------------------------- tick

    public void tick() {
        try {
            parque.tick();
        } catch (Throwable t) {
            plugin.getLogger().warning("Error en el parque libre de Rocket League, se cierra: " + t);
            parque.cerrar();
        }
        for (PartidoRL p : new ArrayList<>(partidos)) {
            try {
                p.tick();
            } catch (Throwable t) {
                plugin.getLogger().warning("Error en un partido de Rocket League, se termina: " + t);
                p.terminar(null, true);
            }
        }
    }

    // ------------------------------------------------------------------- colas

    public void entrarCola(Player p, String modo) {
        if (!colas.containsKey(modo)) { p.sendMessage(c("&cEse modo no existe. Usa 1v1, 2v2, 3v3, 4v4 o 5v5.")); return; }
        if (partidoDe(p) != null) { p.sendMessage(c("&cYa estas en un partido.")); return; }
        if (estadiosTotales() == 0) { p.sendMessage(c("&eLos estadios se estan construyendo, intenta en un minuto. Mientras tanto: &f/rl parque")); return; }
        if (parque.tiene(p)) parque.salir(p, true);
        salirCola(p, false);
        colas.get(modo).add(p.getUniqueId());
        int n = colas.get(modo).size(), hacen = tamano(modo) * 2;
        p.sendMessage(c("&aEntraste a la cola de &f" + modo + " &7(" + n + "/" + hacen + "). &8Mientras esperas puedes ir al &f/rl parque&8."));
        avisarCola(modo);
        intentar(modo);
    }

    public void salirCola(Player p, boolean aviso) {
        boolean estaba = false;
        for (Set<UUID> s : colas.values()) estaba |= s.remove(p.getUniqueId());
        if (estaba && aviso) p.sendMessage(c("&eSaliste de la cola."));
    }

    private void avisarCola(String modo) {
        int n = colas.get(modo).size(), hacen = tamano(modo) * 2;
        for (UUID id : colas.get(modo)) {
            Player o = Bukkit.getPlayer(id);
            if (o != null) o.sendActionBar(net.kyori.adventure.text.Component.text(c("&6Cola " + modo + " &7| &f" + n + "/" + hacen)));
        }
    }

    public static int tamano(String modo) {
        return switch (modo) { case "1v1" -> 1; case "3v3" -> 3; case "4v4" -> 4; case "5v5" -> 5; default -> 2; };
    }

    private void intentar(String modo) {
        int n = tamano(modo);
        Set<UUID> cola = colas.get(modo);
        while (cola.size() >= n * 2) {
            ArenaRL arena = arenaLibre();
            if (arena == null) {
                for (UUID id : cola) {
                    Player o = Bukkit.getPlayer(id);
                    if (o != null) o.sendActionBar(net.kyori.adventure.text.Component.text(c("&ePartido encontrado, esperando un estadio libre...")));
                }
                return;
            }
            List<Player> listos = new ArrayList<>();
            Iterator<UUID> it = cola.iterator();
            while (it.hasNext() && listos.size() < n * 2) {
                Player p = Bukkit.getPlayer(it.next());
                it.remove();
                if (p != null && p.isOnline() && partidoDe(p) == null) listos.add(p);
            }
            if (listos.size() < n * 2) {
                for (Player p : listos) cola.add(p.getUniqueId());
                return;
            }
            List<Player> azul = new ArrayList<>(listos.subList(0, n));
            List<Player> naranja = new ArrayList<>(listos.subList(n, n * 2));
            partidos.add(new PartidoRL(plugin, this, arena, modo, n, azul, naranja));
        }
    }

    private ArenaRL arenaLibre() {
        for (ArenaRL a : arenas.values()) {
            if (!a.nombre.startsWith("estadio") || !a.lista()) continue;   // el parque libre y las canchas viejas no entran en la cola
            boolean ocupada = false;
            for (PartidoRL m : partidos) if (m.arena == a) ocupada = true;
            if (!ocupada) return a;
        }
        return null;
    }

    // ------------------------------------------------------ item de la hotbar

    /** El item que abre el menu de Rocket League, como el balon de los partidos de futbol. */
    public ItemStack item() {
        Material m = Material.matchMaterial(itemMaterial.toUpperCase(Locale.ROOT));
        ItemStack it = new ItemStack(m == null ? Material.MINECART : m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.displayName(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
                    .deserialize(c(itemNombre))
                    .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            meta.lore(List.of(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
                    .deserialize(c("&7Clic derecho para abrir el menu"))
                    .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)));
            meta.getPersistentDataContainer().set(llaveItem, PersistentDataType.BYTE, (byte) 1);
            it.setItemMeta(meta);
        }
        return it;
    }

    private boolean esItem(ItemStack it) {
        if (it == null || it.getItemMeta() == null || llaveItem == null) return false;
        return it.getItemMeta().getPersistentDataContainer().has(llaveItem, PersistentDataType.BYTE);
    }

    private boolean mundoConItem(Player p) {
        return itemActivo && itemMundos.contains(p.getWorld().getName());
    }

    public void darItem(Player p) {
        int r = Math.max(0, Math.min(8, itemRanura));
        ItemStack hay = p.getInventory().getItem(r);
        if (esItem(hay)) return;
        if (hay != null && hay.getType() != Material.AIR) {
            // la ranura esta ocupada por otra cosa: lo dejamos en la primera libre
            p.getInventory().addItem(item());
            return;
        }
        p.getInventory().setItem(r, item());
    }

    public void quitarItem(Player p) {
        for (int i = 0; i < p.getInventory().getSize(); i++)
            if (esItem(p.getInventory().getItem(i))) p.getInventory().setItem(i, null);
    }

    @EventHandler
    public void alEntrarMundo(PlayerChangedWorldEvent e) {
        if (mundoConItem(e.getPlayer())) darItem(e.getPlayer());
        else quitarItem(e.getPlayer());
    }

    @EventHandler
    public void alConectarse(PlayerJoinEvent e) {
        if (mundoConItem(e.getPlayer())) darItem(e.getPlayer());
    }

    @EventHandler
    public void alRevivir(PlayerRespawnEvent e) {
        if (mundoConItem(e.getPlayer())) Bukkit.getScheduler().runTask(plugin, () -> darItem(e.getPlayer()));
    }

    @EventHandler
    public void alUsarItem(PlayerInteractEvent e) {
        if (!esItem(e.getItem())) return;
        if (!e.getAction().name().startsWith("RIGHT")) return;
        e.setCancelled(true);
        menu.principal(e.getPlayer());
    }

    // --------------------------------------------------------------- eventos

    @EventHandler
    public void alSalir(PlayerQuitEvent e) {
        salirCola(e.getPlayer(), false);
        parque.salir(e.getPlayer(), false);
        PartidoRL m = partidoDe(e.getPlayer());
        if (m != null) m.salir(e.getPlayer(), true);
    }

    // -------------------------------------------------------------- comandos

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "menu" -> {
                if (sender instanceof Player p) menu.principal(p);
                else sender.sendMessage("Solo en el juego.");
            }
            case "lobby" -> {
                if (!(sender instanceof Player p)) return true;
                if (partidoDe(p) != null) { p.sendMessage(c("&cEstas en un partido. Sal primero con /rl salir.")); return true; }
                salirCola(p, false);
                if (parque.tiene(p)) parque.salir(p, false);
                if (lobby != null && lobby.getWorld() != null) p.teleport(lobby);
                else p.sendMessage(c("&eAun no hay lobby de Carros Futbol (el admin lo pone parado con &f/rl arena lobby&e)."));
                Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) menu.principal(p); }, 10L);
            }
            case "jugar" -> {
                if (!(sender instanceof Player p)) return true;
                String modo = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "2v2";
                entrarCola(p, modo);
            }
            case "salir" -> {
                if (!(sender instanceof Player p)) return true;
                PartidoRL m = partidoDe(p);
                if (m != null) m.salir(p, true);
                else if (parque.tiene(p)) parque.salir(p, true);
                else salirCola(p, true);
            }
            case "parque" -> {
                if (!(sender instanceof Player p)) return true;
                if (partidoDe(p) != null) { p.sendMessage(c("&cEstas en un partido. Sal primero con /rl salir.")); return true; }
                salirCola(p, false);
                parque.entrar(p);
            }
            case "tienda" -> {
                if (sender instanceof Player p) menu.tiendaCarros(p, 0);
            }
            case "efectos" -> {
                if (sender instanceof Player p) menu.tiendaEfectos(p);
            }
            case "monedas" -> {
                if (args.length > 1) {
                    Player o = Bukkit.getPlayerExact(args[1]);
                    if (o == null) { sender.sendMessage(c("&cEse jugador no esta conectado.")); return true; }
                    sender.sendMessage(c("&6" + o.getName() + " &7tiene &f" + datos.de(o).monedas + " &7monedas."));
                } else if (sender instanceof Player p) {
                    p.sendMessage(c("&6Tienes &f" + datos.de(p).monedas + " &6monedas."));
                }
            }
            case "top" -> {
                sender.sendMessage(c("&6&lTop Rocket League"));
                int i = 1;
                for (Datos.Perfil pf : datos.top(10)) {
                    String nom = Bukkit.getOfflinePlayer(pf.id).getName();
                    sender.sendMessage(c(" &e" + (i++) + ". &f" + (nom == null ? "?" : nom) + " &7- " + pf.victorias + " victorias, " + pf.goles + " goles"));
                }
            }
            case "dar" -> {
                if (!sender.hasPermission("lwcarros.admin")) { sender.sendMessage(c("&cNo tienes permiso.")); return true; }
                if (args.length < 3) { sender.sendMessage(c("&e/rl dar <jugador> <monedas>")); return true; }
                Player o = Bukkit.getPlayerExact(args[1]);
                if (o == null) { sender.sendMessage(c("&cEse jugador no esta conectado.")); return true; }
                int n;
                try { n = Integer.parseInt(args[2]); } catch (NumberFormatException ex) { sender.sendMessage(c("&cEso no es un numero.")); return true; }
                Datos.Perfil pf = datos.de(o);
                pf.monedas += n;
                datos.guardarTodo();
                sender.sendMessage(c("&aListo: &f" + o.getName() + " &atiene &f" + pf.monedas + " &amonedas."));
                o.sendMessage(c("&6Recibiste &f" + n + " &6monedas."));
            }
            case "pinturas", "pintura" -> {
                if (args.length >= 5 && sender.hasPermission("lwcarros.admin")) {
                    // /rl pintura <jugador> <carro> <pintura> dar|quitar
                    Player o = Bukkit.getPlayerExact(args[1]);
                    if (o == null) { sender.sendMessage(c("&cEse jugador no esta conectado.")); return true; }
                    String carro = args[2].toLowerCase(Locale.ROOT), pin = args[3].toLowerCase(Locale.ROOT);
                    if (!plugin.modelos().containsKey(carro) || !pinturas.containsKey(pin)) { sender.sendMessage(c("&cCarro o pintura que no existe.")); return true; }
                    Datos.Perfil pf = datos.de(o);
                    if (args[4].equalsIgnoreCase("quitar")) {
                        pf.pinturas.remove(Pintura.clave(carro, pin));
                        if (pin.equals(pf.pintado.get(carro))) pf.pintado.remove(carro);
                    } else {
                        pf.pinturas.add(Pintura.clave(carro, pin));
                    }
                    datos.guardarTodo();
                    sender.sendMessage(c("&aListo."));
                } else if (sender instanceof Player p) {
                    menu.tiendaPinturas(p);
                }
            }
            case "item" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Solo en el juego."); return true; }
                String que = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "dar";
                switch (que) {
                    case "aqui" -> {
                        if (!sender.hasPermission("lwcarros.admin")) { sender.sendMessage(c("&cNo tienes permiso.")); return true; }
                        String w = p.getWorld().getName();
                        if (!itemMundos.contains(w)) itemMundos.add(w);
                        itemActivo = true;
                        plugin.getConfig().set("rocket.item.activado", true);
                        plugin.getConfig().set("rocket.item.mundos", itemMundos);
                        plugin.saveConfig();
                        for (Player o : Bukkit.getWorld(w).getPlayers()) darItem(o);
                        sender.sendMessage(c("&aListo: en el mundo &f" + w + " &atodos tienen el item de Rocket League en la ranura &f" + (itemRanura + 1) + "&a."));
                    }
                    case "quitar" -> {
                        if (!sender.hasPermission("lwcarros.admin")) { sender.sendMessage(c("&cNo tienes permiso.")); return true; }
                        String w = p.getWorld().getName();
                        itemMundos.remove(w);
                        plugin.getConfig().set("rocket.item.mundos", itemMundos);
                        plugin.saveConfig();
                        for (Player o : Bukkit.getWorld(w).getPlayers()) quitarItem(o);
                        sender.sendMessage(c("&aQuitado el item en &f" + w + "&a."));
                    }
                    default -> {
                        darItem(p);
                        p.sendMessage(c("&aAhi tienes el item. &7Clic derecho para abrir el menu."));
                    }
                }
            }
            case "arena" -> arena(sender, args);
            case "recargar" -> {
                if (!sender.hasPermission("lwcarros.admin")) { sender.sendMessage(c("&cNo tienes permiso.")); return true; }
                cargar();
                sender.sendMessage(c("&aRocket League recargado. &7Arenas: " + arenas.size()));
            }
            default -> {
                sender.sendMessage(c("&6&lRocket League"));
                sender.sendMessage(c("&e/rl &7- abre el menu"));
                sender.sendMessage(c("&e/rl jugar 1v1|2v2|3v3|4v4|5v5 &7- entrar a la cola (estadios grandes)"));
                sender.sendMessage(c("&e/rl parque &7- parque libre: estadio abierto sin cola ni reloj"));
                sender.sendMessage(c("&e/rl salir &7- salir de la cola o del partido"));
                sender.sendMessage(c("&e/rl tienda &7| &e/rl pinturas &7| &e/rl efectos &7| &e/rl monedas &7| &e/rl top"));
                sender.sendMessage(c("&e/rl item &7- te da el item que abre el menu"));
                if (sender.hasPermission("lwcarros.admin")) {
                    sender.sendMessage(c("&e/rl item aqui &7- que todos lo tengan en este mundo (tu lobby)"));
                    sender.sendMessage(c("&e/rl arena crear|lista|borrar|tp &7| &e/rl dar &7| &e/rl recargar"));
                }
            }
        }
        return true;
    }

    private void arena(CommandSender sender, String[] args) {
        if (!sender.hasPermission("lwcarros.admin")) { sender.sendMessage(c("&cNo tienes permiso.")); return; }
        String que = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "lista";
        switch (que) {
            case "crear" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Solo en el juego."); return; }
                if (args.length < 3) { sender.sendMessage(c("&e/rl arena crear <nombre> [largo ancho alto] &7- parate en el centro de la arena, mirando hacia un arco")); return; }
                String nombre = args[2].toLowerCase(Locale.ROOT);
                ArenaRL a = new ArenaRL(nombre);
                Location l = p.getLocation();
                a.mundo = l.getWorld().getName();
                a.cx = l.getBlockX() + 0.5;
                a.cy = l.getBlockY();
                a.cz = l.getBlockZ() + 0.5;
                a.largo = args.length > 3 ? entero(args[3], 80) : 80;
                a.ancho = args.length > 4 ? entero(args[4], 56) : 56;
                a.alto = args.length > 5 ? entero(args[5], 14) : 14;
                org.bukkit.util.Vector d = l.getDirection();
                a.eje = Math.abs(d.getX()) >= Math.abs(d.getZ()) ? 'X' : 'Z';
                arenas.put(nombre, a);
                guardarArenas();
                sender.sendMessage(c("&aArena &f" + nombre + " &aguardada. &7Eje " + a.eje + ", " + a.largo + "x" + a.ancho + "x" + a.alto));
                sender.sendMessage(c("&7El arco azul queda hacia " + (a.eje == 'X' ? "-X" : "-Z") + " y el naranja hacia " + (a.eje == 'X' ? "+X" : "+Z") + "."));
            }
            case "generar" -> {
                // /rl arena generar [cuantas] [largo ancho alto]: estadios grandes (+ parque libre) en un mundo vacio propio
                int n = args.length > 2 ? Math.max(1, Math.min(10, entero(args[2], 8))) : 8;
                int largo = args.length > 3 ? Math.max(80, Math.min(240, entero(args[3], 128))) : 128;
                int ancho = args.length > 4 ? Math.max(60, Math.min(200, entero(args[4], 128))) : 128;
                int alto = args.length > 5 ? Math.max(20, Math.min(120, entero(args[5], 60))) : 60;
                generarEstadios(sender, n, largo, ancho, alto);
            }
            case "borrar" -> {
                if (args.length < 3) { sender.sendMessage(c("&e/rl arena borrar <nombre>")); return; }
                if (arenas.remove(args[2].toLowerCase(Locale.ROOT)) == null) sender.sendMessage(c("&cNo existe esa arena."));
                else { guardarArenas(); sender.sendMessage(c("&aArena borrada.")); }
            }
            case "tp" -> {
                if (!(sender instanceof Player p) || args.length < 3) return;
                ArenaRL a = arenas.get(args[2].toLowerCase(Locale.ROOT));
                if (a == null || !a.lista()) { sender.sendMessage(c("&cNo existe esa arena o falta su mundo.")); return; }
                p.teleport(a.centro());
            }
            case "lobby" -> {
                if (!(sender instanceof Player p)) return;
                Location l = p.getLocation();
                plugin.getConfig().set("rocket.lobby.mundo", l.getWorld().getName());
                plugin.getConfig().set("rocket.lobby.x", l.getX());
                plugin.getConfig().set("rocket.lobby.y", l.getY());
                plugin.getConfig().set("rocket.lobby.z", l.getZ());
                plugin.getConfig().set("rocket.lobby.yaw", l.getYaw());
                plugin.saveConfig();
                lobby = l;
                sender.sendMessage(c("&aListo: aqui vuelven los jugadores al terminar el partido."));
            }
            default -> {
                sender.sendMessage(c("&6Arenas de Rocket League: &f" + arenas.size()));
                for (ArenaRL a : arenas.values())
                    sender.sendMessage(c(" &e" + a.nombre + " &7- " + a.mundo + " (" + (int) a.cx + " " + (int) a.cy + " " + (int) a.cz
                            + ") eje " + a.eje + " " + a.largo + "x" + a.ancho + "x" + a.alto + (a.lista() ? "" : " &c[falta el mundo]")));
                sender.sendMessage(c("&7/rl arena crear <nombre> [largo ancho alto] &8| &7borrar &8| &7tp &8| &7lobby"));
                sender.sendMessage(c("&7/rl arena generar [cuantas largo ancho alto] &8- &78 estadios 128x128x60 con tema + parque libre, hechos solos"));
            }
        }
    }

    private static int entero(String s, int def) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return def; }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1)
            for (String s : List.of("jugar", "parque", "salir", "tienda", "efectos", "monedas", "top", "item", "arena", "dar", "recargar"))
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        else if (args.length == 2 && args[0].equalsIgnoreCase("jugar")) out.addAll(MODOS);
        else if (args.length == 2 && args[0].equalsIgnoreCase("item")) out.addAll(List.of("aqui", "quitar", "dar"));
        else if (args.length == 2 && args[0].equalsIgnoreCase("arena"))
            out.addAll(List.of("crear", "generar", "borrar", "tp", "lobby", "lista"));
        return out;
    }

    public World mundoDe(ArenaRL a) { return a.world(); }

    public LostWorldCarros plugin() { return plugin; }

    public Map<String, Modelo> modelos() { return plugin.modelos(); }
}
