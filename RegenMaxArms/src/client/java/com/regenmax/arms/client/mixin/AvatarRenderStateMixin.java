package com.regenmax.arms.client.mixin;

import com.regenmax.arms.client.render.SlideRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AvatarRenderState.class)
public abstract class AvatarRenderStateMixin implements SlideRenderState {
	@Unique
	private float regenmaxarms$slide;

	@Override
	public float regenmaxarms$getSlide() {
		return this.regenmaxarms$slide;
	}

	@Override
	public void regenmaxarms$setSlide(float slide) {
		this.regenmaxarms$slide = slide;
	}
}
