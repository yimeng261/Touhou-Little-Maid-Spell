package com.github.yimeng261.maidspell.compat.spell_engine;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.spell_engine.api.spell.Spell;

/**
 * 一次女仆施法的安排：施放哪个法术、对谁施放。
 *
 * @param subject 伤害类法术是锁定的敌人，辅助类法术是受益者（女仆自己或主人）；整个施法期间不变
 * @param harmful 法术是否带伤害或减益意图，决定按敌人还是按受益者瞄准
 */
public record MaidCastPlan(Holder<Spell> spell, String spellId, LivingEntity subject, boolean harmful) {
}
