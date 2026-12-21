package com.regenmax.arms.registry;

import com.regenmax.arms.RegenMaxArms;
import com.regenmax.arms.gun.GunStats;
import com.regenmax.arms.gun.Guns;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

public final class ModSounds {
	private static final Map<String, SoundEvent> SHOTS = new HashMap<>();

	public static final SoundEvent SUPPRESSED = register("gun.suppressed");
	public static final SoundEvent DRY_FIRE = register("gun.dry_fire");
	public static final SoundEvent RELOAD_MAG = register("gun.reload_mag");
	public static final SoundEvent RELOAD_LMG = register("gun.reload_lmg");
	public static final SoundEvent RELOAD_SHELL = register("gun.reload_shell");
	public static final SoundEvent BOLT = register("gun.bolt");
	public static final SoundEvent PUMP = register("gun.pump");
	public static final SoundEvent FIRE_MODE = register("gun.fire_mode");
	public static final SoundEvent ATTACH = register("gun.attach");
	public static final SoundEvent BULLET_IMPACT = register("gun.impact");
	public static final SoundEvent BULLET_WHIZ = register("gun.whiz");
	public static final SoundEvent HITMARKER = register("gun.hitmarker");
	public static final SoundEvent HEADSHOT = register("gun.headshot");
	public static final SoundEvent GRENADE_PIN = register("grenade.pin");
	public static final SoundEvent GRENADE_BOUNCE = register("grenade.bounce");
	public static final SoundEvent FLASHBANG = register("grenade.flash");
	public static final SoundEvent SMOKE = register("grenade.smoke");
	public static final SoundEvent FRAG = register("grenade.frag");
	public static final SoundEvent SLIDE = register("player.slide");

	static {
		for (GunStats gun : Guns.ALL) {
			SHOTS.put(gun.id(), register("gun." + gun.id() + ".shot"));
		}
	}

	public static SoundEvent shot(GunStats gun) {
		return SHOTS.get(gun.id());
	}

	private static SoundEvent register(String name) {
		var id = RegenMaxArms.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	public static void init() {
	}

	private ModSounds() {
	}
}
