package com.lostworld.ww2armas;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.UUID;

public final class ArmaListener implements Listener {
    private static final UUID PACK_ID = UUID.fromString("7b0f3c1e-5a52-4f2b-9a0e-3d1c2b4a5e61");
    private final WW2ArmasPlugin plugin;
    private final Items items;
    private final Combate combate;

    public ArmaListener(WW2ArmasPlugin plugin) {
        this.plugin = plugin;
        this.items = plugin.items();
        this.combate = plugin.combate();
    }

    private Arma arma(ItemStack it) { return plugin.registro().get(items.idDe(it)); }

    private boolean puede(Player p) {
        return p.getGameMode() != GameMode.SPECTATOR && p.hasPermission("ww2armas.usar") && plugin.mundoPermitido(p);
    }

    // ------------------------------------------------------------ clics

    @EventHandler(priority = EventPriority.HIGH)
    public void alClic(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action ac = e.getAction();
        if (ac == Action.PHYSICAL) return;
        Player p = e.getPlayer();
        ItemStack it = p.getInventory().getItemInMainHand();
        Arma a = arma(it);
        if (a == null || !puede(p)) return;
        boolean izq = ac == Action.LEFT_CLICK_AIR || ac == Action.LEFT_CLICK_BLOCK;
        if (izq) {
            if (a.clase == Arma.Clase.CUERPO) return;
            e.setCancelled(true);
            clicIzquierdo(p, it, a);
        } else {
            e.setUseInteractedBlock(Event.Result.DENY);
            clicDerecho(p, it, a);
        }
    }

