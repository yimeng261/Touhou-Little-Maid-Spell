package com.github.yimeng261.maidspell.test;

import com.github.yimeng261.maidspell.compat.iss4.entity.winefox.MagicalWinefoxBossEntity;
import com.github.yimeng261.maidspell.winefox.WinefoxSpellChoice;
import io.redspace.ironsspellbooks.registries.SpellRegistry;
import io.redspace.skillcasting.cast.SkillcastingData;
import io.redspace.skillcasting.summon.SummonHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

final class IronsTestApi {
    // The 4.x manager also fires at elapsed tick zero when cast before the entity tick.
    static final int BLAZE_SHOTS = 13;

    static boolean cast(Mob boss, LivingEntity target, String id) {
        return ((MagicalWinefoxBossEntity) boss).spells().castCustom(target, WinefoxSpellChoice.valid(id, 1));
    }

    static boolean copy(Mob boss, LivingEntity target, String id) {
        return ((MagicalWinefoxBossEntity) boss).spells().castInstant(target, SpellRegistry.getSpell(ResourceLocation.parse(id)), 1);
    }

    static boolean registered(ResourceLocation id) {
        var spell = SpellRegistry.getSpell(id);
        return spell != null && spell.getSkillId().equals(id);
    }

    static void interrupt(Mob boss) {
        ((MagicalWinefoxBossEntity) boss).cancelCast();
    }

    static boolean casting(Mob boss) {
        return ((MagicalWinefoxBossEntity) boss).isCasting();
    }

    static void endFight(Mob boss) {
        ((MagicalWinefoxBossEntity) boss).maidspell$returnAuthorized();
    }

    static boolean hasRecast(Mob caster, String id) {
        return SkillcastingData.get(caster).recasts().hasRecast(SpellRegistry.getSpell(ResourceLocation.parse(id)));
    }

    static boolean owns(Mob caster, Entity entity) {
        return SummonHelper.isSummon(entity) && SummonHelper.getOwner(entity) == caster;
    }
}
