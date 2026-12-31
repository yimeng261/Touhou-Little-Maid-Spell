package com.github.yimeng261.maidspell.client.animation;

import com.github.tartaricacid.touhoulittlemaid.client.entity.GeckoMaidEntity;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.AnimationState;
import com.github.yimeng261.maidspell.spell.manager.SpellBookManager;
import net.minecraft.world.entity.LivingEntity;

/** TLM normally waits for a one-shot to finish. A recast may arrive after only ten ticks. */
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
            // Only rewind the exact same ISS track. Never enqueue another animation
            // or interrupt a Winefox action, a finish animation or a different provider.
            if (playing == null || !playing.animationName.equals("iss:" + track)) return false;
            controller.shouldResetTick = true;
            return true;
        }
        return false;
    }
}
