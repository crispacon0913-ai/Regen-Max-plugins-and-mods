package com.regenmax.arms.client.mixin;

import com.regenmax.arms.client.ClientGunState;
import com.regenmax.arms.client.SlideClient;
import com.regenmax.arms.gun.GunItem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow
	protected abstract void move(float forwards, float up, float right);

	@Shadow
	private boolean detached;

	/** Zoom al apuntar + pequeño aumento de FOV al deslizarse. */
	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void regenmaxarms$zoom(float partialTicks, CallbackInfoReturnable<Float> cir) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		float fov = cir.getReturnValueF();
		ItemStack stack = player.getMainHandItem();
		if (stack.getItem() instanceof GunItem gun && Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
			float aim = ClientGunState.lerp(partialTicks, ClientGunState.aimO, ClientGunState.aim);
			aim = aim * aim * (3 - 2 * aim);
			fov *= Mth.lerp(aim, 1.0F, gun.zoom(stack));
		}
		float slide = SlideClient.slideAmount(player.getId(), partialTicks);
		fov *= 1.0F + 0.07F * slide;
		cir.setReturnValue(fov);
	}

	/** Al deslizarse la cámara baja un poco más que al agacharse. */
	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void regenmaxarms$slideCamera(float partialTicks, CallbackInfo ci) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || this.detached) {
			return;
		}
		float slide = SlideClient.slideAmount(player.getId(), partialTicks);
		if (slide > 0) {
			this.move(0, -0.32F * slide, 0);
		}
	}
}
