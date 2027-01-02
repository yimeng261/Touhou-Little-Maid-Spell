package com.github.yimeng261.maidspell.compat.iss4;

import com.github.yimeng261.maidspell.compat.iss4.spell.ModifiedStarfallSpell;
import io.redspace.ironsspellbooks.config.spell_config.SpellConfigManager;
import io.redspace.ironsspellbooks.config.spell_config.SpellConfigParameter;
import io.redspace.ironsspellbooks.entity.mobs.abstract_spell_casting_mob.AbstractSpellCastingMob;
import io.redspace.ironsspellbooks.entity.spells.comet.Comet;
import io.redspace.ironsspellbooks.item.spell_containers.ScrollContainer;
import io.redspace.ironsspellbooks.registries.SpellRegistry;
import io.redspace.ironsspellbooks.spells.AbstractSpell;
import io.redspace.skillcasting.cast.SkillcastingData;
import io.redspace.skillcasting.cast.SkillcastingManager;
import io.redspace.skillcasting.registry.SkillcastingAttributes;
import io.redspace.skillcasting.relation.Allyship;
import io.redspace.skillcasting.summon.SummonHelper;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** 铁魔法 4.x 与 Skillcasting 平台适配层，对外与 3.x 版本保持同名方法。 */
public final class IronsPlatform {
    private IronsPlatform() {
    }

    public static Holder<Attribute> cooldownReductionAttribute() {
        return SkillcastingAttributes.COOLDOWN_REDUCTION;
    }

    public static Holder<Attribute> castTimeReductionAttribute() {
        return SkillcastingAttributes.CAST_TIME_REDUCTION;
    }

    public static Holder<Attribute> castingMovespeedAttribute() {
        return SkillcastingAttributes.CASTING_MOVESPEED;
    }

    public static DamageSource damageSource(AbstractSpell spell, Level level, Entity projectile, @Nullable Entity caster) {
        return spell.getDamageSource(level, projectile, caster);
    }

    public static DamageSource zeroIFramesDamageSource(AbstractSpell spell, Level level, Entity projectile, @Nullable Entity caster) {
        return spell.getDamageSource(level, projectile, caster).setIFrames(0);
    }

    public static ResourceLocation spellId(AbstractSpell spell) {
        return spell.getSkillId();
    }

    public static boolean isValidSpell(@Nullable AbstractSpell spell) {
        return spell != null;
    }

    public static @Nullable AbstractSpell noSpell() {
        return null;
    }

    /** 供生物 AI 目标尝试施放指定法术，成功时返回施法时长刻数，失败返回 -1。 */
    public static int tryGoalCast(AbstractSpellCastingMob mob, @Nullable AbstractSpell spell, int spellLevel, LivingEntity target) {
        if (spell == null || !SkillcastingManager.initiateMobCast(mob, spell.holder(), spellLevel, null)) {
            return -1;
        }
        return SkillcastingData.get(mob).castDuration();
    }

    public static AbstractSpell summonSwordsSpell() {
        return SpellRegistry.SUMMON_SWORDS_SPELL.get();
    }

    public static AbstractSpell shadowSlashSpell() {
        return SpellRegistry.SHADOW_SLASH_SPELL.get();
    }

    public static int baseCooldownTicks(@Nullable AbstractSpell spell) {
        if (spell == null) {
            return 20;
        }
        if (spell instanceof ModifiedStarfallSpell) {
            return ModifiedStarfallSpell.COOLDOWN_TICKS;
        }
        return (int) (SpellConfigManager.getSpellConfigValue(spell, SpellConfigParameter.COOLDOWN_IN_SECONDS) * 20);
    }

    public static boolean isCastingSpell(LivingEntity entity) {
        return SkillcastingData.has(entity) && SkillcastingData.get(entity).getActiveSkill() instanceof AbstractSpell;
    }

    public static void setScrollSpell(ItemStack scroll, AbstractSpell spell, int level) {
        ScrollContainer.set(scroll, spell, level);
    }

    public static boolean isSummon(Entity entity) {
        return SummonHelper.isSummon(entity);
    }

    public static boolean isFriendlyFireBetween(Entity attacker, Entity target) {
        return Allyship.isFriendlyFireBetween(attacker, target);
    }

    public static void setCometRadius(Comet comet, float radius) {
        comet.setRadius(radius);
    }

    public static float cometRadius(Comet comet) {
        return comet.getRadius();
    }

    public static void playCometImpactSound(Comet comet) {
        comet.getImpactSound().ifPresent(sound -> sound.play(comet.level(), comet.position(), SoundSource.NEUTRAL));
    }

    public static void initiateMobCast(AbstractSpellCastingMob mob, AbstractSpell spell, int spellLevel) {
        SkillcastingManager.initiateMobCast(mob, spell.holder(), spellLevel, null);
    }

    public static String activeSpellId(AbstractSpellCastingMob mob) {
        var skill = SkillcastingData.get(mob).getActiveSkill();
        return skill == null ? "" : skill.getSkillId().toString();
    }

    public static int castDurationRemaining(AbstractSpellCastingMob mob) {
        return SkillcastingData.get(mob).castDurationRemaining(mob.level().getGameTime());
    }
}
