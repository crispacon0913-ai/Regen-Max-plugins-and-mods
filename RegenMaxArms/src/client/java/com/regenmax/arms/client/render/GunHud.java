package com.regenmax.arms.client.render;

import com.regenmax.arms.RegenMaxArms;
import com.regenmax.arms.client.ClientGunState;
import com.regenmax.arms.client.SlideClient;
import com.regenmax.arms.gun.AttachmentSlot;
import com.regenmax.arms.gun.AttachmentType;
import com.regenmax.arms.gun.GunItem;
import com.regenmax.arms.gun.GunLogic;
import com.regenmax.arms.gun.GunStats;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/** HUD del arma: munición, modo de disparo, mira dinámica, marcador de impacto, retícula de mira telescópica y destello. */
public final class GunHud {
	private static final Identifier SCOPE_4X = RegenMaxArms.id("textures/gui/scope_4x.png");
	private static final Identifier SCOPE_8X = RegenMaxArms.id("textures/gui/scope_8x.png");

	/** Reemplaza la mira vanilla cuando se empuña un arma. Devuelve true si se dibujó la nuestra. */
	public static boolean crosshair(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || !(player.getMainHandItem().getItem() instanceof GunItem gun) || !mc.options.getCameraType().isFirstPerson()) {
			return false;
		}
		float partial = delta.getGameTimeDeltaPartialTick(true);
		ItemStack stack = player.getMainHandItem();
		int cx = g.guiWidth() / 2;
		int cy = g.guiHeight() / 2;
		float aim = ClientGunState.lerp(partial, ClientGunState.aimO, ClientGunState.aim);
		if (aim < 0.6F && !ClientGunState.isReloading()) {
			float spread = GunLogic.computeSpread(player, gun, stack, false);
			spread += ClientGunState.lerp(partial, ClientGunState.kickO, ClientGunState.kick) * 1.2F;
			float fov = mc.options.fov().get();
			int gap = 2 + Math.round((float) (Math.tan(Math.toRadians(spread * 0.5)) / Math.tan(Math.toRadians(fov * 0.5)) * cy));
			gap = Mth.clamp(gap, 2, 60);
			int alpha = Math.round(255 * (1.0F - aim / 0.6F));
			int col = ARGB.color(alpha, 255, 255, 255);
			int shadow = ARGB.color(alpha / 2, 0, 0, 0);
			int len = 5;
			if (gun.stats.category() == GunStats.GunCategory.SHOTGUN) {
				g.outline(cx - gap - 1, cy - gap - 1, gap * 2 + 3, gap * 2 + 3, shadow);
				g.outline(cx - gap, cy - gap, gap * 2 + 1, gap * 2 + 1, col);
			} else {
				bar(g, cx - gap - len, cy, len, 1, col, shadow);
				bar(g, cx + gap + 1, cy, len, 1, col, shadow);
				bar(g, cx, cy - gap - len, 1, len, col, shadow);
				bar(g, cx, cy + gap + 1, 1, len, col, shadow);
			}
			g.fill(cx, cy, cx + 1, cy + 1, col);
		}
		if (ClientGunState.hitMarkerTicks > 0) {
			int a = Math.min(255, ClientGunState.hitMarkerTicks * 50);
			int color = ClientGunState.hitMarkerKill ? ARGB.color(a, 255, 60, 50) : ClientGunState.hitMarkerHead ? ARGB.color(a, 255, 200, 40) : ARGB.color(a, 255, 255, 255);
			for (int i = 3; i < 8; i++) {
				g.fill(cx - i, cy - i, cx - i + 1, cy - i + 1, color);
				g.fill(cx + i, cy - i, cx + i + 1, cy - i + 1, color);
				g.fill(cx - i, cy + i, cx - i + 1, cy + i + 1, color);
				g.fill(cx + i, cy + i, cx + i + 1, cy + i + 1, color);
			}
		}
		return true;
	}

	private static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, int col, int shadow) {
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, shadow);
		g.fill(x, y, x + w, y + h, col);
	}

	/** Retícula de mira telescópica + destello de granada + panel de munición. */
	public static void overlay(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(true);
		ItemStack stack = player.getMainHandItem();
		if (stack.getItem() instanceof GunItem gun) {
			if (mc.options.getCameraType().isFirstPerson() && ClientGunState.scopedIn(player, partial)) {
				AttachmentType scope = GunItem.getAttachments(stack).getType(AttachmentSlot.SCOPE);
				scope(g, scope == AttachmentType.SNIPER_SCOPE ? SCOPE_8X : SCOPE_4X);
			}
			ammoPanel(g, mc, player, stack, gun, partial);
		}
		if (ClientGunState.flashTicks > 0 && ClientGunState.flashDuration > 0) {
			float t = (ClientGunState.flashTicks - partial) / ClientGunState.flashDuration;
			float a = Mth.clamp(ClientGunState.flashIntensity * Math.min(1.0F, t * 1.6F), 0, 1);
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), ARGB.color(Math.round(a * 255), 255, 255, 250));
		}
	}

	private static void scope(GuiGraphicsExtractor g, Identifier texture) {
		int size = Math.min(g.guiWidth(), g.guiHeight());
		int left = (g.guiWidth() - size) / 2;
		int top = (g.guiHeight() - size) / 2;
		g.blit(RenderPipelines.GUI_TEXTURED, texture, left, top, 0.0F, 0.0F, size, size, size, size);
		int black = 0xFF000000;
		g.fill(0, 0, left, g.guiHeight(), black);
		g.fill(left + size, 0, g.guiWidth(), g.guiHeight(), black);
		g.fill(left, 0, left + size, top, black);
		g.fill(left, top + size, left + size, g.guiHeight(), black);
	}

	private static void ammoPanel(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer player, ItemStack stack, GunItem gun, float partial) {
		var font = mc.font;
		int ammo = ClientGunState.displayedAmmo(stack);
		int cap = gun.capacity(stack);
		int reserve = player.hasInfiniteMaterials() ? -1 : ClientGunState.countReserve(player.getInventory(), gun);
		int right = g.guiWidth() - 8;
		int bottom = g.guiHeight() - 8;

		String ammoText = String.valueOf(ammo);
		String reserveText = reserve < 0 ? "∞" : String.valueOf(reserve);
		int ammoColor = ammo == 0 ? 0xFFFF5040 : ammo <= cap / 4 ? 0xFFFFB040 : 0xFFFFFFFF;

		int panelW = 96;
		int panelH = 34;
		int x0 = right - panelW;
		int y0 = bottom - panelH;
		g.fillGradient(x0, y0, right, bottom, 0x00000000, 0x90000000);

		g.pose().pushMatrix();
		g.pose().translate(right - 44, bottom - 24);
		g.pose().scale(2.0F, 2.0F);
		g.text(font, ammoText, -font.width(ammoText), 0, ammoColor, true);
		g.pose().popMatrix();
		g.text(font, "/ " + reserveText, right - 40, bottom - 16, 0xFFBBBBBB, true);

		Component name = stack.getHoverName();
		g.text(font, name, right - font.width(name), y0 - 2, 0xFFE8E8E8, true);
		Component mode = Component.translatable("firemode.regenmaxarms." + GunItem.getFireMode(stack).key);
		g.text(font, mode, x0 + 2, bottom - 10, 0xFF9AD0FF, true);

		// Barra de cartuchos
		int bars = Math.min(cap, 30);
		int filled = Math.round((float) ammo / cap * bars);
		int bx = right - bars * 3;
		for (int i = 0; i < bars; i++) {
			g.fill(bx + i * 3, bottom - 3, bx + i * 3 + 2, bottom - 1, i < filled ? 0xFFFFD866 : 0x40FFFFFF);
		}

		if (ClientGunState.isReloading()) {
			float p = ClientGunState.reloadProgress(partial);
			int cx = g.guiWidth() / 2;
			int cy = g.guiHeight() / 2 + 18;
			Component text = Component.translatable("hud.regenmaxarms.reloading");
			g.centeredText(font, text, cx, cy, 0xFFFFFFFF);
			g.fill(cx - 30, cy + 11, cx + 30, cy + 13, 0x80000000);
			g.fill(cx - 30, cy + 11, cx - 30 + Math.round(60 * p), cy + 13, 0xFFFFD866);
		} else if (ammo == 0) {
			Component text = Component.translatable("hud.regenmaxarms.press_reload", RegenMaxArmsClientKeys.reloadKeyName());
			g.centeredText(font, text, g.guiWidth() / 2, g.guiHeight() / 2 + 18, 0xFFFF6050);
		}
		if (SlideClient.isSliding()) {
			// nada extra por ahora: la cámara ya comunica el deslizamiento
		}
	}

	private GunHud() {
	}
}
