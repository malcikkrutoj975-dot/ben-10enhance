package com.ben10mod.item;

import com.ben10mod.morph.OmnitrixData;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;
import java.util.List;

/** Right click to put the Omnitrix on your wrist. Then use the V key. */
public class OmnitrixItem extends Item {
    public OmnitrixItem(Settings settings) {
        super(settings);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (!world.isClient && user instanceof ServerPlayerEntity player) {
            if (OmnitrixData.equip(player)) {
                if (!player.isCreative()) {
                    stack.decrement(1);
                }
                return TypedActionResult.success(stack, false);
            }
            return TypedActionResult.fail(stack);
        }
        return TypedActionResult.success(stack, world.isClient);
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("item.ben10.omnitrix.tooltip.1").formatted(Formatting.GREEN));
        tooltip.add(Text.translatable("item.ben10.omnitrix.tooltip.2").formatted(Formatting.GRAY));
    }
}
