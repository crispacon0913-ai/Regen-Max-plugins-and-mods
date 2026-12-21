package com.regenmax.arms.gun;

import com.regenmax.arms.registry.ModComponents;
import com.regenmax.arms.registry.ModItems;
import com.regenmax.arms.registry.ModSounds;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class GunItem extends Item {
	public final GunStats stats;

	public GunItem(Item.Properties properties, GunStats stats) {
		super(properties);
		this.stats = stats;
	}

	// ---------- Estado del arma ----------

	public ItemStack createLoaded() {
		ItemStack stack = new ItemStack(this);
		stack.set(ModComponents.AMMO, this.stats.magSize());
		return stack;
	}

	public static int getAmmo(ItemStack stack) {
		return stack.getOrDefault(ModComponents.AMMO, 0);
	}

	public static void setAmmo(ItemStack stack, int ammo) {
		stack.set(ModComponents.AMMO, Math.max(0, ammo));
	}

	public static FireMode getFireMode(ItemStack stack) {
		if (stack.getItem() instanceof GunItem gun) {
			List<FireMode> modes = gun.stats.fireModes();
			return modes.get(Math.floorMod(stack.getOrDefault(ModComponents.FIRE_MODE, 0), modes.size()));
		}
		return FireMode.SEMI;
	}

	public static void cycleFireMode(ItemStack stack) {
		if (stack.getItem() instanceof GunItem gun) {
			int next = Math.floorMod(stack.getOrDefault(ModComponents.FIRE_MODE, 0) + 1, gun.stats.fireModes().size());
			stack.set(ModComponents.FIRE_MODE, next);
		}
	}

	public static GunAttachments getAttachments(ItemStack stack) {
		return stack.getOrDefault(ModComponents.ATTACHMENTS, GunAttachments.EMPTY);
	}

	public static void setAttachments(ItemStack stack, GunAttachments attachments) {
		stack.set(ModComponents.ATTACHMENTS, attachments);
		// Los modelos de item leen custom_model_data para dibujar los aditamentos instalados
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), attachments.modelStrings(), List.of()));
	}

	public int capacity(ItemStack stack) {
		AttachmentType mag = getAttachments(stack).getType(AttachmentSlot.MAGAZINE);
		if (mag == null) {
			return this.stats.magSize();
		}
		return switch (this.stats.category()) {
			case SHOTGUN -> this.stats.magSize() + 2;
			case SNIPER -> this.stats.magSize() + 3;
			default -> Math.round(this.stats.magSize() * mag.capacity);
		};
	}

	/** Multiplicador combinado de los aditamentos para una propiedad. */
	public static float mod(ItemStack stack, java.util.function.ToDoubleFunction<AttachmentType> getter) {
		float value = 1.0F;
		for (AttachmentType type : getAttachments(stack).all()) {
			value *= (float) getter.applyAsDouble(type);
		}
		return value;
	}

	public float zoom(ItemStack stack) {
		AttachmentType scope = getAttachments(stack).getType(AttachmentSlot.SCOPE);
		return scope != null ? scope.zoom : this.stats.adsZoom();
	}

	public boolean hasScopeOverlay(ItemStack stack) {
		AttachmentType scope = getAttachments(stack).getType(AttachmentSlot.SCOPE);
		return scope != null && scope.scopeOverlay;
	}

	public boolean isSuppressed(ItemStack stack) {
		return getAttachments(stack).getType(AttachmentSlot.MUZZLE) == AttachmentType.SUPPRESSOR;
	}

	public int reloadTicks(ItemStack stack, int missing) {
		float mult = mod(stack, t -> t.reloadTime);
		if (this.stats.category() == GunStats.GunCategory.SHOTGUN) {
			return Math.round((10 + 9 * Math.max(1, missing)) * mult);
		}
		return Math.round(this.stats.reloadTicks() * mult);
	}

	public int adsTicks(ItemStack stack) {
		return Math.max(2, Math.round(this.stats.adsTicks() * mod(stack, t -> t.adsTime)));
	}

	// ---------- Comportamiento de item ----------

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		// Clic derecho = apuntar (ADS). Se mantiene mientras el botón esté presionado.
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return ItemUseAnimation.BOW;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return 72000;
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remainingTime) {
		return false;
	}

	@Override
	public boolean canDestroyBlock(ItemStack stack, BlockState state, Level level, BlockPos pos, LivingEntity user) {
		return false;
	}

	@Override
	public boolean isBarVisible(ItemStack stack) {
		return true;
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		return Mth.clamp(Math.round(13.0F * getAmmo(stack) / Math.max(1, this.capacity(stack))), 0, 13);
	}

	@Override
	public int getBarColor(ItemStack stack) {
		float f = (float) getAmmo(stack) / Math.max(1, this.capacity(stack));
		return f > 0.3F ? 0xE8C547 : 0xE04A3A;
	}

	/**
	 * Instalar/quitar aditamentos desde el inventario:
	 * - Con un aditamento en el cursor, haz clic sobre el arma para instalarlo (devuelve el que había).
	 * - Con el cursor vacío, clic derecho sobre el arma para sacar un aditamento.
	 */
	@Override
	public boolean overrideOtherStackedOnMe(ItemStack self, ItemStack other, Slot slot, ClickAction clickAction, Player player, SlotAccess carried) {
		if (!slot.allowModification(player)) {
			return false;
		}
		GunAttachments current = getAttachments(self);
		if (other.getItem() instanceof AttachmentItem attachment) {
			AttachmentType type = attachment.type;
			if (!this.stats.allows(type)) {
				if (player.level().isClientSide()) {
					player.sendOverlayMessage(Component.translatable("message.regenmaxarms.incompatible").withStyle(ChatFormatting.RED));
				}
				return true;
			}
			AttachmentType old = current.getType(type.slot);
			if (old == type) {
				return true;
			}
			setAttachments(self, current.with(type.slot, type.id));
			other.shrink(1);
			if (old != null) {
				this.giveBack(player, carried, new ItemStack(ModItems.ATTACHMENTS.get(old)));
			}
			this.clampAmmo(self, player);
			playAttachSound(player);
			return true;
		}
		if (other.isEmpty() && clickAction == ClickAction.SECONDARY && !current.isEmpty()) {
			for (AttachmentSlot attachmentSlot : AttachmentSlot.values()) {
				AttachmentType type = current.getType(attachmentSlot);
				if (type != null) {
					setAttachments(self, current.with(attachmentSlot, ""));
					carried.set(new ItemStack(ModItems.ATTACHMENTS.get(type)));
					this.clampAmmo(self, player);
					playAttachSound(player);
					return true;
				}
			}
		}
		return false;
	}

	private void giveBack(Player player, SlotAccess carried, ItemStack stack) {
		if (carried.get().isEmpty()) {
			carried.set(stack);
		} else {
			player.getInventory().placeItemBackInInventory(stack);
		}
	}

	/** Si se quita el cargador ampliado, devuelve las balas que ya no caben. */
	private void clampAmmo(ItemStack gun, Player player) {
		int cap = this.capacity(gun);
		int ammo = getAmmo(gun);
		if (ammo > cap) {
			setAmmo(gun, cap);
			if (!player.level().isClientSide() && !player.hasInfiniteMaterials()) {
				player.getInventory().placeItemBackInInventory(new ItemStack(ModItems.AMMO.get(this.stats.ammo()), ammo - cap));
			}
		}
	}

	private static void playAttachSound(Player player) {
		if (player.level().isClientSide()) {
			player.playSound(ModSounds.ATTACH, 0.8F, 1.0F);
		}
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		GunStats s = this.stats;
		builder.accept(Component.translatable("tooltip.regenmaxarms.category." + s.category().name().toLowerCase()).withStyle(ChatFormatting.GOLD));
		builder.accept(Component.translatable("tooltip.regenmaxarms.ammo", getAmmo(stack), this.capacity(stack),
			Component.translatable("item.regenmaxarms." + s.ammo().itemId)).withStyle(ChatFormatting.YELLOW));
		builder.accept(Component.translatable("tooltip.regenmaxarms.fire_mode",
			Component.translatable("firemode.regenmaxarms." + getFireMode(stack).key)).withStyle(ChatFormatting.GRAY));
		String dmg = s.pellets() > 1 ? String.format("%.1f x%d", s.damage(), s.pellets()) : String.format("%.1f", s.damage());
		builder.accept(Component.translatable("tooltip.regenmaxarms.stats", dmg, s.rpm(), Math.round(s.range())).withStyle(ChatFormatting.DARK_GRAY));
		GunAttachments attachments = getAttachments(stack);
		if (!attachments.isEmpty()) {
			builder.accept(Component.translatable("tooltip.regenmaxarms.attachments").withStyle(ChatFormatting.AQUA));
			for (AttachmentType type : attachments.all()) {
				builder.accept(Component.literal(" • ").append(Component.translatable("item.regenmaxarms." + type.id)).withStyle(ChatFormatting.DARK_AQUA));
			}
		}
		builder.accept(Component.translatable("tooltip.regenmaxarms.gun_hint").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
	}
}
