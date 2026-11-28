package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell;

import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.compat.MaidSpellAllyResolver;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatEntities;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatSpells;
import com.github.yimeng261.maidspell.sound.MaidSpellSounds;
import io.redspace.ironsspellbooks.damage.DamageSources;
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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Server-authoritative state machine for 命轨预兆 (Astral Foresight).
 * Anchors an origin seal at the target's initial position and a predicted astrolabe seal
 * extrapolated along its movement vector; after 2.5 seconds both seals collapse.
 */
public class AstralForesightEntity extends Entity {
    private static final EntityDataAccessor<Integer> DATA_AGE =
            SynchedEntityData.defineId(AstralForesightEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_RADIUS =
            SynchedEntityData.defineId(AstralForesightEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_PREDICT_DX =
            SynchedEntityData.defineId(AstralForesightEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_PREDICT_DY =
            SynchedEntityData.defineId(AstralForesightEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_PREDICT_DZ =
            SynchedEntityData.defineId(AstralForesightEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_TARGET_ID =
            SynchedEntityData.defineId(AstralForesightEntity.class, EntityDataSerializers.INT);

    @Nullable
    private UUID casterUuid;
    @Nullable
    private UUID targetUuid;
    private float baseDamage;
    private boolean detonated;

    public AstralForesightEntity(EntityType<? extends AstralForesightEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public AstralForesightEntity(ServerLevel level, LivingEntity caster, @Nullable LivingEntity target,
                                 Vec3 originPos, Vec3 predictedPos, float sealRadius, float baseDamage) {
        this(IronsSpellbooksCompatEntities.ASTRAL_FORESIGHT.get(), level);
        this.casterUuid = caster.getUUID();
        this.targetUuid = target == null ? null : target.getUUID();
        this.baseDamage = baseDamage;

        Vec3 groundedOrigin = snapToGround(level, caster, originPos);
        Vec3 groundedPredicted = snapToGround(level, caster, predictedPos);
        this.setPos(groundedOrigin.x, groundedOrigin.y, groundedOrigin.z);

        this.entityData.set(DATA_RADIUS, sealRadius);
        this.entityData.set(DATA_PREDICT_DX, (float) (groundedPredicted.x - groundedOrigin.x));
        this.entityData.set(DATA_PREDICT_DY, (float) (groundedPredicted.y - groundedOrigin.y));
        this.entityData.set(DATA_PREDICT_DZ, (float) (groundedPredicted.z - groundedOrigin.z));
        this.entityData.set(DATA_TARGET_ID, target == null ? -1 : target.getId());
    }

    private static Vec3 snapToGround(Level level, LivingEntity caster, Vec3 pos) {
        Vec3 start = pos.add(0.0D, 1.5D, 0.0D);
        Vec3 end = pos.add(0.0D, -6.0D, 0.0D);
        var hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        if (hit.getType() != HitResult.Type.MISS) {
            return new Vec3(pos.x, hit.getLocation().y + 0.05D, pos.z);
        }
        return new Vec3(pos.x, pos.y + 0.05D, pos.z);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        LivingEntity caster = getLiving(this.casterUuid, serverLevel);
        if (!IAuthoritativeHealth.combatAlive(caster) || caster.level() != serverLevel) {
            this.discard();
            return;
        }

        int age = this.entityData.get(DATA_AGE) + 1;
        this.entityData.set(DATA_AGE, age);

        if (age == AstralForesightTimeline.FIRST_CHIME_TICK || age == AstralForesightTimeline.SECOND_CHIME_TICK) {
            float pitch = age == AstralForesightTimeline.FIRST_CHIME_TICK ? 1.15F : 1.45F;
            Vec3 predicted = this.predictedCenter();
            serverLevel.playSound(null, predicted.x, predicted.y, predicted.z,
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 1.2F, pitch);
            spawnChargeParticles(serverLevel, predicted);
        }

        if (age == AstralForesightTimeline.DETONATE_TICK && !this.detonated) {
            this.detonated = true;
            detonate(serverLevel, caster);
        }

        if (age >= AstralForesightTimeline.TOTAL_TICKS) {
            this.discard();
        }
    }

    private void spawnChargeParticles(ServerLevel level, Vec3 center) {
        float radius = this.getSealRadius();
        for (int i = 0; i < 16; i++) {
            double angle = Math.PI * 2.0D * i / 16.0D;
            level.sendParticles(ParticleTypes.END_ROD,
                    center.x + Math.cos(angle) * radius, center.y + 0.25D,
                    center.z + Math.sin(angle) * radius,
                    1, 0.0D, 0.08D, 0.0D, 0.01D);
        }
    }

    private void detonate(ServerLevel level, LivingEntity caster) {
        Vec3 origin = this.position();
        Vec3 predicted = this.predictedCenter();
        float radius = this.getSealRadius();
        double verticalReach = 3.5D;

        level.playSound(null, predicted.x, predicted.y, predicted.z,
                MaidSpellSounds.WINEFOX_MAGIC_SHOOT.get(), SoundSource.HOSTILE, 1.3F, 0.85F);
        level.playSound(null, origin.x, origin.y, origin.z,
                SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.HOSTILE, 1.1F, 1.15F);

        spawnBurstParticles(level, predicted, radius);
        if (AstralForesightTimeline.hasSplitSeal(origin, predicted)) {
            spawnBurstParticles(level, origin, (float) AstralForesightTimeline.STILL_PENALTY_RADIUS);
        }

        DamageSource enderSource = IronsSpellbooksCompatSpells.ASTRAL_FORESIGHT.get()
                .getDamageSource(this, caster);
        Set<UUID> hitPredicted = new HashSet<>();

        AABB predictedBox = new AABB(predicted, predicted).inflate(radius + 0.5D, verticalReach, radius + 0.5D);
        for (LivingEntity enemy : level.getEntitiesOfClass(LivingEntity.class, predictedBox,
                entity -> isEnemy(caster, entity))) {
            double dx = enemy.getX() - predicted.x;
            double dz = enemy.getZ() - predicted.z;
            if (!AstralForesightTimeline.withinHorizontalRadius(dx, dz, radius + enemy.getBbWidth() * 0.4D)) {
                continue;
            }
            hitPredicted.add(enemy.getUUID());
            hurtTimed(enemy, this.baseDamage, enderSource);
            enemy.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, false, true, true));
            enemy.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0, false, true, true));
        }

        // Fate collapse punishment for enemies that stayed near the original omen point.
        float voidBonus = AstralForesightTimeline.fateVoidBonusDamage(this.baseDamage);
        AABB originBox = new AABB(origin, origin).inflate(
                AstralForesightTimeline.STILL_PENALTY_RADIUS + 0.5D, verticalReach,
                AstralForesightTimeline.STILL_PENALTY_RADIUS + 0.5D);
        for (LivingEntity enemy : level.getEntitiesOfClass(LivingEntity.class, originBox,
                entity -> isEnemy(caster, entity))) {
            double dx = enemy.getX() - origin.x;
            double dz = enemy.getZ() - origin.z;
            if (!AstralForesightTimeline.withinHorizontalRadius(dx, dz,
                    AstralForesightTimeline.STILL_PENALTY_RADIUS + enemy.getBbWidth() * 0.4D)) {
                continue;
            }
            if (!hitPredicted.contains(enemy.getUUID())) {
                // Caught by origin seal even if predicted seal was elsewhere: apply primary damage first.
                hurtTimed(enemy, this.baseDamage * 0.7F, enderSource);
            }
            if (IAuthoritativeHealth.combatAlive(enemy) && voidBonus > 0.0F) {
                DamageSource voidSource = new DamageSource(
                        enemy.damageSources().fellOutOfWorld().typeHolder(), this, caster);
                hurtTimed(enemy, voidBonus, voidSource);
            }
            enemy.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 2, false, true, true));
            Vec3 pull = origin.subtract(enemy.position()).multiply(1.0D, 0.0D, 1.0D);
            double dist = pull.length();
            if (dist > 0.25D) {
                Vec3 impulse = pull.scale(Math.min(0.65D, dist * 0.28D) / dist);
                enemy.push(impulse.x, 0.12D, impulse.z);
                enemy.hurtMarked = true;
            }
        }
    }

