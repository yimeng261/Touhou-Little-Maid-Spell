package com.github.yimeng261.maidspell.utils;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.HashMap;
import java.util.Map;

public final class MaidReviveEffectCleanup {
    private static final double MIN_VALID_MOVEMENT_SPEED_BASE = 1.0E-4D;
    private static final double DEFAULT_MOVEMENT_SPEED_BASE = Attributes.MOVEMENT_SPEED.value().getDefaultValue();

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
            boolean showIcon) {
        static EffectSnapshot capture(MobEffectInstance effect) {
            return new EffectSnapshot(
                    effect,
                    effect.getDuration(),
                    effect.getAmplifier(),
                    effect.isAmbient(),
                    effect.isVisible(),
                    effect.showIcon());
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

    public static Map<Holder<MobEffect>, EffectSnapshot> rememberEffectsBeforeBaubleRevive(EntityMaid maid) {
        Map<Holder<MobEffect>, EffectSnapshot> effects = new HashMap<>();
        for (MobEffectInstance effect : maid.getActiveEffects()) {
            effects.put(effect.getEffect(), EffectSnapshot.capture(effect));
        }
        return effects;
    }

    public static void cleanupAfterBaubleRevive(
            EntityMaid maid,
            Map<Holder<MobEffect>, EffectSnapshot> effectsBeforeRevive) {
        if (maid.level().isClientSide()) {
            return;
        }

        clearDeathState(maid);
        // 保留复活饰品新增或原地刷新的效果，只清除死亡前就有且未被改动的效果。
        for (Map.Entry<Holder<MobEffect>, EffectSnapshot> entry : effectsBeforeRevive.entrySet()) {
            MobEffectInstance current = maid.getEffect(entry.getKey());
            if (current != null && entry.getValue().isUnchanged(current)) {
                maid.removeEffect(entry.getKey());
            }
        }
        cleanupResidualMovementState(maid);
    }

    public static void cleanupBeforeNormalDeath(EntityMaid maid) {
        if (maid.level().isClientSide()) {
            return;
        }

        clearDeathState(maid);
        maid.removeAllEffects();
        cleanupResidualMovementState(maid);
    }

    public static void cleanupAfterCanceledDeath(EntityMaid maid) {
        if (maid.level().isClientSide()) {
            return;
        }

        clearDeathState(maid);
        cleanupResidualMovementState(maid);
    }

    private static void clearDeathState(EntityMaid maid) {
        maid.clearFire();
        maid.setTicksFrozen(0);
        maid.setSharedFlagOnFire(false);
    }

    private static void cleanupResidualMovementState(EntityMaid maid) {
        if (maid.isNoAi()) {
            maid.setNoAi(false);
        }

        AttributeInstance movementSpeed = maid.getAttribute(Attributes.MOVEMENT_SPEED);
        if (movementSpeed != null && movementSpeed.getBaseValue() < MIN_VALID_MOVEMENT_SPEED_BASE) {
            movementSpeed.setBaseValue(DEFAULT_MOVEMENT_SPEED_BASE);
        }

        maid.getNavigation().stop();
        maid.setSpeed((float) maid.getAttributeValue(Attributes.MOVEMENT_SPEED));
    }
}
