package com.ben10mod.registry;

import com.ben10mod.Ben10Mod;
import com.ben10mod.item.OmnitrixItem;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.text.Text;
import net.minecraft.util.Rarity;

public final class ModItems {
    public static final Item OMNITRIX = Registry.register(
            Registries.ITEM,
            Ben10Mod.id("omnitrix"),
            new OmnitrixItem(new Item.Settings().maxCount(1).rarity(Rarity.EPIC)));

    public static final ItemGroup GROUP = Registry.register(
            Registries.ITEM_GROUP,
            Ben10Mod.id("main"),
            FabricItemGroup.builder()
                    .icon(() -> new ItemStack(OMNITRIX))
                    .displayName(Text.translatable("itemGroup.ben10.main"))
                    .entries((context, entries) -> entries.add(OMNITRIX))
                    .build());

    private ModItems() {
    }

    /** Touching this method loads the class and registers everything above. */
    public static void register() {
    }
}
