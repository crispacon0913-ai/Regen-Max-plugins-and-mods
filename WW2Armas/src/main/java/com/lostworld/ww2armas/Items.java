package com.lostworld.ww2armas;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/** Crea y lee los items de las armas (modelo, balas y estado de animacion). */
public final class Items {
    private final NamespacedKey kArma, kBalas, kMunicion;
    private final NamespacedKey kAtaque, kMira;

    public Items(WW2ArmasPlugin p) {
        kArma = new NamespacedKey(p, "arma");
        kBalas = new NamespacedKey(p, "balas");
        kMunicion = new NamespacedKey(p, "municion");
        kAtaque = new NamespacedKey(p, "ataque");
        kMira = new NamespacedKey(p, "mira");
    }

    public ItemStack crear(Arma a) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta m = it.getItemMeta();
        m.setItemModel(new NamespacedKey("ww2", a.id));
        m.itemName(Component.text(a.nombre, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        m.setMaxStackSize(a.clase == Arma.Clase.GRANADA ? 8 : 1);
        m.getPersistentDataContainer().set(kArma, PersistentDataType.STRING, a.id);
        if (a.usaCargador()) m.getPersistentDataContainer().set(kBalas, PersistentDataType.INTEGER, a.cargador);
        if (a.clase == Arma.Clase.CUERPO) {
            m.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(kAtaque, a.dano - 1,
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
            m.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(new NamespacedKey("ww2armas", "vel"), a.velAtaque,
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        }
        m.lore(List.of(Component.text(a.tipo + (a.usaCargador() ? " · cargador " + a.cargador : ""), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)));
        it.setItemMeta(m);
        return it;
    }

    public ItemStack municion(String tipo, int n) {
        ItemStack it = new ItemStack(Material.IRON_NUGGET, Math.max(1, Math.min(64, n)));
        ItemMeta m = it.getItemMeta();
        m.itemName(Component.text("Municion " + tipo, NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        m.getPersistentDataContainer().set(kMunicion, PersistentDataType.STRING, tipo);
        it.setItemMeta(m);
        return it;
    }

    public String municionDe(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(kMunicion, PersistentDataType.STRING);
    }

    public String idDe(ItemStack it) {
        if (it == null || it.getType() != Material.PAPER || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(kArma, PersistentDataType.STRING);
    }

    public int balas(ItemStack it) {
        Integer v = it.getItemMeta().getPersistentDataContainer().get(kBalas, PersistentDataType.INTEGER);
        return v == null ? 0 : v;
    }

    public void setBalas(ItemStack it, int n) {
        ItemMeta m = it.getItemMeta();
        m.getPersistentDataContainer().set(kBalas, PersistentDataType.INTEGER, n);
        it.setItemMeta(m);
    }

    /** Estado de animacion: "" (reposo), "apuntar", "r1".."r4" (recarga). Lo lee la definicion del item del pack.
     *  custom_model_data strings = [estado, "mira" si lleva mira puesta]. */
    public void setEstado(ItemStack it, String estado) {
        ItemMeta m = it.getItemMeta();
        String mira = m.getPersistentDataContainer().has(kMira, PersistentDataType.STRING) ? "mira" : "";
        aplicar(m, estado, mira);
        it.setItemMeta(m);
    }

    private void aplicar(ItemMeta m, String estado, String mira) {
        CustomModelDataComponent c = m.getCustomModelDataComponent();
        List<String> nueva = mira.isEmpty() && estado.isEmpty() ? List.of() : List.of(estado, mira);
        if (c.getStrings().equals(nueva)) return;
        c.setStrings(nueva);
        m.setCustomModelDataComponent(c);
    }

    public String estado(ItemStack it) {
        List<String> l = it.getItemMeta().getCustomModelDataComponent().getStrings();
        return l.isEmpty() ? "" : l.get(0);
    }

    /** "x2", "x3", "x6" o "" */
    public String mira(ItemStack gun) {
        String v = gun.getItemMeta().getPersistentDataContainer().get(kMira, PersistentDataType.STRING);
        return v == null ? "" : v;
    }

    public void setMira(ItemStack gun, String tipo) {
        ItemMeta m = gun.getItemMeta();
        List<String> l = m.getCustomModelDataComponent().getStrings();
        String estado = l.isEmpty() ? "" : l.get(0);
        if (tipo.isEmpty()) m.getPersistentDataContainer().remove(kMira);
        else m.getPersistentDataContainer().set(kMira, PersistentDataType.STRING, tipo);
        aplicar(m, estado, tipo.isEmpty() ? "" : "mira");
        gun.setItemMeta(m);
    }

    public ItemStack crearMira(String tipo) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta m = it.getItemMeta();
        m.setItemModel(new NamespacedKey("ww2", "mira_" + tipo));
        m.itemName(Component.text("Mira " + tipo, NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
        m.lore(List.of(Component.text("Arrastrala sobre un arma en tu inventario", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        m.getPersistentDataContainer().set(new NamespacedKey("ww2armas", "item_mira"), PersistentDataType.STRING, tipo);
        it.setItemMeta(m);
        return it;
    }

    public String tipoMira(ItemStack it) {
        if (it == null || it.getType() != Material.PAPER || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(new NamespacedKey("ww2armas", "item_mira"), PersistentDataType.STRING);
    }
}
