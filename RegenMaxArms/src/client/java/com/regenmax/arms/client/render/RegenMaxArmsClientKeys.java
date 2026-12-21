package com.regenmax.arms.client.render;

import com.regenmax.arms.client.RegenMaxArmsClient;
import net.minecraft.network.chat.Component;

final class RegenMaxArmsClientKeys {
	static Component reloadKeyName() {
		return RegenMaxArmsClient.KEY_RELOAD.getTranslatedKeyMessage();
	}

	private RegenMaxArmsClientKeys() {
	}
}
