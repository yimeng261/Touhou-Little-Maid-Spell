package com.github.yimeng261.maidspell.compat.iss4.spell;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.compat.iss4.entity.spell.CompanionBlackHoleEntity;
import com.github.yimeng261.maidspell.compat.iss4.entity.spell.SpellbreakingEchoEntity;
import io.redspace.ironsspellbooks.config.spell_config.DefaultConfig;
import io.redspace.ironsspellbooks.entity.spells.black_hole.BlackHole;
import io.redspace.ironsspellbooks.registries.SchoolRegistry;
import io.redspace.ironsspellbooks.registries.SoundRegistry;
import io.redspace.ironsspellbooks.spells.AbstractSpell;
import io.redspace.ironsspellbooks.spells.SpellAnimations;
import io.redspace.ironsspellbooks.spells.SpellRarity;
import io.redspace.ironsspellbooks.util.Utils;
import io.redspace.skillcasting.animation.AnimationHolder;
import io.redspace.skillcasting.cast.CastContext;
import io.redspace.skillcasting.cast.CastType;
import io.redspace.skillcasting.skill.PlayableSound;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * 施法者头顶的跟随黑洞，只吸引其他施法者的弹射物。
 * 继承 ISS 黑洞的引力，追踪过滤由 Mixin 处理；一级持续 10 秒，每级增加 2 秒。
 */
@SuppressWarnings("removal")
public class CompanionBlackHoleSpell extends AbstractSpell {
    public static final ResourceLocation SPELL_ID =
            ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "companion_black_hole");

    private static final int CAST_TIME_TICKS = 3 * 20;

    private static final int BASE_DURATION_TICKS = 10 * 20;

    /** 五级为 18 秒，低于旧版 ISS 的 32 秒硬上限。 */
    private static final int DURATION_PER_LEVEL_TICKS = 2 * 20;

    /** 一级半径与球心到施法者眼睛的 5 格高度差相等，能覆盖眼睛高度的弹道。 */
    private static final float BASE_RADIUS = 5.0F;
    private static final float RADIUS_PER_LEVEL = 0.5F;

    private final DefaultConfig defaultConfig = new DefaultConfig()
            .setMinRarity(SpellRarity.EPIC)
            .setSchoolResource(SchoolRegistry.ENDER_RESOURCE)
            .setMaxLevel(5)
            .setCooldownSeconds(40)
            .build();

    public CompanionBlackHoleSpell() {
        this.castTime = CAST_TIME_TICKS;
        baseManaCost = 30;
        manaCostPerLevel = 8;
        baseSpellPower = 6;
        spellPowerPerLevel = 1;
    }

    @Override
    public DefaultConfig getDefaultConfig() {
        return defaultConfig;
    }

    @Override
    public CastType getCastType() {
        return CastType.LONG;
    }

    @Override
    public Optional<PlayableSound> provideCastStartSound(CastContext ctx) {
        return PlayableSound.standard(SoundRegistry.BLACK_HOLE_CHARGE.get()).toOpt();
    }

    @Override
    public Optional<PlayableSound> provideOnCastSound(CastContext ctx) {
        return PlayableSound.standard(SoundRegistry.BLACK_HOLE_CAST.get()).toOpt();
    }

    @Override
    public AnimationHolder provideCastStartAnimation(CastContext ctx) {
        return SpellAnimations.CHARGE_ANIMATION;
    }

    @Override
    public AnimationHolder provideCastFinishAnimation(CastContext ctx) {
        return SpellAnimations.TOUCH_GROUND_ANIMATION;
    }

    @Override
    public List<MutableComponent> getUniqueInfo(CastContext ctx) {
        int spellLevel = ctx.getSkillLevel();
        return List.of(
                Component.translatable("ui.irons_spellbooks.damage",
                        Utils.stringTruncation(getDamage(ctx), 1)),
                // ISS 使用 duration 翻译键，参数为秒。
                Component.translatable("ui.irons_spellbooks.duration",
                        getDurationTicks(spellLevel) / 20));
    }

    /** 两种跟随黑洞共用互斥条件，也禁止同一施法者重复叠加同种实体。 */
    static boolean hasActiveDefensiveBlackHole(Level level, LivingEntity caster) {
        return !level.getEntitiesOfClass(BlackHole.class, caster.getBoundingBox().inflate(16.0D), hole -> {
            if (!(hole instanceof CompanionBlackHoleEntity || hole instanceof SpellbreakingEchoEntity)
                    || hole.isRemoved()) {
                return false;
            }
            Entity owner = hole.getOwner();
            return owner != null && owner.getUUID().equals(caster.getUUID());
        }).isEmpty();
    }

    @Override
    public boolean checkPreCastConditions(CastContext ctx) {
        if (!(ctx.entityOwner() instanceof LivingEntity caster)) return false;
        Level level = ctx.level();
        return !hasActiveDefensiveBlackHole(level, caster)
                && super.checkPreCastConditions(ctx);
    }

    /**
     * 先设置半径再计算落点；ISS 改变半径时会重建包围盒。
     * 后续跟随由实体 tick 处理。
     */
    @Override
    public void onCast(ServerLevel server, CastContext ctx) {
        if (!(ctx.entityOwner() instanceof LivingEntity caster)) return;
        Level level = ctx.level();
        int spellLevel = ctx.getSkillLevel();
        if (!level.isClientSide && !hasActiveDefensiveBlackHole(level, caster)) {
            CompanionBlackHoleEntity blackHole = new CompanionBlackHoleEntity(level, caster);
            float radius = getRadius(spellLevel, caster);
            blackHole.setRadius(radius);
            Vec3 eyes = caster.getEyePosition();
            Vec3 spawn = new Vec3(eyes.x,
                    CompanionBlackHoleEntity.placementY(eyes.y, radius), eyes.z);
            blackHole.setPos(spawn.x, spawn.y, spawn.z);
            blackHole.setDamage(getDamage(ctx));
            maidspell$applyDuration(blackHole, getDurationTicks(spellLevel));
            level.addFreshEntity(blackHole);
        }
    }

    /**
     * 本地寿命保证旧版 ISS 也按法术时长结束；新版同时设置自身的 duration。
     * 反射避免宽版本依赖下的 NoSuchMethodError。
     */
    private static void maidspell$applyDuration(CompanionBlackHoleEntity blackHole, int ticks) {
        blackHole.setLifetimeTicks(ticks);
        try {
            java.lang.reflect.Method setter = CompanionBlackHoleEntity.class.getMethod("setDuration", int.class);
            setter.invoke(blackHole, ticks);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // 旧版 ISS 由 CompanionBlackHoleEntity 的本地寿命控制结束。
        }
    }

    /** 一级 10 秒，每级增加 2 秒。 */
    public int getDurationTicks(int spellLevel) {
        return BASE_DURATION_TICKS + DURATION_PER_LEVEL_TICKS * (Math.max(1, spellLevel) - 1);
    }

    public float getRadius(int spellLevel, LivingEntity caster) {
        return Mth.clamp(BASE_RADIUS + RADIUS_PER_LEVEL * (Math.max(1, spellLevel) - 1),
                BASE_RADIUS, 48.0F);
    }

    /** 伤害照法术强度走，比原版黑洞低一档：它主要是个防守/控制件，不是主输出。 */
    private float getDamage(CastContext ctx) {
        return getSpellPower(ctx) * 0.5F;
    }

    /** 可在卷轴撰写台制作，另有酒狐交易和战利品来源。 */
    @Override
    public boolean allowCrafting() {
        return true;
    }

    /** 保留随机战利品来源。 */
    @Override
    public boolean allowLooting() {
        return true;
    }
}
