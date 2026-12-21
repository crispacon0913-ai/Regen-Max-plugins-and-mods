package com.lostworld.practicelite.util;

import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;

public final class PlayerUtil {

    private PlayerUtil() {}

    /** Vida completa, comida completa, saturacion indicada, sin absorcion, sin fuego ni dano de caida. */
    public static void vitals(Player p, float saturation) {
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        p.setHealth(max != null ? max.getValue() : 20.0);
        p.setAbsorptionAmount(0.0);
        p.setFoodLevel(20);
        p.setSaturation(saturation);
        p.setExhaustion(0f);
        p.setFireTicks(0);
        p.setFallDistance(0f);
    }

    /** Estado limpio completo: efectos, vitales y experiencia. */
    public static void reset(Player p, float saturation) {
        for (PotionEffect effect : p.getActivePotionEffects()) {
            p.removePotionEffect(effect.getType());
        }
        vitals(p, saturation);
        p.setExp(0f);
        p.setLevel(0);
    }

    /** Para el lobby (saturacion normal). */
    public static void reset(Player p) {
        reset(p, 20f);
    }

    /** Jugador de Bedrock por Geyser/Floodgate (su UUID empieza con ceros): no ve bien los hologramas. */
    public static boolean isBedrock(Player p) {
        return p.getUniqueId().getMostSignificantBits() == 0L;
    }
}