    /** Clic derecho sobre una entidad: tambien cuenta (si no, no dispararias apuntando a alguien). */
    @EventHandler(priority = EventPriority.HIGH)
    public void alInteractuarEntidad(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        ItemStack it = p.getInventory().getItemInMainHand();
        Arma a = arma(it);
        if (a == null || a.clase == Arma.Clase.CUERPO) return;
        e.setCancelled(true);
        if (puede(p)) clicDerecho(p, it, a);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void alGolpear(EntityDamageByEntityEvent e) {
        if (combate.danando || !(e.getDamager() instanceof Player p)) return;
        ItemStack it = p.getInventory().getItemInMainHand();
        Arma a = arma(it);
        if (a == null || a.clase == Arma.Clase.CUERPO) return;
        e.setCancelled(true);
        if (puede(p)) clicIzquierdo(p, it, a);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void alRomper(BlockDamageEvent e) {
        Arma a = arma(e.getPlayer().getInventory().getItemInMainHand());
        if (a != null && a.clase != Arma.Clase.CUERPO) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void alRomperBloque(BlockBreakEvent e) {
        Arma a = arma(e.getPlayer().getInventory().getItemInMainHand());
        if (a != null && a.clase != Arma.Clase.CUERPO) e.setCancelled(true);
    }

    /** Izquierdo: invertido = recargar; clasico = disparar. */
    private void clicIzquierdo(Player p, ItemStack it, Arma a) {
        if (!puede(p)) return;
        if (plugin.invertido()) {
            WW2ArmasPlugin.Estado st = plugin.estado(p);
            int now = Bukkit.getCurrentTick();
            if (now - st.ultimoRecClic < 8) return;   // un clic puede llegar por varios eventos
            st.ultimoRecClic = now;
            if (a.usaCargador()) recargar(p, it, a);
        } else atacar(p, it, a);
    }

    /** Derecho: invertido = disparar (mantener = fuego continuo); clasico = apuntar (mantener). */
    private void clicDerecho(Player p, ItemStack it, Arma a) {
        if (!puede(p)) return;
        if (a.clase == Arma.Clase.GRANADA) { atacar(p, it, a); return; }
        if (!plugin.invertido()) {
            if (a.puedeApuntar()) plugin.apuntar(p, a, it);
            return;
        }
        WW2ArmasPlugin.Estado st = plugin.estado(p);
        int now = Bukkit.getCurrentTick();
        boolean nuevo = now - st.ultimoClic > 6;   // el cliente repite el clic cada 4 ticks mientras se mantiene
        st.ultimoClic = now;
        if (a.modo.equals("auto")) {
            if (st.fuego == null && st.rafaga == null && st.recarga == null) fuegoContinuo(p, a, st);
        } else if (nuevo) atacar(p, it, a);
    }

    // ------------------------------------------------------------ disparar

    /** Fuego continuo mientras se mantiene el clic derecho (dispara segun la cadencia del arma). */
    private void fuegoContinuo(Player p, Arma a, WW2ArmasPlugin.Estado st) {
        st.fuego = new BukkitRunnable() {
            boolean vacioAvisado;
            @Override public void run() {
                int now = Bukkit.getCurrentTick();
                ItemStack cur = p.getInventory().getItemInMainHand();
                if (!p.isOnline() || p.isDead() || arma(cur) != a || now - st.ultimoClic > 5 || st.recarga != null) {
                    cancel(); st.fuego = null; return;
                }
                if (now - st.ultimoDisparo < a.cadencia) return;
                if (items.balas(cur) <= 0) {
                    if (!vacioAvisado) {
                        vacioAvisado = true;
                        p.playSound(p.getLocation(), "block.dispenser.fail", 0.8f, 1.5f);
                        if (plugin.getConfig().getBoolean("municion.recarga-automatica", false)) recargar(p, cur, a);
                    }
                    return;
                }
                st.ultimoDisparo = now;
                tirar(p, a, st);
            }
        }.runTaskTimer(plugin, 0, 1);
    }

    private void atacar(Player p, ItemStack it, Arma a) {
        WW2ArmasPlugin.Estado st = plugin.estado(p);
        int now = Bukkit.getCurrentTick();
        if (st.recarga != null || st.rafaga != null) return;
        if (now - st.ultimoDisparo < a.cadencia) return;

        if (a.clase == Arma.Clase.GRANADA) {
            st.ultimoDisparo = now;
            combate.lanzar(p, a, 1.1);
            if (p.getGameMode() != GameMode.CREATIVE) {
                it.setAmount(it.getAmount() - 1);
                p.getInventory().setItemInMainHand(it.getAmount() > 0 ? it : null);
            }
            return;
        }
        if (items.balas(it) <= 0) {
            p.playSound(p.getLocation(), "block.dispenser.fail", 0.8f, 1.5f);
            if (plugin.getConfig().getBoolean("municion.recarga-automatica", false)) recargar(p, it, a);
            return;
        }
        st.ultimoDisparo = now;
        tirar(p, a, st);
        if (!plugin.invertido() && a.rafaga > 1) {
            final int[] restantes = {a.rafaga - 1};
            st.rafaga = new BukkitRunnable() {
                @Override public void run() {
                    ItemStack cur = p.getInventory().getItemInMainHand();
                    Arma ca = arma(cur);
                    if (!p.isOnline() || ca != a || items.balas(cur) <= 0 || st.recarga != null || restantes[0]-- <= 0) {
                        cancel(); st.rafaga = null; return;
                    }
                    st.ultimoDisparo = Bukkit.getCurrentTick();
                    tirar(p, a, st);
                    if (restantes[0] <= 0) { cancel(); st.rafaga = null; }
                }
            }.runTaskTimer(plugin, a.cadencia, a.cadencia);
        }
    }

    /** Un disparo: gasta una bala, suena y lanza. Sin particulas en la boca ni sacudida de camara. */
    private void tirar(Player p, Arma a, WW2ArmasPlugin.Estado st) {
        ItemStack it = p.getInventory().getItemInMainHand();
        int b = items.balas(it) - 1;
        items.setBalas(it, b);
        p.getInventory().setItemInMainHand(it);
        combate.sonido(p, a);
        switch (a.clase) {
            case COHETE -> combate.cohete(p, a);
            case LLAMAS -> combate.llamas(p, a);
            default -> {
                boolean listo = plugin.apuntadoListo(st);
                double disp = listo ? a.dispersionApuntando * plugin.factorMira(plugin.miraDe(a, it))
                        : (st.apuntando ? a.dispersion * 0.85 : a.dispersion);
                combate.disparar(p, a, disp, listo ? a.apuntarDano : 1.0);
            }
        }
    }

    // ------------------------------------------------------------ F: apuntar (invertido) o recargar (clasico)

    @EventHandler(priority = EventPriority.HIGH)
    public void alCambiarMano(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        ItemStack it = p.getInventory().getItemInMainHand();
        Arma a = arma(it);
        if (a == null) return;
        e.setCancelled(true);
        if (!puede(p)) return;
        if (!plugin.invertido()) {
            if (a.usaCargador()) recargar(p, it, a);
            return;
        }
        if (!a.puedeApuntar()) return;
        WW2ArmasPlugin.Estado st = plugin.estado(p);
        int now = Bukkit.getCurrentTick();
        if (now - st.ultimoToggle < plugin.getConfig().getInt("apuntar.enfriamiento", 10)) return;   // sin spam
        if (st.recarga != null) return;
        st.ultimoToggle = now;
        if (st.apuntando) plugin.dejarDeApuntar(p);
        else plugin.apuntar(p, a, it);
    }

    private void recargar(Player p, ItemStack it, Arma a) {
        WW2ArmasPlugin.Estado st = plugin.estado(p);
        if (st.recarga != null) return;
        if (items.balas(it) >= a.cargador) { p.sendActionBar(Component.text(plugin.color(plugin.getConfig().getString("mensajes.cargador-lleno", "")))); return; }
        boolean inventario = ("inventario".equalsIgnoreCase(plugin.getConfig().getString("municion.modo", "infinita")) || plugin.municionInventario().contains(p.getUniqueId()))
                && !a.municion.isEmpty() && p.getGameMode() != GameMode.CREATIVE;
        if (inventario && contar(p, a.municion) <= 0) {
            p.sendActionBar(Component.text(plugin.color(plugin.getConfig().getString("mensajes.sin-municion", ""))));
            p.playSound(p.getLocation(), "block.dispenser.fail", 0.8f, 1.5f);
            return;
        }
        if (st.rafaga != null) { st.rafaga.cancel(); st.rafaga = null; }
        if (st.fuego != null) { st.fuego.cancel(); st.fuego = null; }
        plugin.dejarDeApuntar(p);
        it = p.getInventory().getItemInMainHand();
        st.recargandoId = a.id;
        st.recargaInicio = Bukkit.getCurrentTick();
        st.recargaTotal = a.recarga;
        p.playSound(p.getLocation(), "block.piston.contract", 0.7f, 1.6f);
        final int total = a.recarga;
        st.recarga = new BukkitRunnable() {
            int t = 0;
            String ultimo = "";
            @Override public void run() {
                ItemStack cur = p.getInventory().getItemInMainHand();
                if (!p.isOnline() || p.isDead() || arma(cur) != a) { cancelar(st); cancel(); return; }
                t += 2;
                int fase = Math.min(4, 1 + (t * 4) / total);
                String s = "r" + fase;
                if (t >= total) {
                    cancel();
                    st.recarga = null; st.recargandoId = null;
                    int faltan = a.cargador - items.balas(cur);
                    int meter = inventario ? Math.min(faltan, gastar(p, a.municion, faltan)) : faltan;
                    items.setBalas(cur, items.balas(cur) + meter);
                    items.setEstado(cur, "");
                    p.getInventory().setItemInMainHand(cur);
                    p.playSound(p.getLocation(), "block.iron_door.close", 0.8f, 1.8f);
                    return;
                }
                if (!s.equals(ultimo)) {
                    ultimo = s;
                    items.setEstado(cur, s);
                    p.getInventory().setItemInMainHand(cur);
                    if (fase == 2) p.playSound(p.getLocation(), "block.piston.extend", 0.6f, 1.9f);
                    if (fase == 3) p.playSound(p.getLocation(), "block.chain.place", 0.8f, 1.4f);
                }
            }
        }.runTaskTimer(plugin, 2, 2);
    }

    private void cancelar(WW2ArmasPlugin.Estado st) {
        if (st.recarga != null) { st.recarga.cancel(); st.recarga = null; }
        st.recargandoId = null;
    }

    private int contar(Player p, String tipo) {
        int n = 0;
        for (ItemStack s : p.getInventory().getContents()) if (s != null && tipo.equals(items.municionDe(s))) n += s.getAmount();
        return n;
    }

    private int gastar(Player p, String tipo, int max) {
        int g = 0;
        ItemStack[] c = p.getInventory().getContents();
        for (int i = 0; i < c.length && g < max; i++) {
            ItemStack s = c[i];
            if (s == null || !tipo.equals(items.municionDe(s))) continue;
            int q = Math.min(s.getAmount(), max - g);
            g += q;
            s.setAmount(s.getAmount() - q);
            p.getInventory().setItem(i, s.getAmount() > 0 ? s : null);
        }
        return g;
    }

    // ------------------------------------------------------------ miras: arrastrar sobre el arma

    @EventHandler(priority = EventPriority.HIGH)
    public void alArrastrarMira(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        ItemStack cursor = e.getCursor();
        String tipo = items.tipoMira(cursor);
        if (tipo == null) return;
        ItemStack gun = e.getCurrentItem();
        Arma a = arma(gun);
        if (a == null) return;
        e.setCancelled(true);
        if (!a.aceptaMira()) { p.sendActionBar(Component.text(plugin.color("&cEsta arma no admite mira"))); return; }
        if (!items.mira(gun).isEmpty()) { p.sendActionBar(Component.text(plugin.color("&cYa tiene una mira (/armas quitarmira)"))); return; }
        items.setMira(gun, tipo);
        e.setCurrentItem(gun);
        if (cursor.getAmount() <= 1) e.getView().setCursor(null);
        else { cursor.setAmount(cursor.getAmount() - 1); e.getView().setCursor(cursor); }
        p.playSound(p.getLocation(), "block.anvil.use", 0.6f, 1.6f);
        p.sendActionBar(Component.text(plugin.color("&aMira " + tipo + " puesta en " + a.nombre)));
    }

    // ------------------------------------------------------------ limpieza

    @EventHandler
    public void alCambiarSlot(PlayerItemHeldEvent e) {
        Player p = e.getPlayer();
        WW2ArmasPlugin.Estado st = plugin.estadoSiExiste(p);
        if (st != null && (st.recarga != null || st.apuntando || st.rafaga != null || st.fuego != null)) {
            ItemStack prev = p.getInventory().getItem(e.getPreviousSlot());
            plugin.limpiar(p);
            if (prev != null && items.idDe(prev) != null && !items.estado(prev).isEmpty()) {
                items.setEstado(prev, "");
                p.getInventory().setItem(e.getPreviousSlot(), prev);
            }
        }
    }

    @EventHandler
    public void alSoltar(PlayerDropItemEvent e) {
        ItemStack it = e.getItemDrop().getItemStack();
        if (items.idDe(it) == null) return;
        plugin.limpiar(e.getPlayer());
        items.setEstado(it, "");
        e.getItemDrop().setItemStack(it);
    }

    @EventHandler
    public void alMorir(PlayerDeathEvent e) {
        plugin.limpiar(e.getEntity());
        for (ItemStack d : e.getDrops()) if (items.idDe(d) != null && !items.estado(d).isEmpty()) items.setEstado(d, "");
    }

    @EventHandler
    public void alCambiarMundo(PlayerChangedWorldEvent e) { plugin.limpiar(e.getPlayer()); }

    @EventHandler
    public void alSalir(PlayerQuitEvent e) {
        plugin.limpiar(e.getPlayer());
        plugin.olvidar(e.getPlayer());
    }

    @EventHandler
    public void alEntrar(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        ItemStack[] c = p.getInventory().getContents();
        for (int i = 0; i < c.length; i++) {
            ItemStack s = c[i];
            if (s != null && items.idDe(s) != null && !items.estado(s).isEmpty()) { items.setEstado(s, ""); p.getInventory().setItem(i, s); }
        }
        var at = p.getAttribute(org.bukkit.attribute.Attribute.MOVEMENT_SPEED);
        if (at != null) for (var m : at.getModifiers()) if (m.getKey().getNamespace().equals(plugin.getName().toLowerCase()) && m.getKey().getKey().equals("apuntar")) at.removeModifier(m);
        Bukkit.getScheduler().runTaskLater(plugin, () -> mandarPack(plugin, p), 40L);
    }

    /** true si el pack unico de LostWorldSalas ya trae las texturas "ww2": entonces este plugin no manda su pack aparte. */
    public static boolean loTraeElPackUnico() {
        try {
            var s = org.bukkit.Bukkit.getPluginManager().getPlugin("LostWorldSalas");
            return s != null && s.isEnabled() && s.getConfig().getStringList("pack.contiene").contains("ww2");
        } catch (Exception ex) {
            return false;
        }
    }

    public static void mandarPack(WW2ArmasPlugin plugin, Player p) {
        String url = plugin.getConfig().getString("pack.url", "");
        String sha = plugin.getConfig().getString("pack.sha1", "");
        if (url == null || url.isBlank() || !p.isOnline()) return;
        if (loTraeElPackUnico()) return; // el pack unico de LostWorldSalas ya trae las armas
        try {
            byte[] hash = new byte[sha.length() / 2];
            for (int i = 0; i < hash.length; i++) hash[i] = (byte) Integer.parseInt(sha.substring(i * 2, i * 2 + 2), 16);
            p.addResourcePack(PACK_ID, url, sha.length() == 40 ? hash : null,
                    plugin.color(plugin.getConfig().getString("pack.mensaje", "")),
                    plugin.getConfig().getBoolean("pack.forzar", false));
        } catch (Exception ex) {
            plugin.getLogger().warning("No se pudo enviar el pack: " + ex.getMessage());
        }
    }
}
