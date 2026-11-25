package com.github.yimeng261.maidspell.mixin.tlm;

import com.github.tartaricacid.touhoulittlemaid.network.message.ToggleTabMessage;
import com.github.yimeng261.maidspell.item.bauble.enderPocket.EnderPocketService;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ToggleTabMessage.class, remap = false)
public class RemoteMaidLambdaMessageMixin {
    @Redirect(
            method = "lambda$handle$0(Lnet/minecraftforge/network/NetworkEvent$Context;Lcom/github/tartaricacid/touhoulittlemaid/network/message/ToggleTabMessage;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getEntity(I)Lnet/minecraft/world/entity/Entity;",
                    remap = true
            ),
            remap = true
    )
    private static Entity maidspell$resolveRemoteMaid(Level level, int entityId, NetworkEvent.Context context, ToggleTabMessage message) {
        return EnderPocketService.resolvePacketEntity(context, level, entityId);
    }
}
