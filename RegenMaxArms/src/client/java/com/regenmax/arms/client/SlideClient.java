package com.regenmax.arms.client;

import com.regenmax.arms.net.ModPackets;
import com.regenmax.arms.registry.ModSounds;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Deslizamiento: corre (sprint) y pulsa agacharse para deslizarte por el suelo.
 * El movimiento lo calcula el cliente (como todo el movimiento del jugador en Minecraft);
 * el servidor solo reenvía el estado a los demás para la animación en tercera persona.
 */
public final class SlideClient {
	public static final int MAX_TICKS = 22;
	private static int slideTicks = -1;
	private static int cooldown;
	private static double speed;
	private static Vec3 dir = Vec3.ZERO;
	private static boolean sneakWasDown;
	private static boolean wasSprinting;
	private static long clientTicks;
	/** entityId -> tick de inicio (cliente) de los jugadores que se están deslizando. */
	private static final Int2LongOpenHashMap OTHERS = new Int2LongOpenHashMap();

	public static boolean isSliding() {
		return slideTicks >= 0;
	}

	public static void onRemoteSlide(int entityId, boolean sliding) {
		if (sliding) {
			OTHERS.put(entityId, clientTicks);
		} else {
			OTHERS.remove(entityId);
		}
	}

	/** 0..1, cuánto está deslizándose una entidad (para animaciones). */
	public static float slideAmount(int entityId, float partial) {
		Minecraft mc = Minecraft.getInstance();
		float t;
		if (mc.player != null && mc.player.getId() == entityId) {
			if (slideTicks < 0) {
				return 0;
			}
			t = slideTicks + partial;
		} else {
			if (!OTHERS.containsKey(entityId)) {
				return 0;
			}
			t = clientTicks - OTHERS.get(entityId) + partial;
			if (t > MAX_TICKS + 6) {
				OTHERS.remove(entityId);
				return 0;
			}
		}
		float in = Mth.clamp(t / 3.0F, 0, 1);
		float out = Mth.clamp((MAX_TICKS + 2 - t) / 5.0F, 0, 1);
		return Math.min(in, out);
	}

	public static void tick(Minecraft mc) {
		clientTicks++;
		LocalPlayer player = mc.player;
		if (player == null) {
			slideTicks = -1;
			return;
		}
		if (cooldown > 0) {
			cooldown--;
		}
		boolean sneak = mc.options.keyShift.isDown() && mc.gui.screen() == null;
		boolean pressed = sneak && !sneakWasDown;
		sneakWasDown = sneak;
		Vec3 v = player.getDeltaMovement();
		double hSpeed = Math.sqrt(v.x * v.x + v.z * v.z);

		if (slideTicks < 0) {
			boolean canSlide = pressed && cooldown == 0 && player.onGround() && (player.isSprinting() || wasSprinting) && hSpeed > 0.12
				&& !player.isInWater() && !player.isPassenger() && !player.getAbilities().flying && !player.isFallFlying();
			wasSprinting = player.isSprinting();
			if (canSlide) {
				Vec3 look = Vec3.directionFromRotation(0, player.getYRot());
				Vec3 moveDir = hSpeed > 0.05 ? new Vec3(v.x, 0, v.z).normalize() : look;
				dir = moveDir;
				speed = Math.max(0.62, hSpeed * 2.1);
				slideTicks = 0;
				player.playSound(ModSounds.SLIDE, 0.9F, 0.95F + player.getRandom().nextFloat() * 0.1F);
				ClientPlayNetworking.send(new ModPackets.Slide(true));
			}
			return;
		}

		slideTicks++;
		boolean jumped = !player.onGround() && v.y > 0.2;
		if (!sneak || jumped || slideTicks > MAX_TICKS || speed < 0.16 || player.isInWater() || player.horizontalCollision) {
			stop();
			return;
		}
		if (player.onGround()) {
			speed *= 0.905;
		}
		// Pendiente abajo = más velocidad
		if (v.y < -0.1 && !player.onGround()) {
			speed = Math.min(0.9, speed * 1.01);
		}
		player.setDeltaMovement(dir.x * speed, v.y, dir.z * speed);
		player.setSprinting(false);
		if (player.onGround() && slideTicks % 2 == 0) {
			var pos = player.getOnPos();
			var state = player.level().getBlockState(pos);
			if (!state.isAir()) {
				player.level().addParticle(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, state),
					player.getX() - dir.x * 0.3, player.getY() + 0.1, player.getZ() - dir.z * 0.3, -dir.x * 0.3, 0.15, -dir.z * 0.3);
			}
		}
	}

	private static void stop() {
		slideTicks = -1;
		cooldown = 10;
		ClientPlayNetworking.send(new ModPackets.Slide(false));
	}

	private SlideClient() {
	}
}
