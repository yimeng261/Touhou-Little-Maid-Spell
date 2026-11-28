package com.github.yimeng261.maidspell.utils.truedamage;

import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for simplified basic passive codecs and active mathematical solvers:
 * GF(2)^32 / GF(2)^64 affine inversion, Z_{2^32} modular arithmetic, and Brent-Dekker root finding.
 */
class VitalityCodecAndPipelineTest {

    // ==================== Basic Passive Inference (Primitive Direct Only) ====================

    @Test
    void passiveInferenceMatchesOnlyDirectPrimitiveRepresentations() {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("directFloat", 250.5f);
        tag.put("rawBe", VitalityCodec.encodeBytes4(Float.floatToRawIntBits(250.5f), ByteOrder.BIG_ENDIAN));
        tag.put("rawLe", VitalityCodec.encodeBytes4(Float.floatToRawIntBits(250.5f), ByteOrder.LITTLE_ENDIAN));
        tag.put("decimalStr", StringTag.valueOf("250.5"));
        // Obfuscated / scaled entries must NOT be guessed by passive basic inference.
        tag.put("xorBe", VitalityCodec.encodeBytes4(Float.floatToRawIntBits(250.5f) ^ 4936, ByteOrder.BIG_ENDIAN));
        tag.putDouble("scaledRatio", 250.5D / 500.0D);

        List<VitalityCodec.BasicCandidate> candidates = VitalityCodec.inferBasicCandidates(
                List.of(new VitalityCodec.SnapshotSample(250.5f, tag)),
                false,
                Set.of());

        Set<String> matchedKeys = candidates.stream()
                .map(VitalityCodec.BasicCandidate::pathKey)
                .collect(java.util.stream.Collectors.toSet());

        assertTrue(matchedKeys.contains("directFloat"));
        assertTrue(matchedKeys.contains("rawBe"));
        assertTrue(matchedKeys.contains("rawLe"));
        assertTrue(matchedKeys.contains("decimalStr"));
        assertFalse(matchedKeys.contains("xorBe"), "Passive inference should not guess XOR combinations");
        assertFalse(matchedKeys.contains("scaledRatio"), "Passive inference should not guess affine combinations");
    }

    @Test
    void passiveInferenceExcludesRejectedDecoysAndIgnoredVanillaKeys() {
        CompoundTag s1 = new CompoundTag();
        s1.putFloat("Health", 200.0f);
        s1.putFloat("FallDistance", 200.0f);
        s1.putFloat("DecoyMirrorHP", 200.0f);
        CompoundTag nested1 = new CompoundTag();
        nested1.putFloat("RealHP", 200.0f);
        s1.put("CustomBoss", nested1);

        CompoundTag s2 = new CompoundTag();
        s2.putFloat("Health", 150.0f);
        s2.putFloat("FallDistance", 150.0f);
        s2.putFloat("DecoyMirrorHP", 150.0f);
        CompoundTag nested2 = new CompoundTag();
        nested2.putFloat("RealHP", 150.0f);
        s2.put("CustomBoss", nested2);

        List<VitalityCodec.BasicCandidate> candidates = VitalityCodec.inferBasicCandidates(
                List.of(
                        new VitalityCodec.SnapshotSample(200.0f, s1),
                        new VitalityCodec.SnapshotSample(150.0f, s2)),
                true,
                Set.of("DecoyMirrorHP"));

        assertEquals(1, candidates.size());
        assertEquals(List.of("CustomBoss", "RealHP"), candidates.get(0).leafPath());
    }

    // ==================== GF(2) Finite-Field Affine Solver ====================

    @Test
    void gf2SolverRecoversBigEndianXorFloatFromSingleSample() {
        int key = 4936;
        VitalityOracle oracle = tag -> {
            if (!(tag instanceof ByteArrayTag ba) || ba.getAsByteArray().length != 4) {
                return OptionalDouble.empty();
            }
            int word = ByteBuffer.wrap(ba.getAsByteArray()).order(ByteOrder.BIG_ENDIAN).getInt();
            float hp = Float.intBitsToFloat(word ^ key);
            return Float.isFinite(hp) ? OptionalDouble.of(hp) : OptionalDouble.empty();
        };

        Tag baseTag = VitalityCodec.encodeBytes4(Float.floatToRawIntBits(540.0f) ^ key, ByteOrder.BIG_ENDIAN);
        VitalityMathSolver.Result result = VitalityMathSolver.solveLeaf(baseTag, 540.0f, 100.125f, List.of(), oracle);

        assertEquals(VitalityMathSolver.Verdict.SOLVED, result.verdict());
        VitalityCodec.Gf2Affine32Codec codec = assertInstanceOf(VitalityCodec.Gf2Affine32Codec.class, result.codec());
        assertEquals(100.125f, (float) oracle.evaluate(result.solvedTag()).orElseThrow(), 1e-5f);

        // Reuse cached closed-form codec for arbitrary future values without further probing.
        for (float hp : new float[]{0.0f, 275.75f, 560.0f, -Float.MIN_VALUE}) {
            assertEquals(hp, (float) oracle.evaluate(codec.encode(hp)).orElseThrow(), 1e-5f);
        }
    }

