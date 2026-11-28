package com.github.yimeng261.maidspell.utils.truedamage;

import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;

/**
 * NBT leaf vitality codec abstraction and basic-type passive recognizer.
 * <p>
 * Passive inference intentionally only matches direct, uncombined primitive representations
 * (direct numeric tags, raw IEEE-754 4/8-byte arrays, and decimal numeric strings).
 * Any obfuscated, transformed, or nonlinear representation is handled by the active
 * mathematical solvers ({@link Gf2AffineBitSolver}, {@link ModularIntBitSolver},
 * {@link ContinuousRootSolver}) which produce closed-form or dynamic codec instances.
 */
public sealed interface VitalityCodec permits
        VitalityCodec.BasicCodec,
        VitalityCodec.Gf2Affine32Codec,
        VitalityCodec.Gf2Affine64Codec,
        VitalityCodec.ModularAffine32Codec,
        VitalityCodec.LinearNumericCodec,
        VitalityCodec.DynamicRootCodec {

    float MATCH_TOLERANCE = 0.01f;
    int MAX_NBT_DEPTH = 12;
    int MAX_LEAVES_PER_SNAPSHOT = 512;

    /** Standard Minecraft entity root keys that are never authoritative custom health storage. */
    Set<String> IGNORED_ENTITY_ROOT_KEYS = Set.of(
            "Pos", "Motion", "Rotation", "UUID", "FallDistance", "Fire", "Air",
            "OnGround", "Invulnerable", "PortalCooldown", "Passengers", "Tags",
            "HurtTime", "HurtByTimestamp", "DeathTime", "AbsorptionAmount",
            "FallFlying", "SleepingX", "SleepingY", "SleepingZ", "Brain",
            "Attributes", "ActiveEffects", "ArmorItems", "HandItems",
            "ArmorDropChances", "HandDropChances", "PersistenceRequired",
            "LeftHanded", "NoAI", "NoGravity", "Silent", "Glowing", "TicksFrozen",
            "Age", "ForcedAge", "InLove", "LoveCause", "AngerTime", "AngryAt",
            "Health"
    );

    /** Whether this codec computes the encoded tag in O(1) without calling an oracle. */
    default boolean isClosedForm() {
        return true;
    }

    /** Encodes {@code health} into an NBT leaf tag (for closed-form codecs). */
    Tag encode(float health);

    /** Decodes an NBT leaf tag into a health value, if supported. */
    OptionalDouble decode(Tag tag);

    String describe();

    // ==================== Basic Direct Primitive Codecs (Passive Path) ====================

    enum BasicKind {
        DIRECT_FLOAT(100),
        DIRECT_DOUBLE(95),
        RAW_BYTES_FLOAT_BE(90),
        RAW_BYTES_FLOAT_LE(89),
        RAW_BYTES_DOUBLE_BE(88),
        RAW_BYTES_DOUBLE_LE(87),
        DIRECT_INT(65),
        DIRECT_SHORT(60),
        DECIMAL_STRING(50);

        private final int priority;

        BasicKind(int priority) {
            this.priority = priority;
        }

        public int priority() {
            return priority;
        }
    }

    record BasicCodec(BasicKind kind) implements VitalityCodec {
        public BasicCodec {
            Objects.requireNonNull(kind, "kind");
        }

        @Override
        public Tag encode(float health) {
            return switch (kind) {
                case DIRECT_FLOAT -> FloatTag.valueOf(health);
                case DIRECT_DOUBLE -> DoubleTag.valueOf(health);
                case RAW_BYTES_FLOAT_BE -> encodeBytes4(Float.floatToRawIntBits(health), ByteOrder.BIG_ENDIAN);
                case RAW_BYTES_FLOAT_LE -> encodeBytes4(Float.floatToRawIntBits(health), ByteOrder.LITTLE_ENDIAN);
                case RAW_BYTES_DOUBLE_BE -> encodeBytes8(Double.doubleToRawLongBits(health), ByteOrder.BIG_ENDIAN);
                case RAW_BYTES_DOUBLE_LE -> encodeBytes8(Double.doubleToRawLongBits(health), ByteOrder.LITTLE_ENDIAN);
                case DIRECT_INT -> IntTag.valueOf(Math.round(health));
                case DIRECT_SHORT -> ShortTag.valueOf((short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(health))));
                case DECIMAL_STRING -> StringTag.valueOf(Float.toString(health));
            };
        }

        @Override
        public OptionalDouble decode(Tag tag) {
            if (tag == null) {
                return OptionalDouble.empty();
            }
            return switch (kind) {
                case DIRECT_FLOAT -> tag instanceof FloatTag f ? finite(f.getAsFloat()) : OptionalDouble.empty();
                case DIRECT_DOUBLE -> tag instanceof DoubleTag d ? finite(d.getAsDouble()) : OptionalDouble.empty();
                case RAW_BYTES_FLOAT_BE -> decodeRawFloatBytes(tag, ByteOrder.BIG_ENDIAN);
                case RAW_BYTES_FLOAT_LE -> decodeRawFloatBytes(tag, ByteOrder.LITTLE_ENDIAN);
                case RAW_BYTES_DOUBLE_BE -> decodeRawDoubleBytes(tag, ByteOrder.BIG_ENDIAN);
                case RAW_BYTES_DOUBLE_LE -> decodeRawDoubleBytes(tag, ByteOrder.LITTLE_ENDIAN);
                case DIRECT_INT -> tag instanceof IntTag i ? OptionalDouble.of(i.getAsInt()) : OptionalDouble.empty();
                case DIRECT_SHORT -> tag instanceof ShortTag s ? OptionalDouble.of(s.getAsShort()) : OptionalDouble.empty();
                case DECIMAL_STRING -> decodeDecimalString(tag);
            };
        }

        @Override
        public String describe() {
            return kind.name();
        }
    }

    // ==================== Mathematically Solved Algebraic Codecs ====================

    /**
     * Closed-form 32-bit affine transformation over GF(2):
     * {@code y = M * x ^ outputBias  <=>  x = invM * (y ^ outputBias)},
     * where {@code y = Float.floatToRawIntBits(health)}.
     * Unifies arbitrary byte permutations, bit rotations, bit reversals, Gray codes, and XOR masks.
     */
    final class Gf2Affine32Codec implements VitalityCodec {
        private final int[] forwardRows;
        private final int[] inverseRows;
        private final int outputBias;
        private final boolean byteArrayBacking;

        public Gf2Affine32Codec(int[] forwardRows, int[] inverseRows, int outputBias, boolean byteArrayBacking) {
            if (forwardRows == null || forwardRows.length != 32 || inverseRows == null || inverseRows.length != 32) {
                throw new IllegalArgumentException("GF(2)^32 codec requires 32x32 matrices");
            }
            this.forwardRows = forwardRows.clone();
            this.inverseRows = inverseRows.clone();
            this.outputBias = outputBias;
            this.byteArrayBacking = byteArrayBacking;
        }

        public boolean byteArrayBacking() {
            return byteArrayBacking;
        }

        public int outputBias() {
            return outputBias;
        }

        public int encodeBits(float health) {
            int y = Float.floatToRawIntBits(health);
            return Gf2AffineBitSolver.multiply32(inverseRows, y ^ outputBias);
        }

        public float decodeBits(int x) {
            int y = Gf2AffineBitSolver.multiply32(forwardRows, x) ^ outputBias;
            return Float.intBitsToFloat(y);
        }

        @Override
        public Tag encode(float health) {
            int x = encodeBits(health);
            return byteArrayBacking ? encodeBytes4(x, ByteOrder.BIG_ENDIAN) : IntTag.valueOf(x);
        }

        @Override
        public OptionalDouble decode(Tag tag) {
            Integer x = extractRawInt32(tag, byteArrayBacking);
            return x == null ? OptionalDouble.empty() : finite(decodeBits(x));
        }

        @Override
        public String describe() {
            return "GF2_AFFINE_32(" + (byteArrayBacking ? "byte[4]" : "int") + ",bias=0x"
                    + Integer.toHexString(outputBias) + ")";
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Gf2Affine32Codec other)) return false;
            return outputBias == other.outputBias
                    && byteArrayBacking == other.byteArrayBacking
                    && Arrays.equals(forwardRows, other.forwardRows)
                    && Arrays.equals(inverseRows, other.inverseRows);
        }

        @Override
        public int hashCode() {
            int result = Objects.hash(outputBias, byteArrayBacking);
            result = 31 * result + Arrays.hashCode(forwardRows);
            result = 31 * result + Arrays.hashCode(inverseRows);
            return result;
        }
    }

    /**
     * Closed-form 64-bit affine transformation over GF(2) targeting IEEE-754 double bits.
     */
    final class Gf2Affine64Codec implements VitalityCodec {
        private final long[] forwardRows;
        private final long[] inverseRows;
        private final long outputBias;
        private final boolean byteArrayBacking;

        public Gf2Affine64Codec(long[] forwardRows, long[] inverseRows, long outputBias, boolean byteArrayBacking) {
            if (forwardRows == null || forwardRows.length != 64 || inverseRows == null || inverseRows.length != 64) {
                throw new IllegalArgumentException("GF(2)^64 codec requires 64x64 matrices");
            }
            this.forwardRows = forwardRows.clone();
            this.inverseRows = inverseRows.clone();
            this.outputBias = outputBias;
            this.byteArrayBacking = byteArrayBacking;
        }

        public long encodeBits(float health) {
            long y = Double.doubleToRawLongBits(health);
            return Gf2AffineBitSolver.multiply64(inverseRows, y ^ outputBias);
        }

        public double decodeBits(long x) {
            long y = Gf2AffineBitSolver.multiply64(forwardRows, x) ^ outputBias;
            return Double.longBitsToDouble(y);
        }

        @Override
        public Tag encode(float health) {
            long x = encodeBits(health);
            return byteArrayBacking ? encodeBytes8(x, ByteOrder.BIG_ENDIAN) : LongTag.valueOf(x);
        }

        @Override
        public OptionalDouble decode(Tag tag) {
            Long x = extractRawInt64(tag, byteArrayBacking);
            return x == null ? OptionalDouble.empty() : finite(decodeBits(x));
        }

        @Override
        public String describe() {
            return "GF2_AFFINE_64(" + (byteArrayBacking ? "byte[8]" : "long") + ",bias=0x"
                    + Long.toHexString(outputBias) + ")";
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Gf2Affine64Codec other)) return false;
            return outputBias == other.outputBias
                    && byteArrayBacking == other.byteArrayBacking
                    && Arrays.equals(forwardRows, other.forwardRows)
                    && Arrays.equals(inverseRows, other.inverseRows);
        }

        @Override
        public int hashCode() {
            int result = Objects.hash(outputBias, byteArrayBacking);
            result = 31 * result + Arrays.hashCode(forwardRows);
            result = 31 * result + Arrays.hashCode(inverseRows);
            return result;
        }
    }

    /**
     * Closed-form modular affine codec over Z_{2^32}:
     * {@code rawWord = mul * Float.floatToRawIntBits(health) + add (mod 2^32)},
     * where {@code mul} is odd (invertible mod 2^32).
     */
    record ModularAffine32Codec(
            int multiplier,
            int inverseMultiplier,
            int offset,
            boolean bigEndian,
            boolean byteArrayBacking) implements VitalityCodec {

        @Override
        public Tag encode(float health) {
            int bits = Float.floatToRawIntBits(health);
            int word = multiplier * bits + offset;
            if (!byteArrayBacking) {
                return IntTag.valueOf(word);
            }
            return encodeBytes4(word, bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
        }

        @Override
        public OptionalDouble decode(Tag tag) {
            Integer word;
            if (byteArrayBacking) {
                if (!(tag instanceof ByteArrayTag ba) || ba.getAsByteArray().length != 4) {
                    return OptionalDouble.empty();
                }
                word = ByteBuffer.wrap(ba.getAsByteArray())
                        .order(bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN)
                        .getInt();
            } else if (tag instanceof IntTag i) {
                word = i.getAsInt();
            } else {
                return OptionalDouble.empty();
            }
            int bits = inverseMultiplier * (word - offset);
            return finite(Float.intBitsToFloat(bits));
        }

        @Override
        public String describe() {
            return "MODULAR_AFFINE_32(" + (byteArrayBacking ? (bigEndian ? "BE[4]" : "LE[4]") : "int")
                    + ",mul=" + multiplier + ",off=" + offset + ")";
        }
    }

    /**
     * Closed-form linear numeric model promoted from secant root-finding:
     * {@code stored = slope * health + intercept}.
     */
    record LinearNumericCodec(double slope, double intercept, byte tagTypeId) implements VitalityCodec {
        @Override
        public Tag encode(float health) {
            double stored = slope * health + intercept;
            return encodeNumericForTagType(stored, tagTypeId);
        }

        @Override
        public OptionalDouble decode(Tag tag) {
            if (Math.abs(slope) < 1e-12D) {
                return OptionalDouble.empty();
            }
            OptionalDouble raw = extractNumericValue(tag);
            if (raw.isEmpty()) {
                return OptionalDouble.empty();
            }
            return finite((raw.getAsDouble() - intercept) / slope);
        }

        @Override
        public String describe() {
            return String.format("LINEAR_NUMERIC(type=%d,slope=%.6f,intercept=%.6f)", tagTypeId, slope, intercept);
        }
    }

    /**
     * Marker codec for arbitrary nonlinear monotonic fields solved on demand via
     * {@link ContinuousRootSolver} (Brent's method) without requiring a closed formula.
     */
    record DynamicRootCodec(byte tagTypeId) implements VitalityCodec {
        @Override
        public boolean isClosedForm() {
            return false;
        }

        @Override
        public Tag encode(float health) {
            throw new UnsupportedOperationException("DynamicRootCodec requires an active oracle via ContinuousRootSolver");
        }

        @Override
        public OptionalDouble decode(Tag tag) {
            return OptionalDouble.empty();
        }

        @Override
        public String describe() {
            return "DYNAMIC_BRENT_ROOT(type=" + tagTypeId + ")";
        }
    }

    // ==================== Passive Basic Recognition & Snapshot Utilities ====================

    record SnapshotSample(float observedHealth, CompoundTag rootTag) {
    }

    record BasicCandidate(List<String> leafPath, BasicCodec codec, int matchedSamples, boolean appearedAfterChange) {
        public String pathKey() {
            return String.join(".", leafPath);
        }
    }

    /**
     * Candidate leaf descriptor for active mathematical solving, ranked by evidence of
     * change/appearance across observed health samples.
     */
    record ActiveLeafCandidate(
            List<String> leafPath,
            Tag latestTag,
            float latestHealth,
            List<ObservedTagSample> history,
            boolean changedAcrossSamples,
            boolean appearedAfterChange) {

        public String pathKey() {
            return String.join(".", leafPath);
        }
    }

    record ObservedTagSample(float observedHealth, Tag tag) {
    }

    /**
     * Passive fast-path inference limited strictly to uncombined basic representations
     * (direct numeric tags, raw IEEE-754 byte arrays, and plain decimal strings).
     */
    static List<BasicCandidate> inferBasicCandidates(
            List<SnapshotSample> samples,
            boolean filterEntityRootKeys,
            Set<String> rejectedPathKeys) {
        PreparedSamples prepared = prepareSamples(samples, filterEntityRootKeys);
        if (prepared.validSamples.isEmpty()) {
            return List.of();
        }

        List<BasicCandidate> candidates = new ArrayList<>();
        for (List<String> path : prepared.allPaths) {
            String pathKey = String.join(".", path);
            if (rejectedPathKeys != null && rejectedPathKeys.contains(pathKey)) {
                continue;
            }
            LeafTimeline timeline = extractTimeline(prepared, path);
            if (timeline.distinctByHealth.isEmpty()) {
                continue;
            }
            if (timeline.distinctByHealth.size() >= 2 && allTagsEqual(timeline.distinctByHealth)) {
                continue;
            }

            List<BasicCodec> matched = matchBasicCodecs(timeline.distinctByHealth);
            for (BasicCodec codec : matched) {
                candidates.add(new BasicCandidate(
                        List.copyOf(path),
                        codec,
                        timeline.distinctByHealth.size(),
                        timeline.missingInSome));
            }
        }

        candidates.sort(Comparator
                .comparingInt(BasicCandidate::matchedSamples).reversed()
                .thenComparingInt(c -> c.codec().kind().priority()).reversed()
                .thenComparing(Comparator.comparing(BasicCandidate::appearedAfterChange).reversed())
                .thenComparingInt(c -> c.leafPath().size()));
        return candidates;
    }

    /**
     * Extracts ranked candidate leaves for active mathematical solving.
     * <p>
     * Leaves that appeared after initial health or changed across health readings are ranked first;
     * static leaves that stayed identical across >=2 distinct health samples are filtered out.
     */
    static List<ActiveLeafCandidate> collectActiveSolverLeaves(
            List<SnapshotSample> samples,
            boolean filterEntityRootKeys,
            Set<String> rejectedPathKeys) {
        PreparedSamples prepared = prepareSamples(samples, filterEntityRootKeys);
        if (prepared.validSamples.isEmpty()) {
            return List.of();
        }

        int lastIdx = prepared.validSamples.size() - 1;
        Map<List<String>, Tag> latestMap = prepared.flattened.get(lastIdx);
        float latestHealth = prepared.validSamples.get(lastIdx).observedHealth();

        List<ActiveLeafCandidate> candidates = new ArrayList<>();
        for (Map.Entry<List<String>, Tag> entry : latestMap.entrySet()) {
            List<String> path = entry.getKey();
            String pathKey = String.join(".", path);
            if (rejectedPathKeys != null && rejectedPathKeys.contains(pathKey)) {
                continue;
            }
            LeafTimeline timeline = extractTimeline(prepared, path);
            if (timeline.distinctByHealth.isEmpty()) {
                continue;
            }
            boolean changed = timeline.distinctByHealth.size() >= 2 && !allTagsEqual(timeline.distinctByHealth);
            if (timeline.distinctByHealth.size() >= 2 && !changed) {
                // Identical value across two distinct health points -> unrelated constant/noise field.
                continue;
            }
            candidates.add(new ActiveLeafCandidate(
                    List.copyOf(path),
                    entry.getValue().copy(),
                    latestHealth,
                    List.copyOf(timeline.distinctByHealth),
                    changed,
                    timeline.missingInSome));
        }

        candidates.sort(Comparator
                .comparing(ActiveLeafCandidate::changedAcrossSamples).reversed()
                .thenComparing(Comparator.comparing(ActiveLeafCandidate::appearedAfterChange).reversed())
                .thenComparingInt(c -> activeTagPriority(c.latestTag())).reversed()
                .thenComparingInt(c -> c.leafPath().size()));
        return candidates;
    }

    /** Deep-copies {@code root}, replaces the leaf at {@code leafPath}, and returns the copy. */
    static CompoundTag patchLeafCopy(CompoundTag root, List<String> leafPath, Tag replacement) {
        if (root == null || leafPath == null || leafPath.isEmpty() || replacement == null) {
            return null;
        }
        CompoundTag copy = root.copy();
        CompoundTag cursor = copy;
        for (int i = 0; i < leafPath.size() - 1; i++) {
            String segment = leafPath.get(i);
            Tag child = cursor.get(segment);
            if (child instanceof CompoundTag childCompound) {
                cursor = childCompound;
            } else {
                CompoundTag created = new CompoundTag();
                cursor.put(segment, created);
                cursor = created;
            }
        }
        cursor.put(leafPath.get(leafPath.size() - 1), replacement.copy());
        return copy;
    }

    static Tag readLeaf(CompoundTag root, List<String> leafPath) {
        if (root == null || leafPath == null || leafPath.isEmpty()) {
            return null;
        }
        CompoundTag cursor = root;
        for (int i = 0; i < leafPath.size() - 1; i++) {
            Tag child = cursor.get(leafPath.get(i));
            if (!(child instanceof CompoundTag next)) {
                return null;
            }
            cursor = next;
        }
        return cursor.get(leafPath.get(leafPath.size() - 1));
    }

    static Map<List<String>, Tag> flattenLeaves(CompoundTag root, boolean filterEntityRootKeys) {
        Map<List<String>, Tag> leaves = new LinkedHashMap<>();
        if (root == null) {
            return leaves;
        }
        collectLeaves(root, new ArrayList<>(), leaves, filterEntityRootKeys, 0);
        return leaves;
    }

    static OptionalDouble extractNumericValue(Tag tag) {
        if (tag instanceof NumericTag n) {
            return finite(n.getAsDouble());
        }
        if (tag instanceof StringTag s) {
            return decodeDecimalString(s);
        }
        return OptionalDouble.empty();
    }

    static Tag encodeNumericForTagType(double value, byte tagTypeId) {
        return switch (tagTypeId) {
            case Tag.TAG_FLOAT -> FloatTag.valueOf((float) value);
            case Tag.TAG_DOUBLE -> DoubleTag.valueOf(value);
            case Tag.TAG_INT -> IntTag.valueOf((int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, Math.round(value))));
            case Tag.TAG_LONG -> LongTag.valueOf(Math.round(value));
            case Tag.TAG_SHORT -> ShortTag.valueOf((short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(value))));
            case Tag.TAG_STRING -> StringTag.valueOf(Double.toString(value));
            default -> FloatTag.valueOf((float) value);
        };
    }

    static ByteArrayTag encodeBytes4(int word, ByteOrder order) {
        return new ByteArrayTag(ByteBuffer.allocate(4).order(order).putInt(word).array());
    }

    static ByteArrayTag encodeBytes8(long word, ByteOrder order) {
        return new ByteArrayTag(ByteBuffer.allocate(8).order(order).putLong(word).array());
    }

    static Integer extractRawInt32(Tag tag, boolean byteArrayBacking) {
        if (byteArrayBacking) {
            if (tag instanceof ByteArrayTag ba && ba.getAsByteArray().length == 4) {
                return ByteBuffer.wrap(ba.getAsByteArray()).order(ByteOrder.BIG_ENDIAN).getInt();
            }
            return null;
        }
        return tag instanceof IntTag i ? i.getAsInt() : null;
    }

    static Long extractRawInt64(Tag tag, boolean byteArrayBacking) {
        if (byteArrayBacking) {
            if (tag instanceof ByteArrayTag ba && ba.getAsByteArray().length == 8) {
                return ByteBuffer.wrap(ba.getAsByteArray()).order(ByteOrder.BIG_ENDIAN).getLong();
            }
            return null;
        }
        return tag instanceof LongTag l ? l.getAsLong() : null;
    }

    // ==================== Private Helpers ====================

    record PreparedSamples(
            List<SnapshotSample> validSamples,
            List<Map<List<String>, Tag>> flattened,
            Set<List<String>> allPaths) {
    }

    record LeafTimeline(List<ObservedTagSample> distinctByHealth, boolean missingInSome) {
    }

    private static PreparedSamples prepareSamples(List<SnapshotSample> samples, boolean filterEntityRootKeys) {
        if (samples == null || samples.isEmpty()) {
            return new PreparedSamples(List.of(), List.of(), Set.of());
        }
        List<SnapshotSample> valid = new ArrayList<>(samples.size());
        List<Map<List<String>, Tag>> flattened = new ArrayList<>(samples.size());
        Set<List<String>> allPaths = new LinkedHashSet<>();
        for (SnapshotSample sample : samples) {
            if (sample == null || sample.rootTag() == null || !Float.isFinite(sample.observedHealth())) {
                continue;
            }
            valid.add(sample);
            Map<List<String>, Tag> leaves = flattenLeaves(sample.rootTag(), filterEntityRootKeys);
            flattened.add(leaves);
            allPaths.addAll(leaves.keySet());
        }
        return new PreparedSamples(valid, flattened, allPaths);
    }

    private static LeafTimeline extractTimeline(PreparedSamples prepared, List<String> path) {
        List<ObservedTagSample> present = new ArrayList<>();
        boolean missingInSome = false;
        for (int i = 0; i < prepared.flattened.size(); i++) {
            Tag leaf = prepared.flattened.get(i).get(path);
            if (leaf != null) {
                present.add(new ObservedTagSample(prepared.validSamples.get(i).observedHealth(), leaf));
            } else {
                missingInSome = true;
            }
        }
        List<ObservedTagSample> distinct = new ArrayList<>();
        for (ObservedTagSample obs : present) {
            boolean dup = false;
            for (ObservedTagSample existing : distinct) {
                if (Math.abs(existing.observedHealth() - obs.observedHealth()) <= MATCH_TOLERANCE) {
                    dup = true;
                    break;
                }
            }
            if (!dup) {
                distinct.add(obs);
            }
        }
        return new LeafTimeline(distinct, missingInSome);
    }

    private static List<BasicCodec> matchBasicCodecs(List<ObservedTagSample> observations) {
        Tag first = observations.get(0).tag();
        byte typeId = first.getId();
        for (ObservedTagSample obs : observations) {
            if (obs.tag().getId() != typeId) {
                return List.of();
            }
        }
        List<BasicCodec> matched = new ArrayList<>();
        if (first instanceof FloatTag) {
            addIfMatches(new BasicCodec(BasicKind.DIRECT_FLOAT), observations, MATCH_TOLERANCE, matched);
        } else if (first instanceof DoubleTag) {
            addIfMatches(new BasicCodec(BasicKind.DIRECT_DOUBLE), observations, MATCH_TOLERANCE, matched);
        } else if (first instanceof IntTag) {
            addIfMatches(new BasicCodec(BasicKind.DIRECT_INT), observations, 0.51f, matched);
        } else if (first instanceof ShortTag) {
            addIfMatches(new BasicCodec(BasicKind.DIRECT_SHORT), observations, 0.51f, matched);
        } else if (first instanceof ByteArrayTag ba) {
            int len = ba.getAsByteArray().length;
            if (len == 4) {
                addIfMatches(new BasicCodec(BasicKind.RAW_BYTES_FLOAT_BE), observations, MATCH_TOLERANCE, matched);
                addIfMatches(new BasicCodec(BasicKind.RAW_BYTES_FLOAT_LE), observations, MATCH_TOLERANCE, matched);
            } else if (len == 8) {
                addIfMatches(new BasicCodec(BasicKind.RAW_BYTES_DOUBLE_BE), observations, MATCH_TOLERANCE, matched);
                addIfMatches(new BasicCodec(BasicKind.RAW_BYTES_DOUBLE_LE), observations, MATCH_TOLERANCE, matched);
            }
        } else if (first instanceof StringTag) {
            addIfMatches(new BasicCodec(BasicKind.DECIMAL_STRING), observations, MATCH_TOLERANCE, matched);
        }
        return matched;
    }

    private static void addIfMatches(
            BasicCodec codec,
            List<ObservedTagSample> observations,
            float tolerance,
            List<BasicCodec> out) {
        for (ObservedTagSample obs : observations) {
            OptionalDouble decoded = codec.decode(obs.tag());
            if (decoded.isEmpty() || Math.abs(decoded.getAsDouble() - obs.observedHealth()) > tolerance) {
                return;
            }
        }
        out.add(codec);
    }

    private static int activeTagPriority(Tag tag) {
        if (tag instanceof ByteArrayTag ba && (ba.getAsByteArray().length == 4 || ba.getAsByteArray().length == 8)) {
            return 100;
        }
        if (tag instanceof FloatTag || tag instanceof DoubleTag) {
            return 90;
        }
        if (tag instanceof IntTag || tag instanceof LongTag) {
            return 80;
        }
        if (tag instanceof ShortTag) {
            return 60;
        }
        if (tag instanceof StringTag) {
            return 50;
        }
        return 10;
    }

    private static void collectLeaves(
            CompoundTag current,
            List<String> prefix,
            Map<List<String>, Tag> out,
            boolean filterEntityRootKeys,
            int depth) {
        if (depth > MAX_NBT_DEPTH || out.size() >= MAX_LEAVES_PER_SNAPSHOT) {
            return;
        }
        for (String key : current.getAllKeys()) {
            if (out.size() >= MAX_LEAVES_PER_SNAPSHOT) {
                return;
            }
            if (depth == 0 && filterEntityRootKeys && IGNORED_ENTITY_ROOT_KEYS.contains(key)) {
                continue;
            }
            Tag value = current.get(key);
            if (value == null) {
                continue;
            }
            prefix.add(key);
            if (value instanceof CompoundTag nested) {
                collectLeaves(nested, prefix, out, false, depth + 1);
            } else if (value instanceof NumericTag || value instanceof ByteArrayTag || value instanceof StringTag) {
                out.put(List.copyOf(prefix), value.copy());
            }
            prefix.remove(prefix.size() - 1);
        }
    }

    private static boolean allTagsEqual(List<ObservedTagSample> samples) {
        Tag first = samples.get(0).tag();
        for (int i = 1; i < samples.size(); i++) {
            if (!Objects.equals(first, samples.get(i).tag())) {
                return false;
            }
        }
        return true;
    }

    private static OptionalDouble decodeRawFloatBytes(Tag tag, ByteOrder order) {
        if (!(tag instanceof ByteArrayTag ba) || ba.getAsByteArray().length != 4) {
            return OptionalDouble.empty();
        }
        int bits = ByteBuffer.wrap(ba.getAsByteArray()).order(order).getInt();
        return finite(Float.intBitsToFloat(bits));
    }

    private static OptionalDouble decodeRawDoubleBytes(Tag tag, ByteOrder order) {
        if (!(tag instanceof ByteArrayTag ba) || ba.getAsByteArray().length != 8) {
            return OptionalDouble.empty();
        }
        long bits = ByteBuffer.wrap(ba.getAsByteArray()).order(order).getLong();
        return finite(Double.longBitsToDouble(bits));
    }

    private static OptionalDouble decodeDecimalString(Tag tag) {
        if (!(tag instanceof StringTag s)) {
            return OptionalDouble.empty();
        }
        String text = s.getAsString().trim();
        if (text.isEmpty() || text.length() > 32) {
            return OptionalDouble.empty();
        }
        try {
            return finite(Double.parseDouble(text));
        } catch (NumberFormatException ignored) {
            return OptionalDouble.empty();
        }
    }

    private static OptionalDouble finite(double v) {
        return Double.isFinite(v) ? OptionalDouble.of(v) : OptionalDouble.empty();
    }
}
