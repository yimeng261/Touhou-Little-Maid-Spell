package com.github.yimeng261.maidspell.mixin.travelerstitles;

import com.github.yimeng261.maidspell.dimension.TheRetreatDimension;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Shares the dimension title between the fixed retreat and UUID-backed player retreats. */
@Pseudo
@Mixin(targets = "com.yungnickyoung.minecraft.travelerstitles.render.TitleRenderManager", remap = false)
public abstract class TitleRenderManagerMixin {
    // The first String local is dimensionNameKey, used for both name and color lookup.
    @ModifyVariable(method = "updateDimensionTitle", at = @At(value = "STORE", ordinal = 0),
            ordinal = 0, remap = false, require = 0)
    private String maidspell$useSharedRetreatTitle(String dimensionNameKey, Level world) {
        if (TheRetreatDimension.isPrivateRetreatDimension(world.dimension().location())) {
            return "travelerstitles.touhou_little_maid_spell.the_retreat";
        }
        return dimensionNameKey;
    }
}
