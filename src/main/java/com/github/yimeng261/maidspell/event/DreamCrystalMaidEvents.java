package com.github.yimeng261.maidspell.event;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.item.bauble.dreamCatCrystal.DreamCatCrystalBauble;
import com.github.yimeng261.maidspell.spell.manager.BaubleStateManager;
import com.github.yimeng261.maidspell.utils.PortableTimerMath;
import com.github.yimeng261.maidspell.utils.TrueDamageUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;


/**
 * 梦云水晶女仆效果事件监听器
 * <p>
 * 负责：
 * - 生物友好 / Boss 中立（LivingChangeTargetEvent）
 * - 记录女仆攻击 Boss 的历史（LivingDamageEvent.Post）
 * - 特定伤害免疫（LivingIncomingDamageEvent）
 * - 复活后无敌（LivingIncomingDamageEvent）
 * - 在服务端 tick 中统一处理范围强化到期
 */
@EventBusSubscriber(modid = MaidSpellMod.MOD_ID)
public class DreamCrystalMaidEvents {

    /**
     * 记录女仆最近攻击过的 Boss，超时 6000 tick（5 分钟）自动过期
     */
    private static final Map<UUID, Map<UUID, Long>> MAID_ATTACKED_BOSSES = new HashMap<>();
    private static final long BOSS_AGGRO_TIMEOUT = 6000L;

    // ========== 怪物仇恨控制 ==========

