package com.github.yimeng261.maidspell.compat.irons_spellbooks.client.renderer.entity;

import com.github.tartaricacid.touhoulittlemaid.capability.GeckoMaidEntityCapabilityProvider;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell.StellarMirageEntity;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell.StellarMirageTimeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * Celestial renderer for 镜花星舞 (Stellar Mirage) with balanced non-blinding emissive seals,
 * translucent cyan-violet caster afterimages, diagonal crescent sword waves, and purple-gold true-body halo.
 */
public class StellarMirageRenderer extends EntityRenderer<StellarMirageEntity> {
    private static final ResourceLocation MIRAGE_CIRCLE = mirageTexture("mirage_circle");
    private static final ResourceLocation MIRAGE_SLASH = mirageTexture("mirage_slash");
    private static final ResourceLocation TRUE_CROWN = mirageTexture("true_crown");
    private static final ResourceLocation STAR_FLARE = astralTexture("star_flare");
    private static final ResourceLocation FATE_RIBBON = astralTexture("fate_ribbon");
    private static final ResourceLocation CONVERGE_RING = astralTexture("converge_ring");

    private static boolean renderingAfterimage = false;

    public StellarMirageRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0F;
    }

    @Override
    public void render(StellarMirageEntity entity, float yaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffers, int light) {
        poseStack.pushPose();
        Matrix4f matrix = poseStack.last().pose();
        Quaternionf cameraRot = this.entityRenderDispatcher.cameraOrientation();
        float age = entity.getAgeTicks() + partialTicks;
        boolean shattered = entity.isShattered();

        Entity target = entity.level().getEntity(entity.getTargetEntityId());
        Vec3 centerTarget = target != null
                ? target.position().subtract(entity.position()).add(0.0D, target.getBbHeight() * 0.52D, 0.0D)
                : new Vec3(0.0D, 1.0D, 0.0D);

        Vec3 mirageOne = entity.getMirageOneOffset();
        Vec3 mirageTwo = entity.getMirageTwoOffset();
        Entity rawCaster = entity.level().getEntity(entity.getCasterEntityId());
        LivingEntity livingCaster = rawCaster instanceof LivingEntity living ? living : null;

        if (shattered) {
            float shatterAlpha = Mth.clamp(1.0F - (age % 12.0F) / StellarMirageTimeline.SHATTER_FADE_TICKS, 0.0F, 1.0F);
            if (shatterAlpha > 0.01F) {
                drawShatterBurst(buffers, matrix, cameraRot, mirageOne, age, shatterAlpha);
                drawShatterBurst(buffers, matrix, cameraRot, mirageTwo, age + 2.0F, shatterAlpha);
            }
            poseStack.popPose();
            super.render(entity, yaw, partialTicks, poseStack, buffers, light);
            return;
        }

        float formT = Mth.clamp(age / 6.0F, 0.0F, 1.0F);
        float formation = 1.0F - (1.0F - formT) * (1.0F - formT) * (1.0F - formT);

        // Mirage #1 (cool cyan starlight clone)
        if (entity.isMirageOneActive()) {
            renderMirageCloneAndAura(poseStack, buffers, matrix, cameraRot, livingCaster,
                    mirageOne, centerTarget, age, StellarMirageTimeline.MIRAGE_ONE_SLASH_TICK,
                    formation, partialTicks, 0.44F, 0.88F, 1.0F);
        }

        // Mirage #2 (soft periwinkle-violet starlight clone)
        if (entity.isMirageTwoActive()) {
            renderMirageCloneAndAura(poseStack, buffers, matrix, cameraRot, livingCaster,
                    mirageTwo, centerTarget, age, StellarMirageTimeline.MIRAGE_TWO_SLASH_TICK,
                    formation, partialTicks, 0.66F, 0.70F, 1.0F);
        }

        // Sweeping diagonal crescent sword waves after Mirage #1 and Mirage #2 strike
        float trailOne = StellarMirageTimeline.slashTrailFade(age, StellarMirageTimeline.MIRAGE_ONE_SLASH_TICK);
        if (trailOne > 0.01F) {
            drawDashRibbonAndCrescent(poseStack, buffers, matrix, cameraRot, mirageOne, centerTarget,
                    age, trailOne, 22.0F, 3.6F, 0.44F, 0.88F, 1.0F);
        }
        float trailTwo = StellarMirageTimeline.slashTrailFade(age, StellarMirageTimeline.MIRAGE_TWO_SLASH_TICK);
        if (trailTwo > 0.01F) {
            drawDashRibbonAndCrescent(poseStack, buffers, matrix, cameraRot, mirageTwo, centerTarget,
                    age, trailTwo, -22.0F, 3.6F, 0.72F, 0.66F, 1.0F);
        }

        // Real caster regal purple-gold floral seal, floating crown halo, and finisher crescent
        if (livingCaster != null && age < StellarMirageTimeline.TRUE_SLASH_TICK + StellarMirageTimeline.SLASH_TRAIL_TICKS) {
            Vec3 relCaster = livingCaster.position().subtract(entity.position());
            float windup = StellarMirageTimeline.windupProgress(age, StellarMirageTimeline.TRUE_SLASH_TICK);
            float trueTrail = StellarMirageTimeline.slashTrailFade(age, StellarMirageTimeline.TRUE_SLASH_TICK);

            if (age < StellarMirageTimeline.TRUE_SLASH_TICK) {
                float alpha = formation * (0.65F + 0.32F * windup);
                float pulse = 0.92F + 0.08F * Mth.sin(age * 0.28F);
                // Regal purple-gold floral seal beneath real caster's feet + soft shimmer
                drawHorizontalQuad(buffers, AstralSpellRenderTypes.translucentEmissiveNoCull(MIRAGE_CIRCLE), matrix,
                        relCaster.add(0.0D, 0.06D, 0.0D), 1.48F * formation, age * 0.052F,
                        1.0F, 0.80F, 0.42F, Math.min(1.0F, alpha * 0.94F));
                drawHorizontalQuad(buffers, AstralSpellRenderTypes.additiveGlow(MIRAGE_CIRCLE), matrix,
                        relCaster.add(0.0D, 0.07D, 0.0D), 1.48F * formation, age * 0.052F,
                        1.0F, 0.80F, 0.42F, alpha * 0.28F);
                // Floating celestial crown halo above real caster's head
                Vec3 crownPos = relCaster.add(0.0D, livingCaster.getBbHeight() + 0.44D, 0.0D);
                drawHorizontalQuad(buffers, AstralSpellRenderTypes.translucentEmissiveNoCull(TRUE_CROWN), matrix,
                        crownPos, 0.84F * pulse * formation, -age * 0.07F,
                        1.0F, 0.84F, 0.46F, Math.min(1.0F, alpha * 0.96F));
                drawHorizontalQuad(buffers, AstralSpellRenderTypes.additiveGlow(TRUE_CROWN), matrix,
                        crownPos.add(0.0D, 0.01D, 0.0D), 0.84F * pulse * formation, -age * 0.07F,
                        1.0F, 0.84F, 0.46F, alpha * 0.30F);
                drawBillboard(buffers, matrix, cameraRot, STAR_FLARE, crownPos,
                        0.48F * pulse, age * 0.04F, 1.0F, 0.88F, 0.56F, alpha * 0.68F);

                // Anticipation ribbon toward target
                drawRibbon(buffers, matrix, relCaster.add(0.0D, 1.05D, 0.0D), centerTarget,
                        0.07F + 0.04F * windup, age * 1.4F, 0.98F, 0.64F, 0.94F, alpha * 0.50F);
            } else if (trueTrail > 0.01F) {
                drawDashRibbonAndCrescent(poseStack, buffers, matrix, cameraRot, relCaster, centerTarget,
                        age, trueTrail, 6.0F, 4.6F, 1.0F, 0.62F, 0.94F);
                float expand = 1.0F - trueTrail;
                drawHorizontalQuad(buffers, AstralSpellRenderTypes.additiveGlow(CONVERGE_RING), matrix,
                        centerTarget.add(0.0D, -0.45D, 0.0D), 1.1F + 3.2F * expand, age * 0.05F,
                        1.0F, 0.82F, 0.46F, trueTrail * 0.72F);
            }
        }

        poseStack.popPose();
        super.render(entity, yaw, partialTicks, poseStack, buffers, light);
    }

    private void renderMirageCloneAndAura(PoseStack poseStack, MultiBufferSource buffers, Matrix4f matrix,
                                          Quaternionf cameraRot, LivingEntity caster,
                                          Vec3 startOffset, Vec3 centerTarget, float age, int slashTick,
                                          float formation, float partialTicks,
                                          float r, float g, float b) {
        float windup = StellarMirageTimeline.windupProgress(age, slashTick);
        float dash = StellarMirageTimeline.dashProgress(age, slashTick);
        float hover = 0.08F * Mth.sin(age * 0.24F + slashTick);

        Vec3 horizontalToCenter = new Vec3(centerTarget.x - startOffset.x, 0.0D, centerTarget.z - startOffset.z);
        Vec3 forward = horizontalToCenter.lengthSqr() > 1.0E-4D
                ? horizontalToCenter.normalize()
                : new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 dashEnd = startOffset.add(horizontalToCenter.scale(0.82D));
        Vec3 currentPos = startOffset.lerp(dashEnd, dash).add(0.0D, hover, 0.0D);

        float alpha = formation * (0.68F + 0.26F * windup) * (1.0F - 0.35F * dash);

        // Lunar-blossom circle anchored at spawn vertex + subtle shimmer lift
        drawHorizontalQuad(buffers, AstralSpellRenderTypes.translucentEmissiveNoCull(MIRAGE_CIRCLE), matrix,
                startOffset.add(0.0D, 0.05D, 0.0D), 1.22F * formation, -age * 0.048F,
                r, g, b, Math.min(1.0F, alpha * (1.0F - 0.55F * dash) * 0.92F));
        drawHorizontalQuad(buffers, AstralSpellRenderTypes.additiveGlow(MIRAGE_CIRCLE), matrix,
                startOffset.add(0.0D, 0.06D, 0.0D), 1.22F * formation, -age * 0.048F,
                r, g, b, alpha * (1.0F - 0.55F * dash) * 0.26F);

        // Lunge trail ribbon during wind-up & dash
        drawRibbon(buffers, matrix, startOffset.add(0.0D, 1.05D, 0.0D),
                dash > 0.01F ? currentPos.add(0.0D, 1.05D, 0.0D) : centerTarget,
                dash > 0.01F ? 0.18F : 0.06F + 0.03F * windup,
                age * 1.5F, r, g, b, alpha * (dash > 0.01F ? 0.72F : 0.40F));

        // Star flare accent at mirage core
        drawBillboard(buffers, matrix, cameraRot, STAR_FLARE,
                currentPos.add(0.0D, 1.15D, 0.0D), 0.40F + 0.16F * windup, age * 0.05F,
                r, g, b, alpha * 0.58F);

        // Render translucent cyan-violet starlight clone of the caster
        if (caster != null) {
            float targetYaw = (float) (Mth.atan2(forward.z, forward.x) * Mth.RAD_TO_DEG) - 90.0F;
            renderCasterAfterimage(poseStack, buffers, caster, currentPos, targetYaw, partialTicks,
                    r, g, b, Mth.clamp(alpha * 0.72F, 0.20F, 0.70F));
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void renderCasterAfterimage(PoseStack poseStack, MultiBufferSource buffers, LivingEntity caster,
                                        Vec3 relativePos, float facingYaw, float partialTicks,
                                        float tintR, float tintG, float tintB, float alpha) {
        if (renderingAfterimage) {
            return;
        }
        EntityRenderer renderer = this.entityRenderDispatcher.getRenderer(caster);
        if (renderer == null) {
            return;
        }

        Map<RenderType, RenderType> redirects = buildTranslucentRedirects(caster, renderer);
        MultiBufferSource cloneBuffers = new AstralCloneBufferSource(buffers, redirects, tintR, tintG, tintB, alpha);

        float oldYRot = caster.getYRot();
        float oldYRotO = caster.yRotO;
        float oldBodyRot = caster.yBodyRot;
        float oldBodyRotO = caster.yBodyRotO;
        float oldHeadRot = caster.yHeadRot;
        float oldHeadRotO = caster.yHeadRotO;
        int oldHurtTime = caster.hurtTime;

        renderingAfterimage = true;
        poseStack.pushPose();
        try {
            poseStack.translate(relativePos.x, relativePos.y, relativePos.z);
            caster.setYRot(facingYaw);
            caster.yRotO = facingYaw;
            caster.yBodyRot = facingYaw;
            caster.yBodyRotO = facingYaw;
            caster.yHeadRot = facingYaw;
            caster.yHeadRotO = facingYaw;
            caster.hurtTime = 0;

            renderer.render(caster, facingYaw, partialTicks, poseStack, cloneBuffers, LightTexture.FULL_BRIGHT);
        } catch (Throwable ignored) {
        } finally {
            poseStack.popPose();
            caster.setYRot(oldYRot);
            caster.yRotO = oldYRotO;
            caster.yBodyRot = oldBodyRot;
            caster.yBodyRotO = oldBodyRotO;
            caster.yHeadRot = oldHeadRot;
            caster.yHeadRotO = oldHeadRotO;
            caster.hurtTime = oldHurtTime;
            renderingAfterimage = false;
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Map<RenderType, RenderType> buildTranslucentRedirects(LivingEntity caster, EntityRenderer renderer) {
        Map<RenderType, RenderType> map = new HashMap<>(8);
        try {
            ResourceLocation baseTex = renderer.getTextureLocation(caster);
            addTextureRedirects(map, baseTex);
        } catch (Throwable ignored) {
        }
        if (caster instanceof AbstractClientPlayer player) {
            addTextureRedirects(map, player.getSkinTextureLocation());
        }
        caster.getCapability(GeckoMaidEntityCapabilityProvider.CAP).ifPresent(gecko -> {
            try {
                addTextureRedirects(map, gecko.getTextureLocation());
            } catch (Throwable ignored) {
            }
        });
        return map;
    }

    private static void addTextureRedirects(Map<RenderType, RenderType> map, ResourceLocation texture) {
        if (texture == null) {
            return;
        }
        RenderType glowing = RenderType.entityTranslucent(texture);
        map.put(RenderType.entityCutoutNoCull(texture), glowing);
        map.put(RenderType.entityCutout(texture), glowing);
        map.put(RenderType.entitySolid(texture), glowing);
        map.put(RenderType.entityTranslucentCull(texture), glowing);
    }

    private static void drawDashRibbonAndCrescent(PoseStack poseStack, MultiBufferSource buffers, Matrix4f worldMatrix,
                                                  Quaternionf cameraRot, Vec3 fromOffset, Vec3 centerTarget,
                                                  float age, float fade, float tiltDegrees, float maxScale,
                                                  float r, float g, float b) {
        Vec3 from = fromOffset.add(0.0D, 1.05D, 0.0D);
        Vec3 dir = centerTarget.subtract(from);
        Vec3 forward = dir.lengthSqr() > 1.0E-4D ? dir.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 end = centerTarget.add(forward.scale(2.0D));

        drawRibbon(buffers, worldMatrix, from, end, 0.20F * fade, age * 1.8F, r, g, b, fade * 0.72F);

        float progress = 1.0F - fade;
        float smooth = 1.0F - (1.0F - progress) * (1.0F - progress);
        float yawRad = (float) Math.atan2(forward.z, forward.x);
        float sweepYaw = -yawRad * Mth.RAD_TO_DEG + Mth.lerp(smooth, -28.0F, 34.0F);
        float halfSize = maxScale * (0.58F + 0.42F * smooth);
        Vec3 arcPos = centerTarget.add(forward.scale(-0.35D + 1.45D * smooth));

        poseStack.pushPose();
        poseStack.translate(arcPos.x, arcPos.y, arcPos.z);
        poseStack.mulPose(Axis.YP.rotationDegrees(sweepYaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(tiltDegrees));
        Matrix4f local = poseStack.last().pose();
        drawHorizontalQuad(buffers, AstralSpellRenderTypes.additiveGlow(MIRAGE_SLASH), local,
                Vec3.ZERO, halfSize, 0.0F, r, g, b, fade * 0.88F);
        poseStack.popPose();

        drawBillboard(buffers, worldMatrix, cameraRot, STAR_FLARE, centerTarget,
                0.86F * fade, age * 0.08F, r, g, b, fade * 0.72F);
    }

    private static void drawShatterBurst(MultiBufferSource buffers, Matrix4f matrix, Quaternionf cameraRot,
                                         Vec3 base, float age, float alpha) {
        float expand = 1.0F - alpha;
        drawHorizontalQuad(buffers, AstralSpellRenderTypes.translucentEmissiveNoCull(MIRAGE_CIRCLE), matrix,
                base.add(0.0D, 0.10D, 0.0D), 1.20F + 1.35F * expand, age * 0.14F,
                0.72F, 0.52F, 0.96F, alpha * 0.65F);
        for (int i = 0; i < 6; i++) {
            double ang = i * (Math.PI * 2.0D / 6.0D) + age * 0.05D;
            Vec3 shard = base.add(Math.cos(ang) * (0.4D + 1.6D * expand),
                    1.0D + 0.5D * Math.sin(i + expand * 2.0D),
                    Math.sin(ang) * (0.4D + 1.6D * expand));
            drawBillboard(buffers, matrix, cameraRot, STAR_FLARE, shard,
                    0.34F * alpha, (float) ang, 0.68F, 0.82F, 0.98F, alpha * 0.62F);
        }
    }

    private static void drawRibbon(MultiBufferSource buffers, Matrix4f matrix, Vec3 start, Vec3 end,
                                   float halfWidth, float age, float r, float g, float b, float alpha) {
        Vec3 diff = end.subtract(start);
        if (diff.lengthSqr() < 1.0E-4D || alpha <= 0.005F) {
            return;
        }
        Vec3 horiz = new Vec3(diff.x, 0.0D, diff.z);
        Vec3 side = horiz.lengthSqr() > 1.0E-4D
                ? new Vec3(-horiz.z, 0.0D, horiz.x).normalize().scale(halfWidth)
                : new Vec3(halfWidth, 0.0D, 0.0D);
        Vec3 up = new Vec3(0.0D, halfWidth, 0.0D);
        VertexConsumer consumer = buffers.getBuffer(AstralSpellRenderTypes.additiveGlow(FATE_RIBBON));
        float v0 = -(age * 0.10F % 1.0F);
        float v1 = v0 + Math.max(1.0F, (float) (diff.length() / 2.2D));

        vertex(consumer, matrix, start.subtract(side), 0.0F, v0, Vec3.ZERO, r, g, b, alpha);
        vertex(consumer, matrix, start.add(side), 1.0F, v0, Vec3.ZERO, r, g, b, alpha);
        vertex(consumer, matrix, end.add(side), 1.0F, v1, Vec3.ZERO, r, g, b, alpha * 0.22F);
        vertex(consumer, matrix, end.subtract(side), 0.0F, v1, Vec3.ZERO, r, g, b, alpha * 0.22F);

        vertex(consumer, matrix, start.subtract(up), 0.0F, v0, Vec3.ZERO, r, g, b, alpha * 0.70F);
        vertex(consumer, matrix, start.add(up), 1.0F, v0, Vec3.ZERO, r, g, b, alpha * 0.70F);
        vertex(consumer, matrix, end.add(up), 1.0F, v1, Vec3.ZERO, r, g, b, alpha * 0.18F);
        vertex(consumer, matrix, end.subtract(up), 0.0F, v1, Vec3.ZERO, r, g, b, alpha * 0.18F);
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

    private static ResourceLocation mirageTexture(String name) {
        return new ResourceLocation(MaidSpellMod.MOD_ID, "textures/entity/stellar_mirage/" + name + ".png");
    }

    private static ResourceLocation astralTexture(String name) {
        return new ResourceLocation(MaidSpellMod.MOD_ID, "textures/entity/astral_foresight/" + name + ".png");
    }

    @Override
    public ResourceLocation getTextureLocation(StellarMirageEntity entity) {
        return MIRAGE_CIRCLE;
    }

    private static final class AstralCloneBufferSource implements MultiBufferSource {
        private final MultiBufferSource delegate;
        private final Map<RenderType, RenderType> redirects;
        private final float tintR;
        private final float tintG;
        private final float tintB;
        private final float alpha;

        private AstralCloneBufferSource(MultiBufferSource delegate, Map<RenderType, RenderType> redirects,
                                        float tintR, float tintG, float tintB, float alpha) {
            this.delegate = delegate;
            this.redirects = redirects;
            this.tintR = tintR;
            this.tintG = tintG;
            this.tintB = tintB;
            this.alpha = alpha;
        }

        @Override
        public VertexConsumer getBuffer(RenderType renderType) {
            RenderType target = this.redirects.getOrDefault(renderType, renderType);
            return new AstralTintVertexConsumer(this.delegate.getBuffer(target),
                    this.tintR, this.tintG, this.tintB, this.alpha);
        }
    }

    private static final class AstralTintVertexConsumer implements VertexConsumer {
        private final VertexConsumer delegate;
        private final float tintR;
        private final float tintG;
        private final float tintB;
        private final float alpha;

        private AstralTintVertexConsumer(VertexConsumer delegate,
                                         float tintR, float tintG, float tintB, float alpha) {
            this.delegate = delegate;
            this.tintR = tintR;
            this.tintG = tintG;
            this.tintB = tintB;
            this.alpha = alpha;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            this.delegate.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            int nr = Mth.clamp((int) (red * this.tintR * 0.72F + 44.0F * this.tintR), 0, 255);
            int ng = Mth.clamp((int) (green * this.tintG * 0.78F + 48.0F * this.tintG), 0, 255);
            int nb = Mth.clamp((int) (blue * this.tintB * 0.85F + 64.0F * this.tintB), 0, 255);
            int na = Mth.clamp((int) (alpha * this.alpha), 0, 255);
            this.delegate.color(nr, ng, nb, na);
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            this.delegate.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            this.delegate.overlayCoords(OverlayTexture.NO_OVERLAY);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            this.delegate.uv2(LightTexture.FULL_BRIGHT);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            this.delegate.normal(x, y, z);
            return this;
        }

        @Override
        public void endVertex() {
            this.delegate.endVertex();
        }

        @Override
        public void defaultColor(int red, int green, int blue, int alpha) {
            this.delegate.defaultColor(red, green, blue, alpha);
        }

        @Override
        public void unsetDefaultColor() {
            this.delegate.unsetDefaultColor();
        }
    }
}
