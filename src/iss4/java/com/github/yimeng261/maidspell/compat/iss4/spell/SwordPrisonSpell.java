package com.github.yimeng261.maidspell.compat.iss4.spell;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.compat.MaidSpellAllyResolver;
import com.github.yimeng261.maidspell.compat.iss4.entity.spell.SwordArrayEntity;
import com.github.yimeng261.maidspell.compat.iss4.entity.spell.SwordArrayLayout;
import com.github.yimeng261.maidspell.compat.iss4.entity.winefox.MagicalWinefoxBossEntity;
import io.redspace.ironsspellbooks.config.spell_config.DefaultConfig;
import io.redspace.ironsspellbooks.registries.SchoolRegistry;
import io.redspace.ironsspellbooks.spells.AbstractSpell;
import io.redspace.ironsspellbooks.spells.SpellAnimations;
import io.redspace.ironsspellbooks.spells.SpellRarity;
import io.redspace.ironsspellbooks.util.Utils;
import io.redspace.skillcasting.animation.AnimationHolder;
import io.redspace.skillcasting.cast.CastContext;
import io.redspace.skillcasting.cast.CastType;
import io.redspace.skillcasting.registry.SkillcastingComponentTypes;
import io.redspace.skillcasting.util.SkillcastingUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.util.List;

public class SwordPrisonSpell extends AbstractSpell implements BossExclusiveSpell {
    public static final ResourceLocation SPELL_ID =
            ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "sword_prison");

    private static final int TARGET_RANGE = 32;

    /** 拿不到施法者尺寸时（比如查看法术书 tooltip）假定的半宽。 */
    private static final double DEFAULT_CASTER_HALF_WIDTH = 0.3D;

    /**
     * 单手持剑横斩，直接借铁魔法自带的 {@code SLASH_ANIMATION}（{@code irons_spellbooks:instant_slash}）。
     *
     * <p>一份 ResourceLocation 同时喂两条路，这是有意的：玩家侧由 PlayerAnimator 按全名取
     * {@code assets/irons_spellbooks/player_animations/casting_animations.json} 里的 {@code instant_slash}；
     * Mob 侧走 TLM，{@code AnimationHolder} 只取 path、命名空间被丢掉，再由
     * {@code ISSCastingAnimationProvider} 补 {@code iss:} 前缀，落到模型包里的 {@code iss:instant_slash}。
     * 即同一名字在两侧各自解析，不需要为本法术单独做资源。
     *
     * <p>铁魔法给 INSTANT 的默认动画 {@code ANIMATION_INSTANT_CAST} 是一个 0.1875 秒的抬手，
     * 而这里要的是"挥剑召阵"，所以换成铁魔法自带的 SLASH 这一条。
     * 模型包缺轨道时由 provider 回退到 {@code iss:instant_projectile}。
     */
    private static final AnimationHolder CAST_START_ANIMATION = SpellAnimations.SLASH_ANIMATION;

    private final DefaultConfig defaultConfig = new DefaultConfig()
            .setMinRarity(SpellRarity.RARE)
            .setSchoolResource(SchoolRegistry.ENDER_RESOURCE)
            .setMaxLevel(6)
            .setCooldownSeconds(40)
            .build();

    public SwordPrisonSpell() {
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
        return CAST_START_ANIMATION;
    }

    @Override
    public boolean checkPreCastConditions(CastContext ctx) {
        if (!(ctx.entityOwner() instanceof LivingEntity caster)) return false;
        return SkillcastingUtils.preCastTargetHelper(ctx, TARGET_RANGE, 0.2F,
                true, target -> target != caster && !MaidSpellAllyResolver.areFriendly(caster, target));
    }

    @Override
    public List<MutableComponent> getUniqueInfo(CastContext ctx) {
        int spellLevel = ctx.getSkillLevel();
        LivingEntity caster = ctx.entityOwner() instanceof LivingEntity living ? living : null;
        return List.of(
                Component.translatable("ui.irons_spellbooks.damage",
                        Utils.stringTruncation(getSwordDamage(ctx), 2)),
                Component.translatable("ui.irons_spellbooks.projectile_count",
                        getTotalSwordCount(spellLevel, getTargetHalfWidth(caster))));
    }

    @Override
    public void onCast(ServerLevel server, CastContext ctx) {
        if (!(ctx.entityOwner() instanceof LivingEntity caster)) return;
        Level level = ctx.level();
        int spellLevel = ctx.getSkillLevel();
        if (!level.isClientSide
                && ctx.has(SkillcastingComponentTypes.TARGETED_ENTITIES)) {
            LivingEntity target = SkillcastingUtils.getTargetedLivingEntity((ServerLevel) level, ctx);
            if (IAuthoritativeHealth.combatAlive(target)
                    && !MaidSpellAllyResolver.areFriendly(caster, target)) {
                server.addFreshEntity(new SwordArrayEntity(server, caster, target, spellLevel, getSwordDamage(ctx)));
                if (caster instanceof MagicalWinefoxBossEntity boss) {
                    boss.recoverAfterSwordPrison(target);
                }
            }
        }
    }

    /** 一级两圈，此后每一级多一圈。 */
    public static int getRingCount(int spellLevel) {
        return SwordArrayLayout.ringCount(spellLevel);
    }

    private static double getTargetHalfWidth(LivingEntity target) {
        return target != null ? target.getBbWidth() * 0.5D : DEFAULT_CASTER_HALF_WIDTH;
    }

    /** 与控制器的确定性布局保持同样的视觉密度。 */
    public static int getSwordsForRing(double radius) {
        return SwordArrayLayout.swordsForRadius(radius);
    }

    /** 所有圆环上的剑，加上阵心的一柄剑。 */
    public static int getTotalSwordCount(int spellLevel, double targetHalfWidth) {
        int ringCount = getRingCount(spellLevel);
        double innerRadius = SwordArrayLayout.innerRadius(targetHalfWidth);
        int total = 1;
        for (int ring = 0; ring < ringCount; ring++) {
            total += getSwordsForRing(innerRadius + ring * SwordArrayLayout.RADIUS_STEP);
        }
        return total;
    }

    private float getSwordDamage(CastContext ctx) {
        return getSpellPower(ctx) * 0.5F;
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
