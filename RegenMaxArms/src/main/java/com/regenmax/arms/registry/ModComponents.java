package com.regenmax.arms.registry;

import com.mojang.serialization.Codec;
import com.regenmax.arms.RegenMaxArms;
import com.regenmax.arms.gun.GunAttachments;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;

public final class ModComponents {
	/** Balas en el cargador. */
	public static final DataComponentType<Integer> AMMO = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, RegenMaxArms.id("ammo"),
		DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());

	/** Modo de disparo (índice de FireMode). */
	public static final DataComponentType<Integer> FIRE_MODE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, RegenMaxArms.id("fire_mode"),
		DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());

	public static final DataComponentType<GunAttachments> ATTACHMENTS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
		RegenMaxArms.id("attachments"),
		DataComponentType.<GunAttachments>builder().persistent(GunAttachments.CODEC).networkSynchronized(GunAttachments.STREAM_CODEC).build());

	public static void init() {
	}

	private ModComponents() {
	}
}
