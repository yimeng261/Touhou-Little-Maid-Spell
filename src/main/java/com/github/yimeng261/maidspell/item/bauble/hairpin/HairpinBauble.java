package com.github.yimeng261.maidspell.item.bauble.hairpin;

import com.github.tartaricacid.touhoulittlemaid.api.bauble.IMaidBauble;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.util.ItemsUtil;
import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.damage.InfoDamageSource;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.spell.manager.BaubleStateManager;
import com.mojang.logging.LogUtils;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import org.slf4j.Logger;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

public class HairpinBauble implements IMaidBauble {
    public static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadLocal<Deque<RedirectContext>> ACTIVE_REDIRECTS = new ThreadLocal<>();

    private static final class RedirectContext {
        private final EntityMaid maid;
        private final Player owner;
        private float redirectedAmount;
        private boolean captured;

        private RedirectContext(EntityMaid maid, Player owner) {
            this.maid = maid;
            this.owner = owner;
        }
    }

    public HairpinBauble() {
        NeoForge.EVENT_BUS.register(this);
    }

    private static RedirectContext currentRedirect() {
        Deque<RedirectContext> stack = ACTIVE_REDIRECTS.get();
        return stack == null ? null : stack.peekFirst();
    }

    private static boolean isMaidRedirecting(EntityMaid maid) {
        Deque<RedirectContext> stack = ACTIVE_REDIRECTS.get();
        if (stack == null) {
            return false;
        }
        for (RedirectContext ctx : stack) {
            if (ctx.maid == maid) {
                return true;
            }
        }
        return false;
    }

    public static boolean captureRedirectedDamage(Player player, float amount) {
        RedirectContext context = currentRedirect();
        if (context == null || context.owner != player) {
            return false;
        }
        context.redirectedAmount = Math.max(0.0f, amount);
        context.captured = true;
        return true;
    }

    public static boolean isSamplingOwnerDamage(LivingEntity entity) {
        RedirectContext context = currentRedirect();
        return context != null && context.owner == entity;
    }

    @Override
    public void onTick(EntityMaid maid, ItemStack baubleItem) {
        if (maid.tickCount % 10 == 0) {
            List<net.minecraft.core.Holder<MobEffect>> toRemove = maid.getActiveEffects().stream()
                    .map(MobEffectInstance::getEffect)
                    .filter(holder -> !holder.value().isBeneficial())
                    .toList();
            toRemove.forEach(maid::removeEffect);
        }
    }

    /**
     * 女仆 actuallyHurt 开头调用：盾牌、受击间隔与冰冻/头盔系数已结算，护甲尚未结算。
     * 这份伤害先经主人完整的受伤流程，女仆再承受主人实际掉的血量与被金心吸收的量；
     * 采样结束后主人的金心与无敌帧还原。
     */
    public static void redirectToOwner(EntityMaid maid, DamageSource source, DamageContainer container) {
        if (!BaubleStateManager.hasBauble(maid, MaidSpellItems.HAIRPIN)) {
            return;
        }
        LivingEntity owner = maid.getOwner();
        if (!(owner instanceof Player player)) {
            return;
        }
        // 主人死亡、跨维度或处于旁观模式时不采样，女仆按自身护甲结算原伤害；
        // 主人处于创造模式时仍然采样，女仆随主人一同免伤。
        if (!player.isAlive()
                || player.isDeadOrDying()
                || player.isRemoved()
                || player.level() != maid.level()
                || player.isSpectator()) {
            return;
        }
        if (source instanceof InfoDamageSource infoDamage && "hairpin_redirect".equals(infoDamage.msg_type)) {
            return;
        }

        if (isMaidRedirecting(maid)) {
            return;
        }

        float amount = container.getNewDamage();
        if (amount <= 0.0f) {
            return;
        }

        RedirectContext context = new RedirectContext(maid, player);
        Deque<RedirectContext> stack = ACTIVE_REDIRECTS.get();
        if (stack == null) {
            stack = new ArrayDeque<>(2);
            ACTIVE_REDIRECTS.set(stack);
        }
        stack.push(context);

        int previousInvulnerableTime = player.invulnerableTime;
        float previousAbsorption = player.getAbsorptionAmount();
        try {
            // 不改主人持久化的无敌标志；只临时清零无敌帧，采样后还原无敌帧与伤害吸收（金心）。
            InfoDamageSource hairpinDamage = InfoDamageSource.create(player.level(), "hairpin_redirect", source);
            hairpinDamage.setSourceEntity(maid);
            player.invulnerableTime = 0;
            player.hurt(hairpinDamage, amount);
            float absorptionConsumed = Math.max(0.0f, previousAbsorption - player.getAbsorptionAmount());
            float sampledAmount = (context.captured ? context.redirectedAmount : 0.0f) + absorptionConsumed;
            container.setNewDamage(sampledAmount);
        } finally {
            player.setAbsorptionAmount(previousAbsorption);
            player.invulnerableTime = previousInvulnerableTime;
            stack.pop();
            if (stack.isEmpty()) {
                ACTIVE_REDIRECTS.remove();
            }
        }
    }

    @SubscribeEvent
    public void beforeMaidEffectAdded(MobEffectEvent.Applicable event) {
        if (event.getEntity() instanceof EntityMaid maid && ItemsUtil.getBaubleSlotInMaid(maid, this) >= 0) {
            MobEffectInstance effectInstance = event.getEffectInstance();
            int fl = maid.getFavorabilityManager().getLevel();
            if (fl >= 3 && !effectInstance.getEffect().value().isBeneficial()) {
                event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
            }
            if (fl >= 2 && effectInstance.getEffect().value().isBeneficial()) {
                int duration = Math.max((int) (effectInstance.getDuration() * Config.hairpinBeneficialEffectExtension),
                        effectInstance.getDuration() + Config.hairpinMinExtensionTicks);
                effectInstance.update(new MobEffectInstance(effectInstance.getEffect(), duration,
                        effectInstance.getAmplifier(), effectInstance.isAmbient(), effectInstance.isVisible()));
            }
        }
    }
}
