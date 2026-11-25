package com.github.yimeng261.maidspell.mixin;

import com.github.yimeng261.maidspell.utils.MaidDamageProcessor;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class PlayerActuallyHurtMixin {
    @WrapOperation(method = "actuallyHurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setHealth(F)V"))
    private void maidspell$authorizePlayerHurtHealthWrite(Player target, float health, Operation<Void> original) {
        if (target instanceof ServerPlayer) {
            MaidDamageProcessor.runAuthorizedHurtHealthWrite(target, health, () -> original.call(target, health));
        } else {
            original.call(target, health);
        }
    }
}
