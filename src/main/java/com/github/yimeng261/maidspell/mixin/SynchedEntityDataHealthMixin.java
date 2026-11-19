package com.github.yimeng261.maidspell.mixin;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.IBossSyncedDataGuard;
import com.github.yimeng261.maidspell.mixin.accessor.LivingEntityHealthAccessor;
import com.github.yimeng261.maidspell.utils.MaidDamageProcessor;
import com.github.yimeng261.maidspell.utils.MaidHealthWriteGuard;
import com.github.yimeng261.maidspell.utils.SoulBookHealthProtection;
import com.github.yimeng261.maidspell.api.MaidHealthDataItem;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SynchedEntityData.class)
public abstract class SynchedEntityDataHealthMixin {
    @Shadow
    private Entity entity;

    @Shadow
    protected abstract <T> SynchedEntityData.DataItem<T> getItem(EntityDataAccessor<T> accessor);

    @Inject(method = "createDataItem", at = @At("RETURN"))
    private <T> void maidspell$bindMaidHealthEntry(EntityDataAccessor<T> accessor, T value, CallbackInfo ci) {
        if (this.entity instanceof EntityMaid maid && !maid.level().isClientSide()
                && maidspell$isHealthAccessor(accessor)) {
            ((MaidHealthDataItem) getItem(accessor)).maidspell$bindHealthOwner(maid);
        }
    }

    @Inject(method = "set(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;Z)V",
            at = @At("HEAD"),
            cancellable = true)
    private <T> void maidspell$protectDirectMaidHealthWrites(EntityDataAccessor<T> accessor, T value, boolean force, CallbackInfo ci) {
        if (this.entity instanceof IBossSyncedDataGuard boss
                && boss.maidspell$protectSyncedDataWrite(accessor, value)) {
            ci.cancel();
            return;
        }
        if (!(this.entity instanceof EntityMaid maid) || maid.level().isClientSide()
                || !maidspell$isHealthAccessor(accessor)) {
            return;
        }
        if (SoulBookHealthProtection.isProtected(maid)) {
            if (!(value instanceof Float requestedHealth) || !Float.isFinite(requestedHealth)
                    || requestedHealth < maid.getHealth()
                    && !MaidHealthWriteGuard.permits(maid, getItem(accessor), requestedHealth)) {
                ci.cancel();
            }
            return;
        }
        if (!(value instanceof Float requestedHealth)
                || MaidHealthWriteGuard.permits(maid, getItem(accessor), requestedHealth)) {
            return;
        }

        float currentHealth = maid.getHealth();
        if (requestedHealth >= currentHealth) {
            return;
        }

        MaidDamageProcessor.MaidHealthChange healthChange = MaidDamageProcessor.processMaidHealthDecrease(maid, requestedHealth);
        ci.cancel();
        if (healthChange.writeHealth()) {
            MaidHealthWriteGuard.write(maid, maidspell$healthAccessor(), healthChange.health(), force);
        }
    }

    @Unique
    private static EntityDataAccessor<Float> maidspell$healthAccessor() {
        return LivingEntityHealthAccessor.maidspell$getHealthAccessor();
    }

    @Unique
    private static boolean maidspell$isHealthAccessor(EntityDataAccessor<?> accessor) {
        return accessor == maidspell$healthAccessor();
    }


}
