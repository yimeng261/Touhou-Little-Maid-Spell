package com.github.yimeng261.maidspell.utils.truedamage;

import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;

import java.nio.ByteOrder;
import java.util.OptionalDouble;

/**
 * Active differential affine solver over the binary finite fields GF(2)^32 and GF(2)^64.
 * <p>
 * Models any 32-bit or 64-bit bitwise obfuscation composed of byte-order permutations,
 * arbitrary bit rotations, bit reversals, Gray codes, and XOR masks as a single invertible
 * affine map {@code y = M * x ^ d}, where {@code x} is the stored bit vector and {@code y}
 * is the IEEE-754 bit vector of {@code entity.getHealth()}.
 * <p>
 * Using {@code n} single-bit flip probes against a transactional {@link VitalityOracle}
 * recovers the full Jacobian matrix {@code M}, inverts it via Gauss-Jordan elimination over
 * GF(2), and returns a reusable O(1) closed-form codec after oracle verification.
 */
public final class Gf2AffineBitSolver {

    private static final int SIGN_BIT_32 = 0x80000000;
    private static final long SIGN_BIT_64 = 0x8000000000000000L;

    public enum Status {
        SOLVED,
        NO_INFLUENCE,
        NOT_GF2_AFFINE
    }

    public record SolveOutcome(Status status, Tag solvedTag, VitalityCodec codec) {
        static SolveOutcome noInfluence() {
            return new SolveOutcome(Status.NO_INFLUENCE, null, null);
        }

        static SolveOutcome notAffine() {
            return new SolveOutcome(Status.NOT_GF2_AFFINE, null, null);
        }

        static SolveOutcome solved(Tag solvedTag, VitalityCodec codec) {
            return new SolveOutcome(Status.SOLVED, solvedTag, codec);
        }
    }

    private Gf2AffineBitSolver() {
    }

    /** Attempts to solve a 32-bit GF(2) affine model for a 4-byte {@link ByteArrayTag} or {@link IntTag}. */
    public static SolveOutcome solve32(
            Tag baseTag,
            float baseHealth,
            float targetHealth,
            VitalityOracle oracle) {
        boolean byteArrayBacking = baseTag instanceof ByteArrayTag;
        Integer rawBase = VitalityCodec.extractRawInt32(baseTag, byteArrayBacking);
        if (rawBase == null || !Float.isFinite(baseHealth) || !Float.isFinite(targetHealth)) {
            return SolveOutcome.notAffine();
        }

        int x0 = rawBase;
        int y0 = Float.floatToRawIntBits(baseHealth);

        int[] columns = new int[32];
        boolean[] measured = new boolean[32];
        int anyNonZero = 0;
        int safeShiftBit = -1;
        int clampedZeroBit = -1;
        int clampedZeroCount = 0;

        for (int bit = 0; bit < 32; bit++) {
            int flippedX = x0 ^ (1 << bit);
            OptionalDouble probe = oracle.evaluate(wrap32(flippedX, byteArrayBacking));
            if (probe.isEmpty()) {
                continue;
            }
            float h = (float) probe.getAsDouble();
            if (!Float.isFinite(h)) {
                continue;
            }
            int y = Float.floatToRawIntBits(h);
            int diff = y ^ y0;
            if (baseHealth > 0.0f && h == 0.0f && diff == y0) {
                // Candidate for a clamped sign bit (e.g., Math.max(0, decode(x))).
                clampedZeroBit = bit;
                clampedZeroCount++;
            }
            columns[bit] = diff;
            measured[bit] = true;
            anyNonZero |= diff;
            if (diff != 0 && safeShiftBit < 0 && h > 0.0f) {
                safeShiftBit = bit;
            }
        }

        if (anyNonZero == 0) {
            return SolveOutcome.noInfluence();
        }

        // Retry any bit that hit NaN/Infinity from x0 using a shifted finite base x0 ^ (1 << safeShiftBit).
        if (safeShiftBit >= 0) {
            int altX0 = x0 ^ (1 << safeShiftBit);
            OptionalDouble altBaseRead = oracle.evaluate(wrap32(altX0, byteArrayBacking));
            if (altBaseRead.isPresent() && Float.isFinite((float) altBaseRead.getAsDouble())) {
                int altY0 = Float.floatToRawIntBits((float) altBaseRead.getAsDouble());
                for (int bit = 0; bit < 32; bit++) {
                    if (measured[bit]) {
                        continue;
                    }
                    OptionalDouble probe = oracle.evaluate(wrap32(altX0 ^ (1 << bit), byteArrayBacking));
                    if (probe.isPresent() && Float.isFinite((float) probe.getAsDouble())) {
                        columns[bit] = Float.floatToRawIntBits((float) probe.getAsDouble()) ^ altY0;
                        measured[bit] = true;
                    }
                }
            }
        }

        for (int bit = 0; bit < 32; bit++) {
            if (!measured[bit]) {
                return SolveOutcome.notAffine();
            }
        }

        // Try direct inversion first; if singular and a unique clamped-zero bit exists, try sign-bit completion.
        VitalityCodec.Gf2Affine32Codec codec = buildAndVerify32(columns, x0, y0, targetHealth, byteArrayBacking, oracle);
        if (codec != null) {
            return SolveOutcome.solved(codec.encode(targetHealth), codec);
        }

        if (clampedZeroCount == 1 && (anyNonZero & SIGN_BIT_32) == 0) {
            int[] completed = columns.clone();
            completed[clampedZeroBit] = SIGN_BIT_32;
            codec = buildAndVerify32(completed, x0, y0, targetHealth, byteArrayBacking, oracle);
            if (codec != null) {
                return SolveOutcome.solved(codec.encode(targetHealth), codec);
            }
        }

        return SolveOutcome.notAffine();
    }

