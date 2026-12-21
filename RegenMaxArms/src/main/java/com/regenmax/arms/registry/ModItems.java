package com.regenmax.arms.registry;

import com.regenmax.arms.RegenMaxArms;
import com.regenmax.arms.grenade.GrenadeItem;
import com.regenmax.arms.grenade.GrenadeType;
import com.regenmax.arms.gun.AmmoType;
import com.regenmax.arms.gun.AttachmentItem;
import com.regenmax.arms.gun.AttachmentType;
import com.regenmax.arms.gun.GunAttachments;
import com.regenmax.arms.gun.GunItem;
import com.regenmax.arms.gun.GunStats;
import com.regenmax.arms.gun.Guns;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.UseEffects;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;

public final class ModItems {
	public static final Map<String, GunItem> GUNS = new LinkedHashMap<>();
	public static final Map<AmmoType, Item> AMMO = new EnumMap<>(AmmoType.class);
	public static final Map<AttachmentType, AttachmentItem> ATTACHMENTS = new EnumMap<>(AttachmentType.class);
	public static final Map<GrenadeType, GrenadeItem> GRENADES = new EnumMap<>(GrenadeType.class);
	public static final List<Item> ALL = new ArrayList<>();

	public static Item GUN_PARTS;

	public static void init() {
		for (GunStats stats : Guns.ALL) {
			GunItem item = register(stats.id(), p -> new GunItem(p, stats), new Item.Properties()
				.stacksTo(1)
				.rarity(stats.category() == GunStats.GunCategory.SNIPER || stats.category() == GunStats.GunCategory.LMG ? Rarity.EPIC : Rarity.RARE)
				.component(ModComponents.AMMO, 0)
				.component(ModComponents.FIRE_MODE, 0)
				.component(ModComponents.ATTACHMENTS, GunAttachments.EMPTY)
				.component(net.minecraft.core.component.DataComponents.USE_EFFECTS, new UseEffects(false, false, stats.adsMoveSpeed())));
			GUNS.put(stats.id(), item);
		}
		for (AmmoType ammo : AmmoType.values()) {
			AMMO.put(ammo, register(ammo.itemId, Item::new, new Item.Properties().stacksTo(64)));
		}
		for (AttachmentType type : AttachmentType.values()) {
			ATTACHMENTS.put(type, register(type.id, p -> new AttachmentItem(p, type), new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));
		}
		for (GrenadeType type : GrenadeType.values()) {
			GRENADES.put(type, register(type.id, p -> new GrenadeItem(p, type), new Item.Properties().stacksTo(8)));
		}
		GUN_PARTS = register("gun_parts", Item::new, new Item.Properties().stacksTo(64));

		ResourceKey<CreativeModeTab> tabKey = ResourceKey.create(Registries.CREATIVE_MODE_TAB, RegenMaxArms.id("main"));
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, tabKey, FabricCreativeModeTab.builder()
			.title(Component.translatable("itemGroup.regenmaxarms"))
			.icon(() -> new ItemStack(GUNS.get("xr4")))
			.displayItems((params, output) -> {
				for (GunItem gun : GUNS.values()) {
					output.accept(gun.createLoaded());
				}
				for (Item item : ALL) {
					if (!(item instanceof GunItem)) {
						output.accept(item);
					}
				}
			})
			.build());
	}

	private static <T extends Item> T register(String name, Function<Item.Properties, T> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, RegenMaxArms.id(name));
		T item = factory.apply(properties.setId(key));
		Registry.register(BuiltInRegistries.ITEM, key, item);
		ALL.add(item);
		return item;
	}

	private ModItems() {
	}
}
