package com.github.yimeng261.maidspell.utils.truedamage;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 跨 tick 的写后复查与致死回弹监视。
 * <p>
 * 把即时写血与下一 tick 的持久性复查、归零后的死亡收敛分开处理：
 * <ul>
 *     <li>写入挺过一次实体 tick 没被回滚，才确认学到的数据附件 / NBT 槽位。</li>
 *     <li>外部 tick 逻辑覆盖了已验证的写入时记为回弹。</li>
 *     <li>被真伤打到 {@code 0} 血的实体在有限窗口内受监视，死亡动画中途被拉回血量时重新压回 0，
 *     正常的死亡动画不受影响。</li>
 * </ul>
 */
public final class PostWriteWatchdog {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_STABILITY_TICKETS = 256;
    private static final int MAX_LETHAL_TICKETS = 128;
    private static final int LETHAL_WATCH_TICKS = 40;
    private static final int MAX_LETHAL_RECLAMPS = 3;

    private static final Map<Integer, StabilityCheck> STABILITY_CHECKS = new LinkedHashMap<>();
    private static final Map<Integer, LethalWatch> LETHAL_WATCHES = new LinkedHashMap<>();

    private PostWriteWatchdog() {
    }

    static void scheduleCapabilityStability(
            LivingEntity entity,
            VitalityChannelProfile profile,
            VitalityChannelProfile.CapabilitySlotSpec spec,
            float expectedHealth) {
        if (entity == null || profile == null || spec == null) {
            return;
        }
        synchronized (STABILITY_CHECKS) {
            if (STABILITY_CHECKS.size() >= MAX_STABILITY_TICKETS) {
                Iterator<Integer> it = STABILITY_CHECKS.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            STABILITY_CHECKS.put(entity.getId(), new StabilityCheck(
                    new WeakReference<>(entity),
                    entity.getUUID(),
                    entity.level().dimension(),
                    profile,
                    spec,
                    null,
                    expectedHealth));
        }
    }

    static void scheduleEntityNbtStability(
            LivingEntity entity,
            VitalityChannelProfile profile,
            VitalityChannelProfile.EntityNbtSlotSpec spec,
            float expectedHealth) {
        if (entity == null || profile == null || spec == null) {
            return;
        }
        synchronized (STABILITY_CHECKS) {
            if (STABILITY_CHECKS.size() >= MAX_STABILITY_TICKETS) {
                Iterator<Integer> it = STABILITY_CHECKS.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            STABILITY_CHECKS.put(entity.getId(), new StabilityCheck(
                    new WeakReference<>(entity),
                    entity.getUUID(),
                    entity.level().dimension(),
                    profile,
                    null,
                    spec,
                    expectedHealth));
        }
    }

    static void scheduleLethalWatch(LivingEntity entity, LivingEntity attacker) {
        if (entity == null) {
            return;
        }
        synchronized (LETHAL_WATCHES) {
            if (LETHAL_WATCHES.size() >= MAX_LETHAL_TICKETS && !LETHAL_WATCHES.containsKey(entity.getId())) {
                Iterator<Integer> it = LETHAL_WATCHES.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            LETHAL_WATCHES.put(entity.getId(), new LethalWatch(
                    new WeakReference<>(entity),
                    new WeakReference<>(attacker),
                    entity.getUUID(),
                    entity.level().dimension(),
                    LETHAL_WATCH_TICKS,
                    0));
        }
    }

    /** 在服务端执行一轮复查。 */
    public static void tick() {
        processStabilityChecks();
        processLethalWatches();
    }

    public static void clearAll() {
        synchronized (STABILITY_CHECKS) {
            STABILITY_CHECKS.clear();
        }
        synchronized (LETHAL_WATCHES) {
            LETHAL_WATCHES.clear();
        }
    }

    private static void processStabilityChecks() {
        Map<Integer, StabilityCheck> due;
        synchronized (STABILITY_CHECKS) {
            if (STABILITY_CHECKS.isEmpty()) {
                return;
            }
            due = new LinkedHashMap<>(STABILITY_CHECKS);
            STABILITY_CHECKS.clear();
        }

        for (StabilityCheck check : due.values()) {
            LivingEntity entity = check.entityRef().get();
            if (entity == null || !matchesIdentity(entity, check.entityUuid(), check.dimension())) {
                continue;
            }
            float observed = entity.getHealth();
            boolean held = entity.isRemoved()
                    || (Float.isFinite(observed) && observed <= check.expectedHealth() + VitalityCodec.MATCH_TOLERANCE);
            if (held) {
                if (check.capabilitySpec() != null) {
                    check.profile().confirmCapabilityStability(check.capabilitySpec());
                } else if (check.entityNbtSpec() != null) {
                    check.profile().confirmEntityNbtStability(check.entityNbtSpec());
                }
            } else {
                check.profile().markReboundDetected();
                if (check.capabilitySpec() != null) {
                    check.profile().recordCapabilityWriteFailure(check.capabilitySpec());
                } else if (check.entityNbtSpec() != null) {
                    check.profile().recordEntityNbtWriteFailure(check.entityNbtSpec());
                }
                LOGGER.debug("[TrueDamage] Next-tick rebound detected on {}: expected<={}, observed={}",
                        entity.getType(), check.expectedHealth(), observed);
            }
        }
    }

    private static void processLethalWatches() {
        Map<Integer, LethalWatch> snapshot;
        synchronized (LETHAL_WATCHES) {
            if (LETHAL_WATCHES.isEmpty()) {
                return;
            }
            snapshot = new LinkedHashMap<>(LETHAL_WATCHES);
        }

        for (Map.Entry<Integer, LethalWatch> entry : snapshot.entrySet()) {
            int entityId = entry.getKey();
            LethalWatch watch = entry.getValue();
            LivingEntity entity = watch.entityRef().get();
            if (entity == null || entity.isRemoved() || !matchesIdentity(entity, watch.entityUuid(), watch.dimension())) {
                removeLethalWatch(entityId, watch);
                continue;
            }
            float hp = entity.getHealth();
            if (Float.isFinite(hp) && hp > VitalityCodec.MATCH_TOLERANCE) {
                if (watch.reclampsPerformed() < MAX_LETHAL_RECLAMPS) {
                    LivingEntity attacker = watch.attackerRef().get();
                    VitalityMutationEngine.MutationReport report = VitalityMutationEngine.applyDirectZeroReclamp(entity, attacker);
                    LOGGER.debug("[TrueDamage] Post-lethal rebound reclamp on {}: hp={} -> outcome={}",
                            entity.getType(), hp, report.outcome());
                    LethalWatch updated = watch.afterReclamp();
                    if (updated.remainingTicks() <= 0) {
                        removeLethalWatch(entityId, watch);
                    } else {
                        replaceLethalWatch(entityId, watch, updated);
                    }
                    continue;
                }
                removeLethalWatch(entityId, watch);
                continue;
            }

            LethalWatch next = watch.decrementTick();
            if (next.remainingTicks() <= 0) {
                removeLethalWatch(entityId, watch);
            } else {
                replaceLethalWatch(entityId, watch, next);
            }
        }
    }

    private static void removeLethalWatch(int entityId, LethalWatch expected) {
        synchronized (LETHAL_WATCHES) {
            if (LETHAL_WATCHES.get(entityId) == expected) {
                LETHAL_WATCHES.remove(entityId);
            }
        }
    }

    private static void replaceLethalWatch(int entityId, LethalWatch expected, LethalWatch replacement) {
        synchronized (LETHAL_WATCHES) {
            if (LETHAL_WATCHES.get(entityId) == expected) {
                LETHAL_WATCHES.put(entityId, replacement);
            }
        }
    }

    private static boolean matchesIdentity(LivingEntity entity, UUID expectedUuid, ResourceKey<Level> expectedDim) {
        return expectedUuid.equals(entity.getUUID()) && expectedDim.equals(entity.level().dimension());
    }

    private record StabilityCheck(
            WeakReference<LivingEntity> entityRef,
            UUID entityUuid,
            ResourceKey<Level> dimension,
            VitalityChannelProfile profile,
            VitalityChannelProfile.CapabilitySlotSpec capabilitySpec,
            VitalityChannelProfile.EntityNbtSlotSpec entityNbtSpec,
            float expectedHealth) {
    }

    private record LethalWatch(
            WeakReference<LivingEntity> entityRef,
            WeakReference<LivingEntity> attackerRef,
            UUID entityUuid,
            ResourceKey<Level> dimension,
            int remainingTicks,
            int reclampsPerformed) {

        private LethalWatch decrementTick() {
            return new LethalWatch(entityRef, attackerRef, entityUuid, dimension, remainingTicks - 1, reclampsPerformed);
        }

        private LethalWatch afterReclamp() {
            return new LethalWatch(entityRef, attackerRef, entityUuid, dimension, remainingTicks - 1, reclampsPerformed + 1);
        }
    }
}
