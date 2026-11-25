package com.github.yimeng261.maidspell.network.message;

import com.github.yimeng261.maidspell.utils.ClientMaidRemovalBridge;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;
import java.util.UUID;

public class MaidClientRemovalGuardMessage {
    private final int entityId;
    private final UUID uuid;
    private final Action action;

    public enum Action { PROTECT, UNPROTECT, STOP_TRACKING }

    public MaidClientRemovalGuardMessage(int entityId, UUID uuid, Action action) {
        this.entityId = entityId;
        this.uuid = uuid;
        this.action = action;
    }

    public static void encode(MaidClientRemovalGuardMessage message, FriendlyByteBuf buf) {
        buf.writeVarInt(message.entityId);
        buf.writeUUID(message.uuid);
        buf.writeEnum(message.action);
    }

    public static MaidClientRemovalGuardMessage decode(FriendlyByteBuf buf) {
        return new MaidClientRemovalGuardMessage(buf.readVarInt(), buf.readUUID(), buf.readEnum(Action.class));
    }

    public static void handle(MaidClientRemovalGuardMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> {
            if (context.getDirection().getReceptionSide().isClient()) {
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                    switch (message.action) {
                        case PROTECT -> ClientMaidRemovalBridge.markProtected(message.entityId, message.uuid);
                        case UNPROTECT -> ClientMaidRemovalBridge.unmark(message.entityId, message.uuid);
                        case STOP_TRACKING -> ClientMaidRemovalBridge.allowRemovalNow(message.entityId, message.uuid);
                    }
                });
            }
        });
        context.setPacketHandled(true);
    }
}