    /** Attempts to solve a 64-bit GF(2) affine model for an 8-byte {@link ByteArrayTag} or {@link LongTag}. */
    public static SolveOutcome solve64(
            Tag baseTag,
            float baseHealth,
            float targetHealth,
            VitalityOracle oracle) {
        boolean byteArrayBacking = baseTag instanceof ByteArrayTag;
        Long rawBase = VitalityCodec.extractRawInt64(baseTag, byteArrayBacking);
        if (rawBase == null || !Float.isFinite(baseHealth) || !Float.isFinite(targetHealth)) {
            return SolveOutcome.notAffine();
        }

        long x0 = rawBase;
        long y0 = Double.doubleToRawLongBits(baseHealth);

        long[] columns = new long[64];
        boolean[] measured = new boolean[64];
        long anyNonZero = 0L;
        int safeShiftBit = -1;
        int clampedZeroBit = -1;
        int clampedZeroCount = 0;

        for (int bit = 0; bit < 64; bit++) {
            long flippedX = x0 ^ (1L << bit);
            OptionalDouble probe = oracle.evaluate(wrap64(flippedX, byteArrayBacking));
            if (probe.isEmpty()) {
                continue;
            }
            double h = probe.getAsDouble();
            if (!Double.isFinite(h)) {
                continue;
            }
            long y = Double.doubleToRawLongBits(h);
            long diff = y ^ y0;
            if (baseHealth > 0.0f && h == 0.0D && diff == y0) {
                clampedZeroBit = bit;
                clampedZeroCount++;
            }
            columns[bit] = diff;
            measured[bit] = true;
            anyNonZero |= diff;
            if (diff != 0L && safeShiftBit < 0 && h > 0.0D) {
                safeShiftBit = bit;
            }
        }

        if (anyNonZero == 0L) {
            return SolveOutcome.noInfluence();
        }

        if (safeShiftBit >= 0) {
            long altX0 = x0 ^ (1L << safeShiftBit);
            OptionalDouble altBaseRead = oracle.evaluate(wrap64(altX0, byteArrayBacking));
            if (altBaseRead.isPresent() && Double.isFinite(altBaseRead.getAsDouble())) {
                long altY0 = Double.doubleToRawLongBits(altBaseRead.getAsDouble());
                for (int bit = 0; bit < 64; bit++) {
                    if (measured[bit]) {
                        continue;
                    }
                    OptionalDouble probe = oracle.evaluate(wrap64(altX0 ^ (1L << bit), byteArrayBacking));
                    if (probe.isPresent() && Double.isFinite(probe.getAsDouble())) {
                        columns[bit] = Double.doubleToRawLongBits(probe.getAsDouble()) ^ altY0;
                        measured[bit] = true;
                    }
                }
            }
        }

        for (int bit = 0; bit < 64; bit++) {
            if (!measured[bit]) {
                return SolveOutcome.notAffine();
            }
        }

        VitalityCodec.Gf2Affine64Codec codec = buildAndVerify64(columns, x0, y0, targetHealth, byteArrayBacking, oracle);
        if (codec != null) {
            return SolveOutcome.solved(codec.encode(targetHealth), codec);
        }

        if (clampedZeroCount == 1 && (anyNonZero & SIGN_BIT_64) == 0L) {
            long[] completed = columns.clone();
            completed[clampedZeroBit] = SIGN_BIT_64;
            codec = buildAndVerify64(completed, x0, y0, targetHealth, byteArrayBacking, oracle);
            if (codec != null) {
                return SolveOutcome.solved(codec.encode(targetHealth), codec);
            }
        }

        return SolveOutcome.notAffine();
    }

