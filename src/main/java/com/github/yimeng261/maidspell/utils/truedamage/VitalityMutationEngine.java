package com.github.yimeng261.maidspell.utils.truedamage;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.ITrueDamageRedirect;
import com.github.yimeng261.maidspell.mixin.accessor.LivingEntityInvoker;
import com.github.yimeng261.maidspell.mixin.accessor.SynchedEntityDataMixin;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.util.INBTSerializable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * Multi-stage, target-agnostic true-damage vitality mutation pipeline.
 * <p>
 * Stages:
 * <ol>
 *     <li><b>SynchedEntityData direct write</b> (O(1), transactional rollback on mismatch).</li>
 *     <li><b>Learned Capability local deserialization</b> with a +1 ULP non-decreasing
 *     {@code setHealth} sync nudge (executes either an O(1) closed-form codec or a single-leaf
 *     Brent root solve on the previously confirmed capability path).</li>
 *     <li><b>Capability calibration (fast basic passive match -> active mathematical solvers)</b>
 *     paired with a standard {@code setHealth} probe that surfaces default-omitted capability keys
 *     on the first health drop. Active mathematical solving (GF(2) affine bit inversion,
 *     Z_{2^32} modular arithmetic, and Brent-Dekker root finding) is strictly scoped to isolated
 *     single-capability {@code deserializeNBT} under a transactional snapshot and time budget.</li>
 *     <li><b>Full-entity NBT basic fallback</b>: updates a directly matched custom leaf together
 *     with root {@code Health} (preventing Forge's {@code Entity#load} from overwriting the
 *     patched value with a stale root {@code Health}), with full rollback on failure.</li>
 * </ol>
 */
public final class VitalityMutationEngine {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_BASIC_CAPABILITY_CANDIDATES = 6;
    private static final int MAX_ACTIVE_MATH_LEAVES = 6;
    private static final int MAX_ENTITY_NBT_CANDIDATES = 4;
    private static final long ACTIVE_MATH_BUDGET_NANOS = 12_000_000L; // 12 ms cap per calibration pass

    public enum MutationOutcome {
        ALREADY_SATISFIED,
        SYNCHED_DATA,
        CAPABILITY_PATCH,
        STANDARD_SETTER,
        ENTITY_NBT_PATCH,
        PARTIAL_SAMPLED,
        REJECTED
    }

    public record MutationReport(MutationOutcome outcome, float healthBefore, float healthAfter) {
        public boolean appliedExact() {
            return outcome == MutationOutcome.ALREADY_SATISFIED
                    || outcome == MutationOutcome.SYNCHED_DATA
                    || outcome == MutationOutcome.CAPABILITY_PATCH
                    || outcome == MutationOutcome.STANDARD_SETTER
                    || outcome == MutationOutcome.ENTITY_NBT_PATCH;
        }
    }

    private VitalityMutationEngine() {
    }

    /**
     * Passively captures a capability snapshot for targets that already needed the advanced
     * pipeline, allowing normal combat damage to feed leaf tracking with zero cost to ordinary mobs.
     */
    public static void observeIfAdvancedTracked(LivingEntity target) {
        if (isDisallowedTarget(target) || target.level().isClientSide()) {
            return;
        }
        VitalityChannelProfile profile = VitalityChannelProfile.peek(target);
        if (profile == null || !profile.requiresAdvancedChannel() || profile.capabilitySpec() != null) {
            return;
        }
        float current = target.getHealth();
        if (!Float.isFinite(current)) {
            return;
        }
        Map<ResourceLocation, CompoundTag> capSnapshots = EntityCapabilityRegistry.snapshotCompoundCapabilities(target);
        if (!capSnapshots.isEmpty()) {
            profile.recordCapabilitySample(target, current, capSnapshots);
        }
    }

    /** Executes the multi-stage vitality mutation pipeline to set {@code target}'s health. */
    public static MutationReport mutateHealth(LivingEntity target, float requestedHealth, LivingEntity attacker) {
        return executePipeline(target, requestedHealth, attacker, true);
    }

