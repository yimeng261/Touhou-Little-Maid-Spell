package com.github.yimeng261.maidspell.utils.truedamage;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.INBTSerializable;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Observes serializable entity capabilities via Forge's public {@link AttachCapabilitiesEvent}.
 * <p>
 * Stores references in a per-instance {@link WeakHashMap} so unloaded or dimension-transferred
 * entities are garbage-collected automatically without reflection or mod-specific imports.
 */
@Mod.EventBusSubscriber(modid = MaidSpellMod.MOD_ID)
public final class EntityCapabilityRegistry {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Map<LivingEntity, Map<ResourceLocation, INBTSerializable<?>>> ATTACHED_SERIALIZABLES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private EntityCapabilityRegistry() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onAttachEntityCapabilities(AttachCapabilitiesEvent<Entity> event) {
        Entity entity = event.getObject();
        if (!(entity instanceof LivingEntity living) || living instanceof Player || living instanceof EntityMaid) {
            return;
        }
        // Do not read health or serialize during entity construction; only record provider references.
        observeProviders(living, event.getCapabilities());
    }

    /** Records all {@link INBTSerializable} capability providers attached to {@code entity}. */
    static void observeProviders(LivingEntity entity, Map<ResourceLocation, ICapabilityProvider> providers) {
        if (entity == null || providers == null || providers.isEmpty()) {
            return;
        }
        Map<ResourceLocation, INBTSerializable<?>> serializables = null;
        for (Map.Entry<ResourceLocation, ICapabilityProvider> entry : providers.entrySet()) {
            if (entry.getKey() != null && entry.getValue() instanceof INBTSerializable<?> serializable) {
                if (serializables == null) {
                    serializables = new LinkedHashMap<>();
                }
                serializables.put(entry.getKey(), serializable);
            }
        }
        if (serializables == null || serializables.isEmpty()) {
            return;
        }
        synchronized (ATTACHED_SERIALIZABLES) {
            Map<ResourceLocation, INBTSerializable<?>> existing = ATTACHED_SERIALIZABLES.get(entity);
            if (existing == null) {
                ATTACHED_SERIALIZABLES.put(entity, serializables);
            } else {
                existing.putAll(serializables);
            }
        }
    }

    /** Returns a defensive copy of serializable providers observed on {@code entity}. */
    public static Map<ResourceLocation, INBTSerializable<?>> getSerializableProviders(LivingEntity entity) {
        if (entity == null) {
            return Map.of();
        }
        synchronized (ATTACHED_SERIALIZABLES) {
            Map<ResourceLocation, INBTSerializable<?>> map = ATTACHED_SERIALIZABLES.get(entity);
            if (map == null || map.isEmpty()) {
                return Map.of();
            }
            return new LinkedHashMap<>(map);
        }
    }

    public static INBTSerializable<?> getProvider(LivingEntity entity, ResourceLocation key) {
        if (entity == null || key == null) {
            return null;
        }
        synchronized (ATTACHED_SERIALIZABLES) {
            Map<ResourceLocation, INBTSerializable<?>> map = ATTACHED_SERIALIZABLES.get(entity);
            return map == null ? null : map.get(key);
        }
    }

    /** Safely serializes every observed {@link CompoundTag}-backed capability on {@code entity}. */
    public static Map<ResourceLocation, CompoundTag> snapshotCompoundCapabilities(LivingEntity entity) {
        Map<ResourceLocation, INBTSerializable<?>> providers = getSerializableProviders(entity);
        if (providers.isEmpty()) {
            return Map.of();
        }
        Map<ResourceLocation, CompoundTag> snapshots = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, INBTSerializable<?>> entry : providers.entrySet()) {
            CompoundTag serialized = serializeAsCompound(entry.getValue());
            if (serialized != null) {
                snapshots.put(entry.getKey(), serialized);
            }
        }
        return snapshots;
    }

    public static CompoundTag serializeAsCompound(INBTSerializable<?> provider) {
        if (provider == null) {
            return null;
        }
        try {
            Tag tag = provider.serializeNBT();
            return tag instanceof CompoundTag compound ? compound.copy() : null;
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) {
                throw err;
            }
            LOGGER.debug("[TrueDamage] Capability serializeNBT failed: {}", t.getMessage());
            return null;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static boolean deserializeCompound(INBTSerializable<?> provider, CompoundTag tag) {
        if (provider == null || tag == null) {
            return false;
        }
        try {
            ((INBTSerializable) provider).deserializeNBT(tag.copy());
            return true;
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) {
                throw err;
            }
            LOGGER.debug("[TrueDamage] Capability deserializeNBT failed: {}", t.getMessage());
            return false;
        }
    }

    public static void clearAll() {
        synchronized (ATTACHED_SERIALIZABLES) {
            ATTACHED_SERIALIZABLES.clear();
        }
    }
}
