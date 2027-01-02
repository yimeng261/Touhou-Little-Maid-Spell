package com.github.yimeng261.maidspell.client.animation;

import com.github.tartaricacid.touhoulittlemaid.client.entity.GeckoMaidEntity;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.AnimationState;
import com.github.yimeng261.maidspell.spell.manager.SpellBookManager;
import net.minecraft.world.entity.LivingEntity;

/** 车万女仆默认等待单次动作播完，但重施可能在十刻后就触发下一发，需要按轨道重置播放时间。 */
public final class InstantCastAnimation {
    private InstantCastAnimation() {}

    public static boolean restart(LivingEntity entity, String track) {
        if (track == null || !entity.hasData(GeckoMaidEntity.TYPE)) return false;
        if (entity instanceof EntityMaid) {
            var provider = SpellBookManager.getProvider("irons_spellbooks");
            if (provider != null && provider.drivesOwnCastingAnimation()) return false;
        }
        var data = entity.getData(GeckoMaidEntity.TYPE).getAnimationData();
        for (var controller : data.getAnimationControllers()) {
            if (!"magic_casting".equals(controller.getName()) || controller.getAnimationState() != AnimationState.RUNNING) continue;
            var playing = controller.getCurrentAnimation();
            // 只重播正在播放的同名铁魔法轨道，避免打断星之魔女动作、收尾动画或其他提供者的动画。
            if (playing == null || !playing.animationName.equals("iss:" + track)) return false;
            controller.shouldResetTick = true;
            return true;
        }
        return false;
    }
}
