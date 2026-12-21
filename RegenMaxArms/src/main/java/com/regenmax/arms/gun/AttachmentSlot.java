package com.regenmax.arms.gun;

public enum AttachmentSlot {
	SCOPE("scope"),
	MUZZLE("muzzle"),
	GRIP("grip"),
	MAGAZINE("magazine");

	public final String key;

	AttachmentSlot(String key) {
		this.key = key;
	}
}
