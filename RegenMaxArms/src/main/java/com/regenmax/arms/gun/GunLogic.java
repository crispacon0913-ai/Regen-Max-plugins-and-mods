package com.regenmax.arms.gun;

import com.regenmax.arms.RegenMaxArms;
import com.regenmax.arms.net.ModPackets;
import com.regenmax.arms.registry.ModItems;
import com.regenmax.arms.registry.ModSounds;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Lógica de armas del lado del servidor (autoritativa): disparo hitscan, recarga y modos de disparo. */
public final class GunLogic {
	private static final Map<UUID, State> STATES = new HashMap<>();

	private static final class State {
		double shotTokens = 1.0;
		long lastShotTick;
		int reloadSlot = -1;
		@Nullable ItemStack reloadStack;
		long reloadEnd;
		long nextShell;
	}

	private static State state(Player player) {
		return STATES.computeIfAbsent(player.getUUID(), u -> new State());
	}

	public static void remove(Player player) {
		STATES.remove(player.getUUID());
		SlideLogic.remove(player);
	}

	public static boolean isReloading(Player player) {
		State s = STATES.get(player.getUUID());
		return s != null && s.reloadStack != null;
	}

	// ======================== DISPARO ========================

	public static void handleShoot(ServerPlayer player, float yaw, float pitch) {
		ItemStack stack = player.getMainHandItem();
		if (!(stack.getItem() instanceof GunItem gun) || player.isSpectator() || !player.isAlive()) {
			return;
		}
		GunStats stats = gun.stats;
		ServerLevel level = player.level();
		State st = state(player);
		long now = level.getGameTime();

		// Control de cadencia (cubeta de tokens, tolera la latencia de red)
		double interval = stats.ticksPerShot();
		st.shotTokens = Math.min(2.0, st.shotTokens + (now - st.lastShotTick) / interval);
		st.lastShotTick = now;
		if (st.shotTokens < 0.85) {
			return;
		}
		st.shotTokens -= 1.0;

		if (st.reloadStack != null) {
			if (stats.category() == GunStats.GunCategory.SHOTGUN) {
				cancelReload(st); // la escopeta puede interrumpir la recarga
			} else {
				return;
			}
		}

		int ammo = GunItem.getAmmo(stack);
		if (ammo <= 0) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.DRY_FIRE, SoundSource.PLAYERS, 0.6F, 1.0F);
			return;
		}
		GunItem.setAmmo(stack, ammo - 1);

		// Rotación: confiamos en la del cliente pero limitada a la del servidor (anti-trampas básico)
		float sy = player.getYRot();
		float sp = player.getXRot();
		if (Math.abs(Mth.wrapDegrees(yaw - sy)) > 25.0F || Math.abs(pitch - sp) > 25.0F) {
			yaw = sy;
			pitch = sp;
		}

		boolean aiming = player.isUsingItem() && player.getUseItem() == stack;
		float spread = computeSpread(player, gun, stack, aiming);
		boolean suppressed = gun.isSuppressed(stack);
		float damageMod = GunItem.mod(stack, t -> t.damage);
		float range = stats.range() * GunItem.mod(stack, t -> t.range);
		double maxDist = Math.min(range * 2.5, 400.0);

		Vec3 eye = player.getEyePosition();
		Vec3 right = Vec3.directionFromRotation(0, yaw + 90.0F);
		Vec3 muzzleFx = eye.add(Vec3.directionFromRotation(pitch, yaw).scale(0.6)).add(right.scale(0.18)).add(0, -0.12, 0);
		RandomSource random = player.getRandom();
		DamageSource source = new DamageSource(
			level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(RegenMaxArms.BULLET_DAMAGE), player, player);

		boolean anyHit = false;
		boolean anyHead = false;
		boolean anyKill = false;
		for (int i = 0; i < stats.pellets(); i++) {
			float dYaw = (float) (random.triangle(0, 1) * spread * 0.5);
			float dPitch = (float) (random.triangle(0, 1) * spread * 0.5);
			Vec3 dir = Vec3.directionFromRotation(pitch + dPitch, yaw + dYaw);
			Shot shot = trace(level, player, eye, dir, maxDist);
			if (shot.entity != null) {
				Entity target = shot.entity;
				double dist = shot.pos.distanceTo(eye);
				float falloff = dist <= range ? 1.0F : (float) Math.max(0.55, 1.0 - (dist - range) / (range * 1.5) * 0.45);
				boolean head = isHeadshot(target, shot.pos);
				float damage = stats.damage() * falloff * damageMod * (head ? stats.headshot() : 1.0F);
				target.invulnerableTime = 0;
				boolean hurt = target.hurtServer(level, source, damage);
				target.invulnerableTime = 0;
				if (hurt) {
					anyHit = true;
					anyHead |= head;
					anyKill |= !target.isAlive();
				}
				level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, shot.pos.x, shot.pos.y, shot.pos.z, 1, 0.05, 0.05, 0.05, 0.1);
			}
			// Trazadora/impacto para todos los jugadores cercanos (solo un paquete por perdigón)
			if (i < 4 || stats.pellets() == 1) {
				ModPackets.ShotFx fx = new ModPackets.ShotFx(player.getId(), muzzleFx, shot.pos, suppressed, shot.entity == null && shot.blockHit);
				for (ServerPlayer other : PlayerLookup.around(level, eye, 160.0)) {
					ServerPlayNetworking.send(other, fx);
				}
			}
		}

		if (anyHit) {
			ServerPlayNetworking.send(player, new ModPackets.HitMarker(anyHead, anyKill));
		}

		// Sonido para los demás jugadores (el tirador lo reproduce localmente sin latencia)
		float pitchVar = 0.94F + random.nextFloat() * 0.12F;
		if (suppressed) {
			level.playSound(player, player.getX(), player.getEyeY(), player.getZ(), ModSounds.SUPPRESSED, SoundSource.PLAYERS, 2.0F, pitchVar);
		} else {
			level.playSound(player, player.getX(), player.getEyeY(), player.getZ(), ModSounds.shot(stats), SoundSource.PLAYERS, 9.0F, pitchVar);
		}
		if (stats.bolt()) {
			level.playSound(player, player.getX(), player.getEyeY(), player.getZ(),
				stats.category() == GunStats.GunCategory.SHOTGUN ? ModSounds.PUMP : ModSounds.BOLT, SoundSource.PLAYERS, 1.0F, 1.0F);
		}
	}

	public static float computeSpread(Player player, GunItem gun, ItemStack stack, boolean aiming) {
		GunStats stats = gun.stats;
		float spread;
		if (aiming) {
			spread = stats.adsSpread();
		} else {
			spread = stats.hipSpread() * GunItem.mod(stack, t -> t.hipSpread);
			if (player.isSprinting()) {
				spread *= 1.6F;
			}
		}
		double dx = player.getX() - player.xo;
		double dz = player.getZ() - player.zo;
		if (dx * dx + dz * dz > 0.0025) {
			spread *= aiming ? 1.6F : 1.35F;
		}
		if (!player.onGround()) {
			spread *= 2.0F;
		}
		if (player.isCrouching() && !SlideLogic.isSliding(player)) {
			spread *= 0.8F;
		}
		return spread;
	}

	private static boolean isHeadshot(Entity target, Vec3 hit) {
		if (!(target instanceof LivingEntity living)) {
			return false;
		}
		double headSize = 0.27 * living.getScale() * (living.isBaby() ? 0.6 : 1.0);
		return hit.y >= living.getEyeY() - headSize;
	}

	private record Shot(Vec3 pos, @Nullable Entity entity, boolean blockHit) {
	}

	private static Shot trace(ServerLevel level, Player shooter, Vec3 from, Vec3 dir, double maxDist) {
		Vec3 start = from;
		Vec3 end = from.add(dir.scale(maxDist));
		// Los bloques de vidrio se rompen y la bala sigue (máximo 2)
		BlockHitResult blockHit = null;
		for (int pierce = 0; pierce < 3; pierce++) {
			blockHit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter));
			if (blockHit.getType() != HitResult.Type.BLOCK) {
				break;
			}
			BlockPos pos = blockHit.getBlockPos();
			BlockState state = level.getBlockState(pos);
			if (pierce < 2 && (state.is(ConventionalBlockTags.GLASS_BLOCKS) || state.is(ConventionalBlockTags.GLASS_PANES))
				&& shooter.mayBuild()) {
				// Comprobar primero que ninguna entidad esté antes del vidrio
				Shot early = entityBefore(level, shooter, from, blockHit.getLocation());
				if (early != null) {
					return early;
				}
				level.destroyBlock(pos, false, shooter, 512);
				start = blockHit.getLocation().add(dir.scale(0.05));
				continue;
			}
			break;
		}
		Vec3 limit = blockHit != null && blockHit.getType() == HitResult.Type.BLOCK ? blockHit.getLocation() : end;
		Shot hit = entityBefore(level, shooter, from, limit);
		if (hit != null) {
			return hit;
		}
		if (blockHit != null && blockHit.getType() == HitResult.Type.BLOCK) {
			Vec3 p = blockHit.getLocation();
			BlockState state = level.getBlockState(blockHit.getBlockPos());
			if (!state.isAir()) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), p.x, p.y, p.z, 6, 0.04, 0.04, 0.04, 0.12);
			}
			return new Shot(p, null, true);
		}
		return new Shot(end, null, false);
	}

	private static @Nullable Shot entityBefore(ServerLevel level, Player shooter, Vec3 from, Vec3 to) {
		AABB box = new AABB(from, to).inflate(1.0);
		Entity best = null;
		Vec3 bestPos = null;
		double bestDist = Double.MAX_VALUE;
		for (Entity e : level.getEntities(shooter, box, e -> !e.isSpectator() && e.isPickable() && e.isAlive() && e != shooter.getVehicle())) {
			AABB bb = e.getBoundingBox().inflate(e instanceof Player ? 0.05 : 0.1);
			var clip = bb.clip(from, to);
			if (clip.isPresent()) {
				double d = from.distanceToSqr(clip.get());
				if (d < bestDist) {
					bestDist = d;
					best = e;
					bestPos = clip.get();
				}
			} else if (bb.contains(from)) {
				best = e;
				bestPos = from;
				bestDist = 0;
			}
		}
		return best == null ? null : new Shot(bestPos, best, false);
	}

	// ======================== RECARGA ========================

	public static void handleReload(ServerPlayer player) {
		ItemStack stack = player.getMainHandItem();
		if (!(stack.getItem() instanceof GunItem gun)) {
			return;
		}
		State st = state(player);
		if (st.reloadStack != null) {
			return;
		}
		int missing = gun.capacity(stack) - GunItem.getAmmo(stack);
		if (missing <= 0) {
			return;
		}
		Item ammoItem = ModItems.AMMO.get(gun.stats.ammo());
		if (!player.hasInfiniteMaterials() && countAmmo(player.getInventory(), ammoItem) <= 0) {
			player.sendOverlayMessage(Component.translatable("message.regenmaxarms.no_ammo", Component.translatable(ammoItem.getDescriptionId())));
			return;
		}
		int ticks = gun.reloadTicks(stack, missing);
		long now = player.level().getGameTime();
		st.reloadStack = stack;
		st.reloadSlot = player.getInventory().getSelectedSlot();
		st.reloadEnd = now + ticks;
		st.nextShell = now + 10;
		if (player.isUsingItem()) {
			player.stopUsingItem();
		}
		ServerPlayNetworking.send(player, new ModPackets.ReloadStart(ticks));
		if (gun.stats.category() != GunStats.GunCategory.SHOTGUN) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
				gun.stats.category() == GunStats.GunCategory.LMG ? ModSounds.RELOAD_LMG : ModSounds.RELOAD_MAG, SoundSource.PLAYERS, 1.0F,
				gun.stats.category() == GunStats.GunCategory.SNIPER ? 0.9F : 1.0F);
		}
	}

	private static void cancelReload(State st) {
		st.reloadStack = null;
		st.reloadSlot = -1;
	}

	public static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			State st = STATES.get(player.getUUID());
			if (st == null || st.reloadStack == null) {
				continue;
			}
			ItemStack held = player.getMainHandItem();
			if (held != st.reloadStack || player.getInventory().getSelectedSlot() != st.reloadSlot || !(held.getItem() instanceof GunItem gun)) {
				cancelReload(st);
				continue;
			}
			long now = player.level().getGameTime();
			if (gun.stats.category() == GunStats.GunCategory.SHOTGUN) {
				// Escopeta: cartucho a cartucho
				if (now >= st.nextShell) {
					st.nextShell = now + 9;
					if (!loadRounds(player, gun, held, 1)) {
						cancelReload(st);
						continue;
					}
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.RELOAD_SHELL, SoundSource.PLAYERS, 0.9F,
						0.95F + player.getRandom().nextFloat() * 0.1F);
					if (GunItem.getAmmo(held) >= gun.capacity(held)) {
						cancelReload(st);
					}
				}
			} else if (now >= st.reloadEnd) {
				loadRounds(player, gun, held, gun.capacity(held));
				cancelReload(st);
			}
		}
	}

	/** Carga hasta `max` balas desde el inventario. Devuelve false si no había munición. */
	private static boolean loadRounds(ServerPlayer player, GunItem gun, ItemStack stack, int max) {
		int missing = Math.min(max, gun.capacity(stack) - GunItem.getAmmo(stack));
		if (missing <= 0) {
			return false;
		}
		int taken;
		if (player.hasInfiniteMaterials()) {
			taken = missing;
		} else {
			taken = takeAmmo(player.getInventory(), ModItems.AMMO.get(gun.stats.ammo()), missing);
		}
		if (taken <= 0) {
			return false;
		}
		GunItem.setAmmo(stack, GunItem.getAmmo(stack) + taken);
		return true;
	}

	private static int countAmmo(Inventory inv, Item item) {
		int count = 0;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (s.is(item)) {
				count += s.getCount();
			}
		}
		return count;
	}

	private static int takeAmmo(Inventory inv, Item item, int amount) {
		int taken = 0;
		for (int i = 0; i < inv.getContainerSize() && taken < amount; i++) {
			ItemStack s = inv.getItem(i);
			if (s.is(item)) {
				int t = Math.min(amount - taken, s.getCount());
				s.shrink(t);
				taken += t;
			}
		}
		return taken;
	}

	// ======================== MODO DE DISPARO ========================

	public static void handleFireMode(ServerPlayer player) {
		ItemStack stack = player.getMainHandItem();
		if (stack.getItem() instanceof GunItem gun && gun.stats.fireModes().size() > 1) {
			GunItem.cycleFireMode(stack);
		}
	}

	private GunLogic() {
	}
}
