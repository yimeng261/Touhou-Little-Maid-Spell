package com.github.yimeng261.maidspell.utils.truedamage;

import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.Tag;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.OptionalDouble;

/**
 * 环 Z_{2^32} 上的模仿射求解器，处理会产生进位的位混淆：
 * {@code storedWord ≡ a * Float.floatToRawIntBits(health) + c (mod 2^32)}，其中 {@code a} 为奇数。
 * <p>
 * 覆盖加法偏移（{@code a = 1}）与奇数乘子的线性同余编码，这类编码的进位破坏了 GF(2) 线性。
 * 用 Newton-Hensel 提升求模 {@code 2^32} 的精确逆元，每个解都经 {@link VitalityOracle} 实测验证。
 */
public final class ModularIntBitSolver {

    private ModularIntBitSolver() {
    }

    public record SolveOutcome(boolean solved, Tag solvedTag, VitalityCodec.ModularAffine32Codec codec) {
        static SolveOutcome failed() {
            return new SolveOutcome(false, null, null);
        }
    }

    public static SolveOutcome solve32(
            Tag baseTag,
            float baseHealth,
            float targetHealth,
            List<VitalityCodec.ObservedTagSample> history,
            VitalityOracle oracle) {
        boolean byteArrayBacking = baseTag instanceof ByteArrayTag;
        if (!byteArrayBacking && !(baseTag instanceof IntTag)) {
            return SolveOutcome.failed();
        }
        if (byteArrayBacking && ((ByteArrayTag) baseTag).getAsByteArray().length != 4) {
            return SolveOutcome.failed();
        }
        if (!Float.isFinite(baseHealth) || !Float.isFinite(targetHealth)) {
            return SolveOutcome.failed();
        }

        boolean[] endianOrders = byteArrayBacking ? new boolean[]{true, false} : new boolean[]{true};
        for (boolean bigEndian : endianOrders) {
            Integer x0 = readWord32(baseTag, bigEndian, byteArrayBacking);
            if (x0 == null) {
                continue;
            }
            int y0 = Float.floatToRawIntBits(baseHealth);

            // 1. 纯加法偏移假设 x = y + offset (mod 2^32)，直接拿预言机验证
            int additiveOffset = x0 - y0;
            VitalityCodec.ModularAffine32Codec additive =
                    new VitalityCodec.ModularAffine32Codec(1, 1, additiveOffset, bigEndian, byteArrayBacking);
            if (verifyCodec(additive, targetHealth, oracle)) {
                return new SolveOutcome(true, additive.encode(targetHealth), additive);
            }

            // 2. 一般奇数乘子模仿射假设 x = a * y + c (mod 2^32)；
            // 第二个点 (x1, y1) 取自历史样本，或对存储字做小幅主动扰动得到
            VitalityCodec.ModularAffine32Codec affine = inferModularAffine(
                    x0, y0, bigEndian, byteArrayBacking, history, targetHealth, oracle);
            if (affine != null) {
                return new SolveOutcome(true, affine.encode(targetHealth), affine);
            }
        }
        return SolveOutcome.failed();
    }

    /** 用 Hensel 提升求 32 位奇数模 {@code 2^32} 的精确乘法逆元。 */
    public static int invertOddMod2Pow32(int oddValue) {
        if ((oddValue & 1) == 0) {
            throw new IllegalArgumentException("Modular inverse mod 2^32 requires an odd multiplier: " + oddValue);
        }
        int inv = 1;
        for (int i = 0; i < 5; i++) {
            inv *= 2 - oddValue * inv;
        }
        return inv;
    }

