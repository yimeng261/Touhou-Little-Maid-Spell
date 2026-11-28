package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Shared server/client timeline and trajectory-prediction math for 命轨预兆 (Astral Foresight).
 */
public final class AstralForesightTimeline {
    public static final int DETONATE_TICK = 50;
    public static final int FADE_TICKS = 14;
    public static final int TOTAL_TICKS = DETONATE_TICK + FADE_TICKS;

    public static final int FIRST_CHIME_TICK = 20;
    public static final int SECOND_CHIME_TICK = 38;

    /** Extrapolation horizon in ticks (0.75 s) for predicting moving targets. */
    public static final double LEAD_TICKS = 15.0D;
    /** Maximum horizontal displacement from origin to predicted astrolabe center. */
    public static final double MAX_LEAD_DISTANCE = 4.5D;
    /** Horizontal speed below this (blocks/tick) collapses origin and predicted seals into one. */
    public static final double MIN_PREDICT_SPEED = 0.05D;

    public static final float BASE_SEAL_RADIUS = 3.2F;
    public static final float RADIUS_PER_LEVEL = 0.2F;
    public static final float MAX_SEAL_RADIUS = 4.2F;

    /** Targets still inside this radius of the origin seal on detonation trigger the fate penalty. */
    public static final double STILL_PENALTY_RADIUS = 2.8D;
    /** Extra void damage ratio applied to targets that failed to relocate away from the origin seal. */
    public static final float FATE_VOID_BONUS_RATIO = 0.45F;

    private AstralForesightTimeline() {
    }

    public static float sealRadius(int spellLevel) {
        return Mth.clamp(BASE_SEAL_RADIUS + RADIUS_PER_LEVEL * Math.max(0, spellLevel - 1),
                BASE_SEAL_RADIUS, MAX_SEAL_RADIUS);
    }

    public static float fateVoidBonusDamage(float baseDamage) {
        return Math.max(0.0F, baseDamage * FATE_VOID_BONUS_RATIO);
    }

    /**
     * Extrapolates a horizontal future position from current position and velocity,
     * clamping the lead distance so extreme knockback cannot place the seal off-arena.
     */
    public static Vec3 predictPosition(Vec3 origin, Vec3 velocity) {
        Vec3 horizontalVelocity = new Vec3(velocity.x, 0.0D, velocity.z);
        double speed = horizontalVelocity.length();
        if (speed < MIN_PREDICT_SPEED) {
            return origin;
        }
        double leadDistance = Math.min(MAX_LEAD_DISTANCE, speed * LEAD_TICKS);
        return origin.add(horizontalVelocity.scale(leadDistance / speed));
    }

    public static boolean hasSplitSeal(Vec3 origin, Vec3 predicted) {
        double dx = predicted.x - origin.x;
        double dz = predicted.z - origin.z;
        return dx * dx + dz * dz >= 0.36D;
    }

    /** Normalized charge progress in [0, 1] leading up to detonation. */
    public static float chargeProgress(double age) {
        return (float) Mth.clamp(age / DETONATE_TICK, 0.0D, 1.0D);
    }

    /** Normalized fade-out intensity in [0, 1] after detonation. */
    public static float collapseFade(double age) {
        if (age < DETONATE_TICK) {
            return 0.0F;
        }
        return (float) Mth.clamp(1.0D - (age - DETONATE_TICK) / FADE_TICKS, 0.0D, 1.0D);
    }

    /** Radius of the inward-converging warning ring during the charge phase. */
    public static float convergingRadius(double age, float sealRadius) {
        float progress = chargeProgress(age);
        return sealRadius * (1.0F - progress * progress);
    }

    public static boolean withinHorizontalRadius(double dx, double dz, double radius) {
        return dx * dx + dz * dz <= radius * radius;
    }
}
