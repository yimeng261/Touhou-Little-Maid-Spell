package com.github.yimeng261.maidspell.utils.truedamage;

import net.minecraft.nbt.Tag;

import java.util.OptionalDouble;

/**
 * 连续或单调数值 NBT 叶子的免导数黑盒求根器。
 * <p>
 * 按以下步骤求解 {@code D(z) - targetHealth = 0}：
 * <ol>
 *     <li>局部灵敏度探测，对血量毫无影响的诱饵字段直接排除。</li>
 *     <li>割线一步；在独立校验点上验证为线性时提升为闭式 {@link VitalityCodec.LinearNumericCodec}。</li>
 *     <li>指数扩张找变号区间，再用 Brent-Dekker 法（逆二次插值 + 割线 + 保底二分）
 *     求解 {@code sqrt}、{@code log}、多项式、分段曲线等任意单调非线性函数。</li>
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

        // 1. 局部灵敏度探测，估计局部导数 d(health)/dz
        double step = integerBacked ? Math.max(1.0D, Math.round(Math.abs(z0) * 0.05D)) : Math.max(0.5D, Math.abs(z0) * 0.05D);
        ProbePoint p1 = probeFirstValid(z0, step, tagTypeId, targetHealth, oracle);
        if (p1 == null) {
            return SolveOutcome.noInfluence();
        }
        double df = p1.f() - f0;
        double dz = p1.z() - z0;
        if (Math.abs(dz) < 1e-12D || Math.abs(df) <= MIN_SLOPE_THRESHOLD) {
            // 判定无影响前先放宽步长再探一次，照顾粗粒度缩放或阶梯函数
            double widerStep = integerBacked ? Math.max(10.0D, Math.round(Math.abs(z0) * 0.5D)) : Math.max(10.0D, Math.abs(z0) * 0.5D);
            p1 = probeFirstValid(z0, widerStep, tagTypeId, targetHealth, oracle);
            if (p1 == null || Math.abs(p1.f() - f0) <= MIN_SLOPE_THRESHOLD) {
                return SolveOutcome.noInfluence();
            }
            df = p1.f() - f0;
            dz = p1.z() - z0;
        }

        double localSlope = df / dz; // d(health)/dz

        // 2. 割线估计：仿射或线性存储一步命中，并提升为 O(1) 的 LinearNumericCodec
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

        // 3. 沿下降方向指数扩张，直到 f(a) 与 f(b) 异号
        double a = z0;
        double fa = f0;
        double b = p1.z();
        double fb = p1.f();

        if (fa * fb > 0.0D) {
            // 选让 |f| 变小的方向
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
                    // 碰到定义域边界（如对负数取 sqrt/log），朝边界缩小步长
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
                    // 越过头或遇到非单调拐点，缩小步长
                    stride *= 0.5D;
                    if (stride < 1e-6D) {
                        break;
                    }
                }
            }

            // 目标血量为 0 时额外试 z = 0，这是 sqrt / 幂函数曲线常见的定义域边界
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

    /** 在变号区间 {@code [a, b]} 上做标准 Brent-Dekker 求根。 */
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
                // 逆二次插值
                s = (a * fb * fc) / ((fa - fb) * (fa - fc))
                        + (b * fa * fc) / ((fb - fa) * (fb - fc))
                        + (c * fa * fb) / ((fc - fa) * (fc - fb));
            } else {
                // 割线步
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
                // 插值点落在定义域外时退回区间中点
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
     * 用独立的第三个点检验存储值 {@code z} 与血量 {@code h} 是否确为线性关系，是则提升为 O(1) 闭式。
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