    private static VitalityCodec.ModularAffine32Codec inferModularAffine(
            int x0,
            int y0,
            boolean bigEndian,
            boolean byteArrayBacking,
            List<VitalityCodec.ObservedTagSample> history,
            float targetHealth,
            VitalityOracle oracle) {
        // 先试历史样本里血量不同的点
        if (history != null) {
            for (VitalityCodec.ObservedTagSample sample : history) {
                Integer x1 = readWord32(sample.tag(), bigEndian, byteArrayBacking);
                if (x1 == null) {
                    continue;
                }
                int y1 = Float.floatToRawIntBits(sample.observedHealth());
                VitalityCodec.ModularAffine32Codec candidate = solveFromPair(x0, y0, x1, y1, bigEndian, byteArrayBacking, targetHealth, oracle);
                if (candidate != null) {
                    return candidate;
                }
            }
        }

        // 再在存储字空间里主动试几个小的奇数增量，求 a^{-1} = (y1 - y0) / (x1 - x0) mod 2^32
        int[] probeDeltas = new int[]{1, -1, 3, 257, 65537};
        for (int dx : probeDeltas) {
            int x1 = x0 + dx;
            OptionalDouble read = oracle.evaluate(wrapWord32(x1, bigEndian, byteArrayBacking));
            if (read.isEmpty() || !Float.isFinite((float) read.getAsDouble())) {
                continue;
            }
            int y1 = Float.floatToRawIntBits((float) read.getAsDouble());
            VitalityCodec.ModularAffine32Codec candidate = solveFromPair(x0, y0, x1, y1, bigEndian, byteArrayBacking, targetHealth, oracle);
            if (candidate != null) {
                return candidate;
            }
        }
        return null;
    }

    private static VitalityCodec.ModularAffine32Codec solveFromPair(
            int x0,
            int y0,
            int x1,
            int y1,
            boolean bigEndian,
            boolean byteArrayBacking,
            float targetHealth,
            VitalityOracle oracle) {
        int dx = x1 - x0;
        int dy = y1 - y0;
        if (dx == 0 || dy == 0) {
            return null;
        }
        // 提出公共的 2 的幂：dx = 2^tz * dxOdd，dy = 2^tz * dyOdd
        int tzX = Integer.numberOfTrailingZeros(dx);
        int tzY = Integer.numberOfTrailingZeros(dy);
        if (tzX != tzY) {
            return null;
        }
        int dxOdd = dx >>> tzX;
        int dyOdd = dy >>> tzY;
        if ((dxOdd & 1) == 0 || (dyOdd & 1) == 0) {
            return null;
        }
        // tz == 0 时 mul 在模 2^32 下唯一；tz > 0（主动探测用 dx=1 时很少出现）只试主提升，
        // 高位错了会被预言机验证拒掉
        int mul = dxOdd * invertOddMod2Pow32(dyOdd);
        if ((mul & 1) == 0) {
            return null;
        }
        int invMul = invertOddMod2Pow32(mul);
        int offset = x0 - mul * y0;
        VitalityCodec.ModularAffine32Codec codec =
                new VitalityCodec.ModularAffine32Codec(mul, invMul, offset, bigEndian, byteArrayBacking);
        return verifyCodec(codec, targetHealth, oracle) ? codec : null;
    }

    private static boolean verifyCodec(
            VitalityCodec.ModularAffine32Codec codec,
            float targetHealth,
            VitalityOracle oracle) {
        OptionalDouble targetRead = oracle.evaluate(codec.encode(targetHealth));
        if (targetRead.isEmpty() || !Double.isFinite(targetRead.getAsDouble())
                || Math.abs(targetRead.getAsDouble() - targetHealth) > VitalityCodec.MATCH_TOLERANCE) {
            return false;
        }
        float checkHp = targetHealth > 1.0f ? (targetHealth * 0.5f + 0.125f) : 13.375f;
        OptionalDouble checkRead = oracle.evaluate(codec.encode(checkHp));
        return checkRead.isPresent()
                && Double.isFinite(checkRead.getAsDouble())
                && Math.abs(checkRead.getAsDouble() - checkHp) <= VitalityCodec.MATCH_TOLERANCE;
    }

    private static Integer readWord32(Tag tag, boolean bigEndian, boolean byteArrayBacking) {
        if (byteArrayBacking) {
            if (tag instanceof ByteArrayTag ba && ba.getAsByteArray().length == 4) {
                return ByteBuffer.wrap(ba.getAsByteArray())
                        .order(bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN)
                        .getInt();
            }
            return null;
        }
        return tag instanceof IntTag i ? i.getAsInt() : null;
    }

    private static Tag wrapWord32(int word, boolean bigEndian, boolean byteArrayBacking) {
        if (!byteArrayBacking) {
            return IntTag.valueOf(word);
        }
        return VitalityCodec.encodeBytes4(word, bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
    }
}
