package com.github.yimeng261.maidspell.utils.truedamage;

import net.minecraft.nbt.Tag;

import java.util.OptionalDouble;

/**
 * Derivative-free black-box root finder for continuous or monotonic numeric NBT leaves.
 * <p>
 * Solves {@code D(z) - targetHealth = 0} via:
 * <ol>
 *     <li>Local sensitivity probe (immediately rejects zero-influence decoy fields).</li>
 *     <li>Secant step with automatic promotion to a closed-form {@link VitalityCodec.LinearNumericCodec}
 *     when verified linear across an independent test point.</li>
 *     <li>Exponential bracketing followed by Brent-Dekker root-finding (inverse quadratic
 *     interpolation + secant + guaranteed bisection fallback) for arbitrary monotonic
 *     nonlinear functions such as {@code sqrt}, {@code log}, polynomials, or piecewise curves.</li>
 * </ol>
 */
public final class ContinuousRootSolver {

    private static final int MAX_BRACKET_STEPS = 22;
    private static final int MAX_BRENT_ITERATIONS = 40;
    private static final double MIN_SLOPE_THRESHOLD = 1e-12D;

    public enum Status {
        SOLVED,
        NO_INFLUENCE,
        NOT_CONVERGED
    }

    public record SolveOutcome(Status status, Tag solvedTag, VitalityCodec codec) {
        static SolveOutcome noInfluence() {
            return new SolveOutcome(Status.NO_INFLUENCE, null, null);
        }

        static SolveOutcome notConverged() {
            return new SolveOutcome(Status.NOT_CONVERGED, null, null);
        }

        static SolveOutcome solved(Tag solvedTag, VitalityCodec codec) {
            return new SolveOutcome(Status.SOLVED, solvedTag, codec);
        }
    }

    private ContinuousRootSolver() {
    }

    public static SolveOutcome solve(
            Tag baseTag,
            float baseHealth,
            float targetHealth,
            VitalityOracle oracle) {
        if (baseTag == null || !Float.isFinite(baseHealth) || !Float.isFinite(targetHealth)) {
            return SolveOutcome.notConverged();
        }
        OptionalDouble rawBase = VitalityCodec.extractNumericValue(baseTag);
        if (rawBase.isEmpty()) {
            return SolveOutcome.notConverged();
        }

        byte tagTypeId = baseTag.getId();
        boolean integerBacked = isIntegerTag(tagTypeId);
        double tolerance = integerBacked ? 0.51D : VitalityCodec.MATCH_TOLERANCE;

        double z0 = rawBase.getAsDouble();
        double f0 = (double) baseHealth - (double) targetHealth;
        if (Math.abs(f0) <= tolerance) {
            return SolveOutcome.solved(baseTag.copy(), new VitalityCodec.DynamicRootCodec(tagTypeId));
        }

        // 1. Local sensitivity probe to estimate local derivative d(health)/dz.
        double step = integerBacked ? Math.max(1.0D, Math.round(Math.abs(z0) * 0.05D)) : Math.max(0.5D, Math.abs(z0) * 0.05D);
        ProbePoint p1 = probeFirstValid(z0, step, tagTypeId, targetHealth, oracle);
        if (p1 == null) {
            return SolveOutcome.noInfluence();
        }
        double df = p1.f() - f0;
        double dz = p1.z() - z0;
        if (Math.abs(dz) < 1e-12D || Math.abs(df) <= MIN_SLOPE_THRESHOLD) {
            // Try a wider probe before declaring zero influence (handles coarse scaling/step functions).
            double widerStep = integerBacked ? Math.max(10.0D, Math.round(Math.abs(z0) * 0.5D)) : Math.max(10.0D, Math.abs(z0) * 0.5D);
            p1 = probeFirstValid(z0, widerStep, tagTypeId, targetHealth, oracle);
            if (p1 == null || Math.abs(p1.f() - f0) <= MIN_SLOPE_THRESHOLD) {
                return SolveOutcome.noInfluence();
            }
            df = p1.f() - f0;
            dz = p1.z() - z0;
        }

        double localSlope = df / dz; // d(health)/dz

        // 2. Secant estimate: hits any affine/linear storage in 1 step and promotes to O(1) LinearNumericCodec.
        double zSecant = z0 - f0 / localSlope;
        if (Double.isFinite(zSecant)) {
            ProbePoint secantProbe = evalPoint(zSecant, tagTypeId, targetHealth, oracle);
            if (secantProbe != null && Math.abs(secantProbe.f()) <= tolerance) {
                VitalityCodec promoted = tryPromoteLinear(z0, baseHealth, secantProbe.z(), secantProbe.health(), tagTypeId, oracle);
                return SolveOutcome.solved(
                        secantProbe.tag(),
                        promoted != null ? promoted : new VitalityCodec.DynamicRootCodec(tagTypeId));
            }
            if (secantProbe != null && secantProbe.f() * f0 <= 0.0D) {
                return runBrent(z0, f0, secantProbe.z(), secantProbe.f(), tagTypeId, integerBacked, tolerance, targetHealth, oracle);
            }
        }

        // 3. Exponential bracketing along the descent direction until f(a) and f(b) have opposite signs.
        double a = z0;
        double fa = f0;
        double b = p1.z();
        double fb = p1.f();

        if (fa * fb > 0.0D) {
            // Pick direction that reduces |f|.
            double direction = (f0 * localSlope > 0.0D) ? -1.0D : 1.0D;
            double stride = Math.max(Math.abs(dz), integerBacked ? 1.0D : 1.0D);
            double prevZ = z0;
            double prevF = f0;
            boolean bracketed = false;

            for (int i = 0; i < MAX_BRACKET_STEPS; i++) {
                double nextZ = prevZ + direction * stride;
                if (!Double.isFinite(nextZ) || Math.abs(nextZ) > 1e18D) {
                    break;
                }
                ProbePoint next = evalPoint(nextZ, tagTypeId, targetHealth, oracle);
                if (next == null) {
                    // Domain boundary hit (e.g., sqrt/log of negative): shrink stride toward boundary.
                    stride *= 0.5D;
                    if (stride < 1e-6D) {
                        break;
                    }
                    continue;
                }
                if (Math.abs(next.f()) <= tolerance) {
                    return SolveOutcome.solved(next.tag(), new VitalityCodec.DynamicRootCodec(tagTypeId));
                }
                if (prevF * next.f() <= 0.0D) {
                    a = prevZ;
                    fa = prevF;
                    b = next.z();
                    fb = next.f();
                    bracketed = true;
                    break;
                }
                if (Math.abs(next.f()) < Math.abs(prevF)) {
                    prevZ = next.z();
                    prevF = next.f();
                    stride *= 2.0D;
                } else {
                    // Overshot or non-monotonic turnaround; shrink stride.
                    stride *= 0.5D;
                    if (stride < 1e-6D) {
                        break;
                    }
                }
            }

            // Special check at z = 0 when targetHealth == 0 (common domain boundary for sqrt/power curves).
            if (!bracketed && targetHealth <= tolerance && Math.abs(prevZ) > 1e-9D) {
                ProbePoint zeroPoint = evalPoint(0.0D, tagTypeId, targetHealth, oracle);
                if (zeroPoint != null) {
                    if (Math.abs(zeroPoint.f()) <= tolerance) {
                        return SolveOutcome.solved(zeroPoint.tag(), new VitalityCodec.DynamicRootCodec(tagTypeId));
                    }
                    if (prevF * zeroPoint.f() <= 0.0D) {
                        a = prevZ;
                        fa = prevF;
                        b = zeroPoint.z();
                        fb = zeroPoint.f();
                        bracketed = true;
                    }
                }
            }

            if (!bracketed) {
                return SolveOutcome.notConverged();
            }
        }

        return runBrent(a, fa, b, fb, tagTypeId, integerBacked, tolerance, targetHealth, oracle);
    }

