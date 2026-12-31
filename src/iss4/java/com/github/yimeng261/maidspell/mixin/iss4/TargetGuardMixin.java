package com.github.yimeng261.maidspell.mixin.iss4;

import com.github.yimeng261.maidspell.compat.iss4.MaidCasting;
import io.redspace.skillcasting.cast.CastContext;
import io.redspace.skillcasting.registry.SkillcastingComponentTypes;
import io.redspace.skillcasting.util.SkillcastingUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

@Mixin(value = SkillcastingUtils.class, remap = false)
public abstract class TargetGuardMixin {
    // Skillcasting trusts preconfigured AI targets and skips its raycast predicate.
    @Inject(method = "preCastTargetHelper(Lio/redspace/skillcasting/cast/CastContext;FFZLjava/util/function/Predicate;)Z",
            at = @At("HEAD"), cancellable = true)
    private static void maidspell$validateTarget(CastContext ctx, float range, float aimAssist, boolean messages,
                                                 Predicate<LivingEntity> filter, CallbackInfoReturnable<Boolean> cir) {
        if (!ctx.has(SkillcastingComponentTypes.TARGETED_ENTITIES) || !MaidCasting.owns(ctx)
                || !(ctx.level() instanceof ServerLevel level)) return;
        var target = SkillcastingUtils.getTargetedLivingEntity(level, ctx);
        if (target == null || !MaidCasting.accepts(ctx, target) || ctx.entityOwner().distanceToSqr(target) > range * range
                || filter != null && !filter.test(target)) cir.setReturnValue(false);
    }
}