    @Test
    void gf2SolverRecoversArbitraryCompoundRotationByteSwapGrayCodeAndXor() {
        // Compound invertible GF(2)^32 obfuscation never hardcoded anywhere:
        // y -> xor K1 -> rotateLeft 13 -> Gray encode (v ^ (v >>> 1)) -> byteSwap -> xor K2
        final int k1 = 0x5A3C19E7;
        final int k2 = 0x13579BDF;

        java.util.function.IntUnaryOperator encodeBits = y -> {
            int a = Integer.rotateLeft(y ^ k1, 13);
            int gray = a ^ (a >>> 1);
            return Integer.reverseBytes(gray) ^ k2;
        };
        java.util.function.IntUnaryOperator decodeBits = x -> {
            int gray = Integer.reverseBytes(x ^ k2);
            // Inverse Gray code over 32 bits.
            int a = gray;
            a ^= (a >>> 16);
            a ^= (a >>> 8);
            a ^= (a >>> 4);
            a ^= (a >>> 2);
            a ^= (a >>> 1);
            return Integer.rotateRight(a, 13) ^ k1;
        };

        VitalityOracle oracle = tag -> {
            if (!(tag instanceof ByteArrayTag ba) || ba.getAsByteArray().length != 4) {
                return OptionalDouble.empty();
            }
            int stored = ByteBuffer.wrap(ba.getAsByteArray()).order(ByteOrder.BIG_ENDIAN).getInt();
            float hp = Float.intBitsToFloat(decodeBits.applyAsInt(stored));
            return Float.isFinite(hp) ? OptionalDouble.of(hp) : OptionalDouble.empty();
        };

        Tag baseTag = VitalityCodec.encodeBytes4(encodeBits.applyAsInt(Float.floatToRawIntBits(320.25f)), ByteOrder.BIG_ENDIAN);
        VitalityMathSolver.Result result = VitalityMathSolver.solveLeaf(baseTag, 320.25f, 42.625f, List.of(), oracle);

        assertEquals(VitalityMathSolver.Verdict.SOLVED, result.verdict());
        VitalityCodec codec = result.codec();
        assertInstanceOf(VitalityCodec.Gf2Affine32Codec.class, codec);
        assertEquals(42.625f, (float) oracle.evaluate(result.solvedTag()).orElseThrow(), 1e-5f);
        assertEquals(0.0f, (float) oracle.evaluate(codec.encode(0.0f)).orElseThrow(), 1e-5f);
        assertEquals(999.875f, (float) oracle.evaluate(codec.encode(999.875f)).orElseThrow(), 1e-4f);
    }

    @Test
    void gf2SolverHandlesClampedNonNegativeHealthReader() {
        final int mask = 0x2468ACE1;
        VitalityOracle clampedOracle = tag -> {
            if (!(tag instanceof ByteArrayTag ba) || ba.getAsByteArray().length != 4) {
                return OptionalDouble.empty();
            }
            int stored = ByteBuffer.wrap(ba.getAsByteArray()).order(ByteOrder.BIG_ENDIAN).getInt();
            float raw = Float.intBitsToFloat(Integer.rotateRight(stored ^ mask, 7));
            if (!Float.isFinite(raw)) {
                return OptionalDouble.empty();
            }
            return OptionalDouble.of(Math.max(0.0f, raw));
        };

        int baseWord = Integer.rotateLeft(Float.floatToRawIntBits(180.0f), 7) ^ mask;
        Tag baseTag = VitalityCodec.encodeBytes4(baseWord, ByteOrder.BIG_ENDIAN);
        VitalityMathSolver.Result result = VitalityMathSolver.solveLeaf(baseTag, 180.0f, 35.5f, List.of(), clampedOracle);

        assertEquals(VitalityMathSolver.Verdict.SOLVED, result.verdict());
        assertEquals(35.5f, (float) clampedOracle.evaluate(result.solvedTag()).orElseThrow(), 1e-4f);
        assertEquals(0.0f, (float) clampedOracle.evaluate(result.codec().encode(0.0f)).orElseThrow(), 1e-4f);
    }