    /** Standard Brent-Dekker root finder on a sign-changing bracket {@code [a, b]}. */
    private static SolveOutcome runBrent(
            double a,
            double fa,
            double b,
            double fb,
            byte tagTypeId,
            boolean integerBacked,
            double tolerance,
            float targetHealth,
            VitalityOracle oracle) {
        if (Math.abs(fa) < Math.abs(fb)) {
            double tmpZ = a; a = b; b = tmpZ;
            double tmpF = fa; fa = fb; fb = tmpF;
        }
        double c = a;
        double fc = fa;
        double d = b - a;
        double e = d;
        boolean mflag = true;

        ProbePoint best = Math.abs(fb) <= Math.abs(fa)
                ? new ProbePoint(b, targetHealth + fb, fb, VitalityCodec.encodeNumericForTagType(b, tagTypeId))
                : new ProbePoint(a, targetHealth + fa, fa, VitalityCodec.encodeNumericForTagType(a, tagTypeId));

        for (int iter = 0; iter < MAX_BRENT_ITERATIONS; iter++) {
            if (Math.abs(fb) <= tolerance) {
                Tag solved = VitalityCodec.encodeNumericForTagType(b, tagTypeId);
                return SolveOutcome.solved(solved, new VitalityCodec.DynamicRootCodec(tagTypeId));
            }
            if (Math.abs(b - a) <= (integerBacked ? 1.0D : 1e-6D * Math.max(1.0D, Math.abs(b)))) {
                break;
            }

            double s;
            if (fa != fc && fb != fc) {
                // Inverse quadratic interpolation.
                s = (a * fb * fc) / ((fa - fb) * (fa - fc))
                        + (b * fa * fc) / ((fb - fa) * (fb - fc))
                        + (c * fa * fb) / ((fc - fa) * (fc - fb));
            } else {
                // Secant step.
                s = b - fb * (b - a) / (fb - fa);
            }

            double mid1 = (3.0D * a + b) / 4.0D;
            boolean outOfInterval = !((s > Math.min(mid1, b)) && (s < Math.max(mid1, b)));
            boolean cond2 = mflag && Math.abs(s - b) >= Math.abs(b - c) * 0.5D;
            boolean cond3 = !mflag && Math.abs(s - b) >= Math.abs(c - d) * 0.5D;
            boolean cond4 = mflag && Math.abs(b - c) < 1e-9D;
            boolean cond5 = !mflag && Math.abs(c - d) < 1e-9D;

            if (!Double.isFinite(s) || outOfInterval || cond2 || cond3 || cond4 || cond5) {
                s = 0.5D * (a + b);
                mflag = true;
            } else {
                mflag = false;
            }

            if (integerBacked) {
                double rounded = Math.rint(s);
                if (rounded == a || rounded == b) {
                    rounded = Math.floor(0.5D * (a + b));
                    if (rounded == a || rounded == b) {
                        break;
                    }
                }
                s = rounded;
            }

            ProbePoint probe = evalPoint(s, tagTypeId, targetHealth, oracle);
            if (probe == null) {
                // Midpoint fallback if interpolation stepped outside domain.
                s = 0.5D * (a + b);
                probe = evalPoint(s, tagTypeId, targetHealth, oracle);
                if (probe == null) {
                    break;
                }
            }

            double fs = probe.f();
            if (Math.abs(fs) < Math.abs(best.f())) {
                best = probe;
            }
            if (Math.abs(fs) <= tolerance) {
                return SolveOutcome.solved(probe.tag(), new VitalityCodec.DynamicRootCodec(tagTypeId));
            }

            d = c;
            c = b;
            fc = fb;
            if (fa * fs < 0.0D) {
                b = s;
                fb = fs;
            } else {
                a = s;
                fa = fs;
            }
            if (Math.abs(fa) < Math.abs(fb)) {
                double tmpZ = a; a = b; b = tmpZ;
                double tmpF = fa; fa = fb; fb = tmpF;
            }
            e = d;
        }

        if (Math.abs(best.f()) <= tolerance) {
            return SolveOutcome.solved(best.tag(), new VitalityCodec.DynamicRootCodec(tagTypeId));
        }
        return SolveOutcome.notConverged();
    }

