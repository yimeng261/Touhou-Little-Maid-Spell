package com.github.yimeng261.maidspell.compat.iss4.event;

import com.github.yimeng261.maidspell.compat.iss4.entity.winefox.MagicalWinefoxBossEntity;
import com.github.yimeng261.maidspell.effect.StaranchorStunEffect;
import io.redspace.ironsspellbooks.spells.AbstractSpell;
import io.redspace.skillcasting.cast.*;
import io.redspace.skillcasting.event.SkillCastEvent;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;

/** 只由铁魔法联动加载，负责在眩晕时打断施法并拦截新的施法。 */
public final class StaranchorStunSpellInterrupt {
    private StaranchorStunSpellInterrupt() {
    }

    public static void interrupt(LivingEntity entity) {
        if (entity instanceof MagicalWinefoxBossEntity boss) {
            boss.startStaranchorStun();
        }
        if (SkillcastingData.has(entity) && SkillcastingData.get(entity).getActiveSkill() instanceof AbstractSpell) {
            SkillcastingManager.cancelCast(CasterRef.entity(entity), CastEndReason.INTERRUPTED);
        }
    }

    @SubscribeEvent
    public static void onSpellPreCast(SkillCastEvent.PreCast event) {
        if (event.getSkill().value() instanceof AbstractSpell && event.getCastContext().entityOwner() instanceof LivingEntity caster && StaranchorStunEffect.isStunned(caster)) event.setCanceled(true);
    }
}