    // ==================== Pure GF(2) Linear Algebra Primitives ====================

    /** Computes {@code M * x} over GF(2)^32 where {@code rows[r]} holds row {@code r} as a bitmask. */
    public static int multiply32(int[] rows, int x) {
        int out = 0;
        for (int r = 0; r < 32; r++) {
            if ((Integer.bitCount(rows[r] & x) & 1) != 0) {
                out |= (1 << r);
            }
        }
        return out;
    }

    /** Computes {@code M * x} over GF(2)^64 where {@code rows[r]} holds row {@code r} as a bitmask. */
    public static long multiply64(long[] rows, long x) {
        long out = 0L;
        for (int r = 0; r < 64; r++) {
            if ((Long.bitCount(rows[r] & x) & 1) != 0) {
                out |= (1L << r);
            }
        }
        return out;
    }

    /** Converts 32 column vectors {@code col[j] = M * e_j} into row-major bitmasks {@code rows[r]}. */
    public static int[] columnsToRows32(int[] columns) {
        int[] rows = new int[32];
        for (int j = 0; j < 32; j++) {
            int col = columns[j];
            int bitMask = 1 << j;
            for (int r = 0; r < 32; r++) {
                if (((col >>> r) & 1) != 0) {
                    rows[r] |= bitMask;
                }
            }
        }
        return rows;
    }

    /** Converts 64 column vectors {@code col[j] = M * e_j} into row-major bitmasks {@code rows[r]}. */
    public static long[] columnsToRows64(long[] columns) {
        long[] rows = new long[64];
        for (int j = 0; j < 64; j++) {
            long col = columns[j];
            long bitMask = 1L << j;
            for (int r = 0; r < 64; r++) {
                if (((col >>> r) & 1L) != 0L) {
                    rows[r] |= bitMask;
                }
            }
        }
        return rows;
    }

    /** Inverts a 32x32 row-major matrix over GF(2) via Gauss-Jordan elimination, or returns {@code null} if singular. */
    public static int[] invert32(int[] rows) {
        int[] a = rows.clone();
        int[] inv = new int[32];
        for (int i = 0; i < 32; i++) {
            inv[i] = 1 << i;
        }
        for (int col = 0; col < 32; col++) {
            int pivot = -1;
            for (int r = col; r < 32; r++) {
                if (((a[r] >>> col) & 1) != 0) {
                    pivot = r;
                    break;
                }
            }
            if (pivot < 0) {
                return null;
            }
            if (pivot != col) {
                int tmpA = a[col];
                a[col] = a[pivot];
                a[pivot] = tmpA;
                int tmpI = inv[col];
                inv[col] = inv[pivot];
                inv[pivot] = tmpI;
            }
            int pivotA = a[col];
            int pivotI = inv[col];
            for (int r = 0; r < 32; r++) {
                if (r != col && ((a[r] >>> col) & 1) != 0) {
                    a[r] ^= pivotA;
                    inv[r] ^= pivotI;
                }
            }
        }
        return inv;
    }

