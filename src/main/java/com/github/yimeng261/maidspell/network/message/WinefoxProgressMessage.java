package com.github.yimeng261.maidspell.network.message;

import com.github.yimeng261.maidspell.client.winefox.WinefoxProgressClientCache;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public final class WinefoxProgressMessage {
    private final int wins;
    private final boolean soloWin;
    private final boolean vowSealed;

    public WinefoxProgressMessage(int wins, boolean soloWin, boolean vowSealed) {
        this.wins = wins;
        this.soloWin = soloWin;
        this.vowSealed = vowSealed;
    }

    public static void encode(WinefoxProgressMessage message, FriendlyByteBuf buf) {
        buf.writeInt(message.wins);
        buf.writeBoolean(message.soloWin);
        buf.writeBoolean(message.vowSealed);
    }

    public static WinefoxProgressMessage decode(FriendlyByteBuf buf) {
        int wins = buf.readInt();
        boolean soloWin = buf.readBoolean();
        boolean vowSealed = buf.isReadable() && buf.readBoolean();
        return new WinefoxProgressMessage(wins, soloWin, vowSealed);
    }

    public static void handle(WinefoxProgressMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
            Dist.CLIENT,
            () -> () -> WinefoxProgressClientCache.update(message.wins, message.soloWin, message.vowSealed)
        ));
        context.setPacketHandled(true);
    }
}
