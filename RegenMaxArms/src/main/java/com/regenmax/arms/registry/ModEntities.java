package com.regenmax.arms.registry;

import com.regenmax.arms.RegenMaxArms;
import com.regenmax.arms.grenade.GrenadeEntity;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
	public static final ResourceKey<EntityType<?>> GRENADE_KEY = ResourceKey.create(Registries.ENTITY_TYPE, RegenMaxArms.id("grenade"));
	public static final EntityType<GrenadeEntity> GRENADE = Registry.register(BuiltInRegistries.ENTITY_TYPE, GRENADE_KEY,
		EntityType.Builder.<GrenadeEntity>of(GrenadeEntity::new, MobCategory.MISC)
			.noLootTable()
			.sized(0.25F, 0.25F)
			.clientTrackingRange(8)
			.updateInterval(2)
			.build(GRENADE_KEY));

	public static void init() {
	}

	private ModEntities() {
	}
}
