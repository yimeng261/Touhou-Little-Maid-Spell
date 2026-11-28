package com.github.yimeng261.maidspell.utils.truedamage;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.ITrueDamageRedirect;
import com.github.yimeng261.maidspell.mixin.LivingEntityAccessor;
import com.github.yimeng261.maidspell.mixin.accessor.LivingEntityInvoker;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.INBTSerializable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * 不针对具体目标的多级真伤血量写入管线。
 * <p>
 * 各级：
 * <ol>
 *     <li><b>同步数据直写</b>：只写原版血量字段 {@code DATA_HEALTH_ID}，读回不符就回滚。</li>
 *     <li><b>已学到的数据附件局部反序列化</b>：在先前确认过的附件路径上用 O(1) 闭式编解码或单叶 Brent 求根写入，
 *     再以低 1 ULP 后补一次不减的 {@code setHealth}，触发同步。</li>
 *     <li><b>数据附件校准（被动基本类型匹配 -> 主动数学求解）</b>，配合一次标准 {@code setHealth} 探测，
 *     让满血时省略不存的附件键在第一次掉血后出现。主动求解（GF(2) 仿射位反解、Z_{2^32} 模运算、
 *     Brent-Dekker 求根）只在单个附件的 {@code deserializeNBT} 上做，有事务快照和时间预算。</li>
 *     <li><b>整实体 NBT 基本类型兜底</b>：改写直接匹配的自定义叶子时一并改根级 {@code Health}，
 *     免得 {@code Entity#load} 用旧的根级血量盖掉改好的值；失败整体回滚。</li>
 * </ol>
 * 文中的 Capability 指实体上可序列化的数据附件，见 {@link EntityCapabilityRegistry}。
 */
public final class VitalityMutationEngine {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_BASIC_CAPABILITY_CANDIDATES = 6;
    private static final int MAX_ACTIVE_MATH_LEAVES = 6;
    private static final int MAX_ENTITY_NBT_CANDIDATES = 4;
    // 每轮校准最多 12 ms
    private static final long ACTIVE_MATH_BUDGET_NANOS = 12_000_000L;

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
     * 真伤入队时，对已经需要高级通道的目标被动采一份数据附件快照，供叶子追踪比对；普通生物没有开销。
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

    /** 走多级写入管线设置 {@code target} 的血量，写到 0 血时在这里结算死亡。 */
    public static MutationReport mutateHealth(LivingEntity target, float requestedHealth, LivingEntity attacker) {
        return mutateHealth(target, requestedHealth, attacker, true);
    }

    /**
     * @param settleDeath 写到 0 血时是否在这里结算死亡并开启致死监视；仍在 hurt() 调用栈内的调用方传 false，
     *                    交给原版死亡判定收尾，不死图腾照常生效
     */
    public static MutationReport mutateHealth(LivingEntity target, float requestedHealth, LivingEntity attacker, boolean settleDeath) {
        return executePipeline(target, requestedHealth, attacker, settleDeath, settleDeath);
    }

    /** 在 {@link PostWriteWatchdog} 致死监视期间把回弹到 0 以上的目标重新压回 0。 */
    static MutationReport applyDirectZeroReclamp(LivingEntity target, LivingEntity attacker) {
        return executePipeline(target, 0.0f, attacker, true, false);
    }

    private static MutationReport executePipeline(
            LivingEntity target,
            float requestedHealth,
            LivingEntity attacker,
            boolean settleDeath,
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
                finalizeLethalState(target, attacker, settleDeath, scheduleLethalWatchOnZero);
            }
            return new MutationReport(MutationOutcome.ALREADY_SATISFIED, before, before);
        }

        VitalityChannelProfile profile = VitalityChannelProfile.forEntity(target);

        // 第一级：同步数据直写（事务化）
        if (trySynchedDataChannel(target, targetHealth)) {
            float after = target.getHealth();
            if (targetHealth <= 0.0f && after <= VitalityCodec.MATCH_TOLERANCE) {
                finalizeLethalState(target, attacker, settleDeath, scheduleLethalWatchOnZero);
            }
            return new MutationReport(MutationOutcome.SYNCHED_DATA, before, after);
        }

        // 快速通道失败，为这个（实体类，维度）开启数据附件追踪
        profile.markRequiresAdvancedChannel();

        // 第二级：已缓存的附件槽位（O(1) 闭式编解码或单叶动态 Brent 求根）
        VitalityChannelProfile.CapabilitySlotSpec cachedCap = profile.capabilitySpec();
        if (cachedCap != null) {
            if (tryApplyCapabilitySpec(target, cachedCap, before, targetHealth)) {
                float after = target.getHealth();
                PostWriteWatchdog.scheduleCapabilityStability(target, profile, cachedCap, targetHealth);
                if (targetHealth <= 0.0f && after <= VitalityCodec.MATCH_TOLERANCE) {
                    finalizeLethalState(target, attacker, settleDeath, scheduleLethalWatchOnZero);
                }
                return new MutationReport(MutationOutcome.CAPABILITY_PATCH, before, after);
            }
            profile.recordCapabilityWriteFailure(cachedCap);
        }

        // 记下探测前的附件快照并尝试校准（被动基本类型 -> 主动数学求解）
        Map<ResourceLocation, CompoundTag> preCapSnapshots = EntityCapabilityRegistry.snapshotCompoundCapabilities(target);
        if (!preCapSnapshots.isEmpty()) {
            profile.recordCapabilitySample(target, before, preCapSnapshots);
            if (tryCalibrateCapabilityChannel(target, profile, before, targetHealth)) {
                float after = target.getHealth();
                if (targetHealth <= 0.0f && after <= VitalityCodec.MATCH_TOLERANCE) {
                    finalizeLethalState(target, attacker, settleDeath, scheduleLethalWatchOnZero);
                }
                return new MutationReport(MutationOutcome.CAPABILITY_PATCH, before, after);
            }
        }

        // 第三级：标准 setHealth 探测，顺带让初始或满血时省略的附件字段出现
        float afterStandard = tryStandardSetterProbe(target, targetHealth);
        if (isWithinTolerance(afterStandard, targetHealth)) {
            if (targetHealth <= 0.0f && afterStandard <= VitalityCodec.MATCH_TOLERANCE) {
                finalizeLethalState(target, attacker, settleDeath, scheduleLethalWatchOnZero);
            }
            return new MutationReport(MutationOutcome.STANDARD_SETTER, before, afterStandard);
        }

        boolean partialProgress = Math.abs(afterStandard - before) > VitalityCodec.MATCH_TOLERANCE;
        if (partialProgress && !preCapSnapshots.isEmpty()) {
            Map<ResourceLocation, CompoundTag> postCapSnapshots = EntityCapabilityRegistry.snapshotCompoundCapabilities(target);
            if (!postCapSnapshots.isEmpty()) {
                profile.recordCapabilitySample(target, afterStandard, postCapSnapshots);
                // 立即重跑校准：先前省略的键刚出现时，同一 tick 内就能被各求解器锁定
                if (tryCalibrateCapabilityChannel(target, profile, afterStandard, targetHealth)) {
                    float after = target.getHealth();
                    if (targetHealth <= 0.0f && after <= VitalityCodec.MATCH_TOLERANCE) {
                        finalizeLethalState(target, attacker, settleDeath, scheduleLethalWatchOnZero);
                    }
                    return new MutationReport(MutationOutcome.CAPABILITY_PATCH, before, after);
                }
            }
            return new MutationReport(MutationOutcome.PARTIAL_SAMPLED, before, afterStandard);
        }

        // 第四级：整实体 NBT 基本类型兜底，同时改根级 Health
        if (tryEntityNbtChannel(target, profile, afterStandard, targetHealth)) {
            float after = target.getHealth();
            if (targetHealth <= 0.0f && after <= VitalityCodec.MATCH_TOLERANCE) {
                finalizeLethalState(target, attacker, settleDeath, scheduleLethalWatchOnZero);
            }
            return new MutationReport(MutationOutcome.ENTITY_NBT_PATCH, before, after);
        }

        return new MutationReport(MutationOutcome.REJECTED, before, target.getHealth());
    }

    // ==================== 第一级：同步数据 ====================

    // 只写原版血量字段：其他同步浮点数恰好等于当前血量时多半是别的状态，顺手改掉会产生副作用
    private static boolean trySynchedDataChannel(LivingEntity target, float targetHealth) {
        try {
            EntityDataAccessor<Float> healthAccessor = LivingEntityAccessor.getDataHealthIdAccessor();
            VitalityTransactionGuard.SynchedFloatSnapshot snapshot =
                    VitalityTransactionGuard.captureSynchedFloat(target, healthAccessor);
            if (!snapshot.isReady()) {
                return false;
            }

            target.getEntityData().set(healthAccessor, targetHealth);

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

    // ==================== 第二级与校准：数据附件局部反序列化 ====================

    private static boolean tryCalibrateCapabilityChannel(
            LivingEntity target,
            VitalityChannelProfile profile,
            float currentHealth,
            float targetHealth) {
        Map<ResourceLocation, List<VitalityCodec.SnapshotSample>> samplesByCap = profile.capabilitySamplesByKey(target);
        if (samplesByCap.isEmpty()) {
            return false;
        }

        // A 步：被动基本类型快速匹配（只认直接数值、原始 IEEE-754 字节、十进制字符串）
        if (tryCalibrateBasicPassive(target, profile, samplesByCap, currentHealth, targetHealth)) {
            return true;
        }

        // B 步：主动数学求解（GF(2) 仿射 / Z_{2^32} 模运算 / Brent 求根）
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
            VitalityTransactionGuard.CapabilitySnapshot snapshot = VitalityTransactionGuard.captureCapability(target, provider);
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
                // 决定是否提交前，总是先还原到探测前的干净快照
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
        VitalityTransactionGuard.CapabilitySnapshot snapshot = VitalityTransactionGuard.captureCapability(target, provider);
        if (!snapshot.isReady()) {
            return false;
        }

        if (!spec.codec().isClosedForm()) {
            // 动态非线性单调通道：直接在缓存路径上做单叶 Brent 求根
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

        // 闭式通道：先写低 1 ULP 的值，随后的 setHealth(targetHealth) 就是不减的写入，
        // 不会被拦截掉血的 setter 挡住，又能把脏标记同步给客户端
        float underHealth = computeSyncUndershoot(targetHealth);
        boolean applied = writeCapabilityLeaf(target, provider, snapshot.priorTag(), spec.leafPath(), spec.codec().encode(underHealth));
        if (!applied || !isWithinTolerance(target.getHealth(), underHealth)) {
            if (underHealth != targetHealth) {
                applied = writeCapabilityLeaf(target, provider, snapshot.priorTag(), spec.leafPath(), spec.codec().encode(targetHealth));
            }
            if (!applied || !isWithinTolerance(target.getHealth(), targetHealth)) {
                snapshot.restore();
                return false;
            }
            return true;
        }

        nudgeNonDecreasingSync(target, targetHealth);
        if (!isWithinTolerance(target.getHealth(), targetHealth)) {
            if (!writeCapabilityLeaf(target, provider, snapshot.priorTag(), spec.leafPath(), spec.codec().encode(targetHealth))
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
        if (!writeCapabilityLeaf(target, provider, snapshot.priorTag(), leafPath, solvedTag)
                || !isWithinTolerance(target.getHealth(), targetHealth)) {
            snapshot.restore();
            return false;
        }
        nudgeNonDecreasingSync(target, targetHealth);
        if (!isWithinTolerance(target.getHealth(), targetHealth)) {
            if (!writeCapabilityLeaf(target, provider, snapshot.priorTag(), leafPath, solvedTag)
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
            if (!writeCapabilityLeaf(target, provider, cleanBaseSnapshot, leafPath, candidateLeaf)) {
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
            LivingEntity owner,
            INBTSerializable<?> provider,
            CompoundTag baseSnapshot,
            List<String> leafPath,
            Tag encodedValue) {
        CompoundTag patched = VitalityCodec.patchLeafCopy(baseSnapshot, leafPath, encodedValue);
        return patched != null && EntityCapabilityRegistry.deserializeCompound(owner, provider, patched);
    }

    static float computeSyncUndershoot(float targetHealth) {
        if (targetHealth > 0.0f) {
            float down = Math.nextDown(targetHealth);
            return Float.isFinite(down) && down >= 0.0f ? down : targetHealth;
        }
        return -Float.MIN_VALUE;
    }

    // ==================== 第三级：标准 setter 探测 ====================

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

    // ==================== 第四级：整实体 NBT 基本类型兜底 ====================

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

        // 整实体重载只试被动基本类型，避免反复整实体加载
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

    // ==================== 致死收尾 ====================

    private static void finalizeLethalState(
            LivingEntity target,
            LivingEntity attacker,
            boolean settleDeath,
            boolean scheduleWatch) {
        if (!settleDeath) {
            return;
        }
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
