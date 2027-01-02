package com.github.yimeng261.maidspell.compat.iss4.spell;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.compat.iss4.registry.IronsSpellbooksCompatEffects;
import io.redspace.ironsspellbooks.config.spell_config.DefaultConfig;
import io.redspace.ironsspellbooks.registries.SchoolRegistry;
import io.redspace.ironsspellbooks.spells.SpellAnimations;
import io.redspace.ironsspellbooks.spells.SpellRarity;
import io.redspace.ironsspellbooks.util.Utils;
import io.redspace.skillcasting.animation.AnimationHolder;
import io.redspace.skillcasting.cast.CastContext;
import io.redspace.skillcasting.cast.CastType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.util.List;

public class VoidPhaseSpell extends MaidSpellBase implements BossExclusiveSpell {
    public static final ResourceLocation SPELL_ID =
            ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "void_phase");

    /** 追加虚空伤害可绕过多种防御，因此设为最高稀有度。 */
    private final DefaultConfig defaultConfig = new DefaultConfig()
            .setMinRarity(SpellRarity.LEGENDARY)
            .setSchoolResource(SchoolRegistry.ENDER_RESOURCE)
            .setMaxLevel(5)
            .setCooldownSeconds(30)
            .build();

    public VoidPhaseSpell() {
        baseManaCost = 35;
        manaCostPerLevel = 8;
        baseSpellPower = 6;
        spellPowerPerLevel = 1;
        castTime = 0;
    }

    @Override
    public DefaultConfig getDefaultConfig() {
        return defaultConfig;
    }

    @Override
    public CastType getCastType() {
        return CastType.INSTANT;
    }

    @Override
    public AnimationHolder provideCastStartAnimation(CastContext ctx) {
        return SpellAnimations.SELF_CAST_ANIMATION;
    }

    @Override
    public List<MutableComponent> getUniqueInfo(CastContext ctx) {
        int spellLevel = ctx.getSkillLevel();
        return List.of(
                Component.translatable("ui.irons_spellbooks.damage",
                        Utils.stringTruncation(getSpellPower(ctx) * 0.35F, 2)),
                Component.translatable("ui.irons_spellbooks.duration",
                        Utils.stringTruncation(getDurationTicks(spellLevel) / 20.0F, 1)));
    }

    @Override
    public void onCast(ServerLevel server, CastContext ctx) {
        if (!(ctx.entityOwner() instanceof LivingEntity caster)) return;
        Level level = ctx.level();
        int spellLevel = ctx.getSkillLevel();
        if (!level.isClientSide) {
            // visible=false：关掉原版水泡粒子，虚空法术粒子由 VoidPhaseEffect 自己播。
            caster.addEffect(new MobEffectInstance(IronsSpellbooksCompatEffects.VOID_PHASE,
                    getDurationTicks(spellLevel), spellLevel - 1, false, false, true));
        }
    }

    public int getDurationTicks(int spellLevel) {
        return 15 * 20 + Math.max(0, spellLevel - 1) * 50;
    }

    public float getBonusDamage(int spellLevel, LivingEntity caster) {
        return getSpellPower(spellLevel, caster) * 0.35F;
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
