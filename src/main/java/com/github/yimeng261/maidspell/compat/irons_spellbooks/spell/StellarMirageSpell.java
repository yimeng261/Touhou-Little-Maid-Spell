package com.github.yimeng261.maidspell.compat.irons_spellbooks.spell;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.compat.MaidSpellAllyResolver;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell.StellarMirageEntity;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell.StellarMirageTimeline;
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
import io.redspace.ironsspellbooks.network.particles.TeleportParticlesPacket;
import io.redspace.ironsspellbooks.setup.PacketDistributor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * 镜花星舞：瞬移至目标周围三角位之一，并留下两道星光残影三方合围；
 * 残影先交错挥出星影剑气，真身随后斩出虚空终结一击。
 */
@SuppressWarnings("removal")
@AutoSpellConfig
public class StellarMirageSpell extends AbstractSpell implements BossExclusiveSpell {
    public static final ResourceLocation SPELL_ID =
            new ResourceLocation(MaidSpellMod.MOD_ID, "stellar_mirage");

    private static final int TARGET_RANGE = 24;

    private final DefaultConfig defaultConfig = new DefaultConfig()
            .setMinRarity(SpellRarity.LEGENDARY)
            .setSchoolResource(SchoolRegistry.ENDER_RESOURCE)
            .setMaxLevel(5)
            .setCooldownSeconds(28)
            .build();

    public StellarMirageSpell() {
        this.castTime = 0;
        this.baseManaCost = 50;
        this.manaCostPerLevel = 10;
        this.baseSpellPower = 8;
        this.spellPowerPerLevel = 2;
    }

    @Override
    public DefaultConfig getDefaultConfig() {
        return this.defaultConfig;
    }

    @Override
    public CastType getCastType() {
        return CastType.INSTANT;
    }

    @Override
    public AnimationHolder getCastStartAnimation() {
        return SpellAnimations.SLASH_ANIMATION;
    }

    @Override
    public Optional<SoundEvent> getCastFinishSound() {
        return Optional.of(SoundEvents.ENDERMAN_TELEPORT);
    }

    @Override
    public ResourceLocation getSpellResource() {
        return SPELL_ID;
    }

    @Override
    public boolean checkPreCastConditions(Level level, int spellLevel, LivingEntity caster, MagicData magicData) {
        if (StellarMirageEntity.hasActiveForCaster(level, caster)) {
            return false;
        }
        return Utils.preCastTargetHelper(level, caster, magicData, this, TARGET_RANGE, 0.25F,
                true, target -> target != caster && !MaidSpellAllyResolver.areFriendly(caster, target));
    }

    @Override
    public List<MutableComponent> getUniqueInfo(int spellLevel, LivingEntity caster) {
        return List.of(
                Component.translatable("ui.irons_spellbooks.damage",
                        Utils.stringTruncation(getTrueSlashDamage(spellLevel, caster), 1)),
                Component.translatable("ui.irons_spellbooks.projectile_count", 3));
    }

    @Override
    public void onCast(Level level, int spellLevel, LivingEntity caster,
                       CastSource castSource, MagicData magicData) {
        if (!level.isClientSide && level instanceof ServerLevel serverLevel
                && magicData.getAdditionalCastData() instanceof TargetEntityCastData targetData) {
            LivingEntity target = targetData.getTarget(serverLevel);
            if (target != null && IAuthoritativeHealth.combatAlive(target)
                    && !MaidSpellAllyResolver.areFriendly(caster, target)
                    && !StellarMirageEntity.hasActiveForCaster(serverLevel, caster)) {
                executeEncircle(serverLevel, spellLevel, caster, target);
            }
            magicData.resetAdditionalCastData();
        }
        super.onCast(level, spellLevel, caster, castSource, magicData);
    }

