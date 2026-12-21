package com.lostworld.ww2armas;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Armas de la WW2.
 * Controles invertidos (por defecto): clic derecho (mantener) dispara, F apunta, clic izquierdo recarga.
 * Controles clasicos: clic izquierdo dispara, clic derecho (mantener) apunta, F recarga.
 * Las animaciones de apuntar y recargar cambian el modelo del item (estado en custom_model_data).
 */
public final class WW2ArmasPlugin extends JavaPlugin {
    /** Estado por jugador. */
    public static final class Estado {
        public int ultimoDisparo = -1000;
        public int ultimoClic = -1000;     // ultimo evento de clic derecho (disparo)
        public int ultimoRecClic = -1000;  // ultimo clic izquierdo (recargar)
        public int ultimoApuntar = -1000;  // modo clasico: ultimo clic derecho
        public int ultimoToggle = -1000;   // modo invertido: ultimo cambio de apuntar
        public int aimInicio, aimTiempo;
        public boolean apuntando;
        public String overlay = "";
        public int recargaInicio, recargaTotal;
        public BukkitTask recarga, rafaga, fuego;
        public String recargandoId;
    }

    private final Map<UUID, Estado> estados = new HashMap<>();
    /** Jugadores a los que les pusimos Haste IV para que no se vea el golpe al disparar. */
    private final Set<UUID> sinGolpe = new HashSet<>();
    private ArmaRegistro registro;
    private Items items;
    private Combate combate;
    private NamespacedKey kZoom;
    private final Map<String, ItemStack> cascos = new HashMap<>();
    private int tick;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        registro = new ArmaRegistro(this);
        registro.cargar();
        items = new Items(this);
        com.lostworld.ww2armas.api.ArmasApi.init(this);
        combate = new Combate(this);
        kZoom = new NamespacedKey(this, "apuntar");
        getServer().getPluginManager().registerEvents(new ArmaListener(this), this);
        Comando c = new Comando(this);
        getCommand("armas").setExecutor(c);
        getCommand("armas").setTabCompleter(c);
        new BukkitRunnable() {
            @Override public void run() { vigilar(); }
        }.runTaskTimer(this, 2, 2);
        // Quita el manotazo al disparar: con Haste IV el golpe dura 1 tick (6 - 5) y el cliente no lo dibuja.
        new BukkitRunnable() {
            @Override public void run() { quitarGolpe(); }
        }.runTaskTimer(this, 4, 4);
        getLogger().info(registro.todas().size() + " armas cargadas.");
    }

    @Override
    public void onDisable() {
        com.lostworld.ww2armas.api.ArmasApi.cerrar();
        for (Player p : Bukkit.getOnlinePlayers()) {
            limpiar(p);
            if (sinGolpe.remove(p.getUniqueId())) p.removePotionEffect(PotionEffectType.HASTE);
        }
    }

    public void recargarTodo() {
        reloadConfig();
        registro.cargar();
    }

    public ArmaRegistro registro() { return registro; }
    public Items items() { return items; }
    private final java.util.Set<java.util.UUID> municionInventario = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Jugadores que gastan municion del inventario aunque la config global sea infinita (lo usa el Battle Royale). */
    public java.util.Set<java.util.UUID> municionInventario() { return municionInventario; }
    public Combate combate() { return combate; }
    public Estado estado(Player p) { return estados.computeIfAbsent(p.getUniqueId(), k -> new Estado()); }
    public Estado estadoSiExiste(Player p) { return estados.get(p.getUniqueId()); }
    public boolean invertido() { return !"clasico".equalsIgnoreCase(getConfig().getString("controles.modo", "invertido")); }

    public String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    public boolean mundoPermitido(Player p) {
        var l = getConfig().getStringList("mundos");
        return l.isEmpty() || l.contains(p.getWorld().getName());
    }

    // ------------------------------------------------------------ apuntar

    /** Mira efectiva del arma: la puesta por el jugador o la fija del francotirador ("" si no tiene). */
    public String miraDe(Arma a, ItemStack it) {
        String m = items.mira(it);
        return m.isEmpty() ? a.miraFija : m;
    }

    public double factorMira(String mira) {
        return switch (mira) {
            case "x2" -> 0.7;
            case "x3" -> 0.5;
            case "x4" -> 0.4;
            case "x6" -> 0.3;
            default -> 1.0;
        };
    }

    public boolean apuntadoListo(Estado e) { return e.apuntando && tick - e.aimInicio >= e.aimTiempo; }
    public int tickActual() { return tick; }

    public void apuntar(Player p, Arma a, ItemStack item) {
        Estado e = estado(p);
        e.ultimoApuntar = Bukkit.getCurrentTick();
        if (e.apuntando || e.recarga != null) return;
        e.apuntando = true;
        e.aimInicio = tick;
        e.aimTiempo = a.apuntarTiempo;
        items.setEstado(item, "apuntar");
        p.getInventory().setItemInMainHand(item);
        String mira = miraDe(a, item);
        // Velocidad: calibre grande = mas lento; con mira casi inmovil. El zoom sale de la velocidad (max 2x).
        double m = mira.isEmpty() ? a.apuntarVel : Math.min(a.apuntarVel, 0.1);
        AttributeInstance at = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (at != null) {
            quitarZoom(at);
            at.addTransientModifier(new AttributeModifier(kZoom, m - 1.0, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
        }
        if (!mira.isEmpty()) mostrarOverlay(p, mira);
    }

    public void dejarDeApuntar(Player p) {
        Estado e = estados.get(p.getUniqueId());
        if (e == null || !e.apuntando) return;
        e.apuntando = false;
        AttributeInstance at = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (at != null) quitarZoom(at);
        quitarOverlay(p);
        ItemStack it = p.getInventory().getItemInMainHand();
        if (items.idDe(it) != null && items.estado(it).equals("apuntar")) {
            items.setEstado(it, "");
            p.getInventory().setItemInMainHand(it);
        }
    }

    private void quitarZoom(AttributeInstance at) {
        for (AttributeModifier m : at.getModifiers()) if (m.getKey().equals(kZoom)) at.removeModifier(m);
    }

    // ------------------------------------------------------------ mira telescopica (overlay de camara)

    /** Pone un casco falso solo en el cliente del jugador; su equippable trae el overlay de la mira. */
    private void mostrarOverlay(Player p, String mira) {
        Estado e = estado(p);
        ItemStack casco = cascos.computeIfAbsent(mira, k -> {
            ItemStack it = new ItemStack(Material.PAPER);
            ItemMeta m = it.getItemMeta();
            EquippableComponent eq = m.getEquippable();
            eq.setSlot(EquipmentSlot.HEAD);
            eq.setCameraOverlay(new NamespacedKey("ww2", "misc/scope_" + k));
            eq.setSwappable(false);
            m.setEquippable(eq);
            m.setItemModel(new NamespacedKey("ww2", "vacio"));
            it.setItemMeta(m);
            return it;
        });
        e.overlay = mira;
        p.sendEquipmentChange(p, EquipmentSlot.HEAD, casco);
    }

    private void quitarOverlay(Player p) {
        Estado e = estados.get(p.getUniqueId());
        if (e == null || e.overlay.isEmpty()) return;
        e.overlay = "";
        ItemStack real = p.getInventory().getHelmet();
        p.sendEquipmentChange(p, EquipmentSlot.HEAD, real == null ? new ItemStack(Material.AIR) : real);
    }

    // ------------------------------------------------------------ vigilancia, action bar

    private void vigilar() {
        tick += 2;
        int now = Bukkit.getCurrentTick();
        int ventana = getConfig().getInt("apuntar.ventana", 6);
        boolean inv = invertido();
        boolean hud = getConfig().getBoolean("hud.activado", true);
        Iterator<Map.Entry<UUID, Estado>> it = estados.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Estado> en = it.next();
            Estado e = en.getValue();
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null || !p.isOnline()) { it.remove(); continue; }
            ItemStack mano = p.getInventory().getItemInMainHand();
            Arma a = registro.get(items.idDe(mano));
            if (e.apuntando) {
                boolean fuera = a == null || (!inv && now - e.ultimoApuntar > ventana);
                if (fuera) dejarDeApuntar(p);
                else if (!e.overlay.isEmpty() && tick % 20 == 0) mostrarOverlay(p, e.overlay);
            }
            if (hud && a != null && a.clase != Arma.Clase.CUERPO) p.sendActionBar(Hud.barra(this, p, a, mano, e));
        }
        if (hud) {   // jugadores con arma que aun no tienen estado
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (estados.containsKey(p.getUniqueId())) continue;
                ItemStack mano = p.getInventory().getItemInMainHand();
                Arma a = registro.get(items.idDe(mano));
                if (a != null && a.clase != Arma.Clase.CUERPO) p.sendActionBar(Hud.barra(this, p, a, mano, estado(p)));
            }
        }
    }

    public static Component legacy(String s) { return LegacyComponentSerializer.legacySection().deserialize(s); }

    private void quitarGolpe() {
        boolean activo = getConfig().getBoolean("animacion.sin-golpe", true);
        for (Player p : Bukkit.getOnlinePlayers()) {
            Arma a = registro.get(items.idDe(p.getInventory().getItemInMainHand()));
            boolean quiere = activo && a != null && a.clase != Arma.Clase.CUERPO;
            if (quiere) {
                PotionEffect cur = p.getPotionEffect(PotionEffectType.HASTE);
                if (cur == null || cur.getAmplifier() < 4 || (cur.getAmplifier() == 4 && cur.getDuration() < 12)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 24, 4, true, false, false));
                    sinGolpe.add(p.getUniqueId());
                }
            } else if (sinGolpe.remove(p.getUniqueId())) {
                PotionEffect cur = p.getPotionEffect(PotionEffectType.HASTE);
                if (cur != null && cur.getAmplifier() == 4 && cur.isAmbient()) p.removePotionEffect(PotionEffectType.HASTE);
            }
        }
    }

    /** Cancela apuntar, recargas y rafagas, y deja el modelo en reposo. */
    public void limpiar(Player p) {
        Estado e = estados.get(p.getUniqueId());
        if (e != null) {
            if (e.recarga != null) { e.recarga.cancel(); e.recarga = null; }
            if (e.rafaga != null) { e.rafaga.cancel(); e.rafaga = null; }
            if (e.fuego != null) { e.fuego.cancel(); e.fuego = null; }
            e.recargandoId = null;
        }
        dejarDeApuntar(p);
        ItemStack it = p.getInventory().getItemInMainHand();
        if (items.idDe(it) != null && !items.estado(it).isEmpty()) { items.setEstado(it, ""); p.getInventory().setItemInMainHand(it); }
    }

    public void olvidar(Player p) { estados.remove(p.getUniqueId()); sinGolpe.remove(p.getUniqueId()); }
}
