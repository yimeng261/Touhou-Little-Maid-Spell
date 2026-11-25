package com.github.yimeng261.maidspell.mixin;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.utils.FriendlyDamageHealthGuard;
import com.github.yimeng261.maidspell.dimension.PlayerRetreatManager;
import com.github.yimeng261.maidspell.dimension.RetreatLevelData;
import com.github.yimeng261.maidspell.dimension.RetreatLevelStateData;
import com.github.yimeng261.maidspell.dimension.RetreatManager;
import com.github.yimeng261.maidspell.dimension.accessor.MinecraftServerAccessor;
import com.google.common.collect.ImmutableList;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.util.thread.ReentrantBlockableEventLoop;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.level.storage.WorldData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.ForcedChunkManager;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

/**
 * Mixin到MinecraftServer，添加动态创建和删除维度的功能
 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin extends ReentrantBlockableEventLoop<Runnable> implements MinecraftServerAccessor {

    @Shadow
    @Final
    private Map<ResourceKey<Level>, ServerLevel> levels;

    @Shadow
    @Final
    private Executor executor;

    @Shadow
    @Final
    protected LevelStorageSource.LevelStorageAccess storageSource;

    @Final
    @Shadow
    private LayeredRegistryAccess<RegistryLayer> registries;

    @Shadow
    public abstract RegistryAccess.Frozen registryAccess();

    @Unique
    private volatile ServerLevel maidspell$cachedOverworld;

    @Unique
    private volatile Map<ResourceKey<Level>, ServerLevel> maidspell$offThreadLevelsView = Map.of();

    public MinecraftServerMixin(String name) {
        super(name);
    }

    @Inject(method = "overworld", at = @At("HEAD"), cancellable = true)
    private void maidspell$threadSafeOverworld(CallbackInfoReturnable<ServerLevel> cir) {
        ServerLevel cached = this.maidspell$cachedOverworld;
        if (cached != null) {
            cir.setReturnValue(cached);
        }
    }

    @Inject(method = "getLevel", at = @At("HEAD"), cancellable = true)
    private void maidspell$threadSafeOffThreadGetLevel(ResourceKey<Level> dimension,
                                                       CallbackInfoReturnable<ServerLevel> cir) {
        if (this.isSameThread()) {
            return;
        }
        Map<ResourceKey<Level>, ServerLevel> view = this.maidspell$offThreadLevelsView;
        ServerLevel cached = view.get(dimension);
        if (cached != null) {
            cir.setReturnValue(cached);
            return;
        }
        synchronized (this.levels) {
            cir.setReturnValue(this.levels.get(dimension));
        }
    }

    @Inject(method = "loadLevel", at = @At("TAIL"))
    private void maidspell$preloadRetreatDimensionsBeforeLogin(CallbackInfo ci) {
        maidspell$refreshLevelsSnapshot();
        PlayerRetreatManager.preloadPersistedRetreatState((MinecraftServer) (Object) this);
        maidspell$refreshLevelsSnapshot();
    }

    @Inject(method = "stopServer", at = @At("TAIL"))
    private void maidspell$clearLevelsSnapshot(CallbackInfo ci) {
        this.maidspell$cachedOverworld = null;
        this.maidspell$offThreadLevelsView = Map.of();
    }

    @Inject(method = "tickServer", at = @At("RETURN"))
    private void maidspell$settleFriendlyDamage(BooleanSupplier hasTime, CallbackInfo ci) {
        FriendlyDamageHealthGuard.onServerTickEnd((MinecraftServer) (Object) this);
    }

    @Unique
    private void maidspell$refreshLevelsSnapshot() {
        synchronized (this.levels) {
            this.maidspell$cachedOverworld = this.levels.get(Level.OVERWORLD);
            this.maidspell$offThreadLevelsView = Map.copyOf(this.levels);
        }
    }

    @Unique
    private static void maidspell$markWorldsDirty(MinecraftServer server) {
        try {
            server.getClass().getMethod("markWorldsDirty").invoke(server);
        } catch (Exception ignored) {
            // 如果方法不存在，说明是不同版本的 Forge，忽略即可
        }
    }

    @Override
    public boolean maidspell$createWorld(ResourceKey<Level> key, ResourceLocation dimensionTypeKey) {
        try {
            MinecraftServer server = (MinecraftServer) (Object) this;
            if (!server.isSameThread()) {
                MaidSpellMod.LOGGER.error("Refusing to create dimension {} off the server thread", key.location());
                return false;
            }

            // 检查维度是否已存在
            if (levels.containsKey(key)) {
                MaidSpellMod.LOGGER.debug("Dimension already exists: {}", key.location());
                return true;
            }

            // 获取注册表访问
            RegistryAccess registryAccess = server.registryAccess();
            Registry<LevelStem> dimensionRegistry = registryAccess.registryOrThrow(Registries.LEVEL_STEM);

            // 获取主世界作为模板
            ServerLevel overworld = levels.get(Level.OVERWORLD);
            if (overworld == null) {
                MaidSpellMod.LOGGER.error("Overworld not found, cannot create dimension");
                return false;
            }

            // 使用预定义的LevelStem模板（the_retreat）
            ResourceLocation templateKey = ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "the_retreat");
            LevelStem templateStem = dimensionRegistry.get(templateKey);
            if (templateStem == null) {
                MaidSpellMod.LOGGER.error("Template LevelStem not found for: {}", templateKey);
                return false;
            }

            // 使用 RetreatLevelData 为归隐之地创建独立的时间管理
            // RetreatLevelData 拥有独立的 gameTime/dayTime/天气/TimerQueue，
            // 避免共享主世界的 TimerQueue 导致 /schedule function 被重复执行
            ServerLevelData overworldLevelData = (ServerLevelData) overworld.getLevelData();
            WorldData worldData = server.getWorldData();
            long seed = maidspell$stableDimensionSeed(overworld.getSeed(), key);
            RetreatLevelData retreatLevelData = new RetreatLevelData(worldData, overworldLevelData, seed);

            // 创建一个简单的ChunkProgressListener
            ChunkProgressListener progressListener = new ChunkProgressListener() {
                @Override
                public void updateSpawnPos(net.minecraft.world.level.@NotNull ChunkPos pos) {
                }

                @Override
                public void onStatusChange(@NotNull ChunkPos pChunkPosition, @Nullable ChunkStatus pNewStatus) {
                }

                @Override
                public void start() {
                }

                @Override
                public void stop() {
                }
            };

            ServerLevel newLevel = new ServerLevel(
                    server,
                    executor,
                    storageSource,
                    retreatLevelData,  // 使用独立的 RetreatLevelData
                    key,
                    templateStem,
                    progressListener,
                    overworld.isDebug(),
                    seed,
                    ImmutableList.of(),
                    true,  // tickTime = true: RetreatLevelData 拥有独立的时间和 TimerQueue，可安全启用
                    overworld.getRandomSequences()
            );

            RetreatLevelStateData.get(newLevel).attach(retreatLevelData);

            // 添加到世界Map（与后台线程读兜底同步，并刷新只读快照避免 LinkedHashMap 结构修改竞争）
            synchronized (this.levels) {
                levels.put(key, newLevel);
                this.maidspell$cachedOverworld = levels.get(Level.OVERWORLD);
                this.maidspell$offThreadLevelsView = Map.copyOf(levels);
            }

            // 注册世界边界监听器
            server.getPlayerList().addWorldborderListener(newLevel);

            // 触发 Forge 的世界加载事件，这是确保世界正常 Tick 和实体加载的关键
            NeoForge.EVENT_BUS.post(new LevelEvent.Load(newLevel));

            // 动态创建的维度错过了 prepareLevels 里的强加载恢复，照原版补上（含锚定核心用的 NeoForge 票据）
            ForcedChunksSavedData forcedChunks = newLevel.getDataStorage().get(ForcedChunksSavedData.factory(), "chunks");
            if (forcedChunks != null) {
                for (long chunk : forcedChunks.getChunks()) {
                    newLevel.getChunkSource().updateChunkForced(new ChunkPos(chunk), true);
                }
                ForcedChunkManager.reinstatePersistentChunks(newLevel, forcedChunks);
            }

            // 确保新维度的数据目录被创建
            try {
                newLevel.getDataStorage();
                // 强制保存维度数据，确保目录结构被创建
                newLevel.save(null, false, false);
            } catch (Exception e) {
                MaidSpellMod.LOGGER.warn("Failed to initialize dimension data storage for: {}", key.location(), e);
            }

            // 尝试调用 Forge 注入的 markWorldsDirty 方法
            // 该方法通知服务器世界列表已更改，确保 getAllLevels() 等方法能获取到最新列表
            maidspell$markWorldsDirty(server);

            MaidSpellMod.LOGGER.info("Successfully created dimension: {}", key.location());
            return true;

        } catch (Exception e) {
            MaidSpellMod.LOGGER.error("Failed to create dimension: {}", key.location(), e);
            return false;
        }
    }

    private static long maidspell$stableDimensionSeed(long worldSeed, ResourceKey<Level> dimensionKey) {
        long dimensionHash = 0xcbf29ce484222325L;
        String dimensionId = dimensionKey.location().toString();
        for (int i = 0; i < dimensionId.length(); i++) {
            dimensionHash ^= dimensionId.charAt(i);
            dimensionHash *= 0x100000001b3L;
        }

        long mixed = worldSeed ^ dimensionHash;
        mixed = (mixed ^ (mixed >>> 30)) * 0xbf58476d1ce4e5b9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94d049bb133111ebL;
        return mixed ^ (mixed >>> 31);
    }
    
    @Override
    public void maidspell$removeWorld(ResourceKey<Level> key) {
        MinecraftServer server = (MinecraftServer) (Object) this;
        if (!server.isSameThread()) {
            MaidSpellMod.LOGGER.error("Refusing to remove dimension {} off the server thread", key.location());
            return;
        }
        if (Level.OVERWORLD.equals(key) || Level.NETHER.equals(key) || Level.END.equals(key)) {
            MaidSpellMod.LOGGER.warn("Refusing to unload vanilla dimension: {}", key.location());
            return;
        }

        ServerLevel level = levels.get(key);
        if (level == null) {
            return;
        }
        if (!level.players().isEmpty()) {
            MaidSpellMod.LOGGER.warn("Skipping unload for dimension {} because {} player(s) are still inside",
                    key.location(), level.players().size());
            return;
        }

        try {
            // 先取消该维度的结构搜索并清理 RetreatManager 注册表，再执行保存与关闭
            RetreatManager.unregisterDimension(key);

            try {
                level.save(null, true, false);
            } catch (Exception e) {
                MaidSpellMod.LOGGER.error("Failed to save dimension {} before unload", key.location(), e);
            }

            NeoForge.EVENT_BUS.post(new LevelEvent.Unload(level));

            synchronized (this.levels) {
                levels.remove(key, level);
                this.maidspell$cachedOverworld = levels.get(Level.OVERWORLD);
                this.maidspell$offThreadLevelsView = Map.copyOf(levels);
            }

            try {
                level.close();
            } catch (IOException e) {
                MaidSpellMod.LOGGER.error("Failed to close level resources for dimension: {}", key.location(), e);
            }

            maidspell$markWorldsDirty(server);
            MaidSpellMod.LOGGER.info("Successfully unloaded and closed dimension: {}", key.location());
        } catch (Exception e) {
            MaidSpellMod.LOGGER.error("Failed to remove dimension: {}", key.location(), e);
        }
    }
}
