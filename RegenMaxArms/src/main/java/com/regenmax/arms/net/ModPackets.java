package com.regenmax.arms.net;

import com.regenmax.arms.RegenMaxArms;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/** Todos los paquetes de red del mod. */
public final class ModPackets {
	static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> makeType(String name) {
		return new CustomPacketPayload.Type<>(RegenMaxArms.id(name));
	}

	// ---------- Cliente -> Servidor ----------

	/** Disparo. yaw/pitch = hacia dónde miraba el cliente al disparar (incluye el retroceso aplicado). */
	public record Shoot(float yaw, float pitch) implements CustomPacketPayload {
		public static final Type<Shoot> TYPE = ModPackets.makeType("shoot");
		public static final StreamCodec<ByteBuf, Shoot> CODEC = StreamCodec.composite(
			ByteBufCodecs.FLOAT, Shoot::yaw, ByteBufCodecs.FLOAT, Shoot::pitch, Shoot::new);

		@Override
		public Type<Shoot> type() {
			return TYPE;
		}
	}

	public record Reload() implements CustomPacketPayload {
		public static final Type<Reload> TYPE = ModPackets.makeType("reload");
		public static final StreamCodec<ByteBuf, Reload> CODEC = StreamCodec.unit(new Reload());

		@Override
		public Type<Reload> type() {
			return TYPE;
		}
	}

	public record CycleFireMode() implements CustomPacketPayload {
		public static final Type<CycleFireMode> TYPE = ModPackets.makeType("fire_mode");
		public static final StreamCodec<ByteBuf, CycleFireMode> CODEC = StreamCodec.unit(new CycleFireMode());

		@Override
		public Type<CycleFireMode> type() {
			return TYPE;
		}
	}

	public record Slide(boolean sliding) implements CustomPacketPayload {
		public static final Type<Slide> TYPE = ModPackets.makeType("slide");
		public static final StreamCodec<ByteBuf, Slide> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Slide::sliding, Slide::new);

		@Override
		public Type<Slide> type() {
			return TYPE;
		}
	}

	// ---------- Servidor -> Cliente ----------

	/** Efecto visual de un disparo (trazadora, impacto, fogonazo) para todos los jugadores cercanos. */
	public record ShotFx(int shooterId, Vec3 from, Vec3 to, boolean suppressed, boolean hitBlock) implements CustomPacketPayload {
		public static final Type<ShotFx> TYPE = ModPackets.makeType("shot_fx");
		public static final StreamCodec<ByteBuf, ShotFx> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, ShotFx::shooterId,
			Vec3.STREAM_CODEC, ShotFx::from,
			Vec3.STREAM_CODEC, ShotFx::to,
			ByteBufCodecs.BOOL, ShotFx::suppressed,
			ByteBufCodecs.BOOL, ShotFx::hitBlock,
			ShotFx::new);

		@Override
		public Type<ShotFx> type() {
			return TYPE;
		}
	}

	/** Confirma el inicio de una recarga (duración en ticks) para sincronizar la animación. */
	public record ReloadStart(int ticks) implements CustomPacketPayload {
		public static final Type<ReloadStart> TYPE = ModPackets.makeType("reload_start");
		public static final StreamCodec<ByteBuf, ReloadStart> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, ReloadStart::ticks, ReloadStart::new);

		@Override
		public Type<ReloadStart> type() {
			return TYPE;
		}
	}

	/** Marcador de impacto para el tirador. */
	public record HitMarker(boolean headshot, boolean kill) implements CustomPacketPayload {
		public static final Type<HitMarker> TYPE = ModPackets.makeType("hit_marker");
		public static final StreamCodec<ByteBuf, HitMarker> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, HitMarker::headshot, ByteBufCodecs.BOOL, HitMarker::kill, HitMarker::new);

		@Override
		public Type<HitMarker> type() {
			return TYPE;
		}
	}

	public record SlideState(int entityId, boolean sliding) implements CustomPacketPayload {
		public static final Type<SlideState> TYPE = ModPackets.makeType("slide_state");
		public static final StreamCodec<ByteBuf, SlideState> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, SlideState::entityId, ByteBufCodecs.BOOL, SlideState::sliding, SlideState::new);

		@Override
		public Type<SlideState> type() {
			return TYPE;
		}
	}

	/** Granada cegadora: intensidad 0..1 y duración en ticks. */
	public record Flash(float intensity, int ticks) implements CustomPacketPayload {
		public static final Type<Flash> TYPE = ModPackets.makeType("flash");
		public static final StreamCodec<ByteBuf, Flash> CODEC = StreamCodec.composite(
			ByteBufCodecs.FLOAT, Flash::intensity, ByteBufCodecs.VAR_INT, Flash::ticks, Flash::new);

		@Override
		public Type<Flash> type() {
			return TYPE;
		}
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Shoot.TYPE, Shoot.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Reload.TYPE, Reload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CycleFireMode.TYPE, CycleFireMode.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Slide.TYPE, Slide.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ShotFx.TYPE, ShotFx.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ReloadStart.TYPE, ReloadStart.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(HitMarker.TYPE, HitMarker.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SlideState.TYPE, SlideState.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Flash.TYPE, Flash.CODEC);
	}

	private ModPackets() {
	}
}
