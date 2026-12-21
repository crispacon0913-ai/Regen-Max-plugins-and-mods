package com.regenmax.arms.client;

import com.regenmax.arms.gun.AttachmentSlot;
import com.regenmax.arms.gun.FireMode;
import com.regenmax.arms.gun.GunItem;
import com.regenmax.arms.gun.GunStats;
import com.regenmax.arms.net.ModPackets;
import com.regenmax.arms.registry.ModItems;
import com.regenmax.arms.registry.ModSounds;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Estado del arma en el cliente: gatillo, predicción de munición, animaciones procedurales
 * (apuntar, retroceso, recarga, sprint, desenfundar) y retroceso de cámara.
 */
public final class ClientGunState {
	private static final RandomSource RANDOM = RandomSource.create();

	// Animaciones (valor previo / actual por tick, se interpolan por frame)
	public static float aimO, aim;
	public static float sprintO, sprint;
	public static float kickO, kick;
	public static float equipO, equip;
	public static float boltO, bolt;
	public static int reloadTicks, reloadDuration;

	// Gatillo
	private static float nextShot;
	private static boolean triggerWasDown;
	private static int burstLeft;
	private static int ticksSinceShot = 100;

	// Predicción de munición
	private static int predictedShots;
	private static int lastServerAmmo = -1;

	// Retroceso de cámara (grados pendientes por aplicar en los próximos frames)
	private static float pendingPitch, pendingYaw;
	private static float recoverPitch;
	private static long lastFrameNanos;

	// Seguimiento del arma en mano
	private static ItemStack lastStack = ItemStack.EMPTY;
	private static int lastSlot = -1;

	// Marcadores
	public static int hitMarkerTicks;
	public static boolean hitMarkerHead, hitMarkerKill;
	public static float flashIntensity;
	public static int flashTicks, flashDuration;

	public static boolean isHoldingGun(LocalPlayer player) {
		return player != null && player.getMainHandItem().getItem() instanceof GunItem;
	}

	public static boolean isReloading() {
		return reloadDuration > 0 && reloadTicks < reloadDuration;
	}

	public static float reloadProgress(float partial) {
		if (!isReloading()) {
			return 0;
		}
		return Mth.clamp((reloadTicks + partial) / reloadDuration, 0, 1);
	}

	public static int displayedAmmo(ItemStack stack) {
		return Math.max(0, GunItem.getAmmo(stack) - predictedShots);
	}

	public static void onReloadStart(int ticks) {
		reloadTicks = 0;
		reloadDuration = ticks;
	}

