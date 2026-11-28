package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StellarMirageTimelineTest {
    @Test
    void triangleVerticesFormAnEquilateralEncirclementAroundCenter() {
        Vec3 center = new Vec3(5.0D, 64.0D, -3.0D);
        double radius = StellarMirageTimeline.ENCIRCLE_RADIUS;
        Vec3[] vertices = StellarMirageTimeline.triangleVertices(center, 0.35D, radius);

        assertEquals(3, vertices.length);
        for (Vec3 vertex : vertices) {
            assertEquals(center.y, vertex.y, 1.0E-6D);
            assertEquals(radius, vertex.distanceTo(center), 1.0E-5D);
        }

        double expectedSide = radius * Math.sqrt(3.0D);
        assertEquals(expectedSide, vertices[0].distanceTo(vertices[1]), 1.0E-5D);
        assertEquals(expectedSide, vertices[1].distanceTo(vertices[2]), 1.0E-5D);
        assertEquals(expectedSide, vertices[2].distanceTo(vertices[0]), 1.0E-5D);
    }

    @Test
    void choreographyOrdersMirageSlashesBeforeTrueFinisher() {
        assertTrue(StellarMirageTimeline.READY_CUE_TICK < StellarMirageTimeline.MIRAGE_ONE_SLASH_TICK);
        assertTrue(StellarMirageTimeline.MIRAGE_ONE_SLASH_TICK < StellarMirageTimeline.MIRAGE_TWO_SLASH_TICK);
        assertTrue(StellarMirageTimeline.MIRAGE_TWO_SLASH_TICK < StellarMirageTimeline.TRUE_SLASH_TICK);
        assertTrue(StellarMirageTimeline.TRUE_SLASH_TICK < StellarMirageTimeline.END_TICK);
    }

    @Test
    void trueSlashOutscalesMirageChipDamageAndIncludesWeaponBonus() {
        float mirage = StellarMirageTimeline.mirageDamage(20.0F);
        float trueSlash = StellarMirageTimeline.trueSlashDamage(20.0F, 10.0F);
        assertEquals(9.0F, mirage, 1.0E-5F);
        assertEquals(23.0F, trueSlash, 1.0E-5F);
        assertTrue(trueSlash > mirage);
    }

    @Test
    void slashTrailFadesOnlyDuringItsActiveWindow() {
        int slashTick = StellarMirageTimeline.MIRAGE_ONE_SLASH_TICK;
        assertEquals(0.0F, StellarMirageTimeline.slashTrailFade(slashTick - 1, slashTick), 1.0E-5F);
        assertEquals(1.0F, StellarMirageTimeline.slashTrailFade(slashTick, slashTick), 1.0E-5F);
        assertTrue(StellarMirageTimeline.slashTrailFade(slashTick + 3, slashTick) > 0.0F);
        assertEquals(0.0F, StellarMirageTimeline.slashTrailFade(
                slashTick + StellarMirageTimeline.SLASH_TRAIL_TICKS, slashTick), 1.0E-5F);
    }

    @Test
    void dashProgressAcceleratesDuringLeadWindow() {
        int slashTick = StellarMirageTimeline.MIRAGE_ONE_SLASH_TICK;
        assertEquals(0.0F, StellarMirageTimeline.dashProgress(
                slashTick - StellarMirageTimeline.DASH_LEAD_TICKS, slashTick), 1.0E-5F);
        float mid = StellarMirageTimeline.dashProgress(slashTick - 2.5D, slashTick);
        assertEquals(0.25F, mid, 1.0E-5F);
        assertEquals(1.0F, StellarMirageTimeline.dashProgress(slashTick, slashTick), 1.0E-5F);
    }
}