    @Test
    void gf2SolverRecovers64BitDoubleObfuscation() {
        final long key = 0x123456789ABCDEF0L;
        VitalityOracle oracle = tag -> {
            if (!(tag instanceof ByteArrayTag ba) || ba.getAsByteArray().length != 8) {
                return OptionalDouble.empty();
            }
            long stored = ByteBuffer.wrap(ba.getAsByteArray()).order(ByteOrder.BIG_ENDIAN).getLong();
            double hp = Double.longBitsToDouble(Long.rotateRight(stored, 19) ^ key);
            return Double.isFinite(hp) ? OptionalDouble.of(hp) : OptionalDouble.empty();
        };

        long baseWord = Long.rotateLeft(Double.doubleToRawLongBits(410.5D) ^ key, 19);
        Tag baseTag = VitalityCodec.encodeBytes8(baseWord, ByteOrder.BIG_ENDIAN);
        VitalityMathSolver.Result result = VitalityMathSolver.solveLeaf(baseTag, 410.5f, 88.25f, List.of(), oracle);

        assertEquals(VitalityMathSolver.Verdict.SOLVED, result.verdict());
        assertInstanceOf(VitalityCodec.Gf2Affine64Codec.class, result.codec());
        assertEquals(88.25D, oracle.evaluate(result.solvedTag()).orElseThrow(), 1e-5D);
    }

    // ==================== Z_{2^32} Modular Arithmetic Solver ====================

    @Test
    void modularSolverRecoversOddMultiplierLinearCongruentialBitObfuscation() {
        final int mul = 0x9E3779B1; // odd -> invertible mod 2^32
        final int invMul = ModularIntBitSolver.invertOddMod2Pow32(mul);
        assertEquals(1, mul * invMul);
        final int offset = 0x12345678;

        VitalityOracle oracle = tag -> {
            if (!(tag instanceof IntTag i)) {
                return OptionalDouble.empty();
            }
            int bits = invMul * (i.getAsInt() - offset);
            float hp = Float.intBitsToFloat(bits);
            return Float.isFinite(hp) ? OptionalDouble.of(hp) : OptionalDouble.empty();
        };

        Tag baseTag = IntTag.valueOf(mul * Float.floatToRawIntBits(250.375f) + offset);
        VitalityMathSolver.Result result = VitalityMathSolver.solveLeaf(baseTag, 250.375f, 64.125f, List.of(), oracle);

        assertEquals(VitalityMathSolver.Verdict.SOLVED, result.verdict());
        VitalityCodec.ModularAffine32Codec codec = assertInstanceOf(VitalityCodec.ModularAffine32Codec.class, result.codec());
        assertEquals(64.125f, (float) oracle.evaluate(result.solvedTag()).orElseThrow(), 1e-4f);
        assertEquals(0.0f, (float) oracle.evaluate(codec.encode(0.0f)).orElseThrow(), 1e-4f);
    }

    @Test
    void modularSolverRecoversLittleEndianByteArrayOffset() {
        final int offset = 0x00123456;
        VitalityOracle oracle = tag -> {
            if (!(tag instanceof ByteArrayTag ba) || ba.getAsByteArray().length != 4) {
                return OptionalDouble.empty();
            }
            int stored = ByteBuffer.wrap(ba.getAsByteArray()).order(ByteOrder.LITTLE_ENDIAN).getInt();
            float hp = Float.intBitsToFloat(stored - offset);
            return Float.isFinite(hp) ? OptionalDouble.of(hp) : OptionalDouble.empty();
        };

        Tag baseTag = VitalityCodec.encodeBytes4(Float.floatToRawIntBits(300.0f) + offset, ByteOrder.LITTLE_ENDIAN);
        VitalityMathSolver.Result result = VitalityMathSolver.solveLeaf(baseTag, 300.0f, 12.75f, List.of(), oracle);

        assertEquals(VitalityMathSolver.Verdict.SOLVED, result.verdict());
        assertInstanceOf(VitalityCodec.ModularAffine32Codec.class, result.codec());
        assertEquals(12.75f, (float) oracle.evaluate(result.solvedTag()).orElseThrow(), 1e-4f);
    }

    // ==================== Continuous / Nonlinear Brent Root Solver ====================

    @Test
    void rootSolverPromotesArbitraryLinearModelToClosedForm() {
        // Inverted damage counter: storedDamage = 1000 - 2.5 * health  <=>  health = (1000 - stored) / 2.5
        VitalityOracle oracle = tag -> {
            OptionalDouble z = VitalityCodec.extractNumericValue(tag);
            return z.isPresent() ? OptionalDouble.of((1000.0D - z.getAsDouble()) / 2.5D) : OptionalDouble.empty();
        };

        Tag baseTag = DoubleTag.valueOf(1000.0D - 2.5D * 300.0D);
        VitalityMathSolver.Result result = VitalityMathSolver.solveLeaf(baseTag, 300.0f, 75.5f, List.of(), oracle);

        assertEquals(VitalityMathSolver.Verdict.SOLVED, result.verdict());
        VitalityCodec.LinearNumericCodec codec = assertInstanceOf(VitalityCodec.LinearNumericCodec.class, result.codec());
        assertEquals(75.5D, oracle.evaluate(result.solvedTag()).orElseThrow(), 1e-3D);
        assertEquals(0.0D, oracle.evaluate(codec.encode(0.0f)).orElseThrow(), 1e-3D);
    }

