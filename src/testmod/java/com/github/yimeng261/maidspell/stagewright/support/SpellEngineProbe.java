package com.github.yimeng261.maidspell.stagewright.support;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.compat.spell_engine.MaidSpellEngineCastController;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.spell_engine.api.spell.registry.SpellRegistry;
import net.spell_engine.internals.casting.SpellCast;
import net.spell_engine.internals.casting.SpellCaster;
import net.spell_engine.internals.target.EntityRelations;

/**
 * 读 Spell Engine 一侧的状态，结果一律折成字符串：测试类本身不出现 Spell Engine 的类型，
 * 没装它的场景里加载测试类才不会出错。只在装了 Spell Engine 的场景里调用。
 */
public final class SpellEngineProbe {
    private SpellEngineProbe() {
    }

    /** 实体作为 Spell Engine 施法者正在施放的法术编号；没在施法或不是施法者时为空串。两端都能调 */
    public static String castingSpellId(Entity entity) {
        if (!(entity instanceof SpellCaster.Entity caster)) {
            return "";
        }
        SpellCast.Process process = caster.getSpellCastProcess();
        return process == null ? "" : process.id().toString();
    }

    /** 女仆是否实现了 Spell Engine 的施法者接口（条件 mixin 是否生效） */
    public static boolean isSpellCaster(EntityMaid maid) {
        return maid instanceof SpellCaster.Entity;
    }

    /** Spell Engine 敌我表里 attacker 对 target 的关系名 */
    public static String relation(LivingEntity attacker, Entity target) {
        return EntityRelations.getRelation(attacker, target).name();
    }

    /** 施法者完整放完一次 spellId 后该写入的冷却 tick；法术没有注册时抛出 */
    public static int cooldownTicks(LivingEntity caster, String spellId) {
        var spell = SpellRegistry.from(caster.level()).getHolder(ResourceLocation.parse(spellId))
                .orElseThrow(() -> new IllegalArgumentException("没有注册法术 " + spellId));
        return MaidSpellEngineCastController.cooldownTicks(caster, spell, 1F);
    }
}