    /**
     * 所有生物友好，Boss 中立（仅对装备梦云水晶的女仆生效）
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMobChangeTarget(LivingChangeTargetEvent event) {
        if (!(event.getNewAboutToBeSetTarget() instanceof EntityMaid maid)) return;
        if (maid.level().isClientSide()) return;
        if (!BaubleStateManager.hasBauble(maid, MaidSpellItems.DREAM_CAT_CRYSTAL)) return;

        LivingEntity attacker = event.getEntity();
        boolean isBoss = attacker.getType().is(Tags.EntityTypes.BOSSES);

        if (isBoss) {
            // Boss 中立：只有女仆先攻击才反击
            boolean allowAggro = hasMaidRecentlyAttackedBoss(maid, attacker);
            event.setCanceled(!allowAggro);
        } else {
            // 非 Boss 完全不攻击
            event.setCanceled(true);
        }
    }

    /**
     * 记录女仆攻击了某个 Boss（用于 Boss 中立判定）
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMaidHurtEntity(LivingDamageEvent.Post event) {
        if (!(event.getSource().getEntity() instanceof EntityMaid maid)) return;
        if (maid.level().isClientSide()) return;
        if (!BaubleStateManager.hasBauble(maid, MaidSpellItems.DREAM_CAT_CRYSTAL)) return;

        LivingEntity target = event.getEntity();
        boolean isBoss = target.getType().is(Tags.EntityTypes.BOSSES);

        if (isBoss) {
            recordMaidAttackedBoss(maid, target);
        }
    }

    // ========== 伤害免疫 ==========

    /**
     * 免疫特定伤害类型 + 复活后无敌（最高优先级）
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMaidLivingAttack(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof EntityMaid maid)) return;
        if (!BaubleStateManager.hasBauble(maid, MaidSpellItems.DREAM_CAT_CRYSTAL)) return;

        DamageSource source = event.getSource();

        // 复活后无敌
        if (DreamCatCrystalBauble.isInvulnerable(maid)) {
            event.setCanceled(true);
            return;
        }

        // 特定伤害类型免疫
        if (isImmuneTo(source)) {
            event.setCanceled(true);
        }
    }

    /**
     * 离开归隐之地时留一段无敌余量，最低优先级且不接收已取消的事件，只在真正换维度时写入
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMaidTravelToDimension(EntityTravelToDimensionEvent event) {
        if (event.getEntity() instanceof EntityMaid maid && !maid.level().isClientSide()) {
            DreamCatCrystalBauble.extendInvulnerableOnRetreatExit(maid,
                    DreamCatCrystalBauble.findDreamCrystalStack(maid), event.getDimension().location());
        }
    }

    // ========== 范围强化调度 ==========

    /**
     * 在服务端 tick 中统一处理到期效果，避免对所有活体逐个轮询
     */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        TrueDamageUtil.processQueuedTrueDamage();
        DreamCatCrystalBauble.processScheduledEffects(server);
        if (!MAID_ATTACKED_BOSSES.isEmpty() && server.getTickCount() % 1200 == 0) {
            long currentTime = PortableTimerMath.overworldGameTime(server);
            MAID_ATTACKED_BOSSES.entrySet().removeIf(entry -> {
                Map<UUID, Long> bosses = entry.getValue();
                bosses.entrySet().removeIf(bossEntry ->
                        PortableTimerMath.saturatingSubtract(currentTime, bossEntry.getValue()) >= BOSS_AGGRO_TIMEOUT);
                return bosses.isEmpty();
            });
        }
    }

    public static void cleanupMaid(UUID maidUUID) {
        if (maidUUID != null) {
            MAID_ATTACKED_BOSSES.remove(maidUUID);
        }
    }

    /** 旧版本时停定身的生物一定是 NoAI，先按它筛掉普通生物，不给每只生物都读一遍持久数据 */
    @SubscribeEvent
    public static void onMobJoinLevel(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof Mob mob && mob.isNoAi() && !event.getLevel().isClientSide()) {
            DreamCatCrystalBauble.releaseLegacyFrozenTarget(mob);
        }
    }

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        TrueDamageUtil.clearQueuedTrueDamage();
        DreamCatCrystalBauble.clearScheduledEffects();
        MAID_ATTACKED_BOSSES.clear();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        TrueDamageUtil.clearQueuedTrueDamage();
        DreamCatCrystalBauble.clearScheduledEffects();
        MAID_ATTACKED_BOSSES.clear();
    }

    // ========== 私有辅助方法 ==========

    public static boolean isImmuneTo(DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        return source.is(DamageTypeTags.IS_FIRE)         // 燃烧
                || source.is(DamageTypeTags.IS_DROWNING)     // 溺水
                || source.is(DamageTypeTags.IS_EXPLOSION)    // 爆炸
                || source.is(DamageTypes.MAGIC)              // 原版魔法伤害
                || source.is(DamageTypes.LAVA);              // 熔岩
    }

    private static void recordMaidAttackedBoss(EntityMaid maid, LivingEntity boss) {
        MinecraftServer server = maid.getServer();
        if (server == null) {
            return;
        }
        UUID maidUUID = maid.getUUID();
        UUID bossUUID = boss.getUUID();
        long currentTime = PortableTimerMath.overworldGameTime(server);

        Map<UUID, Long> attackedBosses = MAID_ATTACKED_BOSSES.computeIfAbsent(maidUUID, k -> new HashMap<>());
        attackedBosses.entrySet().removeIf(entry ->
                PortableTimerMath.saturatingSubtract(currentTime, entry.getValue()) >= BOSS_AGGRO_TIMEOUT
        );
        attackedBosses.put(bossUUID, currentTime);
    }

    private static boolean hasMaidRecentlyAttackedBoss(EntityMaid maid, LivingEntity boss) {
        MinecraftServer server = maid.getServer();
        if (server == null) {
            return false;
        }
        UUID maidUUID = maid.getUUID();
        UUID bossUUID = boss.getUUID();
        long currentTime = PortableTimerMath.overworldGameTime(server);
        Map<UUID, Long> bosses = MAID_ATTACKED_BOSSES.get(maidUUID);
        if (bosses == null) {
            return false;
        }
        cleanupExpiredBossAggro(maidUUID, bosses, currentTime);
        Long lastTime = bosses.get(bossUUID);
        return lastTime != null
                && PortableTimerMath.saturatingSubtract(currentTime, lastTime) < BOSS_AGGRO_TIMEOUT;
    }

    private static void cleanupExpiredBossAggro(UUID maidUUID, Map<UUID, Long> bosses, long currentTime) {
        bosses.entrySet().removeIf(entry ->
                PortableTimerMath.saturatingSubtract(currentTime, entry.getValue()) >= BOSS_AGGRO_TIMEOUT
        );
        if (bosses.isEmpty()) {
            MAID_ATTACKED_BOSSES.remove(maidUUID);
        }
    }
}
