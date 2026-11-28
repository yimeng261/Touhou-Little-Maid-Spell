package com.github.yimeng261.maidspell.utils.truedamage;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 实体上可序列化附加数据的读写入口，供血量写入管线做局部反序列化。
 * <p>
 * NeoForge 的实体 Capability 只做查询、不参与存档，模组挂在实体上的持久状态放在数据附件里，
 * 所以这里枚举实体现有的 {@link INBTSerializable} 数据附件，并就地序列化与反序列化。
 * 用 Codec 序列化的附件没法就地改写，只能由整实体 NBT 兜底覆盖。
 */
public final class EntityCapabilityRegistry {

    private static final Logger LOGGER = LogUtils.getLogger();

    private EntityCapabilityRegistry() {
    }

    /** 返回 {@code entity} 当前持有的全部可就地序列化的数据附件，键为附件类型的注册名。 */
    public static Map<ResourceLocation, INBTSerializable<?>> getSerializableProviders(LivingEntity entity) {
        if (entity == null || entity instanceof Player || entity instanceof EntityMaid || !entity.hasAttachments()) {
            return Map.of();
        }
        Map<ResourceLocation, INBTSerializable<?>> providers = new LinkedHashMap<>();
        for (Map.Entry<ResourceKey<AttachmentType<?>>, AttachmentType<?>> entry : NeoForgeRegistries.ATTACHMENT_TYPES.entrySet()) {
            AttachmentType<?> type = entry.getValue();
            if (entity.hasData(type) && entity.getData(type) instanceof INBTSerializable<?> serializable) {
                providers.put(entry.getKey().location(), serializable);
            }
        }
        return providers;
    }

    public static INBTSerializable<?> getProvider(LivingEntity entity, ResourceLocation key) {
        if (entity == null || key == null) {
            return null;
        }
        AttachmentType<?> type = NeoForgeRegistries.ATTACHMENT_TYPES.get(key);
        if (type == null || !entity.hasData(type)) {
            return null;
        }
        return entity.getData(type) instanceof INBTSerializable<?> serializable ? serializable : null;
    }

    /** 逐个序列化 {@code entity} 上结果为 {@link CompoundTag} 的数据附件，失败的跳过。 */
    public static Map<ResourceLocation, CompoundTag> snapshotCompoundCapabilities(LivingEntity entity) {
        Map<ResourceLocation, INBTSerializable<?>> providers = getSerializableProviders(entity);
        if (providers.isEmpty()) {
            return Map.of();
        }
        Map<ResourceLocation, CompoundTag> snapshots = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, INBTSerializable<?>> entry : providers.entrySet()) {
            CompoundTag serialized = serializeAsCompound(entity, entry.getValue());
            if (serialized != null) {
                snapshots.put(entry.getKey(), serialized);
            }
        }
        return snapshots;
    }

    public static CompoundTag serializeAsCompound(LivingEntity owner, INBTSerializable<?> provider) {
        if (owner == null || provider == null) {
            return null;
        }
        try {
            Tag tag = provider.serializeNBT(owner.registryAccess());
            return tag instanceof CompoundTag compound ? compound.copy() : null;
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) {
                throw err;
            }
            LOGGER.debug("[TrueDamage] Attachment serializeNBT failed: {}", t.getMessage());
            return null;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static boolean deserializeCompound(LivingEntity owner, INBTSerializable<?> provider, CompoundTag tag) {
        if (owner == null || provider == null || tag == null) {
            return false;
        }
        try {
            ((INBTSerializable) provider).deserializeNBT(owner.registryAccess(), tag.copy());
            return true;
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError err) {
                throw err;
            }
            LOGGER.debug("[TrueDamage] Attachment deserializeNBT failed: {}", t.getMessage());
            return false;
        }
    }
}
