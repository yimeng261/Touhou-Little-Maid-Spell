package com.github.yimeng261.maidspell.utils.truedamage;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-(entity class, dimension) learned vitality storage profile and sampling cache.
 * <p>
 * Tracks which storage channel has been empirically confirmed for an entity type within a
 * specific dimension, records disproven decoy paths, and buffers per-instance differential
 * snapshots only after the fast {@code SynchedEntityData} path fails.
 */
public final class VitalityChannelProfile {

    private static final int MAX_SAMPLES_PER_ENTITY = 4;
    private static final int MAX_CONSECUTIVE_FAILURES = 3;

    public record ScopeKey(Class<?> entityClass, ResourceKey<Level> dimension) {
        public static ScopeKey of(LivingEntity entity) {
            return new ScopeKey(entity.getClass(), entity.level().dimension());
        }
    }

    public record CapabilitySlotSpec(
            ResourceLocation capabilityKey,
            List<String> leafPath,
            VitalityCodec codec) {

        public String qualifiedKey() {
            return capabilityKey + "#" + String.join(".", leafPath);
        }
    }

    public record EntityNbtSlotSpec(
            List<String> leafPath,
            VitalityCodec codec) {

        public String pathKey() {
            return String.join(".", leafPath);
        }
    }

    private static final Map<ScopeKey, VitalityChannelProfile> PROFILES = new ConcurrentHashMap<>();

    private volatile List<Integer> synchedFloatIds = List.of();
    private volatile boolean requiresAdvancedChannel;
    private volatile CapabilitySlotSpec capabilitySpec;
    private volatile boolean capabilityConfirmedAfterTick;
    private volatile int capabilityFailureStreak;
    private volatile EntityNbtSlotSpec entityNbtSpec;
    private volatile boolean entityNbtConfirmedAfterTick;
    private volatile int entityNbtFailureStreak;
    private volatile boolean reboundDetected;

    private final Set<String> rejectedCapabilityPaths = ConcurrentHashMap.newKeySet();
    private final Set<String> rejectedEntityNbtPaths = ConcurrentHashMap.newKeySet();
    private final Map<LivingEntity, SampleBuffer> instanceSamples = Collections.synchronizedMap(new WeakHashMap<>());

    private VitalityChannelProfile() {
    }

    public static VitalityChannelProfile forEntity(LivingEntity entity) {
        return PROFILES.computeIfAbsent(ScopeKey.of(entity), ignored -> new VitalityChannelProfile());
    }

    public static VitalityChannelProfile peek(LivingEntity entity) {
        if (entity == null) {
            return null;
        }
        return PROFILES.get(ScopeKey.of(entity));
    }

    public static void clearAll() {
        PROFILES.clear();
    }

    public List<Integer> synchedFloatIds() {
        return synchedFloatIds;
    }

    public void setSynchedFloatIds(List<Integer> ids) {
        this.synchedFloatIds = ids == null ? List.of() : List.copyOf(ids);
    }

    public boolean requiresAdvancedChannel() {
        return requiresAdvancedChannel;
    }

    public void markRequiresAdvancedChannel() {
        this.requiresAdvancedChannel = true;
    }

    public CapabilitySlotSpec capabilitySpec() {
        return capabilitySpec;
    }

    public void setCapabilitySpec(CapabilitySlotSpec spec) {
        if (!Objects.equals(this.capabilitySpec, spec)) {
            this.capabilitySpec = spec;
            this.capabilityConfirmedAfterTick = false;
            this.capabilityFailureStreak = 0;
        }
    }

    public boolean isCapabilityConfirmedAfterTick() {
        return capabilityConfirmedAfterTick;
    }

    public void confirmCapabilityStability(CapabilitySlotSpec expectedSpec) {
        if (Objects.equals(this.capabilitySpec, expectedSpec)) {
            this.capabilityConfirmedAfterTick = true;
            this.capabilityFailureStreak = 0;
        }
    }

    public void recordCapabilityWriteFailure(CapabilitySlotSpec failedSpec) {
        if (Objects.equals(this.capabilitySpec, failedSpec)) {
            int streak = ++this.capabilityFailureStreak;
            if (streak >= MAX_CONSECUTIVE_FAILURES) {
                this.capabilitySpec = null;
                this.capabilityConfirmedAfterTick = false;
                this.capabilityFailureStreak = 0;
            }
        }
    }

