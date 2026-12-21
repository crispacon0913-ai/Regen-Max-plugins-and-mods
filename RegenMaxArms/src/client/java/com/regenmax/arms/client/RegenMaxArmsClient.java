package com.regenmax.arms.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.regenmax.arms.RegenMaxArms;
import com.regenmax.arms.client.render.GunHud;
import com.regenmax.arms.net.ModPackets;
import com.regenmax.arms.registry.ModEntities;
import com.regenmax.arms.registry.ModSounds;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

public class RegenMaxArmsClient implements ClientModInitializer {
	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(RegenMaxArms.id("main"));
	public static final KeyMapping KEY_RELOAD = new KeyMapping("key.regenmaxarms.reload", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);
	public static final KeyMapping KEY_FIRE_MODE = new KeyMapping("key.regenmaxarms.fire_mode", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY);

	@Override
	public void onInitializeClient() {
		KeyMappingHelper.registerKeyMapping(KEY_RELOAD);
		KeyMappingHelper.registerKeyMapping(KEY_FIRE_MODE);

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			ClientGunState.tick(mc);
			SlideClient.tick(mc);
		});

		EntityRendererRegistry.register(ModEntities.GRENADE, ctx -> new ThrownItemRenderer<>(ctx, 1.0F, false));

		HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, original -> (g, delta) -> {
			if (!GunHud.crosshair(g, delta)) {
				original.extractRenderState(g, delta);
			}
		});
		HudElementRegistry.attachElementBefore(VanillaHudElements.HOTBAR, RegenMaxArms.id("gun_overlay"), GunHud::overlay);

		ClientPlayNetworking.registerGlobalReceiver(ModPackets.ReloadStart.TYPE, (p, ctx) -> ClientGunState.onReloadStart(p.ticks()));
		ClientPlayNetworking.registerGlobalReceiver(ModPackets.HitMarker.TYPE, (p, ctx) -> ClientGunState.onHitMarker(p.headshot(), p.kill()));
		ClientPlayNetworking.registerGlobalReceiver(ModPackets.Flash.TYPE, (p, ctx) -> ClientGunState.onFlash(p.intensity(), p.ticks()));
		ClientPlayNetworking.registerGlobalReceiver(ModPackets.SlideState.TYPE, (p, ctx) -> SlideClient.onRemoteSlide(p.entityId(), p.sliding()));
		ClientPlayNetworking.registerGlobalReceiver(ModPackets.ShotFx.TYPE, (p, ctx) -> shotFx(ctx.client(), p));
	}

	private static final DustParticleOptions TRACER = new DustParticleOptions(0xFFE7A6, 0.45F);

	private static void shotFx(Minecraft mc, ModPackets.ShotFx fx) {
		var level = mc.level;
		var player = mc.player;
		if (level == null || player == null) {
			return;
		}
		boolean own = fx.shooterId() == player.getId();
		Vec3 from = fx.from();
		Vec3 to = fx.to();
		Vec3 delta = to.subtract(from);
		double len = delta.length();
		if (len < 0.01) {
			return;
		}
		Vec3 dir = delta.scale(1.0 / len);

		// Trazadora (no con silenciador)
		if (!fx.suppressed()) {
			double start = own ? 2.5 : 0.8;
			int n = 0;
			for (double d = start; d < len && n < 50; d += 1.4, n++) {
				Vec3 p = from.add(dir.scale(d));
				level.addParticle(TRACER, true, true, p.x, p.y, p.z, 0, 0, 0);
			}
			if (!own) {
				Entity shooter = level.getEntity(fx.shooterId());
				if (shooter != null) {
					level.addParticle(ParticleTypes.SMALL_FLAME, from.x, from.y, from.z, 0, 0.01, 0);
					level.addParticle(ParticleTypes.SMOKE, from.x, from.y, from.z, 0, 0.02, 0);
				}
			}
		}
		// Impacto
		if (fx.hitBlock()) {
			level.addParticle(ParticleTypes.SMOKE, to.x, to.y, to.z, 0, 0.03, 0);
			level.addParticle(ParticleTypes.CRIT, to.x, to.y, to.z, -dir.x * 0.2, 0.1, -dir.z * 0.2);
			if (player.distanceToSqr(to) < 32 * 32) {
				level.playLocalSound(to.x, to.y, to.z, ModSounds.BULLET_IMPACT, SoundSource.PLAYERS, 0.5F, 0.9F + level.getRandom().nextFloat() * 0.2F, false);
			}
		}
		// Zumbido de bala que pasa cerca
		if (!own) {
			Vec3 eye = player.getEyePosition();
			double t = eye.subtract(from).dot(dir);
			if (t > 2 && t < len) {
				Vec3 closest = from.add(dir.scale(t));
				if (closest.distanceToSqr(eye) < 2.5 * 2.5) {
					level.playLocalSound(closest.x, closest.y, closest.z, ModSounds.BULLET_WHIZ, SoundSource.PLAYERS, 0.8F,
						0.9F + level.getRandom().nextFloat() * 0.25F, false);
				}
			}
		}
	}
}
