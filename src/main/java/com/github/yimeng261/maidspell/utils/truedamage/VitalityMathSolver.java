package com.github.yimeng261.maidspell.utils.truedamage;

import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.List;

/**
 * Unified mathematical solver dispatcher for active black-box leaf inversion.
 * <p>
 * Routes each candidate NBT leaf to the appropriate algebraic or numerical solver based
 * solely on its underlying mathematical domain:
 * <ul>
 *     <li>4-byte {@link ByteArrayTag} / {@link IntTag}: GF(2)^32 affine solver -> Z_{2^32} modular solver -> (IntTag) Brent root finder.</li>
 *     <li>8-byte {@link ByteArrayTag} / {@link LongTag}: GF(2)^64 affine solver -> (LongTag) Brent root finder.</li>
 *     <li>Continuous/numeric tags &amp; decimal strings: derivative-free secant / Brent root finder with automatic linear promotion.</li>
 * </ul>
 */
public final class VitalityMathSolver {

    public enum Verdict {
        SOLVED,
        NO_INFLUENCE,
        UNSOLVED
    }

    public record Result(Verdict verdict, Tag solvedTag, VitalityCodec codec) {
        public static Result solved(Tag solvedTag, VitalityCodec codec) {
            return new Result(Verdict.SOLVED, solvedTag, codec);
        }

        public static Result noInfluence() {
            return new Result(Verdict.NO_INFLUENCE, null, null);
        }

        public static Result unsolved() {
            return new Result(Verdict.UNSOLVED, null, null);
        }
    }

    private VitalityMathSolver() {
    }

    public static Result solveLeaf(
            Tag baseTag,
            float baseHealth,
            float targetHealth,
            List<VitalityCodec.ObservedTagSample> history,
            VitalityOracle oracle) {
        if (baseTag == null || oracle == null || !Float.isFinite(baseHealth) || !Float.isFinite(targetHealth)) {
            return Result.unsolved();
        }

        if (baseTag instanceof ByteArrayTag ba) {
            int len = ba.getAsByteArray().length;
            if (len == 4) {
                Gf2AffineBitSolver.SolveOutcome gf2 = Gf2AffineBitSolver.solve32(baseTag, baseHealth, targetHealth, oracle);
                if (gf2.status() == Gf2AffineBitSolver.Status.SOLVED) {
                    return Result.solved(gf2.solvedTag(), gf2.codec());
                }
                if (gf2.status() == Gf2AffineBitSolver.Status.NO_INFLUENCE) {
                    return Result.noInfluence();
                }
                ModularIntBitSolver.SolveOutcome mod = ModularIntBitSolver.solve32(baseTag, baseHealth, targetHealth, history, oracle);
                if (mod.solved()) {
                    return Result.solved(mod.solvedTag(), mod.codec());
                }
                return Result.unsolved();
            }
            if (len == 8) {
                Gf2AffineBitSolver.SolveOutcome gf2 = Gf2AffineBitSolver.solve64(baseTag, baseHealth, targetHealth, oracle);
                if (gf2.status() == Gf2AffineBitSolver.Status.SOLVED) {
                    return Result.solved(gf2.solvedTag(), gf2.codec());
                }
                if (gf2.status() == Gf2AffineBitSolver.Status.NO_INFLUENCE) {
                    return Result.noInfluence();
                }
                return Result.unsolved();
            }
            return Result.noInfluence();
        }

        if (baseTag instanceof IntTag) {
            // Try continuous/numeric root-finding first (ordinary scaled/nonlinear int health),
            // then fall back to GF(2)^32 and Z_{2^32} bit-level solvers for bit-packed float ints.
            ContinuousRootSolver.SolveOutcome root = ContinuousRootSolver.solve(baseTag, baseHealth, targetHealth, oracle);
            if (root.status() == ContinuousRootSolver.Status.SOLVED) {
                return Result.solved(root.solvedTag(), root.codec());
            }
            Gf2AffineBitSolver.SolveOutcome gf2 = Gf2AffineBitSolver.solve32(baseTag, baseHealth, targetHealth, oracle);
            if (gf2.status() == Gf2AffineBitSolver.Status.SOLVED) {
                return Result.solved(gf2.solvedTag(), gf2.codec());
            }
            if (root.status() == ContinuousRootSolver.Status.NO_INFLUENCE
                    && gf2.status() == Gf2AffineBitSolver.Status.NO_INFLUENCE) {
                return Result.noInfluence();
            }
            ModularIntBitSolver.SolveOutcome mod = ModularIntBitSolver.solve32(baseTag, baseHealth, targetHealth, history, oracle);
            if (mod.solved()) {
                return Result.solved(mod.solvedTag(), mod.codec());
            }
            return Result.unsolved();
        }

        if (baseTag instanceof LongTag) {
            ContinuousRootSolver.SolveOutcome root = ContinuousRootSolver.solve(baseTag, baseHealth, targetHealth, oracle);
            if (root.status() == ContinuousRootSolver.Status.SOLVED) {
                return Result.solved(root.solvedTag(), root.codec());
            }
            Gf2AffineBitSolver.SolveOutcome gf2 = Gf2AffineBitSolver.solve64(baseTag, baseHealth, targetHealth, oracle);
            if (gf2.status() == Gf2AffineBitSolver.Status.SOLVED) {
                return Result.solved(gf2.solvedTag(), gf2.codec());
            }
            if (root.status() == ContinuousRootSolver.Status.NO_INFLUENCE
                    && gf2.status() == Gf2AffineBitSolver.Status.NO_INFLUENCE) {
                return Result.noInfluence();
            }
            return Result.unsolved();
        }

        if (baseTag instanceof NumericTag || baseTag instanceof StringTag) {
            ContinuousRootSolver.SolveOutcome root = ContinuousRootSolver.solve(baseTag, baseHealth, targetHealth, oracle);
            return switch (root.status()) {
                case SOLVED -> Result.solved(root.solvedTag(), root.codec());
                case NO_INFLUENCE -> Result.noInfluence();
                case NOT_CONVERGED -> Result.unsolved();
            };
        }

        return Result.noInfluence();
    }
}
