package com.github.yimeng261.maidspell.mixin.tlm;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitDataComponent;
import com.github.tartaricacid.touhoulittlemaid.item.ItemCamera;
import com.github.yimeng261.maidspell.utils.AnchorCoreProtection;
import com.github.yimeng261.maidspell.utils.MaidHardRemovalProtection;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 相机收起女仆按事务处理：照片先扣下不掉落，照片数据校验通过且女仆确实被移除后才把照片交给玩家；
 * 任一步失败都不出照片、恢复女仆的家模式并返回失败，避免照片与女仆同时存在。
 */
@Mixin(ItemCamera.class)
public abstract class ItemCameraMixin {
    /** 非空表示当前线程正在拍照，照片暂存于此而不掉落。 */
    @Unique
    private static final ThreadLocal<ItemStack> MAIDSPELL$DEFERRED_PHOTO = new ThreadLocal<>();

    @WrapOperation(method = "use", at = @At(value = "INVOKE", remap = false,
            target = "Lcom/github/tartaricacid/touhoulittlemaid/item/ItemCamera;spawnMaidPhoto(Lnet/minecraft/world/level/Level;Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;Lnet/minecraft/world/entity/player/Player;)V"))
    private void maidspell$capturePhotoForAuthorizedCamera(ItemCamera instance, Level worldIn, EntityMaid maid, Player playerIn,
                                                           Operation<Void> original,
                                                           @Share("maidspell$capturedPhoto") LocalRef<ItemStack> capturedPhoto,
                                                           @Share("maidspell$previousHomeMode") LocalBooleanRef previousHomeMode) {
        capturedPhoto.set(ItemStack.EMPTY);
        if (!(worldIn instanceof ServerLevel) || maid.level() != worldIn || playerIn.level() != worldIn
                || !maid.isAlive() || !maid.isOwnedBy(playerIn) || maid.isSleeping()) {
            return;
        }

        // 拍照会把家模式关掉，收起失败时要还原。
        boolean wasHomeMode = maid.isHomeModeEnable();
        previousHomeMode.set(wasHomeMode);

        ItemStack previousDeferred = MAIDSPELL$DEFERRED_PHOTO.get();
        MAIDSPELL$DEFERRED_PHOTO.set(ItemStack.EMPTY);
        try {
            AnchorCoreProtection.runWithInternalSerialization(maid, () -> original.call(instance, worldIn, maid, playerIn));
            ItemStack photo = MAIDSPELL$DEFERRED_PHOTO.get();
            if (maidspell$hasValidPhotoData(photo, maid)) {
                capturedPhoto.set(photo);
            } else {
                maid.setHomeModeEnable(wasHomeMode);
            }
        } catch (RuntimeException e) {
            maid.setHomeModeEnable(wasHomeMode);
            throw e;
        } finally {
            if (previousDeferred == null) {
                MAIDSPELL$DEFERRED_PHOTO.remove();
            } else {
                MAIDSPELL$DEFERRED_PHOTO.set(previousDeferred);
            }
        }
    }

    @WrapOperation(method = "spawnMaidPhoto(Lnet/minecraft/world/level/Level;Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;Lnet/minecraft/world/entity/player/Player;)V",
            remap = false,
            at = @At(value = "INVOKE", remap = true,
                    target = "Lnet/minecraft/world/Containers;dropItemStack(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)V"))
    private void maidspell$deferCameraPhotoDrop(Level level, double x, double y, double z, ItemStack stack,
                                                Operation<Void> original) {
        if (MAIDSPELL$DEFERRED_PHOTO.get() != null) {
            MAIDSPELL$DEFERRED_PHOTO.set(stack);
            return;
        }
        original.call(level, x, y, z, stack);
    }

    @WrapOperation(method = "use", at = @At(value = "INVOKE",
            target = "Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;discard()V"))
    private void maidspell$authorizeCameraDiscard(EntityMaid maid, Operation<Void> original,
                                                  @Share("maidspell$capturedPhoto") LocalRef<ItemStack> capturedPhoto,
                                                  @Share("maidspell$previousHomeMode") LocalBooleanRef previousHomeMode,
                                                  @Share("maidspell$cameraRemoved") LocalBooleanRef cameraRemoved) {
        ItemStack photo = capturedPhoto.get();
        if (photo == null || photo.isEmpty()) {
            cameraRemoved.set(false);
            return;
        }

        MaidHardRemovalProtection.runAuthorizedRemoval(maid, () -> original.call(maid));
        boolean removed = maid.isRemoved();
        cameraRemoved.set(removed);
        if (!removed) {
            maid.setHomeModeEnable(previousHomeMode.get());
        }
    }

    @Inject(method = "use", cancellable = true, at = @At(value = "INVOKE",
            target = "Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;discard()V",
            shift = At.Shift.AFTER))
    private void maidspell$commitCameraPhotoOrFail(Level worldIn, Player playerIn, InteractionHand handIn,
                                                   CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir,
                                                   @Share("maidspell$capturedPhoto") LocalRef<ItemStack> capturedPhoto,
                                                   @Share("maidspell$cameraRemoved") LocalBooleanRef cameraRemoved) {
        ItemStack photo = capturedPhoto.get();
        if (photo == null || photo.isEmpty() || !cameraRemoved.get()) {
            cir.setReturnValue(InteractionResultHolder.fail(playerIn.getItemInHand(handIn)));
            return;
        }

        Containers.dropItemStack(worldIn, playerIn.getX(), playerIn.getY(), playerIn.getZ(), photo);
    }

    /** 照片里的女仆数据必须是这位女仆本人、且主人一致。 */
    @Unique
    private static boolean maidspell$hasValidPhotoData(ItemStack photo, EntityMaid maid) {
        if (photo == null || photo.isEmpty()) {
            return false;
        }
        CustomData stored = photo.get(InitDataComponent.MAID_INFO);
        if (stored == null) {
            return false;
        }
        CompoundTag data = stored.copyTag();
        return data.hasUUID("UUID") && maid.getUUID().equals(data.getUUID("UUID"))
                && data.hasUUID("Owner") && data.getUUID("Owner").equals(maid.getOwnerUUID());
    }
}
