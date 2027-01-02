package com.github.yimeng261.maidspell.compat.spell_engine;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.MaidSpellAllies;
import com.github.yimeng261.maidspell.compat.MaidSpellAllyResolver;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * 女仆一方在 Spell Engine 敌我表里的补充判定。
 * <p>
 * Spell Engine 按主人是否在场给宠物定关系：主人不在线时，主人的其他宠物只算"友善"，直接伤害照样命中。
 * 女仆及其召唤物施法时改按本模组的友军判定，主人在不在线结果都一样。
 */
public final class SpellEngineMaidRelations {
    private SpellEngineMaidRelations() {
    }

    /** 施法者是女仆或女仆名下的实体，且目标是她的友军 */
    public static boolean isAllyOfMaidCaster(LivingEntity caster, Entity target) {
        return caster != target
                && MaidSpellAllyResolver.isOwnedBy(caster, EntityMaid.class)
                && MaidSpellAllies.areFriendly(caster, target);
    }
}
