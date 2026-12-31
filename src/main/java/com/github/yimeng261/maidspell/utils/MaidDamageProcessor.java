package com.github.yimeng261.maidspell.utils;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.Global;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.item.bauble.silverCercis.SilverCercisBauble;
import com.github.yimeng261.maidspell.item.bauble.soulBook.SoulBookBauble;
import com.github.yimeng261.maidspell.spell.manager.BaubleStateManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.damagesource.CombatEntry;
import net.minecraft.world.damagesource.CombatTracker;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import oshi.util.tuples.Pair;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class MaidDamageProcessor {

    private MaidDamageProcessor() {}

    public record MaidHealthChange(boolean writeHealth, float health) {
        public static MaidHealthChange block() {
            return new MaidHealthChange(false, 0.0f);
        }

        public static MaidHealthChange write(float health) {
            return new MaidHealthChange(true, health);
        }
    }

    /** 允许的记账伤害与实际掉血之差。 */
    private static final float HURT_TOLERANCE = 0.1f;

    /**
     * 把生命写到 requestedHealth 若是原版伤害链的一次正常受伤，返回这一击的伤害量，否则返回 NaN。
     *
     * <p>正常受伤先在战斗记录里记一笔、同一 tick 内再按同样的量扣血，所以只认本 tick 记的最后一笔。
     * 写入方（原版 setHealth 与直接写同步数据的模组）会把生命截到 [0, 上限]，致死一击写下的是 0 而不是负数，
     * 此时记账伤害不小于当前生命也算对上，返回记账伤害而不是被截断的掉血量。
     *
     * <p>每笔战斗记录只放行一次：对上即作废，之后这次写入被饰品或发簪取消也一样，
     * 因为同一 tick 内按相同数额再写一次不是新的伤害。按引用比较，是因为缓存的伤害来源会让不同的两笔记录值相等。
     */
    public static float commonHurtDamage(float requestedHealth, LivingEntity entity) {
        CombatTracker tracker = entity.getCombatTracker();
        List<CombatEntry> entries = tracker.entries;
        if (entries.isEmpty() || tracker.lastDamageTime != entity.tickCount) {
            return Float.NaN;
        }
        CombatEntry last = entries.get(entries.size() - 1);
        SettledCombatEntryHolder settled = (SettledCombatEntryHolder) tracker;
        if (settled.maidspell$settledEntry() == last) {
            return Float.NaN;
        }
        float recorded = last.damage();
        float currentHealth = entity.getHealth();
        float dropped = currentHealth - requestedHealth;
        if (Math.abs(recorded - dropped) <= HURT_TOLERANCE) {
            settled.maidspell$markSettled(last);
            return dropped;
        }
        if (requestedHealth <= 0.0f && recorded >= currentHealth - HURT_TOLERANCE) {
            settled.maidspell$markSettled(last);
            return recorded;
        }
        return Float.NaN;
    }

    public static void processSoulBook(DataItem dataItem) {
        EntityMaid maid = dataItem.getMaid();
        if (!BaubleStateManager.hasBauble(maid, MaidSpellItems.SOUL_BOOK)) {
            return;
        }
        Pair<Boolean, Float> result = SoulBookBauble.damageCalc(maid, dataItem.getAmount());
        if (!result.getA()) {
            dataItem.setCanceled(true);
            return;
        }
        dataItem.setAmount(result.getB());
        SoulBookBauble.recordHurt(maid);
    }

    public static void applyBaubleHandlers(DataItem dataItem, EntityMaid maid) {
        if (dataItem.isCanceled()) {
            return;
        }
        for (Map.Entry<Item, Function<DataItem, Void>> entry : Global.baubleSetHealthHandlers.entrySet()) {
            if (dataItem.isCanceled()) {
                return;
            }
            if (BaubleStateManager.hasBauble(maid, entry.getKey())) {
                entry.getValue().apply(dataItem);
            }
        }
        if (dataItem.isCanceled()) {
            return;
        }

        List<Map.Entry<Item, Function<DataItem, Void>>> finalHandlers =
                new ArrayList<>(Global.baubleSetHealthFinalHandlers.entrySet());
        finalHandlers.sort(Comparator
                .comparingInt((Map.Entry<Item, Function<DataItem, Void>> e) -> finalHandlerPriority(e.getKey()))
                .thenComparing(e -> BuiltInRegistries.ITEM.getKey(e.getKey()).toString()));
        for (Map.Entry<Item, Function<DataItem, Void>> entry : finalHandlers) {
            if (dataItem.isCanceled()) {
                return;
            }
            if (BaubleStateManager.hasBauble(maid, entry.getKey())) {
                entry.getValue().apply(dataItem);
            }
        }
    }

    /**
     * 为最终减伤处理器提供确定性执行顺序：
     * 1. 梦云水晶（30% 抗性 + 单次伤害上限 40）先于分摊/联动减半结算，
     *    确保同戴梦云水晶与双心链时稳定生效且不受 ConcurrentHashMap 哈希顺序影响。
     */
    private static int finalHandlerPriority(Item item) {
        if (item == MaidSpellItems.DREAM_CAT_CRYSTAL.get()) {
            return 100;
        }
        if (item == MaidSpellItems.DOUBLE_HEART_CHAIN.get()) {
            return 200;
        }
        return 1000;
    }

    public static MaidHealthChange processMaidHealthDecrease(EntityMaid maid, float requestedHealth) {
        return processMaidHealthDecrease(maid, requestedHealth, false);
    }

    /** 魂之书结算点传来的是 actuallyHurt 未截断的目标生命，本身就是一次正常受伤，不再对战斗记录。 */
    static MaidHealthChange processSettledMaidDamage(EntityMaid maid, float requestedHealth) {
        return processMaidHealthDecrease(maid, requestedHealth, true);
    }

    private static MaidHealthChange processMaidHealthDecrease(EntityMaid maid, float requestedHealth,
                                                              boolean settledDamage) {
        float currentHealth = maid.getHealth();
        float hurtDamage = settledDamage ? currentHealth - requestedHealth : commonHurtDamage(requestedHealth, maid);
        boolean commonHurt = !Float.isNaN(hurtDamage);
        DataItem dataItem = new DataItem(maid, commonHurt ? hurtDamage : currentHealth - requestedHealth);

        processSilverCercis(dataItem);

        if (!commonHurt) {
            return MaidHealthChange.block();
        }

        processSoulBook(dataItem);
        if (dataItem.isCanceled()) {
            return MaidHealthChange.block();
        }

        applyBaubleHandlers(dataItem, maid);

        if (dataItem.isCanceled()) {
            return MaidHealthChange.block();
        }

        return MaidHealthChange.write(Math.max(0.0f, currentHealth - dataItem.getAmount()));
    }

    private static void processSilverCercis(DataItem dataItem) {
        EntityMaid maid = dataItem.getMaid();
        if (!BaubleStateManager.hasBauble(maid, MaidSpellItems.SLIVER_CERCIS)) {
            return;
        }
        LivingEntity target = maid.getLastAttacker();
        if (target == null) {
            return;
        }
        if (!IAuthoritativeHealth.combatAlive(target)) {
            target = maid.getTarget();
        }

        SilverCercisBauble.handleSilverCercis(maid, target, dataItem);
    }
}