    /** Inverts a 64x64 row-major matrix over GF(2) via Gauss-Jordan elimination, or returns {@code null} if singular. */
    public static long[] invert64(long[] rows) {
        long[] a = rows.clone();
        long[] inv = new long[64];
        for (int i = 0; i < 64; i++) {
            inv[i] = 1L << i;
        }
        for (int col = 0; col < 64; col++) {
            int pivot = -1;
            for (int r = col; r < 64; r++) {
                if (((a[r] >>> col) & 1L) != 0L) {
                    pivot = r;
                    break;
                }
            }
            if (pivot < 0) {
                return null;
            }
            if (pivot != col) {
                long tmpA = a[col];
                a[col] = a[pivot];
                a[pivot] = tmpA;
                long tmpI = inv[col];
                inv[col] = inv[pivot];
                inv[pivot] = tmpI;
            }
            long pivotA = a[col];
            long pivotI = inv[col];
            for (int r = 0; r < 64; r++) {
                if (r != col && ((a[r] >>> col) & 1L) != 0L) {
                    a[r] ^= pivotA;
                    inv[r] ^= pivotI;
                }
            }
        }
        return inv;
    }

    // ==================== Verification Helpers ====================

    private static VitalityCodec.Gf2Affine32Codec buildAndVerify32(
            int[] columns,
            int x0,
            int y0,
            float targetHealth,
            boolean byteArrayBacking,
            VitalityOracle oracle) {
        int[] rows = columnsToRows32(columns);
        int[] invRows = invert32(rows);
        if (invRows == null) {
            return null;
        }
        int outputBias = y0 ^ multiply32(rows, x0);
        VitalityCodec.Gf2Affine32Codec codec = new VitalityCodec.Gf2Affine32Codec(rows, invRows, outputBias, byteArrayBacking);

        // Verify at targetHealth and an independent fractional check point to rule out accidental nonlinear collisions.
        if (!verifyOraclePoint(codec, targetHealth, oracle)) {
            return null;
        }
        float checkHp = targetHealth > 1.0f ? (targetHealth * 0.5f + 0.125f) : 13.375f;
        if (!verifyOraclePoint(codec, checkHp, oracle)) {
            return null;
        }
        return codec;
    }

    private static VitalityCodec.Gf2Affine64Codec buildAndVerify64(
            long[] columns,
            long x0,
            long y0,
            float targetHealth,
            boolean byteArrayBacking,
            VitalityOracle oracle) {
        long[] rows = columnsToRows64(columns);
        long[] invRows = invert64(rows);
        if (invRows == null) {
            return null;
        }
        long outputBias = y0 ^ multiply64(rows, x0);
        VitalityCodec.Gf2Affine64Codec codec = new VitalityCodec.Gf2Affine64Codec(rows, invRows, outputBias, byteArrayBacking);

        if (!verifyOraclePoint(codec, targetHealth, oracle)) {
            return null;
        }
        float checkHp = targetHealth > 1.0f ? (targetHealth * 0.5f + 0.125f) : 13.375f;
        if (!verifyOraclePoint(codec, checkHp, oracle)) {
            return null;
        }
        return codec;
    }

    private static boolean verifyOraclePoint(VitalityCodec codec, float probeHp, VitalityOracle oracle) {
        OptionalDouble observed = oracle.evaluate(codec.encode(probeHp));
        return observed.isPresent()
                && Double.isFinite(observed.getAsDouble())
                && Math.abs(observed.getAsDouble() - probeHp) <= VitalityCodec.MATCH_TOLERANCE;
    }

    private static Tag wrap32(int word, boolean byteArrayBacking) {
        return byteArrayBacking ? VitalityCodec.encodeBytes4(word, ByteOrder.BIG_ENDIAN) : IntTag.valueOf(word);
    }

    private static Tag wrap64(long word, boolean byteArrayBacking) {
        return byteArrayBacking ? VitalityCodec.encodeBytes8(word, ByteOrder.BIG_ENDIAN) : LongTag.valueOf(word);
    }
}
