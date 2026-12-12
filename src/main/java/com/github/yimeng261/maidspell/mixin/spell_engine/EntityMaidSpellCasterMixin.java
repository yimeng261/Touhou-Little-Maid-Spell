package com.github.yimeng261.maidspell.mixin.spell_engine;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.compat.spell_engine.MaidCastProcessView;
import net.spell_engine.internals.casting.SpellCast;
import net.spell_engine.internals.casting.SpellCaster;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import javax.annotation.Nullable;

/**
 * 让女仆成为 Spell Engine 眼里的施法者：它的光束、光束粒子与拉弓动画只认这个接口。
 */
@Mixin(EntityMaid.class)
public abstract class EntityMaidSpellCasterMixin implements SpellCaster.Entity {
    @Unique
    private final MaidCastProcessView maidspell$castProcessView = new MaidCastProcessView();

    @Override
    @Nullable
    public SpellCast.Process getSpellCastProcess() {
        return maidspell$castProcessView.resolve((EntityMaid) (Object) this);
    }
}
