package com.github.yimeng261.maidspell.utils.truedamage;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.util.INBTSerializable;
import org.slf4j.Logger;

/**
 * 试探性血量写入的轻量事务：每次试写前只快照将要改动的那部分存储，校验不通过立即还原。
 */
final class VitalityTransactionGuard {

    private static final Logger LOGGER = LogUtils.getLogger();

    private VitalityTransactionGuard() {
    }

    /** 记下单个同步数据项写入前的值。 */
    static SynchedFloatSnapshot captureSynchedFloat(LivingEntity entity, EntityDataAccessor<Float> accessor) {
        Float prior = null;
        try {
            prior = entity.getEntityData().get(accessor);
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) {
                throw err;
            }
            LOGGER.debug("[TrueDamage] Failed to snapshot SynchedEntityData: {}", t.getMessage());
        }
        return new SynchedFloatSnapshot(entity, accessor, prior);
    }

    /** 局部改写前深拷贝单个数据附件。 */
    static CapabilitySnapshot captureCapability(LivingEntity owner, INBTSerializable<?> provider) {
        CompoundTag before = EntityCapabilityRegistry.serializeAsCompound(owner, provider);
        return new CapabilitySnapshot(owner, provider, before);
    }

    /** 整实体 NBT 兜底重载前的完整快照。 */
    static EntityNbtSnapshot captureEntityNbt(LivingEntity entity) {
        try {
            CompoundTag before = new CompoundTag();
            entity.saveWithoutId(before);
            return new EntityNbtSnapshot(entity, before);
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) {
                throw err;
            }
            LOGGER.debug("[TrueDamage] Failed to snapshot entity NBT: {}", t.getMessage());
            return new EntityNbtSnapshot(entity, null);
        }
    }

    static final class SynchedFloatSnapshot {
        private final LivingEntity entity;
        private final EntityDataAccessor<Float> accessor;
        private final Float priorValue;

        private SynchedFloatSnapshot(LivingEntity entity, EntityDataAccessor<Float> accessor, Float priorValue) {
            this.entity = entity;
            this.accessor = accessor;
            this.priorValue = priorValue;
        }

        boolean isReady() {
            return priorValue != null;
        }

        void restore() {
            if (!isReady()) {
                return;
            }
            try {
                entity.getEntityData().set(accessor, priorValue);
            } catch (Throwable t) {
                if (t instanceof VirtualMachineError err) {
                    throw err;
                }
                LOGGER.debug("[TrueDamage] Failed to restore SynchedEntityData entry: {}", t.getMessage());
            }
        }
    }

    static final class CapabilitySnapshot {
        private final LivingEntity owner;
        private final INBTSerializable<?> provider;
        private final CompoundTag priorTag;

        private CapabilitySnapshot(LivingEntity owner, INBTSerializable<?> provider, CompoundTag priorTag) {
            this.owner = owner;
            this.provider = provider;
            this.priorTag = priorTag;
        }

        boolean isReady() {
            return provider != null && priorTag != null;
        }

        CompoundTag priorTag() {
            return priorTag;
        }

        void restore() {
            if (isReady()) {
                EntityCapabilityRegistry.deserializeCompound(owner, provider, priorTag);
            }
        }
    }

    static final class EntityNbtSnapshot {
        private final LivingEntity entity;
        private final CompoundTag priorTag;

        private EntityNbtSnapshot(LivingEntity entity, CompoundTag priorTag) {
            this.entity = entity;
            this.priorTag = priorTag;
        }

        boolean isReady() {
            return entity != null && priorTag != null;
        }

        CompoundTag priorTag() {
            return priorTag;
        }

        void restore() {
            if (!isReady()) {
                return;
            }
            try {
                entity.load(priorTag.copy());
            } catch (Throwable t) {
                if (t instanceof VirtualMachineError err) {
                    throw err;
                }
                LOGGER.debug("[TrueDamage] Failed to restore entity NBT snapshot: {}", t.getMessage());
            }
        }
    }
}
