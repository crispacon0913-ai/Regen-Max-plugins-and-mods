package com.regenmax.arms.grenade;

import com.regenmax.arms.net.ModPackets;
import com.regenmax.arms.registry.ModEntities;
import com.regenmax.arms.registry.ModItems;
import com.regenmax.arms.registry.ModSounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Granada con rebotes físicos, mecha y tres efectos: fragmentación, humo y cegadora. */
public class GrenadeEntity extends ThrowableItemProjectile {
	private static final EntityDataAccessor<Integer> DATA_TYPE = SynchedEntityData.defineId(GrenadeEntity.class, EntityDataSerializers.INT);
	/** > 0 mientras la nube de humo está activa (ticks restantes). */
	private static final EntityDataAccessor<Integer> DATA_SMOKE = SynchedEntityData.defineId(GrenadeEntity.class, EntityDataSerializers.INT);
	public static final int SMOKE_DURATION = 420;
	private int fuse = -1;

	public GrenadeEntity(EntityType<? extends GrenadeEntity> type, Level level) {
		super(type, level);
	}

	public GrenadeEntity(Level level, LivingEntity owner, ItemStack stack, GrenadeType type) {
		super(ModEntities.GRENADE, owner, level, stack);
		this.entityData.set(DATA_TYPE, type.ordinal());
		this.fuse = type.fuse;
	}

	public GrenadeType getGrenadeType() {
		return GrenadeType.byId(this.entityData.get(DATA_TYPE));
	}

