package com.regenmax.arms.client.mixin;

import com.regenmax.arms.client.ClientGunState;
import com.regenmax.arms.gun.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	/** Sensibilidad reducida al apuntar con zoom. */
	@Redirect(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void regenmaxarms$scaleSensitivity(LocalPlayer player, double xo, double yo) {
		ItemStack stack = player.getMainHandItem();
		if (stack.getItem() instanceof GunItem gun && Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
			float aim = ClientGunState.aim;
			float factor = Mth.lerp(aim, 1.0F, Math.min(1.0F, gun.zoom(stack) * 1.15F));
			xo *= factor;
			yo *= factor;
		}
		player.turn(xo, yo);
	}

	/** Retroceso de cámara aplicado suavemente cada frame. */
	@Inject(method = "handleAccumulatedMovement", at = @At("TAIL"))
	private void regenmaxarms$recoil(CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && mc.gui.screen() == null) {
			ClientGunState.applyCameraRecoil(mc.player);
		}
	}
}
