package com.regenmax.arms.gun;

/** Calibres de munición. Cada uno tiene su propio item de munición. */
public enum AmmoType {
	NINE_MM("ammo_9mm"),
	FIVE_56("ammo_556"),
	SEVEN_62("ammo_762"),
	THREE_38("ammo_338"),
	TWELVE_GAUGE("ammo_12g");

	public final String itemId;

	AmmoType(String itemId) {
		this.itemId = itemId;
	}
}
