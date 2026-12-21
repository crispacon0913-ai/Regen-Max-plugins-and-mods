package com.regenmax.arms.gun;

public enum FireMode {
	SEMI("semi"),
	BURST("burst"),
	AUTO("auto");

	public final String key;

	FireMode(String key) {
		this.key = key;
	}

	public static FireMode byId(int id) {
		FireMode[] values = values();
		return values[Math.floorMod(id, values.length)];
	}
}
