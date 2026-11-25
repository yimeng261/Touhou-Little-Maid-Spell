package com.github.yimeng261.maidspell.utils;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.common.ForgeMod;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class MaidReviveEffectCleanup {
    private static final double MIN_VALID_MOVEMENT_SPEED_BASE = 1.0E-4D;
    private static final double DEFAULT_MOVEMENT_SPEED_BASE = Attributes.MOVEMENT_SPEED.getDefaultValue();

    private static final UUID GOETY_CRIPPLED_MOVEMENT_SPEED_UUID = goetyEffectUuid("crippled.movement_speed");
    private static final UUID GOETY_CRIPPLED_ATTACK_SPEED_UUID = goetyEffectUuid("crippled.attack_speed");
    private static final UUID GOETY_CRIPPLED_ATTACK_DAMAGE_UUID = goetyEffectUuid("crippled.attack_damage");
    private static final UUID GOETY_STUNNED_SWIM_SPEED_UUID = UUID.fromString("e4669259-9b6f-40d2-b253-46e65b1f3363");
    private static final UUID GOETY_STUNNED_MOVEMENT_SPEED_UUID = UUID.fromString("963d8748-941f-4f75-b4a6-a9c85013f27f");
    private static final UUID GOETY_TANGLED_SWIM_SPEED_UUID = UUID.fromString("862219f1-18f4-483a-94db-0d4c6c4fdef2");
    private static final UUID GOETY_TANGLED_MOVEMENT_SPEED_UUID = UUID.fromString("8246d3de-e765-487d-adda-18a1deb3e4a9");

    private MaidReviveEffectCleanup() {
    }

    /**
     * 复活前状态快照。原版 {@code LivingEntity#addEffect} 对已有同类效果会原地修改旧
     * {@code MobEffectInstance} 而不替换对象引用，因此不能仅凭引用相等判断是否由复活饰品新增/刷新。
     */
    public record EffectSnapshot(
        MobEffectInstance instance,
        int duration,
        int amplifier,
        boolean ambient,
        boolean visible,
        boolean showIcon
    ) {
        static EffectSnapshot capture(MobEffectInstance effect) {
            return new EffectSnapshot(
                effect,
                effect.getDuration(),
                effect.getAmplifier(),
                effect.isAmbient(),
                effect.isVisible(),
                effect.showIcon()
            );
        }

        boolean isUnchanged(MobEffectInstance current) {
            return current == instance
                && current.getDuration() == duration
                && current.getAmplifier() == amplifier
                && current.isAmbient() == ambient
                && current.isVisible() == visible
                && current.showIcon() == showIcon;
        }
    }

    public static Map<MobEffect, EffectSnapshot> rememberEffectsBeforeBaubleRevive(EntityMaid maid) {
        Map<MobEffect, EffectSnapshot> effects = new HashMap<>();
        for (MobEffectInstance effect : maid.getActiveEffects()) {
            effects.put(effect.getEffect(), EffectSnapshot.capture(effect));
        }
        return effects;
    }

    public static void cleanupAfterBaubleRevive(
        EntityMaid maid,
        Map<MobEffect, EffectSnapshot> effectsBeforeRevive
    ) {
        if (maid.level().isClientSide()) {
            return;
        }

        maid.clearFire();
        maid.setTicksFrozen(0);
        maid.setSharedFlagOnFire(false);

        // Keep the bauble's newly added or in-place refreshed effects; clear unchanged pre-death effects.
        removeEffectsPresentBeforeRevive(maid, effectsBeforeRevive);
        cleanupResidualMovementState(maid);
    }

    public static void cleanupBeforeNormalDeath(EntityMaid maid) {
        if (maid.level().isClientSide()) {
            return;
        }

        maid.clearFire();
        maid.setTicksFrozen(0);
        maid.setSharedFlagOnFire(false);
        maid.removeAllEffects();
        cleanupResidualMovementState(maid);
    }

    private static void cleanupResidualMovementState(EntityMaid maid) {
        removeAttributeModifier(maid, Attributes.MOVEMENT_SPEED, GOETY_CRIPPLED_MOVEMENT_SPEED_UUID);
        removeAttributeModifier(maid, Attributes.ATTACK_SPEED, GOETY_CRIPPLED_ATTACK_SPEED_UUID);
        removeAttributeModifier(maid, Attributes.ATTACK_DAMAGE, GOETY_CRIPPLED_ATTACK_DAMAGE_UUID);
        removeAttributeModifier(maid, Attributes.MOVEMENT_SPEED, GOETY_STUNNED_MOVEMENT_SPEED_UUID);
        removeAttributeModifier(maid, ForgeMod.SWIM_SPEED.get(), GOETY_STUNNED_SWIM_SPEED_UUID);
        removeAttributeModifier(maid, Attributes.MOVEMENT_SPEED, GOETY_TANGLED_MOVEMENT_SPEED_UUID);
        removeAttributeModifier(maid, ForgeMod.SWIM_SPEED.get(), GOETY_TANGLED_SWIM_SPEED_UUID);

        if (maid.isNoAi()) {
            maid.setNoAi(false);
        }

        restoreMovementSpeedBaseIfCorrupted(maid);

        maid.getNavigation().stop();
        maid.setSpeed((float) maid.getAttributeValue(Attributes.MOVEMENT_SPEED));
    }

    private static void restoreMovementSpeedBaseIfCorrupted(EntityMaid maid) {
        AttributeInstance instance = maid.getAttribute(Attributes.MOVEMENT_SPEED);
        if (instance == null || instance.getBaseValue() >= MIN_VALID_MOVEMENT_SPEED_BASE) {
            return;
        }

        instance.setBaseValue(DEFAULT_MOVEMENT_SPEED_BASE);
    }

    private static void removeEffectsPresentBeforeRevive(
        EntityMaid maid,
        Map<MobEffect, EffectSnapshot> effectsBeforeRevive
    ) {
        for (Map.Entry<MobEffect, EffectSnapshot> entry : effectsBeforeRevive.entrySet()) {
            MobEffect effect = entry.getKey();
            MobEffectInstance current = maid.getEffect(effect);
            if (current != null && entry.getValue().isUnchanged(current)) {
                maid.removeEffect(effect);
            }
        }
    }

    private static boolean removeAttributeModifier(EntityMaid maid, Attribute attribute, UUID uuid) {
        AttributeInstance instance = maid.getAttribute(attribute);
        if (instance == null || instance.getModifier(uuid) == null) {
            return false;
        }
        instance.removeModifier(uuid);
        return true;
    }

    private static UUID goetyEffectUuid(String suffix) {
        return UUID.nameUUIDFromBytes(("effect.goety." + suffix).getBytes(StandardCharsets.UTF_8));
    }
}
