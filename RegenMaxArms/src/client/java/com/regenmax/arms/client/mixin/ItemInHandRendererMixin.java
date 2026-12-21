package com.regenmax.arms.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.regenmax.arms.client.render.FirstPersonGunRenderer;
import com.regenmax.arms.gun.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void regenmaxarms$renderGun(AbstractClientPlayer player, float frameInterp, float xRot, InteractionHand hand, float attack, ItemStack itemStack,
		float inverseArmHeight, PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, CallbackInfo ci) {
		if (!(player instanceof LocalPlayer local) || player != Minecraft.getInstance().player) {
			return;
		}
		ItemStack main = local.getMainHandItem();
		if (main.getItem() instanceof GunItem gun) {
			ci.cancel();
			if (hand == InteractionHand.MAIN_HAND && !player.isScoping()) {
				FirstPersonGunRenderer.render((ItemInHandRenderer) (Object) this, local, main, gun, frameInterp, poseStack, collector, lightCoords);
			}
			// la mano secundaria se oculta mientras se empuña un arma
		}
	}
}
