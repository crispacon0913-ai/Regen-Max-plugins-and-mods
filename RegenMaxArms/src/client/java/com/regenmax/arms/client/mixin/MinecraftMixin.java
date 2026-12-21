package com.regenmax.arms.client.mixin;

import com.regenmax.arms.gun.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Con un arma en la mano, el clic izquierdo dispara en vez de golpear/romper bloques. */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Shadow
	public @Nullable LocalPlayer player;

	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void regenmaxarms$noAttack(CallbackInfoReturnable<Boolean> cir) {
		if (this.player != null && this.player.getMainHandItem().getItem() instanceof GunItem) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void regenmaxarms$noMining(boolean down, CallbackInfo ci) {
		if (this.player != null && this.player.getMainHandItem().getItem() instanceof GunItem) {
			ci.cancel();
		}
	}
}