    private void executeEncircle(ServerLevel level, int spellLevel, LivingEntity caster, LivingEntity target) {
        Vec3 center = target.position();
        Vec3 toCaster = caster.position().subtract(center);
        double baseAngle = toCaster.horizontalDistanceSqr() > 1.0E-4D
                ? Math.atan2(toCaster.z, toCaster.x)
                : caster.getRandom().nextDouble() * Mth.TWO_PI;
        // Shift formation slightly so the caster genuinely blinks to a flanking angle.
        double shiftedAngle = baseAngle + (caster.getRandom().nextBoolean() ? 1.0D : -1.0D) * (Math.PI / 3.0D);
        Vec3[] rawVertices = StellarMirageTimeline.triangleVertices(
                center, shiftedAngle, StellarMirageTimeline.ENCIRCLE_RADIUS);

        int preferredTrueIndex = caster.getRandom().nextInt(3);
        int chosenTrueIndex = preferredTrueIndex;
        Vec3 landing = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            int idx = (preferredTrueIndex + attempt) % 3;
            Vec3 candidate = findSafePosition(level, caster, rawVertices[idx], center);
            if (candidate != null) {
                chosenTrueIndex = idx;
                landing = candidate;
                break;
            }
        }

        if (landing != null) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(caster,
                    new TeleportParticlesPacket(caster.position(), landing));
            if (caster.isPassenger()) {
                caster.stopRiding();
            }
            Utils.handleSpellTeleport(this, caster, landing);
            caster.resetFallDistance();
            faceTarget(caster, target);
            caster.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.8F, 1.15F);
        } else {
            faceTarget(caster, target);
        }

        Vec3 mirageOne = resolveMiragePos(level, caster, rawVertices[(chosenTrueIndex + 1) % 3], center);
        Vec3 mirageTwo = resolveMiragePos(level, caster, rawVertices[(chosenTrueIndex + 2) % 3], center);

        float spellPower = getSpellPower(spellLevel, caster);
        float mirageDamage = StellarMirageTimeline.mirageDamage(spellPower);
        float trueDamage = getTrueSlashDamage(spellLevel, caster);

        StellarMirageEntity dance = new StellarMirageEntity(
                level, caster, target, center, mirageOne, mirageTwo, mirageDamage, trueDamage);
        level.addFreshEntity(dance);
    }

    private static Vec3 resolveMiragePos(ServerLevel level, LivingEntity caster, Vec3 desired, Vec3 center) {
        Vec3 safe = findSafePosition(level, caster, desired, center);
        return safe != null ? safe : desired;
    }

    private static Vec3 findSafePosition(ServerLevel level, LivingEntity caster, Vec3 preferred, Vec3 center) {
        double[] scales = {1.0D, 0.78D, 0.56D};
        int[] verticalOffsets = {0, 1, -1, 2, -2};
        Vec3 radial = preferred.subtract(center);
        for (double scale : scales) {
            Vec3 base = center.add(radial.scale(scale));
            for (int dy : verticalOffsets) {
                Vec3 candidate = new Vec3(base.x, base.y + dy, base.z);
                BlockPos feetPos = BlockPos.containing(candidate);
                if (!level.getWorldBorder().isWithinBounds(feetPos)
                        || level.getFluidState(feetPos).is(FluidTags.LAVA)) {
                    continue;
                }
                AABB box = caster.getBoundingBox().move(candidate.subtract(caster.position()));
                if (level.noCollision(caster, box)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static void faceTarget(LivingEntity caster, LivingEntity target) {
        Vec3 direction = target.getEyePosition().subtract(caster.getEyePosition());
        float yaw = (float) (Mth.atan2(direction.z, direction.x) * Mth.RAD_TO_DEG) - 90.0F;
        float pitch = (float) -(Mth.atan2(direction.y, direction.horizontalDistance()) * Mth.RAD_TO_DEG);
        caster.setYRot(yaw);
        caster.setXRot(pitch);
        caster.setYHeadRot(yaw);
        caster.yBodyRot = yaw;
        if (caster instanceof ServerPlayer player) {
            player.connection.teleport(player.getX(), player.getY(), player.getZ(), yaw, pitch);
        }
    }

    public float getTrueSlashDamage(int spellLevel, LivingEntity caster) {
        float weaponDamage = caster != null ? Utils.getWeaponDamage(caster, MobType.UNDEFINED) : 0.0F;
        return StellarMirageTimeline.trueSlashDamage(getSpellPower(spellLevel, caster), weaponDamage);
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
