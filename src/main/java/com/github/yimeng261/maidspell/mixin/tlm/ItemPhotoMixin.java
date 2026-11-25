package com.github.yimeng261.maidspell.mixin.tlm;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.item.ItemPhoto;
import com.github.yimeng261.maidspell.utils.MaidHardRemovalProtection;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemPhoto.class)
public abstract class ItemPhotoMixin {
    @WrapOperation(method = "useOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean maidspell$rememberPhotoRelease(Level level, Entity entity, Operation<Boolean> original,
                                                   @Share("maidspell$photoReleased") LocalBooleanRef released) {
        boolean added = original.call(level, entity);
        released.set(added);
        if (added && entity instanceof EntityMaid maid) {
            MaidHardRemovalProtection.rememberIfProtected(maid);
        }
        return added;
    }

    @Inject(method = "useOn", cancellable = true, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;spawnExplosionParticle()V"))
    private void maidspell$keepPhotoWhenJoinFails(UseOnContext context,
                                                  CallbackInfoReturnable<InteractionResult> cir,
                                                  @Share("maidspell$photoReleased") LocalBooleanRef released) {
        if (context.getLevel() instanceof ServerLevel && !released.get()) {
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }
}
