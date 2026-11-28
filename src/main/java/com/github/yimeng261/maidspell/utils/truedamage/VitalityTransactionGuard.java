package com.github.yimeng261.maidspell.utils.truedamage;

import com.github.yimeng261.maidspell.mixin.accessor.SynchedEntityDataMixin;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.util.INBTSerializable;
import org.slf4j.Logger;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lightweight transactional snapshot/restore helpers for tentative health writes.
 * <p>
 * Every speculative write captures a scoped snapshot of only the storage it intends to
 * modify and restores that snapshot immediately if health verification fails.
 */
final class VitalityTransactionGuard {

    private static final Logger LOGGER = LogUtils.getLogger();

    private VitalityTransactionGuard() {
    }

    /** Captures prior {@code Float} values for a subset of {@link SynchedEntityData} item IDs. */
    static SynchedFloatSnapshot captureSynchedFloats(LivingEntity entity, List<Integer> itemIds) {
        Map<EntityDataAccessor<Float>, Float> saved = new LinkedHashMap<>();
        try {
            SynchedEntityDataMixin accessor = (SynchedEntityDataMixin) entity.getEntityData();
            Int2ObjectMap<SynchedEntityData.DataItem<?>> itemsById = accessor.getItemsById();
            for (Integer id : itemIds) {
                @SuppressWarnings("deprecation")
                SynchedEntityData.DataItem<?> item = itemsById.get(id);
                if (item != null && item.getValue() instanceof Float value) {
                    @SuppressWarnings("unchecked")
                    EntityDataAccessor<Float> typedKey = (EntityDataAccessor<Float>) item.getAccessor();
                    saved.put(typedKey, value);
                }
            }
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) {
                throw err;
            }
            LOGGER.debug("[TrueDamage] Failed to snapshot SynchedEntityData: {}", t.getMessage());
        }
        return new SynchedFloatSnapshot(entity, saved);
    }

    /** Captures a deep copy of a single serializable capability prior to a local patch. */
    static CapabilitySnapshot captureCapability(INBTSerializable<?> provider) {
        CompoundTag before = EntityCapabilityRegistry.serializeAsCompound(provider);
        return new CapabilitySnapshot(provider, before);
    }

    /** Captures a full-entity NBT snapshot prior to a fallback reload. */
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
        private final Map<EntityDataAccessor<Float>, Float> priorValues;

        private SynchedFloatSnapshot(LivingEntity entity, Map<EntityDataAccessor<Float>, Float> priorValues) {
            this.entity = entity;
            this.priorValues = priorValues;
        }

        boolean isEmpty() {
            return priorValues.isEmpty();
        }

        Map<EntityDataAccessor<Float>, Float> entries() {
            return priorValues;
        }

        void restore() {
            for (Map.Entry<EntityDataAccessor<Float>, Float> entry : priorValues.entrySet()) {
                try {
                    entity.getEntityData().set(entry.getKey(), entry.getValue());
                } catch (Throwable t) {
                    if (t instanceof VirtualMachineError err) {
                        throw err;
                    }
                    LOGGER.debug("[TrueDamage] Failed to restore SynchedEntityData entry: {}", t.getMessage());
                }
            }
        }
    }

    static final class CapabilitySnapshot {
        private final INBTSerializable<?> provider;
        private final CompoundTag priorTag;

        private CapabilitySnapshot(INBTSerializable<?> provider, CompoundTag priorTag) {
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
                EntityCapabilityRegistry.deserializeCompound(provider, priorTag);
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
