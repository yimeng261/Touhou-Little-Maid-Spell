package com.github.yimeng261.maidspell.compat.irons_spellbooks.spell;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.compat.MaidSpellAllyResolver;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell.AstralForesightEntity;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell.AstralForesightTimeline;
import com.github.yimeng261.maidspell.sound.MaidSpellSounds;
import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.AutoSpellConfig;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.SpellAnimations;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import io.redspace.ironsspellbooks.api.util.AnimationHolder;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.capabilities.magic.TargetEntityCastData;
import io.redspace.ironsspellbooks.registries.SoundRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 命轨预兆：以占星术预见敌人轨迹，在原位与预测落点刻下双生星盘，延迟坍缩；
 * 若目标未远离原位，将触发额外的虚空命轨惩罚与拉扯。
 */
@SuppressWarnings("removal")
@AutoSpellConfig
public class AstralForesightSpell extends AbstractSpell implements BossExclusiveSpell {
    public static final ResourceLocation SPELL_ID =
            new ResourceLocation(MaidSpellMod.MOD_ID, "astral_foresight");

    private static final int TARGET_RANGE = 32;

    private final DefaultConfig defaultConfig = new DefaultConfig()
            .setMinRarity(SpellRarity.EPIC)
            .setSchoolResource(SchoolRegistry.ENDER_RESOURCE)
            .setMaxLevel(6)
            .setCooldownSeconds(26)
            .build();

    public AstralForesightSpell() {
        this.castTime = 24;
        this.baseManaCost = 40;
        this.manaCostPerLevel = 8;
        this.baseSpellPower = 10;
        this.spellPowerPerLevel = 2;
    }

    @Override
    public DefaultConfig getDefaultConfig() {
        return this.defaultConfig;
    }

    @Override
    public CastType getCastType() {
        return CastType.LONG;
    }

    @Override
    public AnimationHolder getCastStartAnimation() {
        return SpellAnimations.CHARGE_ANIMATION;
    }

    @Override
    public Optional<SoundEvent> getCastStartSound() {
        return Optional.of(SoundRegistry.BLACK_HOLE_CHARGE.get());
    }

    @Override
    public Optional<SoundEvent> getCastFinishSound() {
        return Optional.of(MaidSpellSounds.WINEFOX_MAGIC.get());
    }

    @Override
    public ResourceLocation getSpellResource() {
        return SPELL_ID;
    }

    @Override
    public boolean checkPreCastConditions(Level level, int spellLevel, LivingEntity caster, MagicData magicData) {
        if (caster instanceof ServerPlayer) {
            Utils.preCastTargetHelper(level, caster, magicData, this, TARGET_RANGE, 0.25F,
                    false, target -> target != caster && !MaidSpellAllyResolver.areFriendly(caster, target));
        }
        return IAuthoritativeHealth.combatAlive(caster);
    }

    @Override
    public List<MutableComponent> getUniqueInfo(int spellLevel, LivingEntity caster) {
        return List.of(
                Component.translatable("ui.irons_spellbooks.damage",
                        Utils.stringTruncation(getBaseDamage(spellLevel, caster), 1)),
                Component.translatable("ui.irons_spellbooks.radius",
                        Utils.stringTruncation(AstralForesightTimeline.sealRadius(spellLevel), 1)));
    }

    @Override
    public void onCast(Level level, int spellLevel, LivingEntity caster,
                       CastSource castSource, MagicData magicData) {
        if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
            LivingEntity target = resolveTarget(serverLevel, caster, magicData);
            Vec3 originPos;
            Vec3 predictedPos;
            if (target != null) {
                originPos = target.position();
                predictedPos = AstralForesightTimeline.predictPosition(originPos, target.getDeltaMovement());
            } else {
                Vec3 fallback = caster.position().add(caster.getLookAngle().multiply(1.0D, 0.0D, 1.0D).normalize().scale(6.0D));
                originPos = fallback;
                predictedPos = fallback;
            }
            AstralForesightEntity omen = new AstralForesightEntity(
                    serverLevel, caster, target, originPos, predictedPos,
                    AstralForesightTimeline.sealRadius(spellLevel),
                    getBaseDamage(spellLevel, caster));
            serverLevel.addFreshEntity(omen);
            magicData.resetAdditionalCastData();
        }
        super.onCast(level, spellLevel, caster, castSource, magicData);
    }

    private static LivingEntity resolveTarget(ServerLevel level, LivingEntity caster, MagicData magicData) {
        if (magicData.getAdditionalCastData() instanceof TargetEntityCastData targetData) {
            LivingEntity candidate = targetData.getTarget(level);
            if (candidate != null && IAuthoritativeHealth.combatAlive(candidate)
                    && candidate != caster && !MaidSpellAllyResolver.areFriendly(caster, candidate)) {
                return candidate;
            }
        }
        return level.getEntitiesOfClass(LivingEntity.class,
                        caster.getBoundingBox().inflate(TARGET_RANGE),
                        entity -> entity != caster && IAuthoritativeHealth.combatAlive(entity)
                                && !MaidSpellAllyResolver.areFriendly(caster, entity))
                .stream()
                .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(caster)))
                .orElse(null);
    }

    public float getBaseDamage(int spellLevel, LivingEntity caster) {
        return getSpellPower(spellLevel, caster) * 0.9F;
    }

    @Override
    public boolean allowCrafting() {
        return false;
    }

    @Override
    public boolean allowLooting() {
        return false;
    }
}
