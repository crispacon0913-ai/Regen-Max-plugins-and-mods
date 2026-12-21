package com.regenmax.arms.gun;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

public class AttachmentItem extends Item {
	public final AttachmentType type;

	public AttachmentItem(Item.Properties properties, AttachmentType type) {
		super(properties);
		this.type = type;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.regenmaxarms.slot." + this.type.slot.key).withStyle(ChatFormatting.GRAY));
		builder.accept(Component.translatable("tooltip.regenmaxarms.attachment." + this.type.id).withStyle(ChatFormatting.DARK_AQUA));
		builder.accept(Component.translatable("tooltip.regenmaxarms.attach_hint").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
	}
}
