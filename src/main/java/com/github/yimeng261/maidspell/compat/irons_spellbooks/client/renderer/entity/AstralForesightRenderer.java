package com.github.yimeng261.maidspell.compat.irons_spellbooks.client.renderer.entity;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell.AstralForesightEntity;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell.AstralForesightTimeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Celestial renderer for 命轨预兆 (Astral Foresight) with balanced, non-blinding emissive seals,
 * converging countdown ring, curved 3D parabolic fate ribbon, and collapse pillar.
 */
public class AstralForesightRenderer extends EntityRenderer<AstralForesightEntity> {
    private static final ResourceLocation ASTROLABE_OUTER = texture("astrolabe_outer");
    private static final ResourceLocation ASTROLABE_INNER = texture("astrolabe_inner");
    private static final ResourceLocation CONVERGE_RING = texture("converge_ring");
    private static final ResourceLocation STAR_FLARE = texture("star_flare");
    private static final ResourceLocation FATE_RIBBON = texture("fate_ribbon");

    public AstralForesightRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0F;
    }

    @Override
    public void render(AstralForesightEntity entity, float yaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffers, int light) {
        poseStack.pushPose();
        Matrix4f matrix = poseStack.last().pose();
        Quaternionf cameraOrientation = this.entityRenderDispatcher.cameraOrientation();
        float age = entity.getAgeTicks() + partialTicks;
        float radius = entity.getSealRadius();
        Vec3 origin = Vec3.ZERO;
        Vec3 predicted = entity.getPredictedOffset();
        boolean split = AstralForesightTimeline.hasSplitSeal(origin, predicted);

        if (age < AstralForesightTimeline.DETONATE_TICK) {
            float progress = AstralForesightTimeline.chargeProgress(age);
            float formT = Mth.clamp(age / 8.0F, 0.0F, 1.0F);
            float formation = 1.0F - (1.0F - formT) * (1.0F - formT) * (1.0F - formT);
            float scale = 0.40F + 0.60F * formation;
            float pulse = 0.90F + 0.10F * Mth.sin(age * 0.24F);
            float alpha = formation * (0.72F + 0.28F * progress);

            // Primary predicted astrolabe seal (crisp translucent-emissive + gentle shimmer halo)
            drawAstrolabeSeal(buffers, matrix, predicted, radius * scale, age, progress, alpha * pulse,
                    1.0F, 0.86F, 0.58F, 0.82F, 0.52F, 1.0F);

            // Chime pulse ripples at tick 20 and 38
            drawChimeRipple(buffers, matrix, predicted, radius, age, AstralForesightTimeline.FIRST_CHIME_TICK,
                    1.0F, 0.84F, 0.48F);
            drawChimeRipple(buffers, matrix, predicted, radius, age, AstralForesightTimeline.SECOND_CHIME_TICK,
                    0.90F, 0.52F, 1.0F);

            // Floating star flare above predicted center
            float predFlareSize = (0.44F + 0.24F * progress) * pulse;
            drawBillboard(buffers, matrix, cameraOrientation, STAR_FLARE,
                    predicted.add(0.0D, 0.42D + 0.10D * Mth.sin(age * 0.18F), 0.0D),
                    predFlareSize, age * 0.02F, 1.0F, 0.88F, 0.58F, alpha * 0.78F);

            if (split) {
                float originRadius = (float) AstralForesightTimeline.STILL_PENALTY_RADIUS;
                drawAstrolabeSeal(buffers, matrix, origin, originRadius * scale, -age * 0.85F, progress,
                        alpha * 0.88F, 0.86F, 0.52F, 1.0F, 0.66F, 0.36F, 0.98F);

                // Curved 3D parabolic starlight trajectory arc from origin to predicted seal
                drawParabolicRibbon(buffers, matrix,
                        origin.add(0.0D, 0.42D, 0.0D),
                        predicted.add(0.0D, 0.42D, 0.0D),
                        1.35D + 0.30D * progress,
                        0.13F + 0.06F * progress,
                        age, 1.0F, 0.78F, 0.48F, alpha * 0.72F);
            }

            // Fate-anchor star hovering above the origin omen point
            float hoverY = 1.40F + 0.14F * Mth.sin(age * 0.16F);
            Vec3 anchorPos = origin.add(0.0D, hoverY, 0.0D);
            drawBillboard(buffers, matrix, cameraOrientation, STAR_FLARE, anchorPos,
                    (0.58F + 0.24F * progress) * pulse, -age * 0.03F,
                    0.98F, 0.76F, 1.0F, alpha * 0.82F);
            drawHorizontalQuad(buffers, AstralSpellRenderTypes.translucentEmissiveNoCull(CONVERGE_RING), matrix,
                    anchorPos, 0.54F * scale, age * 0.07F, 1.0F, 0.80F, 0.50F, alpha * 0.68F);

            // Soft fate-thread ribbon to locked target while they remain within the penalty radius
            Entity target = entity.level().getEntity(entity.getTargetEntityId());
            if (target != null) {
                Vec3 relTarget = target.position().subtract(entity.position())
                        .add(0.0D, target.getBbHeight() * 0.55D, 0.0D);
                double horizDistSqr = relTarget.x * relTarget.x + relTarget.z * relTarget.z;
                double warnRange = AstralForesightTimeline.STILL_PENALTY_RADIUS * 1.25D;
                if (horizDistSqr <= warnRange * warnRange) {
                    drawParabolicRibbon(buffers, matrix, anchorPos, relTarget, 0.30D, 0.09F,
                            age * 1.3F, 0.96F, 0.46F, 0.92F, alpha * 0.68F);
                }
            }
        } else {
            // Collapse detonation: luminous starlight pillar + expanding shockwaves
            float fade = AstralForesightTimeline.collapseFade(age);
            if (fade > 0.01F) {
                float expand = 1.0F - fade;
                float smoothExpand = 1.0F - (1.0F - expand) * (1.0F - expand);

                drawStarlightPillar(buffers, matrix, predicted, radius * (0.24F + 0.46F * fade),
                        11.0F, age, fade * 0.82F, 0.86F, 0.46F, 1.0F, 1.0F, 0.88F, 0.60F);
                drawHorizontalQuad(buffers, AstralSpellRenderTypes.additiveGlow(CONVERGE_RING), matrix,
                        predicted.add(0.0D, 0.12D, 0.0D), radius * (0.45F + 1.05F * smoothExpand),
                        age * 0.04F, 1.0F, 0.84F, 0.50F, fade * 0.78F);
                drawHorizontalQuad(buffers, AstralSpellRenderTypes.additiveGlow(CONVERGE_RING), matrix,
                        predicted.add(0.0D, 0.18D, 0.0D), radius * (0.30F + 0.82F * smoothExpand),
                        -age * 0.06F, 0.82F, 0.42F, 1.0F, fade * 0.68F);
                drawBillboard(buffers, matrix, cameraOrientation, STAR_FLARE,
                        predicted.add(0.0D, 1.0D, 0.0D),
                        radius * (0.46F + 0.38F * fade), age * 0.05F,
                        1.0F, 0.88F, 0.70F, fade * 0.76F);

                if (split) {
                    float originRadius = (float) AstralForesightTimeline.STILL_PENALTY_RADIUS;
                    drawStarlightPillar(buffers, matrix, origin, originRadius * (0.20F + 0.38F * fade),
                            8.5F, age * 1.1F, fade * 0.72F, 0.74F, 0.28F, 1.0F, 0.98F, 0.64F, 0.96F);
                    drawHorizontalQuad(buffers, AstralSpellRenderTypes.additiveGlow(CONVERGE_RING), matrix,
                            origin.add(0.0D, 0.10D, 0.0D), originRadius * (0.45F + 0.95F * smoothExpand),
                            -age * 0.05F, 0.88F, 0.40F, 1.0F, fade * 0.70F);
                }
            }
        }

        poseStack.popPose();
        super.render(entity, yaw, partialTicks, poseStack, buffers, light);
    }

    private static void drawAstrolabeSeal(MultiBufferSource buffers, Matrix4f matrix, Vec3 center,
                                          float radius, float age, float progress, float alpha,
                                          float outerR, float outerG, float outerB,
                                          float innerR, float innerG, float innerB) {
        // Crisp outer astrolabe dial + gentle alpha-weighted shimmer pass
        drawHorizontalQuad(buffers, AstralSpellRenderTypes.translucentEmissiveNoCull(ASTROLABE_OUTER), matrix,
                center.add(0.0D, 0.03D, 0.0D), radius, age * 0.022F,
                outerR, outerG, outerB, Math.min(1.0F, alpha * 0.96F));
        drawHorizontalQuad(buffers, AstralSpellRenderTypes.additiveGlow(ASTROLABE_OUTER), matrix,
                center.add(0.0D, 0.04D, 0.0D), radius, age * 0.022F,
                outerR, outerG, outerB, alpha * (0.24F + 0.16F * progress));

        // Counter-rotating inner celestial compass with subtle luminance lift
        drawHorizontalQuad(buffers, AstralSpellRenderTypes.translucentEmissiveNoCull(ASTROLABE_INNER), matrix,
                center.add(0.0D, 0.06D, 0.0D), radius * 0.86F, -age * 0.036F,
                innerR, innerG, innerB, Math.min(1.0F, alpha * 0.94F));
        drawHorizontalQuad(buffers, AstralSpellRenderTypes.additiveGlow(ASTROLABE_INNER), matrix,
                center.add(0.0D, 0.07D, 0.0D), radius * 0.86F, -age * 0.036F,
                innerR, innerG, innerB, alpha * (0.22F + 0.14F * progress));

        // Smooth inward-converging countdown ring
        float converge = AstralForesightTimeline.convergingRadius(Math.abs(age), radius);
        if (converge > 0.18F) {
            drawHorizontalQuad(buffers, AstralSpellRenderTypes.additiveGlow(CONVERGE_RING), matrix,
                    center.add(0.0D, 0.09D, 0.0D), converge, age * 0.055F,
                    1.0F, 0.86F, 0.54F, alpha * (0.52F + 0.30F * progress));
        }
    }

    private static void drawChimeRipple(MultiBufferSource buffers, Matrix4f matrix, Vec3 center,
                                        float baseRadius, float age, int chimeTick,
                                        float red, float green, float blue) {
        float dt = age - chimeTick;
        if (dt < 0.0F || dt > 12.0F) {
            return;
        }
        float t = dt / 12.0F;
        float fade = (1.0F - t) * (1.0F - t);
        float rippleRadius = baseRadius * (0.68F + 0.55F * t);
        drawHorizontalQuad(buffers, AstralSpellRenderTypes.additiveGlow(CONVERGE_RING), matrix,
                center.add(0.0D, 0.11D, 0.0D), rippleRadius, age * 0.03F,
                red, green, blue, fade * 0.68F);
    }

    /** Renders a smooth 12-sided dual-layer glowing cylindrical beam pillar. */
    private static void drawStarlightPillar(MultiBufferSource buffers, Matrix4f matrix, Vec3 base,
                                            float radius, float height, float age, float intensity,
                                            float outerR, float outerG, float outerB,
                                            float coreR, float coreG, float coreB) {
        VertexConsumer consumer = buffers.getBuffer(AstralSpellRenderTypes.additiveGlow(FATE_RIBBON));
        float uvScroll = -(age * 0.14F % 1.0F);
        float uvRepeat = height / 4.0F;
        drawCylinder(consumer, matrix, base, radius, height, 12, uvScroll, uvRepeat,
                outerR, outerG, outerB, intensity * 0.45F);
        drawCylinder(consumer, matrix, base, radius * 0.40F, height * 1.06F, 10, uvScroll * 1.3F, uvRepeat,
                coreR, coreG, coreB, intensity * 0.68F);
    }

    private static void drawCylinder(VertexConsumer consumer, Matrix4f matrix, Vec3 base,
                                     float radius, float height, int segments,
                                     float v0, float vSpan,
                                     float r, float g, float b, float alpha) {
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2.0D * i / segments;
            double a1 = Math.PI * 2.0D * (i + 1) / segments;
            float u0 = (float) i / segments;
            float u1 = (float) (i + 1) / segments;
            double c0 = Math.cos(a0), s0 = Math.sin(a0);
            double c1 = Math.cos(a1), s1 = Math.sin(a1);
            Vec3 p00 = base.add(c0 * radius, 0.0D, s0 * radius);
            Vec3 p10 = base.add(c1 * radius, 0.0D, s1 * radius);
            Vec3 p11 = base.add(c1 * radius, height, s1 * radius);
            Vec3 p01 = base.add(c0 * radius, height, s0 * radius);
            Vec3 n0 = new Vec3(c0, 0.0D, s0);
            Vec3 n1 = new Vec3(c1, 0.0D, s1);
            float topAlpha = alpha * 0.04F;
            vertex(consumer, matrix, p00, u0, v0, n0, r, g, b, alpha);
            vertex(consumer, matrix, p10, u1, v0, n1, r, g, b, alpha);
            vertex(consumer, matrix, p11, u1, v0 + vSpan, n1, r, g, b, topAlpha);
            vertex(consumer, matrix, p01, u0, v0 + vSpan, n0, r, g, b, topAlpha);
        }
    }

    /** Renders a graceful 3D parabolic cross-ribbon. */
    private static void drawParabolicRibbon(MultiBufferSource buffers, Matrix4f matrix,
                                            Vec3 start, Vec3 end, double archHeight, float halfWidth,
                                            float age, float r, float g, float b, float alpha) {
        int segments = 16;
        Vec3 diff = end.subtract(start);
        if (diff.lengthSqr() < 1.0E-4D) {
            return;
        }
        Vec3 horiz = new Vec3(diff.x, 0.0D, diff.z);
        Vec3 side = horiz.lengthSqr() > 1.0E-4D
                ? new Vec3(-horiz.z, 0.0D, horiz.x).normalize().scale(halfWidth)
                : new Vec3(halfWidth, 0.0D, 0.0D);
        Vec3 up = new Vec3(0.0D, halfWidth, 0.0D);

        VertexConsumer consumer = buffers.getBuffer(AstralSpellRenderTypes.additiveGlow(FATE_RIBBON));
        float scroll = -(age * 0.09F % 1.0F);
        float repeats = Math.max(1.0F, (float) (diff.length() / 2.2D));

        Vec3 prev = start;
        for (int i = 1; i <= segments; i++) {
            double t = (double) i / segments;
            double prevT = (double) (i - 1) / segments;
            Vec3 curr = start.lerp(end, t).add(0.0D, 4.0D * archHeight * t * (1.0D - t), 0.0D);
            float v0 = scroll + (float) prevT * repeats;
            float v1 = scroll + (float) t * repeats;
            float a0 = Math.max(alpha * 0.25F, alpha * Mth.sin((float) (prevT * Math.PI)));
            float a1 = Math.max(alpha * 0.25F, alpha * Mth.sin((float) (t * Math.PI)));

            vertex(consumer, matrix, prev.subtract(side), 0.0F, v0, Vec3.ZERO, r, g, b, a0);
            vertex(consumer, matrix, prev.add(side), 1.0F, v0, Vec3.ZERO, r, g, b, a0);
            vertex(consumer, matrix, curr.add(side), 1.0F, v1, Vec3.ZERO, r, g, b, a1);
            vertex(consumer, matrix, curr.subtract(side), 0.0F, v1, Vec3.ZERO, r, g, b, a1);

            vertex(consumer, matrix, prev.subtract(up), 0.0F, v0, Vec3.ZERO, r, g, b, a0 * 0.70F);
            vertex(consumer, matrix, prev.add(up), 1.0F, v0, Vec3.ZERO, r, g, b, a0 * 0.70F);
            vertex(consumer, matrix, curr.add(up), 1.0F, v1, Vec3.ZERO, r, g, b, a1 * 0.70F);
            vertex(consumer, matrix, curr.subtract(up), 0.0F, v1, Vec3.ZERO, r, g, b, a1 * 0.70F);

            prev = curr;
        }
    }

    private static void drawHorizontalQuad(MultiBufferSource buffers, RenderType type,
                                           Matrix4f matrix, Vec3 center, float halfExtent, float rotation,
                                           float r, float g, float b, float alpha) {
        if (alpha <= 0.005F || halfExtent <= 0.01F) {
            return;
        }
        VertexConsumer consumer = buffers.getBuffer(type);
        double cos = Math.cos(rotation), sin = Math.sin(rotation);
        float[][] corners = {{-1, -1, 0, 0}, {1, -1, 1, 0}, {1, 1, 1, 1}, {-1, 1, 0, 1}};
        Vec3 normal = new Vec3(0.0D, 1.0D, 0.0D);
        for (float[] c : corners) {
            double x = c[0] * halfExtent;
            double z = c[1] * halfExtent;
            Vec3 p = center.add(x * cos - z * sin, 0.0D, x * sin + z * cos);
            vertex(consumer, matrix, p, c[2], c[3], normal, r, g, b, alpha);
        }
    }

    private static void drawBillboard(MultiBufferSource buffers, Matrix4f matrix, Quaternionf cameraRot,
                                      ResourceLocation texture, Vec3 center, float halfSize, float roll,
                                      float r, float g, float b, float alpha) {
        if (alpha <= 0.005F || halfSize <= 0.01F) {
            return;
        }
        VertexConsumer consumer = buffers.getBuffer(AstralSpellRenderTypes.additiveGlow(texture));
        Quaternionf rot = new Quaternionf(cameraRot).rotateZ(roll);
        float[][] corners = {{-1, -1, 0, 1}, {1, -1, 1, 1}, {1, 1, 1, 0}, {-1, 1, 0, 0}};
        Vec3 normal = new Vec3(0.0D, 1.0D, 0.0D);
        for (float[] c : corners) {
            Vector3f v = new Vector3f(c[0] * halfSize, c[1] * halfSize, 0.0F).rotate(rot);
            vertex(consumer, matrix, center.add(v.x, v.y, v.z), c[2], c[3], normal, r, g, b, alpha);
        }
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, Vec3 p,
                               float u, float v, Vec3 n, float r, float g, float b, float a) {
        consumer.vertex(matrix, (float) p.x, (float) p.y, (float) p.z)
                .color(r, g, b, a)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT)
                .normal((float) n.x, (float) n.y, (float) n.z)
                .endVertex();
    }

    private static ResourceLocation texture(String name) {
        return new ResourceLocation(MaidSpellMod.MOD_ID, "textures/entity/astral_foresight/" + name + ".png");
    }

    @Override
    public ResourceLocation getTextureLocation(AstralForesightEntity entity) {
        return ASTROLABE_OUTER;
    }
}
