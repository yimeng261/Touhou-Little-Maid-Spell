package com.github.yimeng261.maidspell.compat.iss4.entity.winefox;

import io.redspace.ironsspellbooks.spells.AbstractSpell;
import io.redspace.skillcasting.cast.CastContext;
import io.redspace.skillcasting.cast.CastEndReason;
import io.redspace.skillcasting.cast.CastType;
import io.redspace.skillcasting.cast.CasterRef;
import io.redspace.skillcasting.cast.SkillcastingManager;
import io.redspace.skillcasting.component.TargetedEntitiesData;
import io.redspace.skillcasting.event.SummonEvent;
import io.redspace.skillcasting.recast.RecastResult;
import io.redspace.skillcasting.registry.SkillcastingComponentTypes;
import io.redspace.skillcasting.resolver.MobAimDirectionResolver;
import io.redspace.skillcasting.summon.SummonHelper;
import io.redspace.skillcasting.summon.SummonManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

/** 星之魔女在铁魔法 4.x 下的施法、模仿收尾、重施与召唤清理桥接。 */
public final class WinefoxCastBridge {
    private final MagicalWinefoxBossEntity boss;
    private boolean copyingSpell;
    private boolean mimicPending;

    public WinefoxCastBridge(MagicalWinefoxBossEntity boss) {
        this.boss = boss;
    }

    public boolean startSpell(AbstractSpell spell, int spellLevel, @Nullable LivingEntity selected,
                              boolean needsTargetData, boolean copy) {
        boolean started = SkillcastingManager.initiateMobCast(boss, spell.holder(), spellLevel, ctx -> {
            if (selected != null && selected != boss.getTarget()) {
                ctx.set(SkillcastingComponentTypes.TARGETED_ENTITIES, new TargetedEntitiesData(selected));
                ctx.set(SkillcastingComponentTypes.DIRECTION_RESOLVER, new MobAimDirectionResolver(selected));
            }
            if (copy) {
                ctx.set(SkillcastingComponentTypes.CAST_TIME, spell.getCastType() == CastType.CONTINUOUS
                        ? Math.max(1, spell.continuousInterval()) : 0);
                ctx.remove(SkillcastingComponentTypes.RECAST_CONFIG);
            }
        });
        copyingSpell = started && copy;
        return started;
    }

    public void finishCopiedChannel(CastContext ctx) {
        if (copyingSpell && ctx.skill().value().getCastType() == CastType.CONTINUOUS) {
            // 持续法术每次脉冲触发一次 PostCast，模仿版在首段生效后立即结束。
            SkillcastingManager.cancelCast(ctx.caster(), CastEndReason.COMPLETED);
        }
    }

    public void spellFinished(CastContext ctx, CastEndReason reason) {
        boolean copied = copyingSpell;
        copyingSpell = false;
        if (!reason.isCompletion() || !boss.isBattleActive() || boss.isTransitioning()) {
            return;
        }
        boolean combo = boss.isSwordPrisonComboActive();
        boss.onSpellReleased(ctx.skill().value().getSkillId().toString(), true, true);
        // Complete 早于上一发停止包发送，推迟到下一次服务端 AI 刻再触发模仿施法。
        mimicPending = !copied && !combo && !boss.isSwordPrisonComboActive();
    }

    public void beforeCustomServerAiStep() {
    }

    public void afterCustomServerAiStep() {
        if (mimicPending) {
            mimicPending = false;
            if (boss.isBattleActive() && !boss.isTransitioning() && !boss.isCasting()) {
                WinefoxSpellMimic.afterSpell(boss);
            }
        }
    }

    public void onCancelCast() {
    }

    public void clearStaleCasting(String reason) {
        if (!boss.level().isClientSide && boss.isCasting()) {
            boss.cancelCast();
        }
    }

    public void resetCastingOnLoad() {
        if (!boss.level().isClientSide && boss.isCasting()) {
            boss.cancelCast();
        }
    }

    public void resendCastingStateTo(ServerPlayer player) {
    }

    public void clearSummonsAndRecasts(ServerLevel serverLevel) {
        var ref = CasterRef.entity(boss);
        for (Entity summon : SummonHelper.getSummons(serverLevel.getServer(), ref.id())) {
            SummonManager.unsummon(summon, SummonEvent.Ended.Reason.DISMISSED);
        }
        var windows = ref.skillcastingData().recasts();
        for (var recast : windows.getActiveRecasts()) {
            windows.removeRecast(ref, recast.skill(), RecastResult.DEATH);
        }
        mimicPending = false;
        copyingSpell = false;
    }
}
