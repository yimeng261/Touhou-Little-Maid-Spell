package com.github.yimeng261.maidspell.compat.iss4.spell;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.compat.MaidSpellAllyResolver;
import com.github.yimeng261.maidspell.compat.iss4.entity.spell.StarShadowStrikeEntity;
import com.github.yimeng261.maidspell.sound.MaidSpellSounds;
import io.redspace.ironsspellbooks.capabilities.magic.MagicManager;
import io.redspace.ironsspellbooks.config.spell_config.DefaultConfig;
import io.redspace.ironsspellbooks.registries.SchoolRegistry;
import io.redspace.ironsspellbooks.spells.SpellAnimations;
import io.redspace.ironsspellbooks.spells.SpellRarity;
import io.redspace.ironsspellbooks.util.ParticleHelper;
import io.redspace.ironsspellbooks.util.Utils;
import io.redspace.skillcasting.animation.AnimationHolder;
import io.redspace.skillcasting.cast.CastContext;
import io.redspace.skillcasting.cast.CastType;
import io.redspace.skillcasting.registry.SkillcastingComponentTypes;
import io.redspace.skillcasting.skill.PlayableSound;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

@SuppressWarnings("removal")
public class StarShadowStrikeSpell extends MaidSpellBase implements BossExclusiveSpell {
    public static final ResourceLocation SPELL_ID =
            ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "star_shadow_strike");

    /**
     * 刃光的判定半径（以施法者为球心）。
     *
     * <p>从 5.25 提到 6.25，等于把攻击距离整体拉长一格：这个半径同时决定命中球的大小、
     * {@link #performSlash} 里 {@code searchArea} 的包围盒和下面那条
     * {@code distanceToSqr >= radius * radius} 的排除条件，改一处三处一起走，不会出现
     * 「看着够到了却打不着」的错位。
     */
    private static final float SLASH_RADIUS = 6.25F;

    private final DefaultConfig defaultConfig = new DefaultConfig()
            .setMinRarity(SpellRarity.COMMON)
            .setSchoolResource(SchoolRegistry.ENDER_RESOURCE)
            .setMaxLevel(5)
            .setCooldownSeconds(15)
            .build();

    public StarShadowStrikeSpell() {
        manaCostPerLevel = 15;
        baseSpellPower = 5;
        spellPowerPerLevel = 2;
        castTime = 10;
        baseManaCost = 30;
    }

    @Override
    public List<MutableComponent> getUniqueInfo(CastContext ctx) {
        LivingEntity caster = ctx.entityOwner() instanceof LivingEntity living ? living : null;
        return List.of(Component.translatable("ui.irons_spellbooks.damage",
                getDamageText(ctx, caster)));
    }

    @Override
    public Optional<PlayableSound> provideOnCastSound(CastContext ctx) {
        return PlayableSound.standard(MaidSpellSounds.STAR_SHADOW_STRIKE.get()).toOpt();
    }

    @Override
    public CastType getCastType() {
        return CastType.LONG;
    }

    @Override
    public DefaultConfig getDefaultConfig() {
        return defaultConfig;
    }

    @Override
    public boolean canBeInterrupted(@Nullable LivingEntity player) {
        return false;
    }

    @Override
    public void buildContextComponents(CastContext ctx) {
        super.buildContextComponents(ctx);
        ctx.set(SkillcastingComponentTypes.CAST_TIME, castTime);
    }

    @Override
    public void onCast(ServerLevel server, CastContext ctx) {
        if (!(ctx.entityOwner() instanceof LivingEntity caster)) return;
        Level level = ctx.level();
        int spellLevel = ctx.getSkillLevel();
        if (!level.isClientSide) {
            boolean mirrored = ctx.getCastSource().isFromSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND);
            performSlash(level, spellLevel, caster, mirrored);
        }
    }

    public void performSlash(Level level, int spellLevel, LivingEntity caster, boolean mirrored) {
        if (level.isClientSide) {
            return;
        }
        float radius = SLASH_RADIUS;
        Vec3 forward = caster.getForward();
        Vec3 hitLocation = caster.position()
                .add(0.0D, caster.getBbHeight() * 0.3D, 0.0D)
                .add(forward.scale(1.9D));
        AABB searchArea = AABB.ofSize(hitLocation, radius * 2.0F, radius, radius * 2.0F);

        for (LivingEntity livingTarget : level.getEntitiesOfClass(LivingEntity.class, searchArea,
                target -> target != caster && IAuthoritativeHealth.combatAlive(target)
                    && target.isPickable())) {
            if (MaidSpellAllyResolver.areFriendly(caster, livingTarget)
                    || caster.distanceToSqr(livingTarget) >= radius * radius
                    || livingTarget.position().subtract(caster.getEyePosition()).dot(forward) < 0.0D
                    || !Utils.hasLineOfSight(level, caster.getEyePosition(),
                            livingTarget.getBoundingBox().getCenter(), true)) {
                continue;
            }

            Vec3 offset = livingTarget.getBoundingBox().getCenter().subtract(caster.getEyePosition());
            DamageSource voidDamage = new DamageSource(
                    livingTarget.damageSources().fellOutOfWorld().typeHolder(), caster);
            if (offset.dot(forward) >= 0.0D && livingTarget.hurt(voidDamage, getDamage(spellLevel, caster))) {
                MagicManager.spawnParticles(level, ParticleHelper.UNSTABLE_ENDER,
                        livingTarget.getX(), livingTarget.getY() + livingTarget.getBbHeight() * 0.5D,
                        livingTarget.getZ(), 50, livingTarget.getBbWidth() * 0.5D,
                        livingTarget.getBbHeight() * 0.5D, livingTarget.getBbWidth() * 0.5D,
                        0.03D, false);
                if (level instanceof ServerLevel serverLevel) {
                    EnchantmentHelper.doPostAttackEffects(serverLevel, livingTarget, voidDamage);
                }
            }
        }

        StarShadowStrikeEntity visual = new StarShadowStrikeEntity(level, mirrored);
        visual.moveTo(hitLocation);
        visual.setYRot(caster.getYRot());
        visual.setXRot(caster.getXRot());
        level.addFreshEntity(visual);
    }

    public float getDamage(int spellLevel, LivingEntity caster) {
        return getSpellPower(spellLevel, caster) + Utils.getWeaponDamage(caster);
    }

    private String getDamageText(CastContext ctx, LivingEntity caster) {
        String spellDamage = Utils.stringTruncation(getSpellPower(ctx), 1);
        if (caster == null) {
            return spellDamage;
        }
        float weaponDamage = Utils.getWeaponDamage(caster);
        return weaponDamage > 0.0F
                ? spellDamage + String.format(" (+%s)", Utils.stringTruncation(weaponDamage, 1))
                : spellDamage;
    }

    @Override
    public AnimationHolder provideCastStartAnimation(CastContext ctx) {
        return SpellAnimations.ONE_HANDED_HORIZONTAL_SWING_ANIMATION;
    }

    @Override
    public AnimationHolder provideCastFinishAnimation(CastContext ctx) {
        return AnimationHolder.pass();
    }

    /** 超类的具体方法优先于接口默认方法，必须显式覆写。 */
    @Override
    public boolean allowCrafting() {
        return false;
    }

    @Override
    public boolean allowLooting() {
        return false;
    }
}