    @Test
    void rootSolverSolvesNonlinearMonotonicCurvesViaBrent() {
        // Nonlinear curve: health = 10 * sqrt(max(0, z))  (undefined for z < 0)
        VitalityOracle sqrtOracle = tag -> {
            OptionalDouble z = VitalityCodec.extractNumericValue(tag);
            if (z.isEmpty() || z.getAsDouble() < 0.0D) {
                return OptionalDouble.empty();
            }
            return OptionalDouble.of(10.0D * Math.sqrt(z.getAsDouble()));
        };

        Tag baseTag = DoubleTag.valueOf(400.0D); // health = 200.0
        VitalityMathSolver.Result result = VitalityMathSolver.solveLeaf(baseTag, 200.0f, 55.0f, List.of(), sqrtOracle);

        assertEquals(VitalityMathSolver.Verdict.SOLVED, result.verdict());
        assertInstanceOf(VitalityCodec.DynamicRootCodec.class, result.codec());
        assertFalse(result.codec().isClosedForm());
        assertEquals(55.0D, sqrtOracle.evaluate(result.solvedTag()).orElseThrow(), VitalityCodec.MATCH_TOLERANCE);

        // Logarithmic curve: health = 100 * ln(1 + z)
        VitalityOracle logOracle = tag -> {
            OptionalDouble z = VitalityCodec.extractNumericValue(tag);
            if (z.isEmpty() || z.getAsDouble() <= -1.0D) {
                return OptionalDouble.empty();
            }
            return OptionalDouble.of(100.0D * Math.log1p(z.getAsDouble()));
        };
        double zStart = Math.expm1(2.5D); // health = 250.0
        VitalityMathSolver.Result logResult = VitalityMathSolver.solveLeaf(DoubleTag.valueOf(zStart), 250.0f, 90.0f, List.of(), logOracle);
        assertEquals(VitalityMathSolver.Verdict.SOLVED, logResult.verdict());
        assertEquals(90.0D, logOracle.evaluate(logResult.solvedTag()).orElseThrow(), VitalityCodec.MATCH_TOLERANCE);
    }

    @Test
    void mathSolverRejectsZeroInfluenceDecoyLeaves() {
        VitalityOracle constantOracle = tag -> OptionalDouble.of(500.0D);

        VitalityMathSolver.Result byteDecoy = VitalityMathSolver.solveLeaf(
                new ByteArrayTag(new byte[]{1, 2, 3, 4}), 500.0f, 100.0f, List.of(), constantOracle);
        assertEquals(VitalityMathSolver.Verdict.NO_INFLUENCE, byteDecoy.verdict());

        VitalityMathSolver.Result floatDecoy = VitalityMathSolver.solveLeaf(
                FloatTag.valueOf(500.0f), 500.0f, 100.0f, List.of(), constantOracle);
        assertEquals(VitalityMathSolver.Verdict.NO_INFLUENCE, floatDecoy.verdict());
    }

    // ==================== Utilities ====================

    @Test
    void patchLeafCopyDoesNotMutateOriginalAndPreservesSiblings() {
        CompoundTag root = new CompoundTag();
        CompoundTag sub = new CompoundTag();
        sub.putFloat("hp", 100.0f);
        sub.putString("phase", "second");
        root.put("state", sub);
        root.putInt("unrelated", 42);

        CompoundTag patched = VitalityCodec.patchLeafCopy(root, List.of("state", "hp"), FloatTag.valueOf(25.0f));
        assertNotNull(patched);
        assertEquals(100.0f, root.getCompound("state").getFloat("hp"));
        assertEquals(25.0f, patched.getCompound("state").getFloat("hp"));
        assertEquals("second", patched.getCompound("state").getString("phase"));
        assertEquals(42, patched.getInt("unrelated"));
    }

    @Test
    void computeSyncUndershootIsStrictlyLowerAndFinite() {
        float underPos = VitalityMutationEngine.computeSyncUndershoot(100.0f);
        assertTrue(Float.isFinite(underPos));
        assertTrue(underPos < 100.0f && underPos > 99.99f);

        float underZero = VitalityMutationEngine.computeSyncUndershoot(0.0f);
        assertTrue(Float.isFinite(underZero));
        assertTrue(underZero < 0.0f);
        assertTrue(Math.abs(underZero) <= VitalityCodec.MATCH_TOLERANCE);
    }
}
