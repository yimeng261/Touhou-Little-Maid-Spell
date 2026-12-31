package com.github.yimeng261.maidspell.test;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.MagicalWinefoxBossEntity;
import com.github.yimeng261.maidspell.winefox.WinefoxSpellChoice;
import com.github.yimeng261.maidspell.spell.data.MaidIronsSpellData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

final class IronsTestApi {
    // The 3.x spell emits once per five countdown ticks.
    static final int BLAZE_SHOTS = 12;

    static boolean cast(Mob boss, LivingEntity target, String id) {
        return ((MagicalWinefoxBossEntity) boss).spells().castCustom(target, WinefoxSpellChoice.valid(id, 1));
    }

    static boolean copy(Mob boss, LivingEntity target, String id) {
        return ((MagicalWinefoxBossEntity) boss).spells().castInstant(target, SpellRegistry.getSpell(ResourceLocation.parse(id)), 1);
    }

    static boolean registered(ResourceLocation id) {
        var spell = SpellRegistry.getSpell(id);
        return spell != null && spell.getSpellId().equals(id.toString());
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
        var magic = caster instanceof EntityMaid maid ? MaidIronsSpellData.getOrCreate(maid).getMagicData()
                : ((MagicalWinefoxBossEntity) caster).getMagicData();
        return magic.getPlayerRecasts().hasRecastForSpell(id);
    }

    static boolean owns(Mob caster, Entity entity) {
        return entity instanceof IMagicSummon summon && summon.getSummoner() == caster;
    }
}
