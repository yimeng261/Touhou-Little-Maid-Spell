package com.github.yimeng261.maidspell.network.message;

import com.github.yimeng261.maidspell.client.RetreatTransitionClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Supplier;

public record RetreatTransitionMessage(UUID token, Stage stage, @Nullable ResourceLocation target) {
    public enum Stage { BEGIN, REVEAL, CANCEL }

    public static void encode(RetreatTransitionMessage message, FriendlyByteBuf buf) {
        buf.writeUUID(message.token());
        buf.writeEnum(message.stage());
        buf.writeNullable(message.target(), FriendlyByteBuf::writeResourceLocation);
    }

    public static RetreatTransitionMessage decode(FriendlyByteBuf buf) {
        return new RetreatTransitionMessage(buf.readUUID(), buf.readEnum(Stage.class),
                buf.readNullable(FriendlyByteBuf::readResourceLocation));
    }

    public static void handle(RetreatTransitionMessage message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> RetreatTransitionClient.receive(message)));
        context.setPacketHandled(true);
    }
}
