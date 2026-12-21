package com.regenmax.arms;

import com.regenmax.arms.gun.GunLogic;
import com.regenmax.arms.gun.SlideLogic;
import com.regenmax.arms.net.ModPackets;
import com.regenmax.arms.registry.ModComponents;
import com.regenmax.arms.registry.ModEntities;
import com.regenmax.arms.registry.ModItems;
import com.regenmax.arms.registry.ModSounds;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RegenMaxArms implements ModInitializer {
	public static final String MOD_ID = "regenmaxarms";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	public static final ResourceKey<DamageType> BULLET_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, id("bullet"));

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		ModComponents.init();
		ModSounds.init();
		ModEntities.init();
		ModItems.init();
		ModPackets.register();

		ServerPlayNetworking.registerGlobalReceiver(ModPackets.Shoot.TYPE, (p, ctx) -> GunLogic.handleShoot(ctx.player(), p.yaw(), p.pitch()));
		ServerPlayNetworking.registerGlobalReceiver(ModPackets.Reload.TYPE, (p, ctx) -> GunLogic.handleReload(ctx.player()));
		ServerPlayNetworking.registerGlobalReceiver(ModPackets.CycleFireMode.TYPE, (p, ctx) -> GunLogic.handleFireMode(ctx.player()));
		ServerPlayNetworking.registerGlobalReceiver(ModPackets.Slide.TYPE, (p, ctx) -> SlideLogic.handle(ctx.player(), p.sliding()));
		ServerTickEvents.END_SERVER_TICK.register(GunLogic::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> GunLogic.remove(handler.player));

		LOGGER.info("RegenMax Arms cargado: {} armas", ModItems.GUNS.size());
	}
}
