package com.regenmax.arms.grenade;

public enum GrenadeType {
	FRAG("frag_grenade", 60),
	SMOKE("smoke_grenade", 40),
	FLASH("flashbang", 32);

	public final String id;
	public final int fuse;

	GrenadeType(String id, int fuse) {
		this.id = id;
		this.fuse = fuse;
	}

	public static GrenadeType byId(int id) {
		GrenadeType[] values = values();
		return values[Math.floorMod(id, values.length)];
	}
}
