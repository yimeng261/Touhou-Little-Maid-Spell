package com.github.yimeng261.maidspell.utils;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.api.ITrueDamageRedirect;
import com.github.yimeng261.maidspell.mixin.accessor.SynchedEntityDataMixin;
import com.github.yimeng261.maidspell.utils.truedamage.EntityCapabilityRegistry;
import com.github.yimeng261.maidspell.utils.truedamage.PostWriteWatchdog;
import com.github.yimeng261.maidspell.utils.truedamage.VitalityChannelProfile;
import com.github.yimeng261.maidspell.utils.truedamage.VitalityCodec;
import com.github.yimeng261.maidspell.utils.truedamage.VitalityMutationEngine;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 真实伤害工具类
 * 通过多级事务化血量写入管线（SynchedEntityData -> 差分自学习 Capability 局部重载 ->
 * 标准 setter 采样探针 -> 整实体 NBT 兜底）及跨 tick 稳定性监视实现通用真伤。
 */
public class TrueDamageUtil {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Queue<TrueDamageRequest> TRUE_DAMAGE_QUEUE = new ConcurrentLinkedQueue<>();
    private static final int MAX_QUEUED_DAMAGE_PER_TICK = 2048;
    private static final ThreadLocal<Integer> APPLYING_QUEUED_DAMAGE_DEPTH = new ThreadLocal<>();

    public static boolean isApplyingQueuedDamage() {
        Integer depth = APPLYING_QUEUED_DAMAGE_DEPTH.get();
        return depth != null && depth > 0;
    }

    private static void enterApplyingQueuedDamage() {
        Integer depth = APPLYING_QUEUED_DAMAGE_DEPTH.get();
        APPLYING_QUEUED_DAMAGE_DEPTH.set(depth == null ? 1 : depth + 1);
    }

    private static void exitApplyingQueuedDamage() {
        Integer depth = APPLYING_QUEUED_DAMAGE_DEPTH.get();
        if (depth == null || depth <= 1) {
            APPLYING_QUEUED_DAMAGE_DEPTH.remove();
        } else {
            APPLYING_QUEUED_DAMAGE_DEPTH.set(depth - 1);
        }
    }

    /**
     * 对目标实体造成真实伤害
     *
     * @param target   目标实体
     * @param damage   伤害值
     * @param attacker 攻击者
     * @return 是否成功入队
     */
    public static boolean dealTrueDamage(LivingEntity target, float damage, LivingEntity attacker) {
        if (canNotBeApllied(target) || damage <= 0.0f || !Float.isFinite(damage) || target.level().isClientSide()) {
            return false;
        }
        if (target instanceof ITrueDamageRedirect redirect) {
            redirect.maidspell$onTrueDamageQueued();
        } else {
            VitalityMutationEngine.observeIfAdvancedTracked(target);
        }
        TRUE_DAMAGE_QUEUE.offer(new TrueDamageRequest(target, damage, attacker));
        return true;
    }

    /**
     * 在服务端 tick 末尾先完成上一 tick 写入的稳定性/濒死回弹复查，再合并执行本 tick 的真伤队列。
     */
    public static void processQueuedTrueDamage() {
        PostWriteWatchdog.tick();

        Map<Integer, AggregatedTrueDamage> aggregated = new LinkedHashMap<>();
        int drained = 0;
        TrueDamageRequest request;
        while (drained++ < MAX_QUEUED_DAMAGE_PER_TICK && (request = TRUE_DAMAGE_QUEUE.poll()) != null) {
            LivingEntity target = request.target.get();
            if (canNotBeApllied(target) || !IAuthoritativeHealth.combatAlive(target)) {
                continue;
            }
            LivingEntity attacker = request.attacker.get();
            aggregated.computeIfAbsent(target.getId(), ignored -> new AggregatedTrueDamage(target))
                    .add(request.damage, attacker);
        }
        if (drained > MAX_QUEUED_DAMAGE_PER_TICK) {
            LOGGER.warn("[TrueDamage] queued true damage processing hit per-tick cap: remaining={}", TRUE_DAMAGE_QUEUE.size());
        }

        aggregated.values().forEach(damage -> {
            LivingEntity target = damage.target.get();
            if (canNotBeApllied(target) || !IAuthoritativeHealth.combatAlive(target)) {
                return;
            }
            if (target instanceof ITrueDamageRedirect redirect) {
                // 见 ITrueDamageRedirect：这一类实体的关键契约挂在 hurt() 上，直写血量会静默跳过。
                enterApplyingQueuedDamage();
                try {
                    redirect.maidspell$redirectTrueDamage(damage.amount, damage.attacker);
                } finally {
                    exitApplyingQueuedDamage();
                }
                return;
            }
            float currentHealth = target.getHealth();
            float newHealth = Math.max(0.0f, currentHealth - damage.amount);
            VitalityMutationEngine.MutationReport report = VitalityMutationEngine.mutateHealth(target, newHealth, damage.attacker);
            LOGGER.debug("[TrueDamage] queued apply merged target={} requests={} damage={} requested={} outcome={} before={} after={}",
                    describeTarget(target), damage.requests, damage.amount, newHealth,
                    report.outcome(), report.healthBefore(), report.healthAfter());
        });
    }

