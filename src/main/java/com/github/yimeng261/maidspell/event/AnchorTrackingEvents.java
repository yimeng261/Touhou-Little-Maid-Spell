package com.github.yimeng261.maidspell.event;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.network.NetworkHandler;
import com.github.yimeng261.maidspell.network.message.MaidClientRemovalGuardMessage;
import com.github.yimeng261.maidspell.network.message.MaidClientRemovalGuardMessage.Action;
import com.github.yimeng261.maidspell.utils.AnchorCoreProtection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

@Mod.EventBusSubscriber(modid = MaidSpellMod.MOD_ID)
public final class AnchorTrackingEvents {
    private AnchorTrackingEvents() {}

    @SubscribeEvent
    public static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof EntityMaid maid
                && AnchorCoreProtection.hasAnchorCore(maid)) send(player, maid, Action.PROTECT);
    }

    @SubscribeEvent
    public static void stopTracking(PlayerEvent.StopTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof EntityMaid maid) {
            send(player, maid, Action.STOP_TRACKING);
        }
    }

    public static void updateEquipped(EntityMaid maid, boolean equipped) {
        if (!maid.level().isClientSide() && maid.isAddedToWorld()) {
            NetworkHandler.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> maid),
                    new MaidClientRemovalGuardMessage(maid.getId(), maid.getUUID(), equipped ? Action.PROTECT : Action.UNPROTECT));
        }
    }

    private static void send(ServerPlayer player, EntityMaid maid, Action action) {
        NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new MaidClientRemovalGuardMessage(maid.getId(), maid.getUUID(), action));
    }
}
