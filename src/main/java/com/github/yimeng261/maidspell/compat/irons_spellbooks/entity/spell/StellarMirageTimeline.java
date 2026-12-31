package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 镜花星舞的服务端与客户端共用出招时间线及合围几何。
 */
public final class StellarMirageTimeline {
    public static final double ENCIRCLE_RADIUS = 4.6D;
    public static final double STRIKE_RANGE = 7.0D;

    public static final int READY_CUE_TICK = 4;
    public static final int DASH_LEAD_TICKS = 5;
    public static final int MIRAGE_ONE_SLASH_TICK = 18;
    public static final int MIRAGE_TWO_SLASH_TICK = 24;
    public static final int TRUE_SLASH_TICK = 30;
    public static final int SLASH_TRAIL_TICKS = 10;
    public static final int END_TICK = 44;
    public static final int SHATTER_FADE_TICKS = 8;

    public static final float MIRAGE_DAMAGE_RATIO = 0.45F;
    public static final float TRUE_SLASH_SPELL_RATIO = 0.85F;
    public static final float TRUE_SLASH_WEAPON_RATIO = 0.60F;

    private StellarMirageTimeline() {
    }

    /** 在水平面上计算以 {@code center} 为中心的正三角形三个顶点。 */
    public static Vec3[] triangleVertices(Vec3 center, double baseAngleRadians, double radius) {
        Vec3[] vertices = new Vec3[3];
        for (int i = 0; i < 3; i++) {
            double angle = baseAngleRadians + i * (Math.PI * 2.0D / 3.0D);
            vertices[i] = new Vec3(
                    center.x + Math.cos(angle) * radius,
                    center.y,
                    center.z + Math.sin(angle) * radius);
        }
        return vertices;
    }

    public static float mirageDamage(float spellPower) {
        return Math.max(0.0F, spellPower * MIRAGE_DAMAGE_RATIO);
    }

    public static float trueSlashDamage(float spellPower, float weaponDamage) {
        return Math.max(0.0F, spellPower * TRUE_SLASH_SPELL_RATIO
                + Math.max(0.0F, weaponDamage) * TRUE_SLASH_WEAPON_RATIO);
    }

    /** 指定出招刻的预警进度，归一化到 [0, 1]。 */
    public static float windupProgress(double age, int strikeTick) {
        if (strikeTick <= 0) {
            return 1.0F;
        }
        return (float) Mth.clamp(age / strikeTick, 0.0D, 1.0D);
    }

    /** 在 {@code slashTick} 触发的斩击拖尾剩余闪光强度，归一化到 [0, 1]。 */
    public static float slashTrailFade(double age, int slashTick) {
        if (age < slashTick || age >= slashTick + SLASH_TRAIL_TICKS) {
            return 0.0F;
        }
        return (float) Mth.clamp(1.0D - (age - slashTick) / SLASH_TRAIL_TICKS, 0.0D, 1.0D);
    }

    /**
     * 残影出招前 {@link #DASH_LEAD_TICKS} 刻内的缓入冲刺进度，归一化到 [0, 1]。
     */
    public static float dashProgress(double age, int slashTick) {
        double start = slashTick - DASH_LEAD_TICKS;
        if (age <= start) {
            return 0.0F;
        }
        double t = Mth.clamp((age - start) / DASH_LEAD_TICKS, 0.0D, 1.0D);
        return (float) (t * t);
    }
}
