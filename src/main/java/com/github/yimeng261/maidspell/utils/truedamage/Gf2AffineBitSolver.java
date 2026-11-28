package com.github.yimeng261.maidspell.utils.truedamage;

import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;

import java.nio.ByteOrder;
import java.util.OptionalDouble;

/**
 * 二元有限域 GF(2)^32 与 GF(2)^64 上的主动差分仿射求解器。
 * <p>
 * 把由字节序置换、任意循环移位、位反转、格雷码与异或掩码组合成的 32 / 64 位混淆统一看作
 * 一个可逆仿射映射 {@code y = M * x ^ d}：{@code x} 是存储的位向量，{@code y} 是
 * {@code entity.getHealth()} 的 IEEE-754 位向量。
 * <p>
 * 对事务化的 {@link VitalityOracle} 做 {@code n} 次单比特翻转探测即可还原整个雅可比矩阵 {@code M}，
 * 在 GF(2) 上用 Gauss-Jordan 消元求逆，经预言机验证后返回可复用的 O(1) 闭式编解码。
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

    /** 对 4 字节 {@link ByteArrayTag} 或 {@link IntTag} 求解 32 位 GF(2) 仿射模型。 */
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
                // 可能是被截断的符号位（如 Math.max(0, decode(x))）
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

        // 从 x0 翻转得到 NaN/无穷的位，换用有限的平移基点 x0 ^ (1 << safeShiftBit) 重测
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

        // 先直接求逆；矩阵奇异且恰有一个被截到 0 的位时，按符号位补全再试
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

    /** 对 8 字节 {@link ByteArrayTag} 或 {@link LongTag} 求解 64 位 GF(2) 仿射模型。 */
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

    // ==================== GF(2) 线性代数基础运算 ====================

    /** 在 GF(2)^32 上计算 {@code M * x}，{@code rows[r]} 以位掩码存第 {@code r} 行。 */
    public static int multiply32(int[] rows, int x) {
        int out = 0;
        for (int r = 0; r < 32; r++) {
            if ((Integer.bitCount(rows[r] & x) & 1) != 0) {
                out |= (1 << r);
            }
        }
        return out;
    }

    /** 在 GF(2)^64 上计算 {@code M * x}，{@code rows[r]} 以位掩码存第 {@code r} 行。 */
    public static long multiply64(long[] rows, long x) {
        long out = 0L;
        for (int r = 0; r < 64; r++) {
            if ((Long.bitCount(rows[r] & x) & 1) != 0) {
                out |= (1L << r);
            }
        }
        return out;
    }

    /** 把 32 个列向量 {@code col[j] = M * e_j} 转成按行存放的位掩码 {@code rows[r]}。 */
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

    /** 把 64 个列向量 {@code col[j] = M * e_j} 转成按行存放的位掩码 {@code rows[r]}。 */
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

    /** 在 GF(2) 上用 Gauss-Jordan 消元求 32x32 行主序矩阵的逆，奇异时返回 {@code null}。 */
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

    /** 在 GF(2) 上用 Gauss-Jordan 消元求 64x64 行主序矩阵的逆，奇异时返回 {@code null}。 */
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

    // ==================== 验证辅助 ====================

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

        // 在目标血量和一个独立的带小数校验点上各验证一次，排除非线性函数的偶然吻合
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
