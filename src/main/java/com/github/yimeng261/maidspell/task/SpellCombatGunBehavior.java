package com.github.yimeng261.maidspell.task;

import com.github.tartaricacid.touhoulittlemaid.compat.gun.common.GunCommonUtil;
import com.github.tartaricacid.touhoulittlemaid.compat.gun.common.ai.GunShootTargetTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.spell.manager.SpellBookManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.ItemStack;

/** 与法术战斗任务共用攻击目标，开火、换弹和射击冷却交给 TLM 的枪械行为处理。 */
final class SpellCombatGunBehavior extends GunShootTargetTask {
    private final SpellCombatMeleeTask task;

    SpellCombatGunBehavior(SpellCombatMeleeTask task) {
        this.task = task;
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, EntityMaid maid) {
        LivingEntity target = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        return canUseGun(maid, target, maid.getMainHandItem());
    }

    @Override
    protected void tick(ServerLevel level, EntityMaid maid, long gameTime) {
        LivingEntity target = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        ItemStack mainHand = maid.getMainHandItem();
        if (!canUseGun(maid, target, mainHand)) {
            return;
        }

        // 施法或被遮挡时只暂停射击、不结束行为，否则射击冷却会被重置。
        if (SpellBookManager.getOrCreateManager(maid).isCasting(maid)
                || maid.isUsingItem()
                || !maid.getSensing().hasLineOfSight(target)
                || !GunCommonUtil.canSee(maid, target).orElse(false)) {
            // Superb Warfare 的枪仍要每刻更新，正在进行的换弹才能完成。
            GunCommonUtil.tick(maid, target, mainHand);
            return;
        }

        super.tick(level, maid, gameTime);
    }

    private boolean canUseGun(EntityMaid maid, LivingEntity target, ItemStack mainHand) {
        return GunCommonUtil.isGun(mainHand)
                && !maid.isMaidInSittingPose()
                && !maid.isOrderedToSit()
                && !maid.isPassenger()
                && SpellCombatMeleeTask.isValidSpellCombatTarget(maid, target)
                && IAuthoritativeHealth.combatAlive(target)
                && !IAuthoritativeHealth.deadOrDying(target)
                && !task.farAway(target, maid);
    }
}