    public EntityNbtSlotSpec entityNbtSpec() {
        return entityNbtSpec;
    }

    public void setEntityNbtSpec(EntityNbtSlotSpec spec) {
        if (!Objects.equals(this.entityNbtSpec, spec)) {
            this.entityNbtSpec = spec;
            this.entityNbtConfirmedAfterTick = false;
            this.entityNbtFailureStreak = 0;
        }
    }

    public boolean isEntityNbtConfirmedAfterTick() {
        return entityNbtConfirmedAfterTick;
    }

    public void confirmEntityNbtStability(EntityNbtSlotSpec expectedSpec) {
        if (Objects.equals(this.entityNbtSpec, expectedSpec)) {
            this.entityNbtConfirmedAfterTick = true;
            this.entityNbtFailureStreak = 0;
        }
    }

    public void recordEntityNbtWriteFailure(EntityNbtSlotSpec failedSpec) {
        if (Objects.equals(this.entityNbtSpec, failedSpec)) {
            int streak = ++this.entityNbtFailureStreak;
            if (streak >= MAX_CONSECUTIVE_FAILURES) {
                this.entityNbtSpec = null;
                this.entityNbtConfirmedAfterTick = false;
                this.entityNbtFailureStreak = 0;
            }
        }
    }

    public boolean reboundDetected() {
        return reboundDetected;
    }

    public void markReboundDetected() {
        this.reboundDetected = true;
    }

    public void rejectCapabilityPath(ResourceLocation capKey, List<String> leafPath) {
        rejectedCapabilityPaths.add(capKey + "#" + String.join(".", leafPath));
    }

    public Set<String> rejectedLeafPathsForCapability(ResourceLocation capKey) {
        String prefix = capKey + "#";
        Set<String> subset = new java.util.HashSet<>();
        for (String key : rejectedCapabilityPaths) {
            if (key.startsWith(prefix)) {
                subset.add(key.substring(prefix.length()));
            }
        }
        return subset;
    }

    public void rejectEntityNbtPath(List<String> leafPath) {
        rejectedEntityNbtPaths.add(String.join(".", leafPath));
    }

    public Set<String> rejectedEntityNbtPaths() {
        return Collections.unmodifiableSet(rejectedEntityNbtPaths);
    }

    /** Records a per-instance capability snapshot at {@code observedHealth} if distinct from prior samples. */
    public void recordCapabilitySample(LivingEntity entity, float observedHealth, Map<ResourceLocation, CompoundTag> capTags) {
        if (entity == null || !Float.isFinite(observedHealth) || capTags == null || capTags.isEmpty()) {
            return;
        }
        SampleBuffer buffer = getOrCreateBuffer(entity);
        synchronized (buffer) {
            buffer.addCapabilitySample(observedHealth, capTags);
        }
    }

    /** Records a per-instance full-entity NBT snapshot at {@code observedHealth} if distinct from prior samples. */
    public void recordEntityNbtSample(LivingEntity entity, float observedHealth, CompoundTag entityTag) {
        if (entity == null || !Float.isFinite(observedHealth) || entityTag == null) {
            return;
        }
        SampleBuffer buffer = getOrCreateBuffer(entity);
        synchronized (buffer) {
            buffer.addEntityNbtSample(observedHealth, entityTag);
        }
    }

    public Map<ResourceLocation, List<VitalityCodec.SnapshotSample>> capabilitySamplesByKey(LivingEntity entity) {
        SampleBuffer buffer = instanceSamples.get(entity);
        if (buffer == null) {
            return Map.of();
        }
        synchronized (buffer) {
            return buffer.capabilitySamplesByKey();
        }
    }

    public List<VitalityCodec.SnapshotSample> entityNbtSamples(LivingEntity entity) {
        SampleBuffer buffer = instanceSamples.get(entity);
        if (buffer == null) {
            return List.of();
        }
        synchronized (buffer) {
            return List.copyOf(buffer.entityNbtSamples);
        }
    }

    public int capabilitySampleCount(LivingEntity entity) {
        SampleBuffer buffer = instanceSamples.get(entity);
        if (buffer == null) {
            return 0;
        }
        synchronized (buffer) {
            return buffer.capabilitySamples.size();
        }
    }

