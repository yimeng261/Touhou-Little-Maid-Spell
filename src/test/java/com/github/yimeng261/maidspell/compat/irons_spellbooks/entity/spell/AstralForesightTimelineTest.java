package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AstralForesightTimelineTest {
    @Test
    void stationaryTargetsCollapsePredictedSealOntoOrigin() {
        Vec3 origin = new Vec3(10.0D, 64.0D, -4.0D);
        Vec3 predicted = AstralForesightTimeline.predictPosition(origin, new Vec3(0.01D, 0.5D, -0.02D));
        assertEquals(origin, predicted);
        assertFalse(AstralForesightTimeline.hasSplitSeal(origin, predicted));
    }

    @Test
    void movingTargetsExtrapolateHorizontallyAndClampMaxLead() {
        Vec3 origin = new Vec3(0.0D, 70.0D, 0.0D);
        Vec3 moderate = AstralForesightTimeline.predictPosition(origin, new Vec3(0.2D, -0.4D, 0.0D));
        assertEquals(3.0D, moderate.x, 1.0E-5D);
        assertEquals(70.0D, moderate.y, 1.0E-5D);
        assertEquals(0.0D, moderate.z, 1.0E-5D);
        assertTrue(AstralForesightTimeline.hasSplitSeal(origin, moderate));

        Vec3 fast = AstralForesightTimeline.predictPosition(origin, new Vec3(0.0D, 0.0D, 1.5D));
        assertEquals(AstralForesightTimeline.MAX_LEAD_DISTANCE, fast.z, 1.0E-5D);
        assertEquals(70.0D, fast.y, 1.0E-5D);
    }

    @Test
    void sealRadiusAndFateBonusScaleCleanly() {
        assertEquals(3.2F, AstralForesightTimeline.sealRadius(1), 1.0E-5F);
        assertEquals(4.2F, AstralForesightTimeline.sealRadius(6), 1.0E-5F);
        assertEquals(4.2F, AstralForesightTimeline.sealRadius(10), 1.0E-5F);
        assertEquals(9.0F, AstralForesightTimeline.fateVoidBonusDamage(20.0F), 1.0E-5F);
    }

    @Test
    void convergingRingShrinksToZeroAtDetonationAndFadesAfterward() {
        float radius = AstralForesightTimeline.sealRadius(1);
        assertEquals(radius, AstralForesightTimeline.convergingRadius(0, radius), 1.0E-5F);
        assertTrue(AstralForesightTimeline.convergingRadius(25, radius) < radius);
        assertEquals(0.0F, AstralForesightTimeline.convergingRadius(AstralForesightTimeline.DETONATE_TICK, radius), 1.0E-5F);

        assertEquals(0.0F, AstralForesightTimeline.collapseFade(AstralForesightTimeline.DETONATE_TICK - 1), 1.0E-5F);
        assertEquals(1.0F, AstralForesightTimeline.collapseFade(AstralForesightTimeline.DETONATE_TICK), 1.0E-5F);
        assertEquals(0.0F, AstralForesightTimeline.collapseFade(AstralForesightTimeline.TOTAL_TICKS), 1.0E-5F);
    }
}
