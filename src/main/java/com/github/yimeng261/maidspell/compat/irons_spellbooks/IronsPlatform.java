package com.github.yimeng261.maidspell.compat.irons_spellbooks;

import io.redspace.ironsspellbooks.api.entity.IMagicEntity;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.damage.DamageSources;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import io.redspace.ironsspellbooks.entity.mobs.abstract_spell_casting_mob.AbstractSpellCastingMob;
import io.redspace.ironsspellbooks.entity.spells.comet.Comet;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** 铁魔法 3.x 平台适配层，与 4.x 版本对外保持同名方法以复用共享实体与逻辑源码。 */
public final class IronsPlatform {
    private IronsPlatform() {
    }

    public static Holder<Attribute> cooldownReductionAttribute() {
        return AttributeRegistry.COOLDOWN_REDUCTION;
    }

    public static Holder<Attribute> castTimeReductionAttribute() {
        return AttributeRegistry.CAST_TIME_REDUCTION;
    }

    public static Holder<Attribute> castingMovespeedAttribute() {
        return AttributeRegistry.CASTING_MOVESPEED;
    }

    public static DamageSource damageSource(AbstractSpell spell, Level level, Entity projectile, @Nullable Entity caster) {
        return spell.getDamageSource(projectile, caster);
    }

    public static DamageSource zeroIFramesDamageSource(AbstractSpell spell, Level level, Entity projectile, @Nullable Entity caster) {
        return spell.getDamageSource(projectile, caster).setIFrames(0);
    }

    public static ResourceLocation spellId(AbstractSpell spell) {
        return spell.getSpellResource();
    }

    public static boolean isValidSpell(@Nullable AbstractSpell spell) {
        return spell != null && spell != SpellRegistry.none();
    }

    public static @Nullable AbstractSpell noSpell() {
        return SpellRegistry.none();
    }

    /** 供生物 AI 目标尝试施放指定法术，成功时返回施法时长刻数，失败返回 -1。 */
    public static int tryGoalCast(AbstractSpellCastingMob mob, @Nullable AbstractSpell spell, int spellLevel, LivingEntity target) {
        if (!isValidSpell(spell) || spell.shouldAIStopCasting(spellLevel, mob, target)) {
            return -1;
        }
        mob.initiateCastSpell(spell, spellLevel);
        return spell.getCastTime(spellLevel);
    }

    public static AbstractSpell summonSwordsSpell() {
        return SpellRegistry.SUMMON_SWORDS.get();
    }

    public static AbstractSpell shadowSlashSpell() {
        return SpellRegistry.SHADOW_SLASH.get();
    }

    public static int baseCooldownTicks(@Nullable AbstractSpell spell) {
        return !isValidSpell(spell) ? 20 : spell.getSpellCooldown();
    }

    public static boolean isCastingSpell(LivingEntity entity) {
        if (entity instanceof Player) {
            return MagicData.getPlayerMagicData(entity).isCasting();
        }
        return entity instanceof IMagicEntity magicEntity && magicEntity.isCasting();
    }

    public static void setScrollSpell(ItemStack scroll, AbstractSpell spell, int level) {
        ISpellContainer.createScrollContainer(spell, level, scroll);
    }

    public static boolean isSummon(Entity entity) {
        return entity instanceof IMagicSummon;
    }

    public static boolean isFriendlyFireBetween(Entity attacker, Entity target) {
        return DamageSources.isFriendlyFireBetween(attacker, target);
    }

    public static void setCometRadius(Comet comet, float radius) {
        comet.setExplosionRadius(radius);
    }

    public static float cometRadius(Comet comet) {
        return comet.getExplosionRadius();
    }

    public static void playCometImpactSound(Comet comet) {
        comet.getImpactSound().ifPresent(sound -> comet.level().playSound(null,
                comet.getX(), comet.getY(), comet.getZ(), sound.value(), SoundSource.NEUTRAL,
                2.0F, 0.9F + comet.level().random.nextFloat() * 0.2F));
    }

    public static void initiateMobCast(AbstractSpellCastingMob mob, AbstractSpell spell, int spellLevel) {
        mob.initiateCastSpell(spell, spellLevel);
    }

    public static String activeSpellId(AbstractSpellCastingMob mob) {
        return mob.getMagicData().getCastingSpellId();
    }

    public static int castDurationRemaining(AbstractSpellCastingMob mob) {
        return mob.getMagicData().getCastDurationRemaining();
    }
}
