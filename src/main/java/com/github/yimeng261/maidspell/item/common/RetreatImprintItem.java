package com.github.yimeng261.maidspell.item.common;

import com.github.yimeng261.maidspell.dimension.RetreatImprint;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class RetreatImprintItem extends Item {
    public RetreatImprintItem() {
        super(new Properties().stacksTo(1));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getLevel() instanceof ServerLevel level && context.getPlayer() instanceof ServerPlayer player) {
            if (player.isShiftKeyDown()) {
                RetreatImprint.confirm(player, context.getItemInHand());
            } else if (level.dimension().equals(Level.OVERWORLD)) {
                RetreatImprint.preview(player, context.getItemInHand(), context.getClickedPos());
            } else {
                RetreatImprint.bind(player, context.getItemInHand(), context.getClickedPos());
            }
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, net.minecraft.world.entity.player.Player player,
                                                   InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) {
            if (player.isShiftKeyDown()) {
                RetreatImprint.confirm(serverPlayer, stack);
            } else if (!level.dimension().equals(Level.OVERWORLD)) {
                RetreatImprint.bind(serverPlayer, stack, player.blockPosition());
            } else {
                RetreatImprint.tell(serverPlayer, "select");
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(RetreatImprint.text("tooltip").withStyle(ChatFormatting.GRAY));
        if (stack.getTag() != null && stack.getTag().contains("RetreatSource")) {
            tooltip.add(RetreatImprint.text("tooltip_bound").withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }
}