    /** Re-clamps a target that rebounded above zero during {@link PostWriteWatchdog}'s lethal watch. */
    static MutationReport applyDirectZeroReclamp(LivingEntity target, LivingEntity attacker) {
        return executePipeline(target, 0.0f, attacker, false);
    }

    private static MutationReport executePipeline(
            LivingEntity target,
            float requestedHealth,
            LivingEntity attacker,
            boolean scheduleLethalWatchOnZero) {
        if (isDisallowedTarget(target) || target.level().isClientSide() || !Float.isFinite(requestedHealth)) {
            float now = target == null ? Float.NaN : target.getHealth();
            return new MutationReport(MutationOutcome.REJECTED, now, now);
        }

        float targetHealth = Math.max(0.0f, requestedHealth);
        float before = target.getHealth();
        if (!Float.isFinite(before)) {
            return new MutationReport(MutationOutcome.REJECTED, before, before);
        }
        if (isWithinTolerance(before, targetHealth)) {
            if (targetHealth <= 0.0f) {
                finalizeLethalState(target, attacker, scheduleLethalWatchOnZero);
            }
            return new MutationReport(MutationOutcome.ALREADY_SATISFIED, before, before);
        }

        VitalityChannelProfile profile = VitalityChannelProfile.forEntity(target);

        // Stage 1: Fast SynchedEntityData direct float write (transactional).
        if (trySynchedDataChannel(target, profile, before, targetHealth)) {
            float after = target.getHealth();
            if (targetHealth <= 0.0f && after <= VitalityCodec.MATCH_TOLERANCE) {
                finalizeLethalState(target, attacker, scheduleLethalWatchOnZero);
            }
            return new MutationReport(MutationOutcome.SYNCHED_DATA, before, after);
        }

        // Fast path failed; enable capability tracking for this (entityClass, dimension).
        profile.markRequiresAdvancedChannel();

        // Stage 2: Cached capability slot (O(1) closed-form codec or single-leaf dynamic Brent root).
        VitalityChannelProfile.CapabilitySlotSpec cachedCap = profile.capabilitySpec();
        if (cachedCap != null) {
            if (tryApplyCapabilitySpec(target, cachedCap, before, targetHealth)) {
                float after = target.getHealth();
                PostWriteWatchdog.scheduleCapabilityStability(target, profile, cachedCap, targetHealth);
                if (targetHealth <= 0.0f && after <= VitalityCodec.MATCH_TOLERANCE) {
                    finalizeLethalState(target, attacker, scheduleLethalWatchOnZero);
                }
                return new MutationReport(MutationOutcome.CAPABILITY_PATCH, before, after);
            }
            profile.recordCapabilityWriteFailure(cachedCap);
        }

        // Record pre-probe capability snapshot and attempt calibration (basic passive -> active math solvers).
        Map<ResourceLocation, CompoundTag> preCapSnapshots = EntityCapabilityRegistry.snapshotCompoundCapabilities(target);
        if (!preCapSnapshots.isEmpty()) {
            profile.recordCapabilitySample(target, before, preCapSnapshots);
            if (tryCalibrateCapabilityChannel(target, profile, before, targetHealth)) {
                float after = target.getHealth();
                if (targetHealth <= 0.0f && after <= VitalityCodec.MATCH_TOLERANCE) {
                    finalizeLethalState(target, attacker, scheduleLethalWatchOnZero);
                }
                return new MutationReport(MutationOutcome.CAPABILITY_PATCH, before, after);
            }
        }

        // Stage 3: Standard setHealth probe (also surfaces capability fields omitted at initial/full health).
        float afterStandard = tryStandardSetterProbe(target, targetHealth);
        if (isWithinTolerance(afterStandard, targetHealth)) {
            if (targetHealth <= 0.0f && afterStandard <= VitalityCodec.MATCH_TOLERANCE) {
                finalizeLethalState(target, attacker, scheduleLethalWatchOnZero);
            }
            return new MutationReport(MutationOutcome.STANDARD_SETTER, before, afterStandard);
        }

        boolean partialProgress = Math.abs(afterStandard - before) > VitalityCodec.MATCH_TOLERANCE;
        if (partialProgress && !preCapSnapshots.isEmpty()) {
            Map<ResourceLocation, CompoundTag> postCapSnapshots = EntityCapabilityRegistry.snapshotCompoundCapabilities(target);
            if (!postCapSnapshots.isEmpty()) {
                profile.recordCapabilitySample(target, afterStandard, postCapSnapshots);
                // Re-run calibration immediately: if a previously omitted key just appeared,
                // GF(2) / modular / Brent solvers can now lock onto it on this very same tick!
                if (tryCalibrateCapabilityChannel(target, profile, afterStandard, targetHealth)) {
                    float after = target.getHealth();
                    if (targetHealth <= 0.0f && after <= VitalityCodec.MATCH_TOLERANCE) {
                        finalizeLethalState(target, attacker, scheduleLethalWatchOnZero);
                    }
                    return new MutationReport(MutationOutcome.CAPABILITY_PATCH, before, after);
                }
            }
            return new MutationReport(MutationOutcome.PARTIAL_SAMPLED, before, afterStandard);
        }

        // Stage 4: Full-entity NBT basic fallback (paired with root Health synchronization).
        if (tryEntityNbtChannel(target, profile, afterStandard, targetHealth)) {
            float after = target.getHealth();
            if (targetHealth <= 0.0f && after <= VitalityCodec.MATCH_TOLERANCE) {
                finalizeLethalState(target, attacker, scheduleLethalWatchOnZero);
            }
            return new MutationReport(MutationOutcome.ENTITY_NBT_PATCH, before, after);
        }

        return new MutationReport(MutationOutcome.REJECTED, before, target.getHealth());
    }

