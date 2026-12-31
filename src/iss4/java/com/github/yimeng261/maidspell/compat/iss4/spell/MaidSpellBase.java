package com.github.yimeng261.maidspell.compat.iss4.spell;

import io.redspace.ironsspellbooks.spells.AbstractSpell;
import io.redspace.skillcasting.cast.*;
import net.minecraft.world.entity.LivingEntity;

abstract class MaidSpellBase extends AbstractSpell {
    protected float getSpellPower(int level, LivingEntity caster) {
        if (caster == null) return baseSpellPower + spellPowerPerLevel * (level - 1);
        var active = SkillcastingData.has(caster) ? SkillcastingData.get(caster).getActiveCast() : null;
        if (active != null && active.context().skill().value() == this && active.context().getSkillLevel() == level) {
            return getSpellPower(active.context());
        }
        return getSpellPower(SkillcastingManager.buildCastContext(CasterRef.entity(caster), holder(), level, CastSource.EMPTY));
    }
}
