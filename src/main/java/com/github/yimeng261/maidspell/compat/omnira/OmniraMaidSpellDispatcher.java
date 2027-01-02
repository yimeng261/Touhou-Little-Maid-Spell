package com.github.yimeng261.maidspell.compat.omnira;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.task.SpellCombatFarTask;
import com.mcmagic.omnira.item.staff.StaffAssembly;
import com.mcmagic.omnira.spell.SpellCasting;
import com.mcmagic.omnira.spell.SpellPattern;
import com.mcmagic.omnira.spell.SpellPayload;
import com.mcmagic.omnira.spell.SpellShapeKeyword;
import com.mcmagic.omnira.spell.SpellTargetKeyword;
import com.mcmagic.omnira.spell.SpellTargetingRule;
import com.mcmagic.omnira.spell.entity.SpellEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 以女仆为所有者生成万象的法术实体。万象的 {@code SpellCasting.cast} 只接受玩家，
 * 这里按女仆的战斗场景重做一份形态分派：只朝敌对目标施放，改方块的功能类效果因所有者不是玩家而不生效
 */
public final class OmniraMaidSpellDispatcher {
    /**
     * 直接施放（无形态）要贴身，取玩家默认实体交互距离 3 再放宽一格，女仆近身走位才够得着
     */
    private static final double DIRECT_REACH = 4.0;

    private OmniraMaidSpellDispatcher() {
    }

    /**
     * 施放一颗水晶，返回是否真的放出了法术；形态不支持、目标不在范围或看不见时返回 false
     */
    public static boolean cast(EntityMaid maid, @Nullable LivingEntity target, SpellPattern pattern,
                               SpellPayload payload, double power, StaffAssembly.Stats stats) {
        if (!(maid.level() instanceof ServerLevel level) || pattern == null) {
            return false;
        }
        if (pattern.unordered()) {
            pattern = SpellCasting.rollUnordered(level.random);
        }
        // 时间、空间、万象三种复合微核与混沌理论依赖玩家的持续施法和世界轮转，女仆不支持
        if (pattern.composite()) {
            return false;
        }
        SpellTargetKeyword targetKeyword = pattern.targetKeyword();
        SpellShapeKeyword shape = pattern.shapeKeyword();
        boolean aimsAtTarget = targetKeyword == SpellTargetKeyword.TARGET || targetKeyword == SpellTargetKeyword.AIM;
        if (aimsAtTarget && !reachable(maid, target, targetKeyword, shape, stats)) {
            return false;
        }

        boolean cast;
        if (shape == null) {
            cast = castDirect(level, maid, target, targetKeyword, payload, power, stats);
        } else {
            cast = switch (shape) {
                case PROJECTILE -> aimsAtTarget && castProjectile(level, maid, target, targetKeyword, payload, power, stats);
                case BURST -> castBurst(level, maid, target, targetKeyword, payload, power);
                case BARRIER -> targetKeyword == SpellTargetKeyword.SELF && castWard(level, maid, payload, power, stats);
                case ORBIT -> targetKeyword == SpellTargetKeyword.SELF && castOrbit(level, maid, payload, power, stats);
            };
        }
        if (cast) {
            level.playSound(null, maid.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, .6F, 1.1F);
        }
        return cast;
    }

    /**
     * 选取距离取玩家规则（基础 12 指定或 16 瞄准，射程强化翻倍，再加选取加成）与远程任务站位带中的较大者
     */
    private static boolean reachable(EntityMaid maid, @Nullable LivingEntity target, SpellTargetKeyword targetKeyword,
                                     @Nullable SpellShapeKeyword shape, StaffAssembly.Stats stats) {
        if (target == null || !SpellCasting.validTarget(target) || !maid.hasLineOfSight(target)) {
            return false;
        }
        double distance = maid.getEyePosition().distanceTo(target.getBoundingBox().getCenter());
        if (shape == null) {
            return distance <= DIRECT_REACH * (1 + stats.selectionBonus());
        }
        // 瞄准类弹射物沿视线一直飞，不受选取距离限制
        if (shape == SpellShapeKeyword.PROJECTILE && targetKeyword == SpellTargetKeyword.AIM) {
            return true;
        }
        double base = targetKeyword == SpellTargetKeyword.TARGET
                ? SpellTargetingRule.TARGET_MAX_RANGE : SpellTargetingRule.AIM_MAX_RANGE;
        double scale = stats.rangeMultiplier() > 1 ? 2 : 1;
        // 远程任务的站位带最远超过 12 格，按玩家距离会让女仆在自己选的站位上放不出指定法术；多留一格给走位时的漂移
        double engageReach = SpellCombatFarTask.farEngageBand()[1] + 1;
        return distance <= Math.max(base * (scale + stats.selectionBonus()), engageReach);
    }