	public int getSmokeTicks() {
		return this.entityData.get(DATA_SMOKE);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_TYPE, 0);
		builder.define(DATA_SMOKE, 0);
	}

	@Override
	protected Item getDefaultItem() {
		return ModItems.GRENADES.get(GrenadeType.FRAG);
	}

	@Override
	protected double getDefaultGravity() {
		return 0.045;
	}

	@Override
	public void tick() {
		int smoke = this.getSmokeTicks();
		if (smoke > 0) {
			// Nube de humo activa: la granada queda quieta emitiendo humo
			this.setDeltaMovement(Vec3.ZERO);
			if (this.level().isClientSide()) {
				this.emitSmoke(smoke);
			} else {
				this.entityData.set(DATA_SMOKE, smoke - 1);
				if (smoke - 1 <= 0) {
					this.discard();
				}
			}
			return;
		}
		super.tick();
		if (this.level().isClientSide()) {
			if (this.getGrenadeType() == GrenadeType.SMOKE || this.tickCount % 2 == 0) {
				this.level().addParticle(ParticleTypes.SMOKE, this.getX(), this.getY() + 0.1, this.getZ(), 0, 0.01, 0);
			}
			return;
		}
		if (this.fuse < 0) {
			this.fuse = this.getGrenadeType().fuse;
		}
		if (--this.fuse <= 0) {
			this.detonate();
		}
	}

	@Override
	protected void onHit(HitResult hit) {
		// Sin eventos de juego por cada rebote; solo física
		if (hit.getType() == HitResult.Type.BLOCK) {
			this.onHitBlock((BlockHitResult) hit);
		} else if (hit.getType() == HitResult.Type.ENTITY) {
			this.onHitEntity((EntityHitResult) hit);
		}
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		Vec3 v = this.getDeltaMovement();
		Direction face = hit.getDirection();
		double speed = v.length();
		Vec3 n = face.getUnitVec3();
		// Reflejo con pérdida de energía
		double dot = v.dot(n);
		Vec3 reflected = v.subtract(n.scale(2 * dot));
		Vec3 normalPart = n.scale(reflected.dot(n));
		Vec3 tangentPart = reflected.subtract(normalPart);
		Vec3 out = normalPart.scale(0.38).add(tangentPart.scale(0.7));
		if (face == Direction.UP && Math.abs(out.y) < 0.1) {
			out = new Vec3(out.x * 0.75, 0, out.z * 0.75);
			if (out.horizontalDistanceSqr() < 0.0004) {
				out = Vec3.ZERO;
			}
		}
		this.setDeltaMovement(out);
		double offset = face == Direction.UP ? 0.01 : face == Direction.DOWN ? 0.27 : 0.14;
		this.setPos(hit.getLocation().add(n.scale(offset)));
		if (speed > 0.18 && !this.level().isClientSide()) {
			this.level().playSound(null, this.getX(), this.getY(), this.getZ(), ModSounds.GRENADE_BOUNCE, SoundSource.PLAYERS,
				(float) Math.min(1.0, speed), 0.9F + this.random.nextFloat() * 0.2F);
		}
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		this.setDeltaMovement(this.getDeltaMovement().scale(-0.25));
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return super.canHitEntity(entity) && entity != this.getOwner();
	}

	private void detonate() {
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		double x = this.getX();
		double y = this.getY() + 0.15;
		double z = this.getZ();
		switch (this.getGrenadeType()) {
			case FRAG -> {
				level.explode(this, level.damageSources().explosion(this, this.getOwner()), null, x, y, z, 3.4F, false, Level.ExplosionInteraction.NONE);
				level.playSound(null, x, y, z, ModSounds.FRAG, SoundSource.PLAYERS, 8.0F, 0.9F + this.random.nextFloat() * 0.2F);
				level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y, z, 30, 1.2, 0.6, 1.2, 0.03);
				this.discard();
			}
			case SMOKE -> {
				level.playSound(null, x, y, z, ModSounds.SMOKE, SoundSource.PLAYERS, 2.0F, 1.0F);
				this.entityData.set(DATA_SMOKE, SMOKE_DURATION);
				this.setDeltaMovement(Vec3.ZERO);
			}
			case FLASH -> {
				level.playSound(null, x, y, z, ModSounds.FLASHBANG, SoundSource.PLAYERS, 6.0F, 1.0F);
				level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), x, y, z, 1, 0, 0, 0, 0);
				level.sendParticles(ParticleTypes.CLOUD, x, y, z, 12, 0.3, 0.3, 0.3, 0.05);
				Vec3 center = new Vec3(x, y, z);
				for (ServerPlayer player : level.players()) {
					float intensity = this.flashIntensity(level, player, center, 26.0);
					if (intensity > 0.05F) {
						ServerPlayNetworking.send(player, new ModPackets.Flash(intensity, Math.round(30 + 110 * intensity)));
					}
				}
				for (Mob mob : level.getEntitiesOfClass(Mob.class, this.getBoundingBox().inflate(12))) {
					float intensity = this.flashIntensity(level, mob, center, 12.0);
					if (intensity > 0.1F) {
						int ticks = Math.round(60 + 100 * intensity);
						mob.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, ticks));
						mob.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 2));
					}
				}
				this.discard();
			}
		}
	}

	private float flashIntensity(ServerLevel level, LivingEntity viewer, Vec3 center, double radius) {
		Vec3 eye = viewer.getEyePosition();
		double dist = eye.distanceTo(center);
		if (dist > radius) {
			return 0;
		}
		HitResult clip = level.clip(new ClipContext(center, eye, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, this));
		if (clip.getType() != HitResult.Type.MISS) {
			return 0; // hay una pared en medio
		}
		Vec3 toFlash = center.subtract(eye).normalize();
		double dot = viewer.getViewVector(1.0F).dot(toFlash);
		float facing = dot > 0.6 ? 1.0F : dot > 0.0 ? 0.65F : 0.3F;
		float distance = (float) Mth.clamp(1.15 - dist / radius, 0.0, 1.0);
		return Mth.clamp(facing * distance, 0.0F, 1.0F);
	}

	private void emitSmoke(int ticksLeft) {
		RandomSource r = this.random;
		float age = (SMOKE_DURATION - ticksLeft) / 40.0F;
		float radius = Math.min(4.5F, 1.0F + age * 1.5F);
		int count = ticksLeft < 60 ? 2 : 5;
		for (int i = 0; i < count; i++) {
			double a = r.nextDouble() * Math.PI * 2;
			double d = Math.sqrt(r.nextDouble()) * radius;
			double px = this.getX() + Math.cos(a) * d;
			double pz = this.getZ() + Math.sin(a) * d;
			double py = this.getY() + r.nextDouble() * Math.min(3.2, radius * 0.8);
			this.level().addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, px, py, pz,
				(r.nextDouble() - 0.5) * 0.02, 0.004, (r.nextDouble() - 0.5) * 0.02);
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("GrenadeType", this.entityData.get(DATA_TYPE));
		output.putInt("Fuse", this.fuse);
		output.putInt("Smoke", this.getSmokeTicks());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(DATA_TYPE, input.getIntOr("GrenadeType", 0));
		this.fuse = input.getIntOr("Fuse", 40);
		this.entityData.set(DATA_SMOKE, input.getIntOr("Smoke", 0));
	}
}
