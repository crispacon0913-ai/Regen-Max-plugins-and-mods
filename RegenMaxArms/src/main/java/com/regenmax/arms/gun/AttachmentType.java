package com.regenmax.arms.gun;

import org.jspecify.annotations.Nullable;

/**
 * Aditamentos. Cada uno modifica las estadísticas del arma.
 * zoom: multiplicador de FOV al apuntar (solo miras). overlay: muestra la retícula de mira telescópica.
 */
public enum AttachmentType {
	RED_DOT("red_dot", AttachmentSlot.SCOPE, 0.82F, false, 1F, 1F, 1F, 1F, 1F, 1F, 1F, 1F),
	HOLO("holo_sight", AttachmentSlot.SCOPE, 0.75F, false, 1F, 1F, 1F, 1F, 1F, 1F, 1F, 1F),
	ACOG("acog_4x", AttachmentSlot.SCOPE, 0.28F, true, 1F, 1F, 1F, 1.12F, 1F, 1F, 1F, 1F),
	SNIPER_SCOPE("scope_8x", AttachmentSlot.SCOPE, 0.14F, true, 1F, 1F, 1F, 1.25F, 1F, 1F, 1F, 1F),
	SUPPRESSOR("suppressor", AttachmentSlot.MUZZLE, 1F, false, 0.9F, 0.92F, 0.95F, 1.05F, 1F, 1F, 1F, 0.96F),
	COMPENSATOR("compensator", AttachmentSlot.MUZZLE, 1F, false, 0.72F, 0.8F, 1F, 1F, 1F, 1F, 1F, 1F),
	VERTICAL_GRIP("vertical_grip", AttachmentSlot.GRIP, 1F, false, 0.78F, 1F, 0.88F, 1F, 1F, 1F, 1F, 1F),
	ANGLED_GRIP("angled_grip", AttachmentSlot.GRIP, 1F, false, 0.95F, 0.7F, 1F, 0.7F, 1F, 1F, 1F, 1F),
	EXTENDED_MAG("extended_mag", AttachmentSlot.MAGAZINE, 1F, false, 1F, 1F, 1F, 1.05F, 1.5F, 1.12F, 1F, 1F);

	public final String id;
	public final AttachmentSlot slot;
	public final float zoom;
	public final boolean scopeOverlay;
	public final float recoilV;
	public final float recoilH;
	public final float hipSpread;
	public final float adsTime;
	public final float capacity;
	public final float reloadTime;
	public final float range;
	public final float damage;

	AttachmentType(String id, AttachmentSlot slot, float zoom, boolean scopeOverlay, float recoilV, float recoilH, float hipSpread, float adsTime,
		float capacity, float reloadTime, float range, float damage) {
		this.id = id;
		this.slot = slot;
		this.zoom = zoom;
		this.scopeOverlay = scopeOverlay;
		this.recoilV = recoilV;
		this.recoilH = recoilH;
		this.hipSpread = hipSpread;
		this.adsTime = adsTime;
		this.capacity = capacity;
		this.reloadTime = reloadTime;
		this.range = range;
		this.damage = damage;
	}

	public static @Nullable AttachmentType byId(String id) {
		for (AttachmentType type : values()) {
			if (type.id.equals(id)) {
				return type;
			}
		}
		return null;
	}
}
