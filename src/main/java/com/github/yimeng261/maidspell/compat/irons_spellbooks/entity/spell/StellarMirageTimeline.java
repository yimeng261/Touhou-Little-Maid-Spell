package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Shared server/client choreography timeline and encirclement geometry for 镜花星舞 (Stellar Mirage).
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

    /** Computes three equilateral triangle vertices on the horizontal plane around {@code center}. */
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

    /** Normalized telegraph progress in [0, 1] for a given strike tick. */
    public static float windupProgress(double age, int strikeTick) {
        if (strikeTick <= 0) {
            return 1.0F;
        }
        return (float) Mth.clamp(age / strikeTick, 0.0D, 1.0D);
    }

    /** Remaining flash intensity in [0, 1] for a slash trail triggered at {@code slashTick}. */
    public static float slashTrailFade(double age, int slashTick) {
        if (age < slashTick || age >= slashTick + SLASH_TRAIL_TICKS) {
            return 0.0F;
        }
        return (float) Mth.clamp(1.0D - (age - slashTick) / SLASH_TRAIL_TICKS, 0.0D, 1.0D);
    }

    /**
     * Smooth ease-in dash progress in [0, 1] over the {@link #DASH_LEAD_TICKS} ticks
     * immediately preceding a mirage's strike tick.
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
