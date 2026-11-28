package com.github.yimeng261.maidspell.utils.truedamage;

import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.Tag;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.OptionalDouble;

/**
 * Modular affine solver over the ring Z_{2^32} for carry-producing bit obfuscations:
 * {@code storedWord ≡ a * Float.floatToRawIntBits(health) + c (mod 2^32)}, with odd {@code a}.
 * <p>
 * Covers additive offsets ({@code a = 1}) and odd-multiplier linear congruential bit
 * encodings where arithmetic carries break GF(2) linearity. Uses Newton-Hensel lifting
 * to compute exact modular inverses mod {@code 2^32} and verifies every solution against
 * the active {@link VitalityOracle}.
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

            // 1. Direct modular additive hypothesis: x = y + offset (mod 2^32) -> check against oracle immediately!
            int additiveOffset = x0 - y0;
            VitalityCodec.ModularAffine32Codec additive =
                    new VitalityCodec.ModularAffine32Codec(1, 1, additiveOffset, bigEndian, byteArrayBacking);
            if (verifyCodec(additive, targetHealth, oracle)) {
                return new SolveOutcome(true, additive.encode(targetHealth), additive);
            }

            // 2. General odd-multiplier modular affine hypothesis: x = a * y + c (mod 2^32).
            // Obtain a second point (x1, y1) from history or via a small active word perturbation.
            VitalityCodec.ModularAffine32Codec affine = inferModularAffine(
                    x0, y0, bigEndian, byteArrayBacking, history, targetHealth, oracle);
            if (affine != null) {
                return new SolveOutcome(true, affine.encode(targetHealth), affine);
            }
        }
        return SolveOutcome.failed();
    }

    /** Computes the exact multiplicative inverse of an odd 32-bit integer modulo {@code 2^32} via Hensel lifting. */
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
        // First try any distinct historical sample.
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

        // Next actively probe small odd deltas in stored word space to recover a^{-1} = (y1 - y0) / (x1 - x0) mod 2^32.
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
        // Factor out common powers of two: dx = 2^tz * dxOdd, dy = 2^tz * dyOdd.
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
        // If tz == 0, mul is unique mod 2^32. If tz > 0 (unlikely for active probe with dx=1),
        // we only check the principal lift since oracle verification rejects any wrong upper bits.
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
