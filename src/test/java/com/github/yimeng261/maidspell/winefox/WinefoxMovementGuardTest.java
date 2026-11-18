package com.github.yimeng261.maidspell.winefox;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WinefoxMovementGuardTest {
    @Test
    void loadingWindowAllowsInitialPlacement() {
        WinefoxMovementGuard guard = new WinefoxMovementGuard();
        assertTrue(guard.canChange(false, true), "unarmed guard must allow spawn/load placement");
        assertFalse(guard.blocksExternalWrites(false, true));
    }

    @Test
    void armedGuardRejectsExternalWrites() {
        WinefoxMovementGuard guard = new WinefoxMovementGuard();
        guard.arm();
        assertFalse(guard.canChange(false, true));
        assertTrue(guard.blocksExternalWrites(false, true));
    }

    @Test
    void ownAiStepIsTheTrustedWindow() {
        WinefoxMovementGuard guard = new WinefoxMovementGuard();
        guard.arm();
        guard.enterTrusted();
        assertTrue(guard.canChange(false, true));
        assertTrue(guard.isTrusted());
        guard.exitTrusted();
        assertFalse(guard.canChange(false, true), "window must close as soon as aiStep returns");
    }

    @Test
    void nestedTrustedScopesUnwindInOrder() {
        WinefoxMovementGuard guard = new WinefoxMovementGuard();
        guard.arm();
        guard.enterTrusted();
        guard.enterTrusted();
        guard.exitTrusted();
        assertTrue(guard.canChange(false, true), "outer scope must still be open");
        guard.exitTrusted();
        assertFalse(guard.canChange(false, true));
    }

    @Test
    void bypassIsIndependentFromTrustedAndAlsoNests() {
        WinefoxMovementGuard guard = new WinefoxMovementGuard();
        guard.arm();
        guard.enterBypass();
        guard.enterBypass();
        assertTrue(guard.canChange(false, true));
        guard.exitBypass();
        assertTrue(guard.canChange(false, true));
        guard.exitBypass();
        assertFalse(guard.canChange(false, true));
        assertFalse(guard.isTrusted(), "bypass must not leak into the trusted depth");
    }

    @Test
    void clientIsAlwaysPermissive() {
        WinefoxMovementGuard guard = new WinefoxMovementGuard();
        guard.arm();
        assertTrue(guard.canChange(true, true), "client must follow packets");
        assertFalse(guard.blocksExternalWrites(true, true));
    }

    @Test
    void disabledGuardIsAPureDebugEscapeHatch() {
        WinefoxMovementGuard guard = new WinefoxMovementGuard();
        guard.arm();
        assertTrue(guard.canChange(false, false));
        assertFalse(guard.blocksExternalWrites(false, false));
    }

    @Test
    void disarmRestoresTheLoadingWindow() {
        WinefoxMovementGuard guard = new WinefoxMovementGuard();
        guard.arm();
        guard.disarm();
        assertTrue(guard.canChange(false, true));
        assertFalse(guard.isArmed());
    }

    @Test
    void rejectionsAreCountedPerEntryPoint() {
        WinefoxMovementGuard guard = new WinefoxMovementGuard();
        guard.arm();
        guard.recordRejection("setPos");
        guard.recordRejection("setPos");
        guard.recordRejection("setDeltaMovement");
        assertEquals(2, guard.rejectedCount("setPos"));
        assertEquals(1, guard.rejectedCount("setDeltaMovement"));
        assertEquals(0, guard.rejectedCount("teleportTo"));
        assertEquals("setDeltaMovement", guard.lastRejected());
        assertTrue(guard.describe().contains("counts="));
        guard.resetRejections();
        assertEquals(0, guard.rejectedCount("setPos"));
        assertEquals("", guard.lastRejected());
    }

    @Test
    void unbalancedExitsCannotDriveDepthNegative() {
        WinefoxMovementGuard guard = new WinefoxMovementGuard();
        guard.arm();
        guard.exitTrusted();
        guard.exitBypass();
        assertFalse(guard.canChange(false, true));
        guard.enterTrusted();
        assertTrue(guard.canChange(false, true));
    }
}
