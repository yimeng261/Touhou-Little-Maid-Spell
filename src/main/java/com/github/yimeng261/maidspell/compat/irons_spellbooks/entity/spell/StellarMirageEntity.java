package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell;

import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.compat.MaidSpellAllyResolver;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.MagicalWinefoxBossEntity;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatEntities;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatSpells;
import com.github.yimeng261.maidspell.effect.StaranchorStunEffect;
import com.github.yimeng261.maidspell.mixin.accessor.LivingEntityInvoker;
import com.github.yimeng261.maidspell.sound.MaidSpellSounds;
import io.redspace.ironsspellbooks.capabilities.magic.MagicManager;
import io.redspace.ironsspellbooks.damage.DamageSources;
import io.redspace.ironsspellbooks.util.ParticleHelper;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Server-authoritative controller for 镜花星舞 (Stellar Mirage).
 * Coordinates two translucent starlight mirages and the real caster's final void cleave.
 * Stunning the real caster (e.g. with a Staranchor Pearl) shatters all remaining mirages immediately.
 */
public class StellarMirageEntity extends Entity {
    public static final int FLAG_MIRAGE_ONE_ACTIVE = 1;
    public static final int FLAG_MIRAGE_TWO_ACTIVE = 1 << 1;
    public static final int FLAG_SHATTERED = 1 << 2;
    public static final int FLAG_TRUE_SLASH_DONE = 1 << 3;

    private static final ThreadLocal<Boolean> SIMULATING_MIRAGE_ATTACK =
            ThreadLocal.withInitial(() -> false);

