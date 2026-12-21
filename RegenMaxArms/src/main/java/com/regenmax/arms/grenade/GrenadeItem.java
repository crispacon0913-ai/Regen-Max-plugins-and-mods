package com.regenmax.arms.grenade;

import com.regenmax.arms.registry.ModSounds;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

public class GrenadeItem extends Item {
	public final GrenadeType type;

	public GrenadeItem(Item.Properties properties, GrenadeType type) {
		super(properties);
		this.type = type;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.GRENADE_PIN, SoundSource.PLAYERS, 0.8F, 1.0F);
		if (level instanceof ServerLevel serverLevel) {
			GrenadeEntity grenade = new GrenadeEntity(serverLevel, player, stack, this.type);
			// Agachado = lanzamiento rodado (corto); normal = lanzamiento por encima del hombro
			boolean underhand = player.isShiftKeyDown();
			float power = underhand ? 0.55F : 1.15F;
			float pitchOffset = underhand ? 8.0F : -6.0F;
			grenade.shootFromRotation(player, player.getXRot() + pitchOffset, player.getYRot(), 0.0F, power, 0.6F);
			serverLevel.addFreshEntity(grenade);
		}
		player.getCooldowns().addCooldown(stack, 16);
		player.awardStat(Stats.ITEM_USED.get(this));
		stack.consume(1, player);
		player.swing(hand, true);
		return InteractionResult.SUCCESS;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.regenmaxarms." + this.type.id).withStyle(ChatFormatting.GRAY));
		builder.accept(Component.translatable("tooltip.regenmaxarms.grenade_hint").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
	}
}
