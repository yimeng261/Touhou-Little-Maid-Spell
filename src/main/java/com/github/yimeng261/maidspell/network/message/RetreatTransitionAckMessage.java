package com.github.yimeng261.maidspell.network.message;

import com.github.yimeng261.maidspell.dimension.RetreatTransition;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public record RetreatTransitionAckMessage(UUID token, Stage stage) {
    public enum Stage { COVERED, TERRAIN_READY }

    public static void encode(RetreatTransitionAckMessage message, FriendlyByteBuf buf) {
        buf.writeUUID(message.token());
        buf.writeEnum(message.stage());
    }

    public static RetreatTransitionAckMessage decode(FriendlyByteBuf buf) {
        return new RetreatTransitionAckMessage(buf.readUUID(), buf.readEnum(Stage.class));
    }

    public static void handle(RetreatTransitionAckMessage message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer sender = context.getSender();
        if (sender != null) {
            context.enqueueWork(() -> RetreatTransition.onAcknowledged(sender, message));
        }
        context.setPacketHandled(true);
    }
}
