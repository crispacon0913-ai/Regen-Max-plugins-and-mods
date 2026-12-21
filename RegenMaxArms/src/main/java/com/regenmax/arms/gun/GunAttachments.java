package com.regenmax.arms.gun;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jspecify.annotations.Nullable;

/** Componente de datos con los aditamentos instalados (ids, "" = vacío). */
public record GunAttachments(String scope, String muzzle, String grip, String magazine) {
	public static final GunAttachments EMPTY = new GunAttachments("", "", "", "");

	public static final Codec<GunAttachments> CODEC = RecordCodecBuilder.create(i -> i.group(
		Codec.STRING.optionalFieldOf("scope", "").forGetter(GunAttachments::scope),
		Codec.STRING.optionalFieldOf("muzzle", "").forGetter(GunAttachments::muzzle),
		Codec.STRING.optionalFieldOf("grip", "").forGetter(GunAttachments::grip),
		Codec.STRING.optionalFieldOf("magazine", "").forGetter(GunAttachments::magazine)
	).apply(i, GunAttachments::new));

	public static final StreamCodec<ByteBuf, GunAttachments> STREAM_CODEC = StreamCodec.composite(
		ByteBufCodecs.STRING_UTF8, GunAttachments::scope,
		ByteBufCodecs.STRING_UTF8, GunAttachments::muzzle,
		ByteBufCodecs.STRING_UTF8, GunAttachments::grip,
		ByteBufCodecs.STRING_UTF8, GunAttachments::magazine,
		GunAttachments::new
	);

	public String get(AttachmentSlot slot) {
		return switch (slot) {
			case SCOPE -> this.scope;
			case MUZZLE -> this.muzzle;
			case GRIP -> this.grip;
			case MAGAZINE -> this.magazine;
		};
	}

	public @Nullable AttachmentType getType(AttachmentSlot slot) {
		String id = this.get(slot);
		return id.isEmpty() ? null : AttachmentType.byId(id);
	}

	public GunAttachments with(AttachmentSlot slot, String id) {
		return switch (slot) {
			case SCOPE -> new GunAttachments(id, this.muzzle, this.grip, this.magazine);
			case MUZZLE -> new GunAttachments(this.scope, id, this.grip, this.magazine);
			case GRIP -> new GunAttachments(this.scope, this.muzzle, id, this.magazine);
			case MAGAZINE -> new GunAttachments(this.scope, this.muzzle, this.grip, id);
		};
	}

	public List<AttachmentType> all() {
		List<AttachmentType> list = new ArrayList<>();
		for (AttachmentSlot slot : AttachmentSlot.values()) {
			AttachmentType type = this.getType(slot);
			if (type != null) {
				list.add(type);
			}
		}
		return list;
	}

	public boolean isEmpty() {
		return this.scope.isEmpty() && this.muzzle.isEmpty() && this.grip.isEmpty() && this.magazine.isEmpty();
	}

	/** Lista de strings para custom_model_data (índice 0..3), usada por los modelos de item para dibujar los aditamentos. */
	public List<String> modelStrings() {
		return List.of(this.scope, this.muzzle, this.grip, this.magazine);
	}
}