    private static void spawnBurstParticles(ServerLevel level, Vec3 center, float radius) {
        int ringPoints = 28;
        for (int i = 0; i < ringPoints; i++) {
            double angle = Math.PI * 2.0D * i / ringPoints;
            double x = center.x + Math.cos(angle) * radius;
            double z = center.z + Math.sin(angle) * radius;
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, x, center.y + 0.3D, z,
                    2, 0.1D, 0.4D, 0.1D, 0.04D);
            if (i % 2 == 0) {
                level.sendParticles(ParticleTypes.END_ROD, x, center.y + 0.6D, z,
                        1, 0.05D, 0.6D, 0.05D, 0.03D);
            }
        }
        level.sendParticles(ParticleTypes.DRAGON_BREATH, center.x, center.y + 1.0D, center.z,
                24, radius * 0.35D, 1.0D, radius * 0.35D, 0.04D);
    }

    private static boolean isEnemy(LivingEntity caster, @Nullable LivingEntity entity) {
        return entity != null && entity != caster
                && IAuthoritativeHealth.combatAlive(entity)
                && !entity.isSpectator()
                && !(entity instanceof Player player && player.isCreative())
                && !MaidSpellAllyResolver.areFriendly(caster, entity);
    }

    private static boolean hurtTimed(LivingEntity target, float damage, DamageSource source) {
        int previousInvuln = target.invulnerableTime;
        target.invulnerableTime = 0;
        boolean hurt = false;
        try {
            hurt = DamageSources.applyDamage(target, damage, source);
            return hurt;
        } finally {
            if (!hurt) {
                target.invulnerableTime = previousInvuln;
            }
        }
    }

    @Nullable
    private static LivingEntity getLiving(@Nullable UUID id, ServerLevel level) {
        return id != null && level.getEntity(id) instanceof LivingEntity living ? living : null;
    }

    public int getAgeTicks() {
        return this.entityData.get(DATA_AGE);
    }

    public float getSealRadius() {
        return this.entityData.get(DATA_RADIUS);
    }

    public Vec3 getPredictedOffset() {
        return new Vec3(this.entityData.get(DATA_PREDICT_DX),
                this.entityData.get(DATA_PREDICT_DY),
                this.entityData.get(DATA_PREDICT_DZ));
    }

    public Vec3 predictedCenter() {
        return this.position().add(this.getPredictedOffset());
    }

    public int getTargetEntityId() {
        return this.entityData.get(DATA_TARGET_ID);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_AGE, 0);
        this.entityData.define(DATA_RADIUS, AstralForesightTimeline.BASE_SEAL_RADIUS);
        this.entityData.define(DATA_PREDICT_DX, 0.0F);
        this.entityData.define(DATA_PREDICT_DY, 0.0F);
        this.entityData.define(DATA_PREDICT_DZ, 0.0F);
        this.entityData.define(DATA_TARGET_ID, -1);
    }

    @Override
    protected void readAdditionalSaveData(@NotNull CompoundTag tag) {
        if (tag.hasUUID("Caster")) this.casterUuid = tag.getUUID("Caster");
        if (tag.hasUUID("Target")) this.targetUuid = tag.getUUID("Target");
        this.baseDamage = tag.getFloat("BaseDamage");
        this.detonated = tag.getBoolean("Detonated");
        this.entityData.set(DATA_AGE, tag.getInt("AgeTicks"));
        this.entityData.set(DATA_RADIUS, tag.contains("SealRadius")
                ? tag.getFloat("SealRadius") : AstralForesightTimeline.BASE_SEAL_RADIUS);
        this.entityData.set(DATA_PREDICT_DX, tag.getFloat("PredictDx"));
        this.entityData.set(DATA_PREDICT_DY, tag.getFloat("PredictDy"));
        this.entityData.set(DATA_PREDICT_DZ, tag.getFloat("PredictDz"));
    }

    @Override
    protected void addAdditionalSaveData(@NotNull CompoundTag tag) {
        if (this.casterUuid != null) tag.putUUID("Caster", this.casterUuid);
        if (this.targetUuid != null) tag.putUUID("Target", this.targetUuid);
        tag.putFloat("BaseDamage", this.baseDamage);
        tag.putBoolean("Detonated", this.detonated);
        tag.putInt("AgeTicks", this.entityData.get(DATA_AGE));
        tag.putFloat("SealRadius", this.entityData.get(DATA_RADIUS));
        tag.putFloat("PredictDx", this.entityData.get(DATA_PREDICT_DX));
        tag.putFloat("PredictDy", this.entityData.get(DATA_PREDICT_DY));
        tag.putFloat("PredictDz", this.entityData.get(DATA_PREDICT_DZ));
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