	public static void onHitMarker(boolean head, boolean kill) {
		hitMarkerTicks = 7;
		hitMarkerHead = head;
		hitMarkerKill = kill;
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			player.playSound(head ? ModSounds.HEADSHOT : ModSounds.HITMARKER, kill ? 1.0F : 0.6F, kill ? 0.8F : 1.0F);
		}
	}

	public static void onFlash(float intensity, int ticks) {
		if (intensity >= flashIntensity * (flashDuration > 0 ? (float) flashTicks / flashDuration : 0)) {
			flashIntensity = intensity;
			flashTicks = ticks;
			flashDuration = ticks;
		}
	}

	// ======================== TICK ========================

	public static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		aimO = aim;
		sprintO = sprint;
		kickO = kick;
		equipO = equip;
		boltO = bolt;
		if (hitMarkerTicks > 0) {
			hitMarkerTicks--;
		}
		if (flashTicks > 0) {
			flashTicks--;
		}
		if (player == null) {
			return;
		}
		ItemStack stack = player.getMainHandItem();
		int slot = player.getInventory().getSelectedSlot();
		if (!(stack.getItem() instanceof GunItem gun)) {
			lastStack = ItemStack.EMPTY;
			reloadDuration = 0;
			aim = 0;
			equip = 0;
			triggerWasDown = false;
			return;
		}

		// Cambio de arma -> animación de desenfundar y reinicio de estado
		if (slot != lastSlot || stack.getItem() != lastStack.getItem()) {
			equip = 0;
			equipO = 0;
			reloadDuration = 0;
			predictedShots = 0;
			lastServerAmmo = GunItem.getAmmo(stack);
			nextShot = Math.max(nextShot, 3);
			burstLeft = 0;
		}
		lastStack = stack;
		lastSlot = slot;
		equip = Math.min(1.0F, equip + 0.18F);

		int serverAmmo = GunItem.getAmmo(stack);
		if (serverAmmo != lastServerAmmo) {
			// El servidor confirmó disparos o recarga: reconciliar predicción
			int delta = lastServerAmmo - serverAmmo;
			predictedShots = delta > 0 ? Math.max(0, predictedShots - delta) : 0;
			lastServerAmmo = serverAmmo;
		}
		if (ticksSinceShot > 10) {
			predictedShots = 0;
		}

		if (isReloading()) {
			reloadTicks++;
			if (player.isUsingItem() && mc.gameMode != null) {
				mc.gameMode.releaseUsingItem(player);
			}
		}

		GunStats stats = gun.stats;
		boolean noScreen = mc.gui.screen() == null;

		// --- Teclas ---
		while (RegenMaxArmsClient.KEY_RELOAD.consumeClick()) {
			tryReload(player, gun, stack);
		}
		while (RegenMaxArmsClient.KEY_FIRE_MODE.consumeClick()) {
			if (stats.fireModes().size() > 1) {
				ClientPlayNetworking.send(new ModPackets.CycleFireMode());
				int idx = stats.fireModes().indexOf(GunItem.getFireMode(stack));
				FireMode next = stats.fireModes().get((idx + 1) % stats.fireModes().size());
				player.playSound(ModSounds.FIRE_MODE, 0.7F, 1.0F);
				player.sendOverlayMessage(Component.translatable("message.regenmaxarms.fire_mode", Component.translatable("firemode.regenmaxarms." + next.key)));
			}
		}

		// --- Apuntar ---
		boolean aiming = player.isUsingItem() && player.getUseItem() == stack && !isReloading() && !SlideClient.isSliding();
		float adsStep = 1.0F / gun.adsTicks(stack);
		aim = Mth.clamp(aim + (aiming ? adsStep : -adsStep * 1.4F), 0, 1);
		boolean sprinting = player.isSprinting() && !aiming && ticksSinceShot > 4;
		sprint = Mth.clamp(sprint + (sprinting ? 0.2F : -0.25F), 0, 1);

		// --- Retroceso visual ---
		kick *= 0.55F;
		if (bolt > 0) {
			bolt = Math.max(0, bolt - 1.0F / Math.max(4, stats.ticksPerShot() * 0.8F));
		}

		// --- Gatillo ---
		boolean trigger = noScreen && mc.options.keyAttack.isDown() && mc.mouseHandler.isMouseGrabbed();
		boolean pressed = trigger && !triggerWasDown;
		triggerWasDown = trigger;
		nextShot = Math.max(nextShot - 1.0F, trigger || burstLeft > 0 ? -1.0F : 0.0F);
		ticksSinceShot++;

		FireMode mode = GunItem.getFireMode(stack);
		if (equip < 0.6F || player.isSpectator()) {
			return;
		}
		if (isReloading()) {
			if (stats.category() == GunStats.GunCategory.SHOTGUN && pressed && displayedAmmo(stack) > 0) {
				reloadDuration = 0; // la escopeta puede interrumpir la recarga
			} else {
				return;
			}
		}

		if (pressed && displayedAmmo(stack) <= 0) {
			player.playSound(ModSounds.DRY_FIRE, 0.6F, 1.0F);
			tryReload(player, gun, stack);
			return;
		}
		if (mode == FireMode.BURST && pressed && burstLeft == 0) {
			burstLeft = 3;
		}
		boolean wantsFire = switch (mode) {
			case AUTO -> trigger;
			case SEMI -> pressed;
			case BURST -> burstLeft > 0;
		};
		int guard = 0;
		while (wantsFire && nextShot <= 0 && displayedAmmo(stack) > 0 && guard++ < 4) {
			fire(mc, player, gun, stack);
			nextShot += mode == FireMode.BURST ? stats.ticksPerShot() * 0.8F : stats.ticksPerShot();
			if (mode == FireMode.BURST) {
				burstLeft--;
				if (burstLeft <= 0) {
					nextShot += 4;
					break;
				}
			}
			if (mode == FireMode.SEMI) {
				break;
			}
		}
		if (displayedAmmo(stack) <= 0) {
			burstLeft = 0;
		}
	}

	private static void tryReload(LocalPlayer player, GunItem gun, ItemStack stack) {
		if (isReloading() || GunItem.getAmmo(stack) >= gun.capacity(stack)) {
			return;
		}
		if (!player.hasInfiniteMaterials() && countReserve(player.getInventory(), gun) <= 0) {
			player.sendOverlayMessage(Component.translatable("message.regenmaxarms.no_ammo",
				Component.translatable(ModItems.AMMO.get(gun.stats.ammo()).getDescriptionId())));
			return;
		}
		ClientPlayNetworking.send(new ModPackets.Reload());
	}

	public static int countReserve(Inventory inv, GunItem gun) {
		int count = 0;
		var item = ModItems.AMMO.get(gun.stats.ammo());
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (s.is(item)) {
				count += s.getCount();
			}
		}
		return count;
	}

	private static void fire(Minecraft mc, LocalPlayer player, GunItem gun, ItemStack stack) {
		GunStats stats = gun.stats;
		if (player.isSprinting()) {
			player.setSprinting(false);
		}
		ClientPlayNetworking.send(new ModPackets.Shoot(player.getYRot(), player.getXRot()));
		predictedShots++;
		ticksSinceShot = 0;

		boolean suppressed = gun.isSuppressed(stack);
		float pitch = 0.95F + RANDOM.nextFloat() * 0.1F;
		if (suppressed) {
			player.playSound(ModSounds.SUPPRESSED, 0.9F, pitch);
		} else {
			player.playSound(ModSounds.shot(stats), 1.0F, pitch);
		}
		if (stats.bolt()) {
			player.playSound(stats.category() == GunStats.GunCategory.SHOTGUN ? ModSounds.PUMP : ModSounds.BOLT, 0.8F, 1.0F);
			bolt = 1.0F;
			boltO = 1.0F;
		}

		// Retroceso de cámara
		float a = aim;
		float crouch = player.isCrouching() && !SlideClient.isSliding() ? 0.8F : 1.0F;
		float v = stats.recoilV() * GunItem.mod(stack, t -> t.recoilV) * (1.0F - 0.25F * a) * crouch;
		float h = stats.recoilH() * GunItem.mod(stack, t -> t.recoilH) * (1.0F - 0.2F * a) * crouch;
		pendingPitch -= v * (0.85F + RANDOM.nextFloat() * 0.3F);
		pendingYaw += (RANDOM.nextFloat() * 2 - 1) * h;
		recoverPitch += v * 0.4F;
		kick = Math.min(1.6F, kick + (stats.category() == GunStats.GunCategory.SNIPER || stats.category() == GunStats.GunCategory.SHOTGUN ? 1.4F : 0.8F));

		// Humo/chispa en la boca del cañón (primera persona)
		if (mc.options.getCameraType().isFirstPerson() && !suppressed && RANDOM.nextInt(3) == 0) {
			Vec3 look = player.getViewVector(1.0F);
			Vec3 right = Vec3.directionFromRotation(0, player.getYRot() + 90.0F);
			float side = 0.28F * (1 - a);
			Vec3 p = player.getEyePosition().add(look.scale(1.1)).add(right.scale(side)).add(0, -0.18 * (1 - a) - 0.06, 0);
			player.level().addParticle(ParticleTypes.SMOKE, p.x, p.y, p.z, look.x * 0.02, 0.02, look.z * 0.02);
		}
	}

	/** Aplica el retroceso de cámara suavemente cada frame. */
	public static void applyCameraRecoil(LocalPlayer player) {
		long now = System.nanoTime();
		float dt = lastFrameNanos == 0 ? 0.016F : Math.min(0.1F, (now - lastFrameNanos) / 1.0E9F);
		lastFrameNanos = now;
		if (Math.abs(pendingPitch) > 0.001F || Math.abs(pendingYaw) > 0.001F) {
			float f = Math.min(1.0F, dt * 28.0F);
			float dp = pendingPitch * f;
			float dy = pendingYaw * f;
			pendingPitch -= dp;
			pendingYaw -= dy;
			player.turn(dy / 0.15, dp / 0.15);
		}
		// Recuperación parcial cuando se deja de disparar
		if (ticksSinceShot > 3 && recoverPitch > 0.001F) {
			float r = recoverPitch * Math.min(1.0F, dt * 9.0F);
			recoverPitch -= r;
			player.turn(0, r / 0.15);
		}
	}

	public static float lerp(float partial, float o, float v) {
		return o + (v - o) * partial;
	}

	public static boolean scopedIn(LocalPlayer player, float partial) {
		ItemStack stack = player.getMainHandItem();
		return stack.getItem() instanceof GunItem gun && gun.hasScopeOverlay(stack) && lerp(partial, aimO, aim) > 0.92F;
	}

	public static String scopeId(ItemStack stack) {
		return GunItem.getAttachments(stack).get(AttachmentSlot.SCOPE);
	}

	private ClientGunState() {
	}
}