    private static final EntityDataAccessor<Integer> DATA_AGE =
            SynchedEntityData.defineId(StellarMirageEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_CASTER_ID =
            SynchedEntityData.defineId(StellarMirageEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_TARGET_ID =
            SynchedEntityData.defineId(StellarMirageEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_STATE =
            SynchedEntityData.defineId(StellarMirageEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_M1_X =
            SynchedEntityData.defineId(StellarMirageEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_M1_Y =
            SynchedEntityData.defineId(StellarMirageEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_M1_Z =
            SynchedEntityData.defineId(StellarMirageEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_M2_X =
            SynchedEntityData.defineId(StellarMirageEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_M2_Y =
            SynchedEntityData.defineId(StellarMirageEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_M2_Z =
            SynchedEntityData.defineId(StellarMirageEntity.class, EntityDataSerializers.FLOAT);

    @Nullable
    private UUID casterUuid;
    @Nullable
    private UUID targetUuid;
    private float mirageDamage;
    private float trueSlashDamage;
    private int shatterEndTick = -1;

    public StellarMirageEntity(EntityType<? extends StellarMirageEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public StellarMirageEntity(ServerLevel level, LivingEntity caster, LivingEntity target,
                               Vec3 center, Vec3 mirageOnePos, Vec3 mirageTwoPos,
                               float mirageDamage, float trueSlashDamage) {
        this(IronsSpellbooksCompatEntities.STELLAR_MIRAGE.get(), level);
        this.casterUuid = caster.getUUID();
        this.targetUuid = target.getUUID();
        this.mirageDamage = mirageDamage;
        this.trueSlashDamage = trueSlashDamage;

        this.setPos(center.x, center.y, center.z);
        this.entityData.set(DATA_CASTER_ID, caster.getId());
        this.entityData.set(DATA_TARGET_ID, target.getId());
        this.entityData.set(DATA_STATE, FLAG_MIRAGE_ONE_ACTIVE | FLAG_MIRAGE_TWO_ACTIVE);
        this.entityData.set(DATA_M1_X, (float) (mirageOnePos.x - center.x));
        this.entityData.set(DATA_M1_Y, (float) (mirageOnePos.y - center.y));
        this.entityData.set(DATA_M1_Z, (float) (mirageOnePos.z - center.z));
        this.entityData.set(DATA_M2_X, (float) (mirageTwoPos.x - center.x));
        this.entityData.set(DATA_M2_Y, (float) (mirageTwoPos.y - center.y));
        this.entityData.set(DATA_M2_Z, (float) (mirageTwoPos.z - center.z));
    }

    /** Shatters any active Stellar Mirage dance belonging to {@code caster} immediately (e.g. on Staranchor stun). */
    public static void shatterForCaster(ServerLevel level, LivingEntity caster) {
        for (StellarMirageEntity dance : level.getEntitiesOfClass(StellarMirageEntity.class,
                caster.getBoundingBox().inflate(32.0D),
                entity -> entity.belongsTo(caster) && !entity.isShattered())) {
            dance.shatterMirages(level);
        }
    }

    public static boolean hasActiveForCaster(Level level, LivingEntity caster) {
        return !level.getEntitiesOfClass(StellarMirageEntity.class,
                caster.getBoundingBox().inflate(32.0D),
                entity -> !entity.isRemoved() && entity.belongsTo(caster) && !entity.isShattered()).isEmpty();
    }

    public boolean belongsTo(LivingEntity caster) {
        if (this.level().isClientSide) {
            return this.entityData.get(DATA_CASTER_ID) == caster.getId();
        }
        return this.casterUuid != null && this.casterUuid.equals(caster.getUUID());
    }

    @Override
    public void tick() {
        super.tick();
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        int age = this.entityData.get(DATA_AGE) + 1;
        this.entityData.set(DATA_AGE, age);

        if (this.isShattered()) {
            if (this.shatterEndTick >= 0 && age >= this.shatterEndTick) {
                this.discard();
            }
            return;
        }

        LivingEntity caster = getLiving(this.casterUuid, serverLevel);
        if (!isCasterValid(caster, serverLevel)) {
            this.shatterMirages(serverLevel);
            return;
        }
        if (StaranchorStunEffect.isStunned(caster)) {
            this.shatterMirages(serverLevel);
            return;
        }

        if (age == StellarMirageTimeline.READY_CUE_TICK) {
            serverLevel.playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                    MaidSpellSounds.WINEFOX_ATK_3_READY.get(), SoundSource.HOSTILE, 1.15F, 1.05F);
            serverLevel.sendParticles(ParticleTypes.END_ROD,
                    caster.getX(), caster.getY(0.6D), caster.getZ(),
                    14, 0.45D, 0.65D, 0.45D, 0.04D);
        }

        if (age == StellarMirageTimeline.MIRAGE_ONE_SLASH_TICK && isMirageOneActive()) {
            performMirageSlash(serverLevel, caster, this.mirageOneWorldPos(), false);
            clearStateFlag(FLAG_MIRAGE_ONE_ACTIVE);
        }

        if (age == StellarMirageTimeline.MIRAGE_TWO_SLASH_TICK && isMirageTwoActive()) {
            performMirageSlash(serverLevel, caster, this.mirageTwoWorldPos(), true);
            clearStateFlag(FLAG_MIRAGE_TWO_ACTIVE);
        }

        if (age == StellarMirageTimeline.TRUE_SLASH_TICK && !isTrueSlashDone()) {
            performTrueSlash(serverLevel, caster);
            setStateFlag(FLAG_TRUE_SLASH_DONE);
        }

        if (age >= StellarMirageTimeline.END_TICK) {
            this.discard();
        }
    }

    private static boolean isCasterValid(@Nullable LivingEntity caster, ServerLevel level) {
        if (caster == null || !IAuthoritativeHealth.combatAlive(caster) || caster.level() != level) {
            return false;
        }
        if (caster instanceof MagicalWinefoxBossEntity boss) {
            return boss.isBattleActive() && !boss.isTransitioning();
        }
        return true;
    }

    private void shatterMirages(ServerLevel level) {
        if (this.isShattered()) {
            return;
        }
        if (this.isMirageOneActive()) {
            spawnShatterBurst(level, this.mirageOneWorldPos());
        }
        if (this.isMirageTwoActive()) {
            spawnShatterBurst(level, this.mirageTwoWorldPos());
        }
        int nextState = (this.entityData.get(DATA_STATE) & ~(FLAG_MIRAGE_ONE_ACTIVE | FLAG_MIRAGE_TWO_ACTIVE))
                | FLAG_SHATTERED;
        this.entityData.set(DATA_STATE, nextState);
        this.shatterEndTick = this.entityData.get(DATA_AGE) + StellarMirageTimeline.SHATTER_FADE_TICKS;
    }

    private static void spawnShatterBurst(ServerLevel level, Vec3 pos) {
        level.playSound(null, pos.x, pos.y + 1.0D, pos.z,
                SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.HOSTILE, 1.1F, 1.35F);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, pos.x, pos.y + 1.0D, pos.z,
                28, 0.45D, 0.75D, 0.45D, 0.14D);
        level.sendParticles(ParticleTypes.END_ROD, pos.x, pos.y + 1.0D, pos.z,
                14, 0.35D, 0.65D, 0.35D, 0.06D);
    }

    private void performMirageSlash(ServerLevel level, LivingEntity caster, Vec3 miragePos, boolean mirrored) {
        LivingEntity lockedTarget = getLiving(this.targetUuid, level);
        Vec3 aimPoint = lockedTarget != null && IAuthoritativeHealth.combatAlive(lockedTarget)
                ? lockedTarget.getBoundingBox().getCenter()
                : this.position().add(0.0D, 1.0D, 0.0D);
        Vec3 origin = miragePos.add(0.0D, 1.0D, 0.0D);
        Vec3 forward = aimPoint.subtract(origin);
        if (forward.lengthSqr() < 1.0E-4D) {
            forward = new Vec3(0.0D, 0.0D, 1.0D);
        } else {
            forward = forward.normalize();
        }

        Vec3 slashPos = origin.add(forward.scale(2.1D));

        level.playSound(null, slashPos.x, slashPos.y, slashPos.z,
                MaidSpellSounds.WINEFOX_ATK_2.get(), SoundSource.HOSTILE, 1.15F, 1.2F);
        level.sendParticles(ParticleTypes.END_ROD, miragePos.x, miragePos.y + 1.0D, miragePos.z,
                16, 0.35D, 0.7D, 0.35D, 0.08D);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, slashPos.x, slashPos.y, slashPos.z,
                18, 0.8D, 0.35D, 0.8D, 0.06D);

        DamageSource fallbackSource = IronsSpellbooksCompatSpells.STELLAR_MIRAGE.get().getDamageSource(this, caster);
        float slashYaw = (float) (Mth.atan2(forward.z, forward.x) * Mth.RAD_TO_DEG) - 90.0F;
        double range = StellarMirageTimeline.STRIKE_RANGE;
        AABB search = AABB.ofSize(slashPos, range * 1.4D, 3.5D, range * 1.4D);
        for (LivingEntity enemy : level.getEntitiesOfClass(LivingEntity.class, search,
                entity -> isEnemy(caster, entity))) {
            Vec3 toEnemy = enemy.getBoundingBox().getCenter().subtract(origin);
            double dist = toEnemy.length();
            if (dist > range || (dist > 0.35D && toEnemy.normalize().dot(forward) < 0.25D)) {
                continue;
            }
            if (simulateCasterMeleeAttack(caster, enemy, slashYaw, fallbackSource)) {
                MagicManager.spawnParticles(level, ParticleHelper.UNSTABLE_ENDER,
                        enemy.getX(), enemy.getY(0.5D), enemy.getZ(),
                        22, enemy.getBbWidth() * 0.45D, enemy.getBbHeight() * 0.45D,
                        enemy.getBbWidth() * 0.45D, 0.03D, false);
            }
        }
    }

    /**
     * Simulates an actual melee attack from {@code caster} so the mirage inherits the caster's
     * weapon, enchantments, potion buffs, curios/maid baubles, and on-hit effects (such as Void Phase
     * and Echoing Strikes) while clearing invulnerability frames and preserving the player's attack cooldown.
     */
    private boolean simulateCasterMeleeAttack(LivingEntity caster, LivingEntity target,
                                              float slashYaw, DamageSource fallbackSource) {
        if (SIMULATING_MIRAGE_ATTACK.get()) {
            return hurtTimed(target, this.mirageDamage, fallbackSource);
        }
        SIMULATING_MIRAGE_ATTACK.set(true);
        int previousInvuln = target.invulnerableTime;
        float savedYaw = caster.getYRot();
        boolean hit = false;
        try {
            target.invulnerableTime = 0;
            caster.setYRot(slashYaw);
            if (caster instanceof Player player) {
                LivingEntityInvoker invoker = (LivingEntityInvoker) player;
                int savedTicker = invoker.maidspell$getAttackStrengthTicker();
                boolean savedOnGround = player.onGround();
                float savedFallDistance = player.fallDistance;
                boolean savedSprinting = player.isSprinting();
                Vec3 savedMotion = player.getDeltaMovement();
                boolean savedHurtMarked = player.hurtMarked;
                int fullCharge = Math.max(1, Mth.ceil(player.getCurrentItemAttackStrengthDelay()));
                int hurtTimeBefore = target.hurtTime;
                try {
                    // Isolate ground/sprint/fall state so Player#attack does not spawn a sweep
                    // particle in front of the player's camera or cancel their sprint/momentum.
                    player.setOnGround(false);
                    player.fallDistance = 0.0F;
                    if (savedSprinting) {
                        player.setSprinting(false);
                    }
                    invoker.maidspell$setAttackStrengthTicker(Math.max(savedTicker, fullCharge));
                    player.attack(target);
                } finally {
                    invoker.maidspell$setAttackStrengthTicker(savedTicker);
                    player.setOnGround(savedOnGround);
                    player.fallDistance = savedFallDistance;
                    if (player.isSprinting() != savedSprinting) {
                        player.setSprinting(savedSprinting);
                    }
                    player.setDeltaMovement(savedMotion);
                    player.hurtMarked = savedHurtMarked;
                }
                hit = !target.isAlive() || target.invulnerableTime > 0 || target.hurtTime > hurtTimeBefore;
            } else if (caster.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
                hit = caster.doHurtTarget(target);
            } else {
                hit = DamageSources.applyDamage(target, this.mirageDamage, fallbackSource);
            }
            return hit;
        } finally {
            caster.setYRot(savedYaw);
            if (!hit) {
                target.invulnerableTime = previousInvuln;
            }
            SIMULATING_MIRAGE_ATTACK.set(false);
        }
    }

    private void performTrueSlash(ServerLevel level, LivingEntity caster) {
        LivingEntity lockedTarget = getLiving(this.targetUuid, level);
        Vec3 aimPoint = lockedTarget != null && IAuthoritativeHealth.combatAlive(lockedTarget)
                ? lockedTarget.getBoundingBox().getCenter()
                : this.position().add(0.0D, 1.0D, 0.0D);
        Vec3 eyePos = caster.getEyePosition();
        Vec3 forward = aimPoint.subtract(eyePos);
        if (forward.lengthSqr() < 1.0E-4D) {
            forward = caster.getLookAngle().normalize();
        } else {
            forward = forward.normalize();
        }

        // Face target cleanly in place without shoving the caster forward.
        float yaw = (float) (Mth.atan2(forward.z, forward.x) * Mth.RAD_TO_DEG) - 90.0F;
        float pitch = (float) -(Mth.atan2(forward.y, forward.horizontalDistance()) * Mth.RAD_TO_DEG);
        caster.setYRot(yaw);
        caster.setXRot(pitch);
        caster.setYHeadRot(yaw);
        caster.yBodyRot = yaw;

        Vec3 slashPos = caster.position().add(0.0D, caster.getBbHeight() * 0.35D, 0.0D)
                .add(forward.scale(2.0D));
        StarShadowStrikeEntity visual = new StarShadowStrikeEntity(level, false);
        visual.moveTo(slashPos);
        visual.setYRot(yaw);
        visual.setXRot(pitch);
        level.addFreshEntity(visual);

        level.playSound(null, slashPos.x, slashPos.y, slashPos.z,
                MaidSpellSounds.STAR_SHADOW_STRIKE.get(), SoundSource.HOSTILE, 1.35F, 0.96F);
        level.sendParticles(ParticleTypes.END_ROD, slashPos.x, slashPos.y + 0.5D, slashPos.z,
                22, 1.2D, 0.35D, 1.2D, 0.05D);

        double range = StellarMirageTimeline.STRIKE_RANGE;
        AABB search = AABB.ofSize(slashPos, range * 1.6D, 4.0D, range * 1.6D);
        for (LivingEntity enemy : level.getEntitiesOfClass(LivingEntity.class, search,
                entity -> isEnemy(caster, entity))) {
            Vec3 toEnemy = enemy.getBoundingBox().getCenter().subtract(eyePos);
            double dist = toEnemy.length();
            if (dist > range || (dist > 0.35D && toEnemy.normalize().dot(forward) < 0.0D)) {
                continue;
            }
            DamageSource voidSource = new DamageSource(
                    enemy.damageSources().fellOutOfWorld().typeHolder(), this, caster);
            if (hurtTimed(enemy, this.trueSlashDamage, voidSource)) {
                MagicManager.spawnParticles(level, ParticleHelper.UNSTABLE_ENDER,
                        enemy.getX(), enemy.getY(0.5D), enemy.getZ(),
                        45, enemy.getBbWidth() * 0.5D, enemy.getBbHeight() * 0.5D,
                        enemy.getBbWidth() * 0.5D, 0.04D, false);
                EnchantmentHelper.doPostDamageEffects(caster, enemy);
            }
        }
    }

    /** Clears invulnerability frames so rapid multi-hit mirage choreography lands full damage. */
    private static boolean hurtTimed(LivingEntity target, float damage, DamageSource source) {
        int previousInvulnerability = target.invulnerableTime;
        target.invulnerableTime = 0;
        boolean hurt = false;
        try {
            hurt = DamageSources.applyDamage(target, damage, source);
            return hurt;
        } finally {
            if (!hurt) {
                target.invulnerableTime = previousInvulnerability;
            }
        }
    }

    private static boolean isEnemy(LivingEntity caster, @Nullable LivingEntity entity) {
        return entity != null && entity != caster
                && IAuthoritativeHealth.combatAlive(entity)
                && !entity.isSpectator()
                && !(entity instanceof Player player && player.isCreative())
                && !MaidSpellAllyResolver.areFriendly(caster, entity);
    }

    @Nullable
    private static LivingEntity getLiving(@Nullable UUID id, ServerLevel level) {
        return id != null && level.getEntity(id) instanceof LivingEntity living ? living : null;
    }

    private void setStateFlag(int flag) {
        this.entityData.set(DATA_STATE, this.entityData.get(DATA_STATE) | flag);
    }

    private void clearStateFlag(int flag) {
        this.entityData.set(DATA_STATE, this.entityData.get(DATA_STATE) & ~flag);
    }

    public int getAgeTicks() {
        return this.entityData.get(DATA_AGE);
    }

    public int getCasterEntityId() {
        return this.entityData.get(DATA_CASTER_ID);
    }

    public int getTargetEntityId() {
        return this.entityData.get(DATA_TARGET_ID);
    }

    public boolean isMirageOneActive() {
        return (this.entityData.get(DATA_STATE) & FLAG_MIRAGE_ONE_ACTIVE) != 0;
    }

    public boolean isMirageTwoActive() {
        return (this.entityData.get(DATA_STATE) & FLAG_MIRAGE_TWO_ACTIVE) != 0;
    }

    public boolean isShattered() {
        return (this.entityData.get(DATA_STATE) & FLAG_SHATTERED) != 0;
    }

    public boolean isTrueSlashDone() {
        return (this.entityData.get(DATA_STATE) & FLAG_TRUE_SLASH_DONE) != 0;
    }

    public Vec3 getMirageOneOffset() {
        return new Vec3(this.entityData.get(DATA_M1_X), this.entityData.get(DATA_M1_Y), this.entityData.get(DATA_M1_Z));
    }

    public Vec3 getMirageTwoOffset() {
        return new Vec3(this.entityData.get(DATA_M2_X), this.entityData.get(DATA_M2_Y), this.entityData.get(DATA_M2_Z));
    }

    public Vec3 mirageOneWorldPos() {
        return this.position().add(this.getMirageOneOffset());
    }

    public Vec3 mirageTwoWorldPos() {
        return this.position().add(this.getMirageTwoOffset());
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_AGE, 0);
        this.entityData.define(DATA_CASTER_ID, -1);
        this.entityData.define(DATA_TARGET_ID, -1);
        this.entityData.define(DATA_STATE, 0);
        this.entityData.define(DATA_M1_X, 0.0F);
        this.entityData.define(DATA_M1_Y, 0.0F);
        this.entityData.define(DATA_M1_Z, 0.0F);
        this.entityData.define(DATA_M2_X, 0.0F);
        this.entityData.define(DATA_M2_Y, 0.0F);
        this.entityData.define(DATA_M2_Z, 0.0F);
    }

    @Override
    protected void readAdditionalSaveData(@NotNull CompoundTag tag) {
        if (tag.hasUUID("Caster")) this.casterUuid = tag.getUUID("Caster");
        if (tag.hasUUID("Target")) this.targetUuid = tag.getUUID("Target");
        this.mirageDamage = tag.getFloat("MirageDamage");
        this.trueSlashDamage = tag.getFloat("TrueSlashDamage");
        this.shatterEndTick = tag.getInt("ShatterEndTick");
        this.entityData.set(DATA_AGE, tag.getInt("AgeTicks"));
        this.entityData.set(DATA_STATE, tag.getInt("State"));
        this.entityData.set(DATA_M1_X, tag.getFloat("M1X"));
        this.entityData.set(DATA_M1_Y, tag.getFloat("M1Y"));
        this.entityData.set(DATA_M1_Z, tag.getFloat("M1Z"));
        this.entityData.set(DATA_M2_X, tag.getFloat("M2X"));
        this.entityData.set(DATA_M2_Y, tag.getFloat("M2Y"));
        this.entityData.set(DATA_M2_Z, tag.getFloat("M2Z"));
    }

    @Override
    protected void addAdditionalSaveData(@NotNull CompoundTag tag) {
        if (this.casterUuid != null) tag.putUUID("Caster", this.casterUuid);
        if (this.targetUuid != null) tag.putUUID("Target", this.targetUuid);
        tag.putFloat("MirageDamage", this.mirageDamage);
        tag.putFloat("TrueSlashDamage", this.trueSlashDamage);
        tag.putInt("ShatterEndTick", this.shatterEndTick);
        tag.putInt("AgeTicks", this.entityData.get(DATA_AGE));
        tag.putInt("State", this.entityData.get(DATA_STATE));
        tag.putFloat("M1X", this.entityData.get(DATA_M1_X));
        tag.putFloat("M1Y", this.entityData.get(DATA_M1_Y));
        tag.putFloat("M1Z", this.entityData.get(DATA_M1_Z));
        tag.putFloat("M2X", this.entityData.get(DATA_M2_X));
        tag.putFloat("M2Y", this.entityData.get(DATA_M2_Y));
        tag.putFloat("M2Z", this.entityData.get(DATA_M2_Z));
    }

    @Override
    public @NotNull Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSqr) {
        return distanceSqr < 96.0D * 96.0D;
    }
}