    /**
     * Checks whether the relationship between stored value {@code z} and health {@code h}
     * is genuinely linear across an independent third point; if so, promotes to O(1) closed form.
     */
    private static VitalityCodec tryPromoteLinear(
            double z0,
            double h0,
            double z1,
            double h1,
            byte tagTypeId,
            VitalityOracle oracle) {
        double dh = h1 - h0;
        if (Math.abs(dh) < 1e-4D) {
            return null;
        }
        double slope = (z1 - z0) / dh; // stored = slope * health + intercept
        double intercept = z0 - slope * h0;
        if (!Double.isFinite(slope) || !Double.isFinite(intercept) || Math.abs(slope) < 1e-9D) {
            return null;
        }
        VitalityCodec.LinearNumericCodec candidate = new VitalityCodec.LinearNumericCodec(slope, intercept, tagTypeId);
        float checkHp = (float) Math.max(0.25D, 0.5D * (h0 + h1) + 0.125D);
        OptionalDouble observed = oracle.evaluate(candidate.encode(checkHp));
        double tol = isIntegerTag(tagTypeId) ? 0.51D : VitalityCodec.MATCH_TOLERANCE;
        if (observed.isPresent() && Math.abs(observed.getAsDouble() - checkHp) <= tol) {
            return candidate;
        }
        return null;
    }

    private static ProbePoint probeFirstValid(
            double z0,
            double step,
            byte tagTypeId,
            float targetHealth,
            VitalityOracle oracle) {
        ProbePoint neg = evalPoint(z0 - step, tagTypeId, targetHealth, oracle);
        if (neg != null) {
            return neg;
        }
        return evalPoint(z0 + step, tagTypeId, targetHealth, oracle);
    }

    private static ProbePoint evalPoint(double z, byte tagTypeId, float targetHealth, VitalityOracle oracle) {
        if (!Double.isFinite(z)) {
            return null;
        }
        Tag encoded = VitalityCodec.encodeNumericForTagType(z, tagTypeId);
        OptionalDouble observed = oracle.evaluate(encoded);
        if (observed.isEmpty() || !Double.isFinite(observed.getAsDouble())) {
            return null;
        }
        double health = observed.getAsDouble();
        return new ProbePoint(z, health, health - targetHealth, encoded);
    }

    private static boolean isIntegerTag(byte tagTypeId) {
        return tagTypeId == Tag.TAG_INT || tagTypeId == Tag.TAG_LONG || tagTypeId == Tag.TAG_SHORT;
    }

    private record ProbePoint(double z, double health, double f, Tag tag) {
    }
}