    public static void clearQueuedTrueDamage() {
        TRUE_DAMAGE_QUEUE.clear();
        PostWriteWatchdog.clearAll();
        VitalityChannelProfile.clearAll();
        EntityCapabilityRegistry.clearAll();
    }

    private static final class AggregatedTrueDamage {
        private final WeakReference<LivingEntity> target;
        private float amount;
        private int requests;
        private LivingEntity attacker;

        private AggregatedTrueDamage(LivingEntity target) {
            this.target = new WeakReference<>(target);
        }

        private void add(float damage, LivingEntity attacker) {
            this.amount += damage;
            this.requests++;
            if (this.attacker == null && attacker != null) {
                this.attacker = attacker;
            }
        }
    }

    private record TrueDamageRequest(
            WeakReference<LivingEntity> target,
            float damage,
            WeakReference<LivingEntity> attacker) {
        private TrueDamageRequest(LivingEntity target, float damage, LivingEntity attacker) {
            this(new WeakReference<>(target), damage, new WeakReference<>(attacker));
        }
    }

    private static String describeTarget(LivingEntity target) {
        if (target == null) {
            return "null";
        }
        return target.getType() + "#" + target.getId() + " alive=" + target.isAlive()
                + " dying=" + target.isDeadOrDying() + " removed=" + target.isRemoved()
                + " hp=" + target.getHealth() + "/" + target.getMaxHealth();
    }

    private static boolean canNotBeApllied(LivingEntity target) {
        return target == null || target instanceof Player || target instanceof EntityMaid;
    }

    /**
     * 设置目标实体的新血量
     *
     * @param target    目标实体
     * @param newHealth 新血量
     * @param attacker  攻击者
     * @return 是否精确生效
     */
    public static boolean setNewHealth(LivingEntity target, float newHealth, LivingEntity attacker) {
        if (canNotBeApllied(target) || target instanceof ITrueDamageRedirect) {
            return false;
        }
        return VitalityMutationEngine.mutateHealth(target, newHealth, attacker).appliedExact();
    }

    /**
     * 获取实体的 entityData 及已学习真伤通道的诊断信息
     */
    public static String getEntityDataInfo(LivingEntity entity) {
        try {
            SynchedEntityDataMixin dataMixin = (SynchedEntityDataMixin) entity.getEntityData();
            Int2ObjectMap<SynchedEntityData.DataItem<?>> itemsById = dataMixin.getItemsById();
            float health = entity.getHealth();
            String className = entity.getClass().getSimpleName();

            StringBuilder sb = new StringBuilder();
            sb.append("=== EntityData Analysis for ").append(className).append(" ===\n");
            sb.append("Dimension: ").append(entity.level().dimension().location()).append('\n');
            sb.append("Current Health: ").append(health).append('\n');
            sb.append("Max Health: ").append(entity.getMaxHealth()).append('\n');

            List<Integer> matchedFloatIds = new ArrayList<>();
            sb.append("\n=== All EntityData Float Values ===\n");
            itemsById.forEach((id, dataItem) -> {
                if (dataItem.getValue() instanceof Float floatValue) {
                    sb.append("  ID ").append(id).append(": ").append(floatValue);
                    if (Math.abs(floatValue - health) <= VitalityCodec.MATCH_TOLERANCE) {
                        matchedFloatIds.add(id);
                        sb.append(" <- HEALTH MATCH");
                    }
                    sb.append('\n');
                }
            });
            if (!matchedFloatIds.isEmpty()) {
                sb.append("Matched Health IDs: ").append(matchedFloatIds).append('\n');
            }

            sb.append("\n=== Learned Vitality Profile ===\n");
            VitalityChannelProfile profile = VitalityChannelProfile.peek(entity);
            if (profile != null) {
                sb.append(profile.describeSummary(entity));
            } else {
                sb.append("No profile recorded yet\n");
            }

            sb.append("Observed Serializable Capabilities: ")
                    .append(EntityCapabilityRegistry.getSerializableProviders(entity).keySet())
                    .append('\n');

            sb.append("\n=== NBT Health Information ===\n");
            try {
                CompoundTag nbt = new CompoundTag();
                entity.saveWithoutId(nbt);
                if (nbt.contains("Health")) {
                    sb.append("NBT Health: ").append(nbt.getFloat("Health")).append('\n');
                }
            } catch (Exception e) {
                sb.append("Failed to read NBT: ").append(e.getMessage()).append('\n');
            }

            return sb.toString();
        } catch (Exception e) {
            return "Failed to access entity data: " + e.getMessage();
        }
    }
}