    public String describeSummary(LivingEntity entity) {
        StringBuilder sb = new StringBuilder();
        sb.append("AdvancedChannelRequired: ").append(requiresAdvancedChannel).append('\n');
        sb.append("ReboundDetected: ").append(reboundDetected).append('\n');
        sb.append("SynchedFloatIds: ").append(synchedFloatIds).append('\n');
        if (capabilitySpec != null) {
            sb.append("LearnedCapabilitySlot: ").append(capabilitySpec.qualifiedKey())
                    .append(" codec=").append(capabilitySpec.codec().describe())
                    .append(" confirmed=").append(capabilityConfirmedAfterTick).append('\n');
        } else {
            sb.append("LearnedCapabilitySlot: <none> (bufferedSamples=").append(capabilitySampleCount(entity)).append(")\n");
        }
        if (entityNbtSpec != null) {
            sb.append("LearnedEntityNbtSlot: ").append(entityNbtSpec.pathKey())
                    .append(" codec=").append(entityNbtSpec.codec().describe())
                    .append(" confirmed=").append(entityNbtConfirmedAfterTick).append('\n');
        }
        return sb.toString();
    }

    private SampleBuffer getOrCreateBuffer(LivingEntity entity) {
        synchronized (instanceSamples) {
            return instanceSamples.computeIfAbsent(entity, ignored -> new SampleBuffer());
        }
    }

    private static final class SampleBuffer {
        private final List<CapSnapshot> capabilitySamples = new ArrayList<>();
        private final List<VitalityCodec.SnapshotSample> entityNbtSamples = new ArrayList<>();

        private void addCapabilitySample(float health, Map<ResourceLocation, CompoundTag> capTags) {
            for (int i = 0; i < capabilitySamples.size(); i++) {
                if (Math.abs(capabilitySamples.get(i).health() - health) <= VitalityCodec.MATCH_TOLERANCE) {
                    // Refresh latest snapshot at the same health reading.
                    capabilitySamples.set(i, new CapSnapshot(health, copyMap(capTags)));
                    return;
                }
            }
            if (capabilitySamples.size() >= MAX_SAMPLES_PER_ENTITY) {
                capabilitySamples.remove(0);
            }
            capabilitySamples.add(new CapSnapshot(health, copyMap(capTags)));
        }

        private void addEntityNbtSample(float health, CompoundTag entityTag) {
            for (int i = 0; i < entityNbtSamples.size(); i++) {
                if (Math.abs(entityNbtSamples.get(i).observedHealth() - health) <= VitalityCodec.MATCH_TOLERANCE) {
                    entityNbtSamples.set(i, new VitalityCodec.SnapshotSample(health, entityTag.copy()));
                    return;
                }
            }
            if (entityNbtSamples.size() >= MAX_SAMPLES_PER_ENTITY) {
                entityNbtSamples.remove(0);
            }
            entityNbtSamples.add(new VitalityCodec.SnapshotSample(health, entityTag.copy()));
        }

        private Map<ResourceLocation, List<VitalityCodec.SnapshotSample>> capabilitySamplesByKey() {
            Map<ResourceLocation, List<VitalityCodec.SnapshotSample>> grouped = new LinkedHashMap<>();
            for (CapSnapshot snap : capabilitySamples) {
                for (Map.Entry<ResourceLocation, CompoundTag> entry : snap.tags().entrySet()) {
                    grouped.computeIfAbsent(entry.getKey(), ignored -> new ArrayList<>())
                            .add(new VitalityCodec.SnapshotSample(snap.health(), entry.getValue()));
                }
            }
            return grouped;
        }

        private static Map<ResourceLocation, CompoundTag> copyMap(Map<ResourceLocation, CompoundTag> source) {
            Map<ResourceLocation, CompoundTag> copied = new LinkedHashMap<>();
            for (Map.Entry<ResourceLocation, CompoundTag> entry : source.entrySet()) {
                if (entry.getValue() != null) {
                    copied.put(entry.getKey(), entry.getValue().copy());
                }
            }
            return copied;
        }

        private record CapSnapshot(float health, Map<ResourceLocation, CompoundTag> tags) {
        }
    }
}
