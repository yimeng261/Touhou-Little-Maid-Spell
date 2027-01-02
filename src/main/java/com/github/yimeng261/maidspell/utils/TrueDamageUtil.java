package com.github.yimeng261.maidspell.utils;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.api.ITrueDamageRedirect;
import com.github.yimeng261.maidspell.mixin.LivingEntityAccessor;
import com.github.yimeng261.maidspell.utils.truedamage.EntityCapabilityRegistry;
import com.github.yimeng261.maidspell.utils.truedamage.PostWriteWatchdog;
import com.github.yimeng261.maidspell.utils.truedamage.VitalityChannelProfile;
import com.github.yimeng261.maidspell.utils.truedamage.VitalityCodec;
import com.github.yimeng261.maidspell.utils.truedamage.VitalityMutationEngine;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 真伤入口：请求排队到服务端 tick 末尾合并结算，经 {@link VitalityMutationEngine} 的多级写入管线改血，
 * 再由 {@link PostWriteWatchdog} 跨 tick 复查写入是否站得住、致死后是否回弹。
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

    public static boolean dealTrueDamage(LivingEntity target, float damage, LivingEntity attacker) {
        if (canNotBeApplied(target) || damage <= 0.0f || !Float.isFinite(damage) || target.level().isClientSide()) {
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
     * 在服务端 tick 末尾先复查上一 tick 的写入是否稳定、致死目标是否回弹，再合并执行本 tick 的真伤队列；
     * 同一目标的多笔请求合并成一次写入，免得同 tick 内反复写入把血量恢复成旧快照。
     */
    public static void processQueuedTrueDamage() {
        PostWriteWatchdog.tick();

        Map<Integer, AggregatedTrueDamage> aggregated = new LinkedHashMap<>();
        int drained = 0;
        TrueDamageRequest request;
        while (drained++ < MAX_QUEUED_DAMAGE_PER_TICK && (request = TRUE_DAMAGE_QUEUE.poll()) != null) {
            LivingEntity target = request.target.get();
            if (canNotBeApplied(target) || !IAuthoritativeHealth.combatAlive(target)) {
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
            if (canNotBeApplied(target) || !IAuthoritativeHealth.combatAlive(target)) {
                return;
            }
            if (target instanceof ITrueDamageRedirect redirect) {
                // 这类实体的伤害契约挂在 hurt() 上，直写血量会绕过它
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

    private static boolean canNotBeApplied(LivingEntity target) {
        return target == null || target instanceof Player || target instanceof EntityMaid;
    }

    public static boolean setNewHealth(LivingEntity target, float newHealth, LivingEntity attacker) {
        return setNewHealth(target, newHealth, attacker, true);
    }

    /**
     * @param settleDeath 写到 0 血时是否在这里结算死亡；仍在 hurt() 调用栈内的调用方传 false，
     *                    交给原版死亡判定收尾，否则死亡事件会触发两次，不死图腾也会把已死的实体拉回 1 血
     * @return 是否精确生效
     */
    public static boolean setNewHealth(LivingEntity target, float newHealth, LivingEntity attacker, boolean settleDeath) {
        if (canNotBeApplied(target) || target instanceof ITrueDamageRedirect) {
            // 直写血量（包括回滚到记录值）会绕过 hurt()，对 ITrueDamageRedirect 实体始终关闭
            return false;
        }
        return VitalityMutationEngine.mutateHealth(target, newHealth, attacker, settleDeath).appliedExact();
    }

    /** 实体的血量同步字段与已学到的真伤写入通道的诊断信息。 */
    public static String getEntityDataInfo(LivingEntity entity) {
        try {
            EntityDataAccessor<Float> dataHealthIdAccessor = LivingEntityAccessor.getDataHealthIdAccessor();
            float health = entity.getHealth();
            float entityDataHealth = entity.getEntityData().get(dataHealthIdAccessor);

            StringBuilder sb = new StringBuilder();
            sb.append("=== EntityData Analysis for ").append(entity.getClass().getSimpleName()).append(" ===\n");
            sb.append("Dimension: ").append(entity.level().dimension().location()).append('\n');
            sb.append("Current Health: ").append(health).append('\n');
            sb.append("Max Health: ").append(entity.getMaxHealth()).append('\n');
            sb.append("Health Data ID: ").append(dataHealthIdAccessor.id()).append('\n');
            sb.append("EntityData Health: ").append(entityDataHealth);
            if (Math.abs(entityDataHealth - health) <= VitalityCodec.MATCH_TOLERANCE) {
                sb.append(" <- HEALTH MATCH");
            }
            sb.append('\n');

            sb.append("\n=== Learned Vitality Profile ===\n");
            VitalityChannelProfile profile = VitalityChannelProfile.peek(entity);
            if (profile != null) {
                sb.append(profile.describeSummary(entity));
            } else {
                sb.append("No profile recorded yet\n");
            }

            sb.append("Serializable Attachments: ")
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
