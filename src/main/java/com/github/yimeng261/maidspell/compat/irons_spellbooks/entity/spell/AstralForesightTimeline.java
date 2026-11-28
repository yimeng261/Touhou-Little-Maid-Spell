package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 命轨预兆的服务端与客户端共用时间线及轨迹预测计算。
 */
public final class AstralForesightTimeline {
    public static final int DETONATE_TICK = 50;
    public static final int FADE_TICKS = 14;
    public static final int TOTAL_TICKS = DETONATE_TICK + FADE_TICKS;

    public static final int FIRST_CHIME_TICK = 20;
    public static final int SECOND_CHIME_TICK = 38;

    /** 预测移动目标时外推的刻数（0.75 秒）。 */
    public static final double LEAD_TICKS = 15.0D;
    /** 预测星盘中心距原位的最大水平偏移。 */
    public static final double MAX_LEAD_DISTANCE = 4.5D;
    /** 水平速度（格/刻）低于此值时，原位星印与预测星盘合二为一。 */
    public static final double MIN_PREDICT_SPEED = 0.05D;

    public static final float BASE_SEAL_RADIUS = 3.2F;
    public static final float RADIUS_PER_LEVEL = 0.2F;
    public static final float MAX_SEAL_RADIUS = 4.2F;

    /** 坍缩时仍在原位星印此半径内的目标会受到命轨惩罚。 */
    public static final double STILL_PENALTY_RADIUS = 2.8D;
    /** 未能离开原位星印的目标额外承受的虚空伤害比例。 */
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
     * 根据当前位置与速度外推水平方向的未来落点；
     * 外推距离有上限，避免被大幅击退时星盘落到场地外。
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

    /** 坍缩前蓄力进度，归一化到 [0, 1]。 */
    public static float chargeProgress(double age) {
        return (float) Mth.clamp(age / DETONATE_TICK, 0.0D, 1.0D);
    }

    /** 坍缩后淡出强度，归一化到 [0, 1]。 */
    public static float collapseFade(double age) {
        if (age < DETONATE_TICK) {
            return 0.0F;
        }
        return (float) Mth.clamp(1.0D - (age - DETONATE_TICK) / FADE_TICKS, 0.0D, 1.0D);
    }

    /** 蓄力阶段向内收拢的预警环半径。 */
    public static float convergingRadius(double age, float sealRadius) {
        float progress = chargeProgress(age);
        return sealRadius * (1.0F - progress * progress);
    }

    public static boolean withinHorizontalRadius(double dx, double dz, double radius) {
        return dx * dx + dz * dz <= radius * radius;
    }
}
