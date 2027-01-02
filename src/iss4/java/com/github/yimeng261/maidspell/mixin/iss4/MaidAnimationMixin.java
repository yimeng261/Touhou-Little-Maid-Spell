package com.github.yimeng261.maidspell.mixin.iss4;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.compat.iss4.client.CastingAnimations;
import com.github.yimeng261.maidspell.compat.iss4.entity.winefox.MagicalWinefoxBossEntity;
import io.redspace.skillcasting.animation.AnimationHolder;
import io.redspace.skillcasting.animation.IAnimatedCastingMob;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

// 女仆与星之魔女共用车万女仆渲染器，仅在客户端维护 Skillcasting 施法动画状态。
@Mixin(value = {EntityMaid.class, MagicalWinefoxBossEntity.class}, remap = false)
public abstract class MaidAnimationMixin implements IAnimatedCastingMob, CastingAnimations.Access {
    @Unique private final CastingAnimations.State maidspell$animation = new CastingAnimations.State();

    @Override public CastingAnimations.State maidspell$animationState() {
        return maidspell$animation;
    }

    @Override public void playCastingAnimation(AnimationHolder animation, float speed) {
        var caster = (LivingEntity) (Object) this;
        maidspell$animation.play(caster, animation);
    }
}
