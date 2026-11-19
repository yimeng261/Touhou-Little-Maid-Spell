package com.github.yimeng261.maidspell.mixin.tlm;

import com.github.tartaricacid.touhoulittlemaid.api.event.InteractMaidEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.event.maid.SlabClickEvent;
import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab;
import com.github.yimeng261.maidspell.utils.AnchorCoreProtection;
import com.github.yimeng261.maidspell.utils.MaidHardRemovalProtection;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SlabClickEvent.class, remap = false)
public class SlabClickEventMixin {
    @Inject(method = "onInteract", at = @At("HEAD"), cancellable = true, remap = false)
    private static void maidspell$checkSlabCapture(InteractMaidEvent event, CallbackInfo ci) {
        if (!event.getStack().is(InitItems.SMART_SLAB_EMPTY.get())) return;

        // The server owns both the hand item and the maid's removal.
        EntityMaid maid = event.getMaid();
        if (maid.level().isClientSide() || maid.level() != event.getPlayer().level()
                || !maid.isAlive() || !maid.isOwnedBy(event.getPlayer())
                || event.getStack() != event.getPlayer().getMainHandItem()) {
            event.setCanceled(true);
            ci.cancel();
        }
    }

    @WrapOperation(method = "onInteract", remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/github/tartaricacid/touhoulittlemaid/item/ItemSmartSlab;storeMaidData(Lnet/minecraft/world/item/ItemStack;Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;)V"))
    private static void maidspell$serializeForSlab(ItemStack output, EntityMaid maid, Operation<Void> original,
                                                   @Share("maidspell$slabSerialized") LocalBooleanRef serialized) {
        AnchorCoreProtection.runWithInternalSerialization(maid, () -> original.call(output, maid));
        var data = ItemSmartSlab.getMaidData(output);
        serialized.set(data.hasUUID("UUID") && maid.getUUID().equals(data.getUUID("UUID"))
                && data.hasUUID("Owner") && data.getUUID("Owner").equals(maid.getOwnerUUID()));
    }

    @Inject(method = "onInteract", remap = false, cancellable = true, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;spawnExplosionParticle()V"))
    private static void maidspell$requireSerializedSlab(InteractMaidEvent event, CallbackInfo ci,
                                                       @Share("maidspell$slabSerialized") LocalBooleanRef serialized) {
        if (!serialized.get()) {
            event.setCanceled(true);
            ci.cancel();
        }
    }

    @WrapOperation(method = "onInteract", remap = false, at = @At(value = "INVOKE", remap = true,
            target = "Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;discard()V"))
    private static void maidspell$authorizeSlabDiscard(EntityMaid maid, Operation<Void> original) {
        MaidHardRemovalProtection.runAuthorizedRemoval(maid, () -> original.call(maid));
    }

    @Inject(method = "onInteract", remap = false, cancellable = true, at = @At(value = "INVOKE", remap = true,
            target = "Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;discard()V", shift = At.Shift.AFTER))
    private static void maidspell$requireSlabDiscard(InteractMaidEvent event, CallbackInfo ci) {
        if (!event.getMaid().isRemoved()) {
            event.setCanceled(true);
            ci.cancel();
        }
    }
}
