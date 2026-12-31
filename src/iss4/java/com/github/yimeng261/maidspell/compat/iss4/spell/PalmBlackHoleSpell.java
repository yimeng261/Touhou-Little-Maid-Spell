package com.github.yimeng261.maidspell.compat.iss4.spell;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.compat.iss4.entity.spell.PalmBlackHoleEntity;
import com.github.yimeng261.maidspell.compat.iss4.entity.spell.PalmBlackHoleTimeline;
import com.github.yimeng261.maidspell.compat.iss4.entity.winefox.MagicalWinefoxBossEntity;
import io.redspace.ironsspellbooks.config.spell_config.DefaultConfig;
import io.redspace.ironsspellbooks.registries.SchoolRegistry;
import io.redspace.ironsspellbooks.spells.AbstractSpell;
import io.redspace.ironsspellbooks.spells.SpellRarity;
import io.redspace.skillcasting.animation.AnimationHolder;
import io.redspace.skillcasting.cast.CastContext;
import io.redspace.skillcasting.cast.CastEndReason;
import io.redspace.skillcasting.cast.CastType;
import io.redspace.skillcasting.registry.SkillcastingComponentTypes;
import io.redspace.skillcasting.skill.PlayableSound;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.util.Optional;

public class PalmBlackHoleSpell extends AbstractSpell implements BossExclusiveSpell {
    public static final ResourceLocation SPELL_ID = ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "palm_black_hole");
    private static final AnimationHolder ANIMATION = new AnimationHolder(io.redspace.ironsspellbooks.spells.SpellAnimations.MOB_ANIMATION_RESOURCE, SPELL_ID, true);
    private final DefaultConfig config = new DefaultConfig().setMinRarity(SpellRarity.LEGENDARY)
            .setSchoolResource(SchoolRegistry.ENDER_RESOURCE).setMaxLevel(1).setCooldownSeconds(60).build();

    public PalmBlackHoleSpell() {
        castTime = PalmBlackHoleTimeline.IMPACT_TICK;
        baseManaCost = 100;
        baseSpellPower = (int) PalmBlackHoleTimeline.EXPLOSION_BASE_DAMAGE;
    }

    @Override public DefaultConfig getDefaultConfig() { return config; }
    @Override public CastType getCastType() { return CastType.LONG; }
    @Override public AnimationHolder provideCastStartAnimation(CastContext ctx) { return ANIMATION; }
    @Override public AnimationHolder provideCastFinishAnimation(CastContext ctx) { return AnimationHolder.stop(); }
    @Override public void buildContextComponents(CastContext ctx) {
        super.buildContextComponents(ctx);
        ctx.set(SkillcastingComponentTypes.CAST_TIME, castTime);
    }
    @Override public boolean allowCrafting() { return false; }
    @Override public boolean allowLooting() { return false; }
    @Override public Optional<PlayableSound> provideCastStartSound(CastContext ctx) { return PlayableSound.standard(SoundEvents.BEACON_POWER_SELECT).toOpt(); }

    @Override
    public boolean checkPreCastConditions(CastContext ctx) {
        if (!(ctx.entityOwner() instanceof LivingEntity caster)) return false;
        return caster instanceof MagicalWinefoxBossEntity boss && boss.isPhaseTwo()
                && boss.isBattleActive() && !boss.isTransitioning();
    }

    @Override
    public void onServerCastStart(CastContext ctx) {
        if (!(ctx.entityOwner() instanceof LivingEntity caster)) return;
        Level level = ctx.level();
        super.onServerCastStart(ctx);
        if (caster instanceof MagicalWinefoxBossEntity boss) {
            boss.beginPalmBlackHoleCast();
            boss.getNavigation().stop();
            boss.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            level.addFreshEntity(new PalmBlackHoleEntity(level, boss));
        }
    }

    @Override
    public void onServerCastComplete(CastContext ctx, CastEndReason reason) {
        if (!(ctx.entityOwner() instanceof LivingEntity caster)) return;
        Level level = ctx.level();
        if (reason == CastEndReason.INTERRUPTED) {
            for (PalmBlackHoleEntity ritual : level.getEntitiesOfClass(PalmBlackHoleEntity.class,
                    caster.getBoundingBox().inflate(32), entity -> entity.belongsTo(caster))) {
                ritual.discard();
            }
        }
        if (caster instanceof MagicalWinefoxBossEntity boss) {
            boss.endPalmBlackHoleCast();
        }
        super.onServerCastComplete(ctx, reason);
    }

    @Override
    public void onCast(ServerLevel level, CastContext ctx) {
        // The ritual entity created at cast start handles the impact.
    }
}