    private static boolean castDirect(ServerLevel level, EntityMaid maid, @Nullable LivingEntity target,
                                      SpellTargetKeyword targetKeyword, SpellPayload payload, double power,
                                      StaffAssembly.Stats stats) {
        LivingEntity recipient;
        if (targetKeyword == SpellTargetKeyword.SELF) {
            // 对自身的伤害会被敌我拦截吞掉，负面效果却会落到女仆身上
            if (payload.hasHarm()) {
                return false;
            }
            recipient = maid;
        } else if (targetKeyword == SpellTargetKeyword.TARGET || targetKeyword == SpellTargetKeyword.AIM) {
            recipient = target;
        } else {
            return false;
        }
        SpellEntity effect = SpellEntity.spawn(level, maid, SpellEntity.Kind.BURST, maid.position());
        effect.directSingleTarget(recipient != maid);
        effect.configure(power, payload);
        effect.rangeMultiplier(stats.rangeMultiplier());
        effect.suppressCloud();
        effect.applyEffects(recipient);
        effect.discard();
        return true;
    }

    private static boolean castProjectile(ServerLevel level, EntityMaid maid, LivingEntity target,
                                          SpellTargetKeyword targetKeyword, SpellPayload payload, double power,
                                          StaffAssembly.Stats stats) {
        Vec3 center = target.getBoundingBox().getCenter();
        Vec3 direction = center.subtract(maid.getEyePosition()).normalize();
        SpellEntity projectile = spawn(level, maid, SpellEntity.Kind.PROJECTILE, maid.getEyePosition(), payload, power, stats);
        projectile.setDeltaMovement(direction.scale(SpellCasting.PROJECTILE_SPEED * projectile.speedMultiplier()));
        if (targetKeyword == SpellTargetKeyword.TARGET) {
            projectile.home(target, center);
        }
        return true;
    }

    private static boolean castBurst(ServerLevel level, EntityMaid maid, @Nullable LivingEntity target,
                                     SpellTargetKeyword targetKeyword, SpellPayload payload, double power) {
        Vec3 center;
        if (targetKeyword == SpellTargetKeyword.SELF) {
            center = maid.getBoundingBox().getCenter();
            // 以自身为中心的伤害爆发等敌人贴近再放，免得白白空放
            if (payload.hasHarm() && (target == null
                    || target.getBoundingBox().getCenter().distanceTo(center) >= SpellCasting.BURST_RADIUS)) {
                return false;
            }
        } else if (targetKeyword == SpellTargetKeyword.TARGET || targetKeyword == SpellTargetKeyword.AIM) {
            center = target.getBoundingBox().getCenter();
        } else {
            return false;
        }
        SpellCasting.burst(level, maid, power, payload, center, false);
        return true;
    }

    private static boolean castWard(ServerLevel level, EntityMaid maid, SpellPayload payload, double power,
                                    StaffAssembly.Stats stats) {
        Vec3 center = maid.getBoundingBox().getCenter();
        spawn(level, maid, SpellEntity.Kind.WARD, center, payload, power, stats).follow(maid);
        return true;
    }

    private static boolean castOrbit(ServerLevel level, EntityMaid maid, SpellPayload payload, double power,
                                     StaffAssembly.Stats stats) {
        Vec3 center = maid.getBoundingBox().getCenter();
        long orbCount = Math.round(4 * stats.rangeMultiplier());
        for (int index = 0; index < orbCount; index++) {
            SpellEntity orb = spawn(level, maid, SpellEntity.Kind.ORB, center, payload, power, stats);
            orb.orbit(center, index, java.util.List.of());
            orb.follow(maid);
        }
        return true;
    }

    private static SpellEntity spawn(ServerLevel level, EntityMaid maid, SpellEntity.Kind kind, Vec3 position,
                                     SpellPayload payload, double power, StaffAssembly.Stats stats) {
        SpellEntity spell = SpellEntity.spawn(level, maid, kind, position);
        spell.configure(power, payload);
        spell.speedMultiplier(stats.speedMultiplier());
        spell.rangeMultiplier(stats.rangeMultiplier());
        return spell;
    }
}
