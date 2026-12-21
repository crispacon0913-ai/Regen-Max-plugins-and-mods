package com.regenmax.arms.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.regenmax.arms.client.SlideClient;
import com.regenmax.arms.client.render.SlideRenderState;
import com.regenmax.arms.grenade.GrenadeItem;
import com.regenmax.arms.gun.GunItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
	/** Tercera persona: arma sostenida con las dos manos; al apuntar, brazos al frente. */
	@Inject(method = "getArmPose(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/client/model/HumanoidModel$ArmPose;",
		at = @At("HEAD"), cancellable = true)
	private static void regenmaxarms$gunPose(Avatar avatar, ItemStack stack, InteractionHand hand, CallbackInfoReturnable<HumanoidModel.ArmPose> cir) {
		if (stack.getItem() instanceof GunItem && hand == InteractionHand.MAIN_HAND) {
			boolean aiming = avatar.isUsingItem() && avatar.getUsedItemHand() == hand;
			cir.setReturnValue(aiming ? HumanoidModel.ArmPose.BOW_AND_ARROW : HumanoidModel.ArmPose.CROSSBOW_HOLD);
		} else if (stack.getItem() instanceof GrenadeItem && avatar.isUsingItem()) {
			cir.setReturnValue(HumanoidModel.ArmPose.THROW_TRIDENT);
		}
	}

	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
		at = @At("TAIL"), require = 0)
	private void regenmaxarms$extractSlide(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		((SlideRenderState) state).regenmaxarms$setSlide(SlideClient.slideAmount(((Entity) entity).getId(), partialTicks));
	}

	/** Cuerpo inclinado hacia atrás durante el deslizamiento. */
	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("TAIL"))
	private void regenmaxarms$slideTilt(AvatarRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		float slide = ((SlideRenderState) state).regenmaxarms$getSlide();
		if (slide > 0) {
			poseStack.translate(0.0F, -0.15F * slide, 0.0F);
			poseStack.mulPose(Axis.XP.rotationDegrees(-32.0F * slide));
		}
	}
}
