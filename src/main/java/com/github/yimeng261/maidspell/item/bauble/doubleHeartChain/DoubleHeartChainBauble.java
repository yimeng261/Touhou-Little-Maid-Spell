package com.github.yimeng261.maidspell.item.bauble.doubleHeartChain;

import com.github.tartaricacid.touhoulittlemaid.api.bauble.IMaidBauble;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.Global;
import com.github.yimeng261.maidspell.damage.InfoDamageSource;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.spell.manager.BaubleStateManager;
import com.github.yimeng261.maidspell.utils.MaidSuppressionZone;
import net.minecraft.world.entity.player.Player;

import java.util.IdentityHashMap;

public class DoubleHeartChainBauble implements IMaidBauble {
    private static final ThreadLocal<IdentityHashMap<EntityMaid, Integer>> ACTIVE_SHARED_DAMAGE =
            ThreadLocal.withInitial(IdentityHashMap::new);

    private static boolean isSharingDamage(EntityMaid maid) {
        return maid != null && ACTIVE_SHARED_DAMAGE.get().containsKey(maid);
    }

    private static void pushSharedDamage(EntityMaid maid) {
        if (maid == null) {
            return;
        }
        ACTIVE_SHARED_DAMAGE.get().merge(maid, 1, Integer::sum);
    }

    private static void popSharedDamage(EntityMaid maid) {
        if (maid == null) {
            return;
        }
        IdentityHashMap<EntityMaid, Integer> activeCalls = ACTIVE_SHARED_DAMAGE.get();
        Integer depth = activeCalls.get(maid);
        if (depth == null) {
            return;
        }
        if (depth <= 1) {
            activeCalls.remove(maid);
            if (activeCalls.isEmpty()) {
                ACTIVE_SHARED_DAMAGE.remove();
            }
        } else {
            activeCalls.put(maid, depth - 1);
        }
    }

    static {
        // 女仆受到伤害时，平摊给主人
        Global.baubleSetHealthFinalHandlers.put(MaidSpellItems.DOUBLE_HEART_CHAIN.get(), (data) -> {
            if (data.isCanceled() || data.getAmount() <= 0.0f) {
                return null;
            }
            EntityMaid maid = data.getMaid();
            Player owner = (Player) maid.getOwner();
            if (owner != null && !owner.level().isClientSide) {
                float originalDamage = data.getAmount();

                // 梦云水晶组合：主人不承担伤害，女仆只受 50%
                if (BaubleStateManager.hasBauble(maid, MaidSpellItems.DREAM_CAT_CRYSTAL)) {
                    data.setAmount(originalDamage * 0.5f);
                } else if (owner.level() != maid.level()
                        || !owner.isAlive()
                        || owner.isDeadOrDying()
                        || owner.isRemoved()
                        || owner.isSpectator()
                        || MaidSuppressionZone.suppresses(maid)
                        || MaidSuppressionZone.suppresses(owner)
                        || maid.distanceTo(owner) > Config.doubleHeartChainMaxDistance) {
                    // 跨维度、主人已死亡/旁观、处于压制区或超出生效距离：不分摊给主人，女仆承受全额伤害
                    return null;
                } else if (!isSharingDamage(maid)) {
                    float sharedDamage = originalDamage * (float) Config.doubleHeartChainShareRatio; // 使用配置的分摊比例

                    // 女仆承担配置比例的伤害
                    data.setAmount(sharedDamage);
                    pushSharedDamage(maid);
                    try {
                        // 使用安全的创建方法，基于默认伤害源
                        var defaultDamageSource = owner.damageSources().generic();
                        var infoDamageSource = InfoDamageSource.create(owner.level(), "double_heart_chain", defaultDamageSource);
                        owner.hurt(infoDamageSource, sharedDamage);
                    } finally {
                        popSharedDamage(maid);
                    }
                }
            }
            return null;
        });
    }
}
