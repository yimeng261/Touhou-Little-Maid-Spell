package com.github.yimeng261.maidspell.compat.iss4.client;

import com.github.tartaricacid.touhoulittlemaid.api.animation.IMagicCastingAnimationProvider;
import com.github.tartaricacid.touhoulittlemaid.api.animation.IMagicCastingState.CastingPhase;
import com.github.tartaricacid.touhoulittlemaid.api.animation.IMagicCastingState;
import com.github.tartaricacid.touhoulittlemaid.api.entity.IMaid;
import com.github.tartaricacid.touhoulittlemaid.client.resource.CustomPackLoader;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.builder.AnimationBuilder;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.resource.GeckoLibCache;
import com.github.yimeng261.maidspell.client.animation.InstantCastAnimation;
import com.github.yimeng261.maidspell.spell.manager.SpellBookManager;
import io.redspace.skillcasting.animation.AnimationHolder;
import io.redspace.skillcasting.cast.CastType;
import io.redspace.skillcasting.cast.SkillcastingData;
import io.redspace.skillcasting.registry.SkillcastingComponentTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

public final class CastingAnimations implements IMagicCastingAnimationProvider {
    public interface Access {
        State maidspell$animationState();
    }

    public static final class State implements IMagicCastingState {
        private CastingPhase phase = CastingPhase.NONE;
        private boolean cancelled;
        private String track;
        private CastType type;

        public void play(LivingEntity caster, AnimationHolder animation) {
            var data = SkillcastingData.get(caster);
            var active = data.getActiveCast();
            type = active == null ? CastType.INSTANT : data.getActiveCastType();
            // Start uses the active context. Finish uses the separate stop packet, before the active cast is cleared.
            boolean start = active != null && active.context().getOrNull(SkillcastingComponentTypes.CAST_START_ANIMATION) == animation;
            cancelled = animation.getType() == AnimationHolder.Type.STOP;
            track = animation.getAnimation().map(ResourceLocation::getPath).orElse(null);
            phase = cancelled ? CastingPhase.END : type == CastType.INSTANT ? CastingPhase.INSTANT
                    : start ? CastingPhase.START : CastingPhase.END;
            if (phase == CastingPhase.INSTANT && InstantCastAnimation.restart(caster, track)) phase = CastingPhase.NONE;
        }

        @Override public CastingPhase getCurrentPhase() { return phase; }
        @Override public boolean isCancelled() { return cancelled; }
        @Override public void setCancelled(boolean cancelled) { this.cancelled = cancelled; }
    }

    @Override public IMagicCastingState getMagicCastingState(IMaid maid) {
        if (!(maid.asEntity() instanceof Access access)) return null;
        if (maid.asEntity() instanceof EntityMaid) {
            var provider = SpellBookManager.getProvider("irons_spellbooks");
            if (provider != null && provider.drivesOwnCastingAnimation()) return null;
        }
        var state = access.maidspell$animationState();
        if ((state.phase == CastingPhase.START || state.phase == CastingPhase.CASTING)
                && !SkillcastingData.get(maid.asEntity()).isCasting()) {
            // PASS has no callback and should let the playing animation finish.
            state.phase = CastingPhase.END;
            state.track = null;
        }
        return state;
    }

    @Override public AnimationBuilder getAnimationBuilder(IMaid maid, IMagicCastingState current) {
        if (!(current instanceof State state) || state.phase == CastingPhase.NONE) return null;
        boolean finish = state.phase == CastingPhase.END;
        if (finish || state.phase == CastingPhase.INSTANT) state.phase = CastingPhase.NONE;
        else if (state.phase == CastingPhase.START) state.phase = CastingPhase.CASTING;
        if (state.track == null) return null;
        var model = CustomPackLoader.MAID_MODELS.getInfo(maid.getModelId()).orElse(null);
        var file = model == null ? null : GeckoLibCache.getInstance().getAnimations().get(model.getModelId());
        if (file == null) return null;
        String name = "iss:" + state.track;
        var animation = file.getAnimation(name);
        if (animation == null) {
            String fallback = switch (state.type) {
                case LONG -> finish ? "long_cast_finish" : "long_cast";
                case CONTINUOUS -> finish ? null : "continuous_thrust";
                case INSTANT -> finish ? null : "instant_projectile";
            };
            if (fallback == null) return null;
            name = "iss:" + fallback;
            animation = file.getAnimation(name);
        }
        if (animation == null) return null;
        var builder = new AnimationBuilder();
        builder.addAnimation(name, animation.loop);
        return builder;
    }
}
