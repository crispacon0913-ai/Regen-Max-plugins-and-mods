package com.regenmax.arms.client.mixin;

import com.regenmax.arms.client.render.SlideRenderState;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Piernas estiradas hacia delante durante el deslizamiento (una flexionada). */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {
	@Shadow
	@Final
	public ModelPart rightLeg;
	@Shadow
	@Final
	public ModelPart leftLeg;
	@Shadow
	@Final
	public ModelPart head;
	@Shadow
	@Final
	public ModelPart leftArm;

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
	private void regenmaxarms$slideLegs(HumanoidRenderState state, CallbackInfo ci) {
		if (!(state instanceof SlideRenderState slideState)) {
			return;
		}
		float s = slideState.regenmaxarms$getSlide();
		if (s <= 0) {
			return;
		}
		this.rightLeg.xRot = Mth.lerp(s, this.rightLeg.xRot, -1.25F);
		this.rightLeg.zRot = Mth.lerp(s, this.rightLeg.zRot, 0.08F);
		this.leftLeg.xRot = Mth.lerp(s, this.leftLeg.xRot, -0.55F);
		this.leftLeg.zRot = Mth.lerp(s, this.leftLeg.zRot, -0.15F);
		this.head.xRot = Mth.lerp(s, this.head.xRot, this.head.xRot + 0.45F);
	}
}
