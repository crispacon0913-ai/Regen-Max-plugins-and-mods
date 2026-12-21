package com.regenmax.arms.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.regenmax.arms.client.ClientGunState;
import com.regenmax.arms.client.SlideClient;
import com.regenmax.arms.gun.GunItem;
import com.regenmax.arms.gun.GunStats;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Animación procedural del arma en primera persona:
 * cadera <-> apuntar (alineando la mira con el centro de la pantalla), retroceso, recarga,
 * cerrojo/bombeo, sprint, desenfundar, deslizamiento y respiración.
 */
public final class FirstPersonGunRenderer {
	public static void render(ItemInHandRenderer renderer, LocalPlayer player, ItemStack stack, GunItem gun, float partial, PoseStack pose,
		SubmitNodeCollector collector, int light) {
		if (ClientGunState.scopedIn(player, partial)) {
			return; // con mira telescópica se dibuja la retícula en el HUD
		}
		GunStats stats = gun.stats;
		float aimRaw = ClientGunState.lerp(partial, ClientGunState.aimO, ClientGunState.aim);
		float aim = aimRaw * aimRaw * (3 - 2 * aimRaw); // suavizado
		float sprint = smooth(ClientGunState.lerp(partial, ClientGunState.sprintO, ClientGunState.sprint));
		float kick = ClientGunState.lerp(partial, ClientGunState.kickO, ClientGunState.kick);
		float equip = ClientGunState.lerp(partial, ClientGunState.equipO, ClientGunState.equip);
		float bolt = ClientGunState.lerp(partial, ClientGunState.boltO, ClientGunState.bolt);
		float reload = ClientGunState.reloadProgress(partial);
		float slide = SlideClient.slideAmount(player.getId(), partial);
		float time = player.tickCount + partial;

		float[] hip = GunModelData.hip(stats.id());
		float[] ads = GunModelData.ads(stats.id(), ClientGunState.scopeId(stack));

		float x = Mth.lerp(aim, hip[0], ads[0]);
		float y = Mth.lerp(aim, hip[1], ads[1]);
		float z = Mth.lerp(aim, hip[2], ads[2]);
		float rotX = 0, rotY = 0, rotZ = 0;

		// Respiración / balanceo en reposo
		float breathe = 1.0F - 0.85F * aim;
		y += Mth.sin(time * 0.06F) * 0.006F * breathe;
		x += Mth.cos(time * 0.03F) * 0.004F * breathe;

		// Sprint: arma inclinada hacia abajo y al lado
		x += -0.06F * sprint;
		y += -0.05F * sprint;
		z += 0.04F * sprint;
		rotY += 38.0F * sprint;
		rotX += -14.0F * sprint;
		rotZ += 10.0F * sprint;
		if (sprint > 0) {
			float bob = Mth.sin(time * 0.66F);
			y += Math.abs(bob) * 0.02F * sprint;
			rotZ += bob * 3.0F * sprint;
		}

		// Deslizamiento: arma ladeada
		rotZ += 18.0F * slide * (1 - aim);
		x += -0.03F * slide * (1 - aim);

		// Desenfundar
		float e = 1.0F - equip;
		y -= 0.45F * e * e;
		rotX -= 50.0F * e * e;

		// Recarga: baja, gira y vuelve
		if (reload > 0) {
			float r = Mth.sin(reload * Mth.PI);
			float shake = stats.category() == GunStats.GunCategory.SHOTGUN ? 0 : Mth.sin(Mth.clamp((reload - 0.35F) / 0.25F, 0, 1) * Mth.PI);
			y += -0.14F * r - 0.025F * shake;
			x += -0.02F * r;
			z += 0.06F * r;
			rotZ += 32.0F * r;
			rotX += 16.0F * r + 6.0F * shake;
			if (stats.category() == GunStats.GunCategory.SHOTGUN) {
				// cartucho a cartucho: pequeño empuje rítmico
				rotX += Mth.sin(reload * 40.0F) * 2.0F * r;
			}
		}

		// Cerrojo / bombeo tras el disparo
		if (bolt > 0) {
			float b = Mth.sin((1 - bolt) * Mth.PI);
			y += -0.05F * b * (1 - 0.5F * aim);
			rotZ += 14.0F * b;
			rotX += 5.0F * b;
			if (aim > 0.5F) {
				x += 0.04F * b;
			}
		}

		// Retroceso visual
		float k = Math.min(kick, 1.6F);
		z += 0.075F * k * (1 - 0.45F * aim);
		y += 0.012F * k;
		rotX += 5.5F * k * (1 - 0.55F * aim);
		rotZ += (Mth.sin(time * 13.0F) * 1.5F) * k * (1 - aim);

		pose.pushPose();
		pose.translate(x, y, z);
		pose.mulPose(Axis.YP.rotationDegrees(rotY));
		pose.mulPose(Axis.XP.rotationDegrees(rotX));
		pose.mulPose(Axis.ZP.rotationDegrees(rotZ));
		renderer.renderItem(player, stack, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, pose, collector, light);
		pose.popPose();
	}

	private static float smooth(float t) {
		return t * t * (3 - 2 * t);
	}

	private FirstPersonGunRenderer() {
	}
}
