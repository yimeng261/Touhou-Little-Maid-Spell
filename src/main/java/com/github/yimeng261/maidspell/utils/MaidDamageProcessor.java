package com.github.yimeng261.maidspell.utils;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.Global;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.item.bauble.silverCercis.SilverCercisBauble;
import com.github.yimeng261.maidspell.item.bauble.soulBook.SoulBookBauble;
import com.github.yimeng261.maidspell.spell.manager.BaubleStateManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.ForgeRegistries;
import oshi.util.tuples.Pair;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class MaidDamageProcessor {
    private static final float HEALTH_EPSILON = 1.0E-4F;
    private static final ThreadLocal<AuthorizedHurtWrite> AUTHORIZED_HURT_WRITE = new ThreadLocal<>();

    private MaidDamageProcessor() {}

    private static final class AuthorizedHurtWrite {
        final LivingEntity entity;
        final float expectedHealth;
        final float clampedHealth;
        boolean consumed;

        AuthorizedHurtWrite(LivingEntity entity, float expectedHealth, float clampedHealth) {
            this.entity = entity;
            this.expectedHealth = expectedHealth;
            this.clampedHealth = clampedHealth;
        }
    }

    public record MaidHealthChange(boolean writeHealth, float health) {
        public static MaidHealthChange block() {
            return new MaidHealthChange(false, 0.0f);
        }

        public static MaidHealthChange write(float health) {
            return new MaidHealthChange(true, health);
        }
    }

    /**
     * 判断是否为最大生命值降低（如生命提升药水结束或卸下血量上限饰品）后的合法上限裁剪。
     */
    public static boolean isMaxHealthClamp(LivingEntity entity, float requestedHealth) {
        if (entity == null || !Float.isFinite(requestedHealth)) {
            return false;
        }
        float currentHealth = entity.getHealth();
        float maxHealth = entity.getMaxHealth();
        return Float.isFinite(currentHealth) && Float.isFinite(maxHealth)
                && maxHealth > 0.0F
                && currentHealth > maxHealth
                && Math.abs(requestedHealth - maxHealth) <= HEALTH_EPSILON;
    }

    /**
     * 在原版 {@code LivingEntity#actuallyHurt} / {@code Player#actuallyHurt} 调用
     * {@code setHealth(float)} 时颁发一次性线程局部令牌，替代脆弱的 CombatTracker 差值反推。
     */
    public static void runAuthorizedHurtHealthWrite(LivingEntity entity, float requestedHealth, Runnable action) {
        if (entity == null || !Float.isFinite(requestedHealth)) {
            action.run();
            return;
        }
        float maxHealth = Math.max(0.0F, entity.getMaxHealth());
        float clampedHealth = Mth.clamp(requestedHealth, 0.0F, maxHealth);
        AuthorizedHurtWrite previous = AUTHORIZED_HURT_WRITE.get();
        AUTHORIZED_HURT_WRITE.set(new AuthorizedHurtWrite(entity, requestedHealth, clampedHealth));
        try {
            action.run();
        } finally {
            if (previous == null) {
                AUTHORIZED_HURT_WRITE.remove();
            } else {
                AUTHORIZED_HURT_WRITE.set(previous);
            }
        }
    }

    public static boolean isCommonHurt(float requestedHealth, LivingEntity entity) {
        if (entity == null || !Float.isFinite(requestedHealth)) {
            return false;
        }
        AuthorizedHurtWrite write = AUTHORIZED_HURT_WRITE.get();
        if (write == null || write.consumed || write.entity != entity) {
            return false;
        }
        if (Math.abs(requestedHealth - write.expectedHealth) <= HEALTH_EPSILON
                || Math.abs(requestedHealth - write.clampedHealth) <= HEALTH_EPSILON) {
            write.consumed = true;
            return true;
        }
        return false;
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
                .thenComparing(e -> {
                    ResourceLocation key = ForgeRegistries.ITEMS.getKey(e.getKey());
                    return key == null ? "" : key.toString();
                }));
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

    static MaidHealthChange processSettledMaidDamage(EntityMaid maid, float requestedHealth) {
        return processMaidHealthDecrease(maid, requestedHealth, true);
    }

    private static MaidHealthChange processMaidHealthDecrease(EntityMaid maid, float requestedHealth,
                                                              boolean settledDamage) {
        if (!settledDamage && isMaxHealthClamp(maid, requestedHealth)) {
            return MaidHealthChange.write(maid.getMaxHealth());
        }

        float currentHealth = maid.getHealth();
        DataItem dataItem = new DataItem(maid, currentHealth - requestedHealth);

        processSilverCercis(dataItem);

        if (!settledDamage && !isCommonHurt(requestedHealth, maid)) {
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
