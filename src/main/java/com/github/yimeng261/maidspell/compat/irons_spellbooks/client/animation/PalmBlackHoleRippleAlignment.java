package com.github.yimeng261.maidspell.compat.irons_spellbooks.client.animation;

import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoBone;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoModel;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.util.Mth;
import java.util.ArrayList;
import java.util.Collections;

/** Account for the moving hand hierarchy instead of comparing authored X and Y tracks. */
public final class PalmBlackHoleRippleAlignment {
    private PalmBlackHoleRippleAlignment() {
    }

    public static void align(AnimatedGeoModel model, float castAge) {
        // Ripples animate from 2.0s (40t) through 13.8333s (277t), while the hand stays raised until ~316t.
        if (model == null || castAge < 40 || castAge >= 310) return;
        AnimatedGeoBone locator = model.bones().get("Blackhole");
        if (locator == null) return;
        var hierarchy = new ArrayList<AnimatedGeoBone>();
        for (AnimatedGeoBone bone = locator; bone != null; ) {
            hierarchy.add(bone);
            var parent = bone.geoBone().parent();
            bone = parent == null ? null : model.bones().get(parent.name());
        }
        Collections.reverse(hierarchy);
        PoseStack poses = new PoseStack();
        RenderUtils.prepMatrixForLocator(poses, hierarchy);
        float centerX = poses.last().pose().m30();
        float centerY = poses.last().pose().m31();
        float centerZ = poses.last().pose().m32();
        float blend = Mth.clamp((castAge - 40) / 15, 0, 1);
        blend = blend * blend * (3 - 2 * blend);
        for (String name : new String[]{"heobo-z", "heobo-z2"}) {
            AnimatedGeoBone ripple = model.bones().get(name);
            // Both authored ripple roots are directly in the model's coordinate space.
            if (ripple == null || ripple.geoBone().parent() != null) continue;
            // TLM translates bone X by -positionX / 16 + pivotX / 16.
            float alignedPosX = ripple.getPivotX() - centerX * 16;
            float alignedPosY = centerY * 16 - ripple.getPivotY();
            float alignedPosZ = centerZ * 16 - ripple.getPivotZ();
            ripple.setPositionX(Mth.lerp(blend, ripple.getPositionX(), alignedPosX));
            ripple.setPositionY(Mth.lerp(blend, ripple.getPositionY(), alignedPosY));
            ripple.setPositionZ(Mth.lerp(blend, ripple.getPositionZ(), alignedPosZ));
        }
    }
}
