package com.regenmax.arms.gun;

import com.regenmax.arms.net.ModPackets;
import com.regenmax.arms.registry.ModSounds;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/** Estado del deslizamiento en el servidor: lo reenvía a los demás jugadores para la animación en tercera persona. */
public final class SlideLogic {
	private static final Map<UUID, Long> SLIDING = new HashMap<>();

	public static void handle(ServerPlayer player, boolean sliding) {
		long now = player.level().getGameTime();
		if (sliding) {
			Long last = SLIDING.get(player.getUUID());
			if (last != null && now - last < 10) {
				return; // anti-spam
			}
			SLIDING.put(player.getUUID(), now);
			player.level().playSound(player, player.getX(), player.getY(), player.getZ(), ModSounds.SLIDE, SoundSource.PLAYERS, 0.8F, 1.0F);
		} else {
			SLIDING.remove(player.getUUID());
		}
		ModPackets.SlideState packet = new ModPackets.SlideState(player.getId(), sliding);
		for (ServerPlayer other : PlayerLookup.tracking(player)) {
			if (other != player) {
				ServerPlayNetworking.send(other, packet);
			}
		}
	}

	public static boolean isSliding(Player player) {
		Long start = SLIDING.get(player.getUUID());
		return start != null && player.level().getGameTime() - start < 30;
	}

	public static void remove(Player player) {
		SLIDING.remove(player.getUUID());
	}

	private SlideLogic() {
	}
}
