package com.github.yimeng261.maidspell.compat.spell_engine.client;

import com.github.tartaricacid.touhoulittlemaid.api.animation.IMagicCastingAnimationProvider;
import com.github.tartaricacid.touhoulittlemaid.api.animation.IMagicCastingState;
import com.github.tartaricacid.touhoulittlemaid.api.entity.IMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.builder.AnimationBuilder;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.builder.ILoopType;
import net.spell_engine.internals.SpellParameters;
import net.spell_engine.internals.casting.SpellCast;
import org.jetbrains.annotations.Nullable;

/**
 * GeckoLib 女仆模型在 Spell Engine 吟唱与持续施法期间的施法姿势。
 * Spell Engine 法术声明的动画是给玩家模型做的，这里改播车万女仆并入每个模型的默认施法动画：
 * 吟唱举手蓄势，持续施法双手前推。
 * <p>
 * 引用了 Spell Engine 的类，只在确认安装了它时登记。
 */
public class SpellEngineCastingAnimationProvider implements IMagicCastingAnimationProvider {
    @Override
    public @Nullable IMagicCastingState getMagicCastingState(IMaid maid) {
        if (!(maid.asEntity() instanceof EntityMaid entityMaid)) {
            return null;
        }
        SpellCast.Process process = MaidCastClientEffects.processOf(entityMaid);
        if (process == null) {
            return null;
        }
        return SpellParameters.isChanneled(process.spell().value()) ? Pose.CHANNEL : Pose.WIND_UP;
    }

    @Override
    public @Nullable AnimationBuilder getAnimationBuilder(IMaid maid, IMagicCastingState state) {
        if (!(state instanceof Pose pose)) {
            return null;
        }
        return new AnimationBuilder().addAnimation(pose.animation, ILoopType.EDefaultLoopTypes.LOOP);
    }

    /** 读条期间一直处于施法中，没有起手与收尾两段；不可取消，所以不保存状态，所有女仆共用 */
    private enum Pose implements IMagicCastingState {
        WIND_UP("iss:long_cast"),
        CHANNEL("iss:continuous_thrust");

        private final String animation;

        Pose(String animation) {
            this.animation = animation;
        }

        @Override
        public CastingPhase getCurrentPhase() {
            return CastingPhase.CASTING;
        }

        @Override
        public boolean isCancelled() {
            return false;
        }

        @Override
        public void setCancelled(boolean cancelled) {
        }
    }
}
