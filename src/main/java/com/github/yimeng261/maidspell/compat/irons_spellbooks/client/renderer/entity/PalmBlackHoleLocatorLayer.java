package com.github.yimeng261.maidspell.compat.irons_spellbooks.client.renderer.entity;

import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.GeoLayerRenderer;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.IGeoEntityRenderer;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoModel;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoBone;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.util.RenderUtils;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell.PalmBlackHoleEntity;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell.PalmBlackHoleLocatorPose;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell.PalmBlackHoleTimeline;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.MagicalWinefoxBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.Mob;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.Collections;

/** Draws a separate spell entity at the evaluated TLM animation locator, like a held item. */
public class PalmBlackHoleLocatorLayer<T extends Mob, R extends IGeoEntityRenderer<T>> extends GeoLayerRenderer<T, R> {
    private static final float MAX_LOCATOR_BONE_SCALE = 2.0F;
    private static final float POST_EMERGE_AGE_TICKS = 40.0F;

    private final EntityRendererProvider.Context context;
    private final PalmBlackHoleRenderer fallbackRenderer;

    public PalmBlackHoleLocatorLayer(R renderer, EntityRendererProvider.Context context) {
        super(renderer);
        this.context = context;
        this.fallbackRenderer = new PalmBlackHoleRenderer(context);
    }

    @Override public GeoLayerRenderer<T, R> copy(R renderer) {
        return new PalmBlackHoleLocatorLayer<>(renderer, context);
    }

    @Override public void render(PoseStack poses, MultiBufferSource buffers, int light, T entity,
                                 float limbSwing, float limbAmount, float partialTick, float age,
                                 float netHeadYaw, float pitch) {
        if (!(entity instanceof MagicalWinefoxBossEntity witch) || !witch.isCastingPalmBlackHole()
                || !(getLocationModel(entity) instanceof AnimatedGeoModel model)) return;
        AnimatedGeoBone locator = model.bones().get("Blackhole");
        if (locator == null) return;
        float locatorScale = locator.getScaleX();
        float witchScale = getGeoEntity(entity).getMaidInfo().getRenderEntityScale();
        boolean invisibleSkippedScale = Minecraft.getInstance().player != null
                && entity.isInvisibleTo(Minecraft.getInstance().player);

        var hierarchy = new ArrayList<AnimatedGeoBone>();
        for (AnimatedGeoBone bone = locator; bone != null; ) {
            hierarchy.add(bone);
            var parent = bone.geoBone().parent();
            bone = parent == null ? null : model.bones().get(parent.name());
        }
        Collections.reverse(hierarchy);

        for (PalmBlackHoleEntity ritual : entity.level().getEntitiesOfClass(PalmBlackHoleEntity.class,
                entity.getBoundingBox().inflate(48, 256, 48), candidate -> candidate.belongsTo(entity))) {
            float ritualAge = ritual.visualAge(partialTick);
            if (ritualAge >= PalmBlackHoleTimeline.TOP_TICK) continue;
            PalmBlackHoleRenderer renderer = resolveRenderer(ritual);
            if (locatorScale <= 0.0001F) {
                // If server lag lets the client animation finish (15s scale -> 0) before TOP_TICK,
                // keep the black hole visible at its release pose instead of vanishing mid-cast.
                if (ritualAge < POST_EMERGE_AGE_TICKS) continue;
                poses.pushPose();
                if (invisibleSkippedScale) {
                    poses.scale(witchScale, witchScale, witchScale);
                }
                Matrix4f fallbackLocal = PalmBlackHoleLocatorPose.localTopPose();
                applyLocalTransform(poses, fallbackLocal);
                PalmBlackHoleRenderer.rememberLocator(ritual, fallbackLocal, witch, witchScale, partialTick);
                renderer.renderAtLocator(ritual, partialTick, poses, buffers, light);
                poses.popPose();
                continue;
            }
            poses.pushPose();
            if (invisibleSkippedScale) {
                poses.scale(witchScale, witchScale, witchScale);
            }
            // Apply locator transforms directly so PoseStack updates both pose and normal matrices.
            RenderUtils.prepMatrixForLocator(poses, hierarchy);
            // Compute model-space locator transform independently instead of inverting the view/entity matrix.
            PoseStack localStack = new PoseStack();
            RenderUtils.prepMatrixForLocator(localStack, hierarchy);
            // Clamp overshoot if the client animation reaches the 14.83s (3.0x) spike before TOP_TICK.
            if (locatorScale > MAX_LOCATOR_BONE_SCALE) {
                float clamp = MAX_LOCATOR_BONE_SCALE / locatorScale;
                poses.scale(clamp, clamp, clamp);
                localStack.scale(clamp, clamp, clamp);
            }
            Matrix4f local = new Matrix4f(localStack.last().pose());
            PalmBlackHoleRenderer.rememberLocator(ritual, local, witch, witchScale, partialTick);
            renderer.renderAtLocator(ritual, partialTick, poses, buffers, light);
            poses.popPose();
        }
    }

    private static void applyLocalTransform(PoseStack poses, Matrix4f local) {
        Vector3f translation = local.getTranslation(new Vector3f());
        Quaternionf rotation = local.getUnnormalizedRotation(new Quaternionf()).normalize();
        Vector3f scale = local.getScale(new Vector3f());
        poses.translate(translation.x, translation.y, translation.z);
        poses.mulPose(rotation);
        poses.scale(scale.x, scale.y, scale.z);
    }

    private PalmBlackHoleRenderer resolveRenderer(PalmBlackHoleEntity ritual) {
        EntityRenderer<? super PalmBlackHoleEntity> registered =
                Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(ritual);
        return registered instanceof PalmBlackHoleRenderer shared ? shared : this.fallbackRenderer;
    }
}