    // ==================== Stage 1: SynchedEntityData ====================

    private static boolean trySynchedDataChannel(
            LivingEntity target,
            VitalityChannelProfile profile,
            float currentHealth,
            float targetHealth) {
        try {
            SynchedEntityDataMixin accessor = (SynchedEntityDataMixin) target.getEntityData();
            Int2ObjectMap<SynchedEntityData.DataItem<?>> itemsById = accessor.getItemsById();
            List<Integer> candidateIds = resolveSynchedFloatIds(profile, itemsById, currentHealth);
            if (candidateIds.isEmpty()) {
                return false;
            }

            VitalityTransactionGuard.SynchedFloatSnapshot snapshot =
                    VitalityTransactionGuard.captureSynchedFloats(target, candidateIds);
            if (snapshot.isEmpty()) {
                return false;
            }

            for (EntityDataAccessor<Float> key : snapshot.entries().keySet()) {
                target.getEntityData().set(key, targetHealth);
            }

            if (isWithinTolerance(target.getHealth(), targetHealth)) {
                return true;
            }
            snapshot.restore();
            return false;
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) {
                throw err;
            }
            LOGGER.debug("[TrueDamage] SynchedEntityData channel failed: {}", t.getMessage());
            return false;
        }
    }

    static List<Integer> resolveSynchedFloatIds(
            VitalityChannelProfile profile,
            Int2ObjectMap<SynchedEntityData.DataItem<?>> itemsById,
            float currentHealth) {
        List<Integer> cached = profile.synchedFloatIds();
        if (!cached.isEmpty()) {
            List<Integer> validated = new ArrayList<>(cached.size());
            for (Integer id : cached) {
                @SuppressWarnings("deprecation")
                SynchedEntityData.DataItem<?> item = itemsById.get(id);
                if (item != null && item.getValue() instanceof Float value
                        && isWithinTolerance(value, currentHealth)) {
                    validated.add(id);
                }
            }
            if (!validated.isEmpty()) {
                return validated;
            }
        }

        List<Integer> discovered = new ArrayList<>();
        itemsById.forEach((id, dataItem) -> {
            if (dataItem.getValue() instanceof Float value && isWithinTolerance(value, currentHealth)) {
                discovered.add(id);
            }
        });
        if (!discovered.isEmpty()) {
            profile.setSynchedFloatIds(discovered);
        }
        return discovered;
    }

    // ==================== Stage 2 & Calibration: Capability Local Deserialization ====================

    private static boolean tryCalibrateCapabilityChannel(
            LivingEntity target,
            VitalityChannelProfile profile,
            float currentHealth,
            float targetHealth) {
        Map<ResourceLocation, List<VitalityCodec.SnapshotSample>> samplesByCap = profile.capabilitySamplesByKey(target);
        if (samplesByCap.isEmpty()) {
            return false;
        }

        // Step A: Fast passive basic-type match (direct numeric / raw IEEE-754 bytes / decimal string only).
        if (tryCalibrateBasicPassive(target, profile, samplesByCap, currentHealth, targetHealth)) {
            return true;
        }

        // Step B: Active mathematical solver pass (GF(2) affine / Z_{2^32} modular / Brent root finding).
        return tryCalibrateActiveMath(target, profile, samplesByCap, currentHealth, targetHealth);
    }

    private static boolean tryCalibrateBasicPassive(
            LivingEntity target,
            VitalityChannelProfile profile,
            Map<ResourceLocation, List<VitalityCodec.SnapshotSample>> samplesByCap,
            float currentHealth,
            float targetHealth) {
        record RankedBasic(ResourceLocation capKey, VitalityCodec.BasicCandidate candidate) {
        }

        List<RankedBasic> ranked = new ArrayList<>();
        for (Map.Entry<ResourceLocation, List<VitalityCodec.SnapshotSample>> entry : samplesByCap.entrySet()) {
            ResourceLocation capKey = entry.getKey();
            List<VitalityCodec.BasicCandidate> inferred = VitalityCodec.inferBasicCandidates(
                    entry.getValue(),
                    false,
                    profile.rejectedLeafPathsForCapability(capKey));
            for (VitalityCodec.BasicCandidate candidate : inferred) {
                ranked.add(new RankedBasic(capKey, candidate));
            }
        }
        if (ranked.isEmpty()) {
            return false;
        }

        ranked.sort((a, b) -> {
            int cmp = Integer.compare(b.candidate().matchedSamples(), a.candidate().matchedSamples());
            if (cmp != 0) return cmp;
            cmp = Integer.compare(b.candidate().codec().kind().priority(), a.candidate().codec().kind().priority());
            if (cmp != 0) return cmp;
            return Boolean.compare(b.candidate().appearedAfterChange(), a.candidate().appearedAfterChange());
        });

        int limit = Math.min(MAX_BASIC_CAPABILITY_CANDIDATES, ranked.size());
        for (int i = 0; i < limit; i++) {
            RankedBasic entry = ranked.get(i);
            VitalityChannelProfile.CapabilitySlotSpec spec = new VitalityChannelProfile.CapabilitySlotSpec(
                    entry.capKey(),
                    entry.candidate().leafPath(),
                    entry.candidate().codec());
            if (tryApplyCapabilitySpec(target, spec, currentHealth, targetHealth)) {
                profile.setCapabilitySpec(spec);
                PostWriteWatchdog.scheduleCapabilityStability(target, profile, spec, targetHealth);
                LOGGER.info("[TrueDamage] Calibrated basic capability channel: target={} cap={} path={} codec={}",
                        target.getType(), spec.capabilityKey(), String.join(".", spec.leafPath()), spec.codec().describe());
                return true;
            }
            profile.rejectCapabilityPath(spec.capabilityKey(), spec.leafPath());
        }
        return false;
    }

    private static boolean tryCalibrateActiveMath(
            LivingEntity target,
            VitalityChannelProfile profile,
            Map<ResourceLocation, List<VitalityCodec.SnapshotSample>> samplesByCap,
            float currentHealth,
            float targetHealth) {
        record RankedActiveLeaf(ResourceLocation capKey, VitalityCodec.ActiveLeafCandidate leaf) {
        }

        List<RankedActiveLeaf> leaves = new ArrayList<>();
        for (Map.Entry<ResourceLocation, List<VitalityCodec.SnapshotSample>> entry : samplesByCap.entrySet()) {
            ResourceLocation capKey = entry.getKey();
            List<VitalityCodec.ActiveLeafCandidate> candidates = VitalityCodec.collectActiveSolverLeaves(
                    entry.getValue(),
                    false,
                    profile.rejectedLeafPathsForCapability(capKey));
            for (VitalityCodec.ActiveLeafCandidate leaf : candidates) {
                leaves.add(new RankedActiveLeaf(capKey, leaf));
            }
        }
        if (leaves.isEmpty()) {
            return false;
        }

        leaves.sort((a, b) -> {
            int cmp = Boolean.compare(b.leaf().changedAcrossSamples(), a.leaf().changedAcrossSamples());
            if (cmp != 0) return cmp;
            cmp = Boolean.compare(b.leaf().appearedAfterChange(), a.leaf().appearedAfterChange());
            if (cmp != 0) return cmp;
            return Integer.compare(a.leaf().leafPath().size(), b.leaf().leafPath().size());
        });

        long deadline = System.nanoTime() + ACTIVE_MATH_BUDGET_NANOS;
        int limit = Math.min(MAX_ACTIVE_MATH_LEAVES, leaves.size());
        for (int i = 0; i < limit; i++) {
            if (System.nanoTime() > deadline) {
                break;
            }
            RankedActiveLeaf entry = leaves.get(i);
            INBTSerializable<?> provider = EntityCapabilityRegistry.getProvider(target, entry.capKey());
            if (provider == null) {
                continue;
            }
            VitalityTransactionGuard.CapabilitySnapshot snapshot = VitalityTransactionGuard.captureCapability(provider);
            if (!snapshot.isReady()) {
                continue;
            }
            Tag liveBaseLeaf = VitalityCodec.readLeaf(snapshot.priorTag(), entry.leaf().leafPath());
            if (liveBaseLeaf == null) {
                continue;
            }

            VitalityMathSolver.Result solved;
            try {
                VitalityOracle oracle = buildCapabilityOracle(target, provider, snapshot.priorTag(), entry.leaf().leafPath());
                solved = VitalityMathSolver.solveLeaf(
                        liveBaseLeaf,
                        currentHealth,
                        targetHealth,
                        entry.leaf().history(),
                        oracle);
            } finally {
                // Always restore the clean pre-probe snapshot before deciding whether to commit.
                snapshot.restore();
            }

            if (solved.verdict() == VitalityMathSolver.Verdict.NO_INFLUENCE) {
                profile.rejectCapabilityPath(entry.capKey(), entry.leaf().leafPath());
                continue;
            }
            if (solved.verdict() == VitalityMathSolver.Verdict.SOLVED && solved.codec() != null) {
                VitalityChannelProfile.CapabilitySlotSpec spec = new VitalityChannelProfile.CapabilitySlotSpec(
                        entry.capKey(),
                        entry.leaf().leafPath(),
                        solved.codec());
                boolean committed = spec.codec().isClosedForm()
                        ? tryApplyCapabilitySpec(target, spec, currentHealth, targetHealth)
                        : commitPreSolvedCapabilityTag(target, provider, snapshot, spec.leafPath(), solved.solvedTag(), targetHealth);
                if (committed) {
                    profile.setCapabilitySpec(spec);
                    PostWriteWatchdog.scheduleCapabilityStability(target, profile, spec, targetHealth);
                    LOGGER.info("[TrueDamage] Math solver calibrated capability channel: target={} cap={} path={} codec={}",
                            target.getType(), spec.capabilityKey(), String.join(".", spec.leafPath()), spec.codec().describe());
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean tryApplyCapabilitySpec(
            LivingEntity target,
            VitalityChannelProfile.CapabilitySlotSpec spec,
            float currentHealth,
            float targetHealth) {
        INBTSerializable<?> provider = EntityCapabilityRegistry.getProvider(target, spec.capabilityKey());
        if (provider == null) {
            return false;
        }
        VitalityTransactionGuard.CapabilitySnapshot snapshot = VitalityTransactionGuard.captureCapability(provider);
        if (!snapshot.isReady()) {
            return false;
        }

        if (!spec.codec().isClosedForm()) {
            // Dynamic non-linear monotonic channel: run single-leaf Brent root solve directly on the cached path.
            Tag baseLeaf = VitalityCodec.readLeaf(snapshot.priorTag(), spec.leafPath());
            if (baseLeaf == null) {
                return false;
            }
            ContinuousRootSolver.SolveOutcome root;
            try {
                VitalityOracle oracle = buildCapabilityOracle(target, provider, snapshot.priorTag(), spec.leafPath());
                root = ContinuousRootSolver.solve(baseLeaf, currentHealth, targetHealth, oracle);
            } finally {
                snapshot.restore();
            }
            if (root.status() != ContinuousRootSolver.Status.SOLVED || root.solvedTag() == null) {
                return false;
            }
            return commitPreSolvedCapabilityTag(target, provider, snapshot, spec.leafPath(), root.solvedTag(), targetHealth);
        }

        // Closed-form channel: write +1 ULP undershoot first so the follow-up setHealth(targetHealth)
        // is non-decreasing, bypassing guarded setters while triggering dirty/sync flags to clients.
        float underHealth = computeSyncUndershoot(targetHealth);
        boolean applied = writeCapabilityLeaf(provider, snapshot.priorTag(), spec.leafPath(), spec.codec().encode(underHealth));
        if (!applied || !isWithinTolerance(target.getHealth(), underHealth)) {
            if (underHealth != targetHealth) {
                applied = writeCapabilityLeaf(provider, snapshot.priorTag(), spec.leafPath(), spec.codec().encode(targetHealth));
            }
            if (!applied || !isWithinTolerance(target.getHealth(), targetHealth)) {
                snapshot.restore();
                return false;
            }
            return true;
        }

        nudgeNonDecreasingSync(target, targetHealth);
        if (!isWithinTolerance(target.getHealth(), targetHealth)) {
            if (!writeCapabilityLeaf(provider, snapshot.priorTag(), spec.leafPath(), spec.codec().encode(targetHealth))
                    || !isWithinTolerance(target.getHealth(), targetHealth)) {
                snapshot.restore();
                return false;
            }
        }
        return true;
    }

    private static boolean commitPreSolvedCapabilityTag(
            LivingEntity target,
            INBTSerializable<?> provider,
            VitalityTransactionGuard.CapabilitySnapshot snapshot,
            List<String> leafPath,
            Tag solvedTag,
            float targetHealth) {
        if (!writeCapabilityLeaf(provider, snapshot.priorTag(), leafPath, solvedTag)
                || !isWithinTolerance(target.getHealth(), targetHealth)) {
            snapshot.restore();
            return false;
        }
        nudgeNonDecreasingSync(target, targetHealth);
        if (!isWithinTolerance(target.getHealth(), targetHealth)) {
            if (!writeCapabilityLeaf(provider, snapshot.priorTag(), leafPath, solvedTag)
                    || !isWithinTolerance(target.getHealth(), targetHealth)) {
                snapshot.restore();
                return false;
            }
        }
        return true;
    }

    private static VitalityOracle buildCapabilityOracle(
            LivingEntity target,
            INBTSerializable<?> provider,
            CompoundTag cleanBaseSnapshot,
            List<String> leafPath) {
        return candidateLeaf -> {
            if (candidateLeaf == null) {
                return OptionalDouble.empty();
            }
            if (!writeCapabilityLeaf(provider, cleanBaseSnapshot, leafPath, candidateLeaf)) {
                return OptionalDouble.empty();
            }
            try {
                float read = target.getHealth();
                return Float.isFinite(read) ? OptionalDouble.of(read) : OptionalDouble.empty();
            } catch (Throwable t) {
                if (t instanceof VirtualMachineError err) {
                    throw err;
                }
                return OptionalDouble.empty();
            }
        };
    }

    private static void nudgeNonDecreasingSync(LivingEntity target, float targetHealth) {
        try {
            target.setHealth(targetHealth);
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) {
                throw err;
            }
            LOGGER.debug("[TrueDamage] Non-decreasing sync nudge threw: {}", t.getMessage());
        }
    }

    private static boolean writeCapabilityLeaf(
            INBTSerializable<?> provider,
            CompoundTag baseSnapshot,
            List<String> leafPath,
            Tag encodedValue) {
        CompoundTag patched = VitalityCodec.patchLeafCopy(baseSnapshot, leafPath, encodedValue);
        return patched != null && EntityCapabilityRegistry.deserializeCompound(provider, patched);
    }

    static float computeSyncUndershoot(float targetHealth) {
        if (targetHealth > 0.0f) {
            float down = Math.nextDown(targetHealth);
            return Float.isFinite(down) && down >= 0.0f ? down : targetHealth;
        }
        return -Float.MIN_VALUE;
    }

    // ==================== Stage 3: Standard Setter Probe ====================

    private static float tryStandardSetterProbe(LivingEntity target, float targetHealth) {
        try {
            target.setHealth(targetHealth);
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) {
                throw err;
            }
            LOGGER.debug("[TrueDamage] Standard setHealth probe threw: {}", t.getMessage());
        }
        return target.getHealth();
    }

    // ==================== Stage 4: Full-Entity NBT Basic Fallback ====================

    private static boolean tryEntityNbtChannel(
            LivingEntity target,
            VitalityChannelProfile profile,
            float currentHealth,
            float targetHealth) {
        VitalityTransactionGuard.EntityNbtSnapshot snapshot = VitalityTransactionGuard.captureEntityNbt(target);
        if (!snapshot.isReady()) {
            return false;
        }

        profile.recordEntityNbtSample(target, currentHealth, snapshot.priorTag());

        VitalityChannelProfile.EntityNbtSlotSpec cached = profile.entityNbtSpec();
        if (cached != null && cached.codec().isClosedForm()) {
            if (applyEntityNbtSpec(target, snapshot, cached, targetHealth)) {
                PostWriteWatchdog.scheduleEntityNbtStability(target, profile, cached, targetHealth);
                return true;
            }
            profile.recordEntityNbtWriteFailure(cached);
        }

        // Only passive basic types are attempted on full-entity reload to avoid repeated whole-entity loads.
        List<VitalityCodec.SnapshotSample> samples = profile.entityNbtSamples(target);
        List<VitalityCodec.BasicCandidate> candidates =
                VitalityCodec.inferBasicCandidates(samples, true, profile.rejectedEntityNbtPaths());
        int limit = Math.min(MAX_ENTITY_NBT_CANDIDATES, candidates.size());
        for (int i = 0; i < limit; i++) {
            VitalityCodec.BasicCandidate candidate = candidates.get(i);
            VitalityChannelProfile.EntityNbtSlotSpec spec =
                    new VitalityChannelProfile.EntityNbtSlotSpec(candidate.leafPath(), candidate.codec());
            if (applyEntityNbtSpec(target, snapshot, spec, targetHealth)) {
                profile.setEntityNbtSpec(spec);
                PostWriteWatchdog.scheduleEntityNbtStability(target, profile, spec, targetHealth);
                LOGGER.info("[TrueDamage] Calibrated entity NBT health channel: target={} path={} codec={}",
                        target.getType(), spec.pathKey(), spec.codec().describe());
                return true;
            }
            profile.rejectEntityNbtPath(spec.leafPath());
        }

        if (candidates.isEmpty()) {
            return applyLegacyMatchingFloatNbt(target, snapshot, currentHealth, targetHealth);
        }
        return false;
    }

    private static boolean applyEntityNbtSpec(
            LivingEntity target,
            VitalityTransactionGuard.EntityNbtSnapshot snapshot,
            VitalityChannelProfile.EntityNbtSlotSpec spec,
            float targetHealth) {
        CompoundTag patched = VitalityCodec.patchLeafCopy(
                snapshot.priorTag(),
                spec.leafPath(),
                spec.codec().encode(targetHealth));
        if (patched == null) {
            return false;
        }
        if (patched.contains("Health", Tag.TAG_ANY_NUMERIC)) {
            patched.putFloat("Health", targetHealth);
        }
        try {
            target.load(patched);
            if (isWithinTolerance(target.getHealth(), targetHealth)) {
                return true;
            }
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) {
                throw err;
            }
            LOGGER.debug("[TrueDamage] Entity NBT spec apply failed: {}", t.getMessage());
        }
        snapshot.restore();
        return false;
    }

    private static boolean applyLegacyMatchingFloatNbt(
            LivingEntity target,
            VitalityTransactionGuard.EntityNbtSnapshot snapshot,
            float currentHealth,
            float targetHealth) {
        CompoundTag patched = snapshot.priorTag().copy();
        boolean modified = false;
        if (patched.contains("Health", Tag.TAG_ANY_NUMERIC)
                && isWithinTolerance(patched.getFloat("Health"), currentHealth)) {
            patched.putFloat("Health", targetHealth);
            modified = true;
        }
        if (replaceMatchingFloatsRecursive(patched, currentHealth, targetHealth, 0)) {
            modified = true;
        }
        if (!modified) {
            return false;
        }
        try {
            target.load(patched);
            if (isWithinTolerance(target.getHealth(), targetHealth)) {
                return true;
            }
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) {
                throw err;
            }
            LOGGER.debug("[TrueDamage] Legacy NBT float patch failed: {}", t.getMessage());
        }
        snapshot.restore();
        return false;
    }

    private static boolean replaceMatchingFloatsRecursive(
            CompoundTag tag,
            float originalHealth,
            float targetHealth,
            int depth) {
        if (depth > 10) {
            return false;
        }
        boolean modified = false;
        for (String key : tag.getAllKeys()) {
            Tag child = tag.get(key);
            if (child instanceof FloatTag floatTag) {
                if (isWithinTolerance(floatTag.getAsFloat(), originalHealth)) {
                    tag.putFloat(key, targetHealth);
                    modified = true;
                }
            } else if (child instanceof CompoundTag nested) {
                if (replaceMatchingFloatsRecursive(nested, originalHealth, targetHealth, depth + 1)) {
                    modified = true;
                }
            }
        }
        return modified;
    }

    // ==================== Lethal Finalization ====================

    private static void finalizeLethalState(LivingEntity target, LivingEntity attacker, boolean scheduleWatch) {
        DamageSource source = buildDamageSource(target, attacker);
        target.die(source);
        if (!target.isRemoved() && target.isDeadOrDying() && target instanceof LivingEntityInvoker invoker) {
            invoker.maidspell$invokeTickDeath();
        }
        if (scheduleWatch && !target.isRemoved()) {
            PostWriteWatchdog.scheduleLethalWatch(target, attacker);
        }
    }

    private static DamageSource buildDamageSource(LivingEntity target, LivingEntity attacker) {
        if (attacker instanceof Player player) {
            return target.damageSources().playerAttack(player);
        }
        if (attacker != null) {
            return target.damageSources().mobAttack(attacker);
        }
        return target.damageSources().generic();
    }

    private static boolean isDisallowedTarget(LivingEntity target) {
        return target == null
                || target instanceof Player
                || target instanceof EntityMaid
                || target instanceof ITrueDamageRedirect;
    }

    private static boolean isWithinTolerance(float actual, float expected) {
        return Float.isFinite(actual) && Math.abs(actual - expected) <= VitalityCodec.MATCH_TOLERANCE;
    }
}
