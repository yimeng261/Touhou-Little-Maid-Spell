package com.github.yimeng261.maidspell.dimension;

import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.dimension.accessor.MinecraftServerAccessor;
import com.github.yimeng261.maidspell.item.bauble.anchorCore.AnchorCoreBauble;
import com.github.yimeng261.maidspell.player.ChunkLoadingData;
import com.github.yimeng261.maidspell.player.OfflinePlayerDataScan;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 玩家归隐之地管理器
 * 负责动态创建和管理玩家专属的归隐之地维度。
 * 维度缓存委托给 RetreatManager。
 */
@EventBusSubscriber(modid = MaidSpellMod.MOD_ID)
public class PlayerRetreatManager {

    private static final ResourceLocation RETREAT_TEMPLATE = ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "the_retreat");
    private static final ResourceKey<Level> SHARED_RETREAT_KEY = TheRetreatDimension.getSharedRetreatDimension();
    private static final int IDLE_UNLOAD_CHECK_INTERVAL_TICKS = 20 * 30;
    private static final long PRIVATE_DIMENSION_IDLE_UNLOAD_TICKS = 20L * 60L * 5L;

    /**
     * Valkyrien Skies 对服务器 tick 的阶段有严格约束：在某些阶段插入 addDimension/setPlayers 会直接崩。
     * VS 的 tick 周期是：preTick (setPlayers) → [游戏逻辑] → postTick
     * 我们必须在 VS tick 之前（Pre）创建维度，而不是之后（Post）
     */
    private static final ConcurrentLinkedQueue<StartPhaseTask> START_PHASE_TASKS = new ConcurrentLinkedQueue<>();
    private static final ConcurrentHashMap<ResourceKey<Level>, PendingCreation> PENDING_CREATIONS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<ResourceKey<Level>, Long> PRIVATE_IDLE_SINCE_TICK =
            new ConcurrentHashMap<>();
    private static final AtomicLong SESSION_EPOCH = new AtomicLong();
    private static volatile MinecraftServer activeServer;
    private static volatile boolean acceptingRequests;
    private static volatile boolean startupRestoreComplete = false;

    private record StartPhaseTask(MinecraftServer server, long epoch, Runnable action) {
    }

    private record PendingCreation(MinecraftServer server, long epoch,
                                   CompletableFuture<ServerLevel> future) {
    }

    private record PlayerDataRetreatReferences(Map<ResourceKey<Level>, UUID> dimensions,
                                               Set<UUID> players) {
    }

    /**
     * 获取或创建玩家的归隐之地维度
     */
    public static CompletableFuture<ServerLevel> getOrCreatePlayerRetreatAsync(MinecraftServer server, UUID playerUUID) {
        if (!Config.enablePrivateDimensions) {
            return getOrCreateSharedRetreatAsync(server);
        }

        ResourceKey<Level> dimensionKey = TheRetreatDimension.getPlayerRetreatDimension(playerUUID);
        return ensureDimensionReady(server, dimensionKey, playerUUID);
    }

    public static CompletableFuture<ServerLevel> getOrCreateSharedRetreatAsync(MinecraftServer server) {
        return ensureDimensionReady(server, SHARED_RETREAT_KEY, null);
    }

    public static CompletableFuture<ServerLevel> getOrCreateRetreatByKeyAsync(MinecraftServer server,
                                                                              ResourceKey<Level> dimensionKey,
                                                                              @Nullable UUID playerUUID) {
        if (!TheRetreatDimension.isRetreatDimension(dimensionKey.location())) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("Dimension is not a retreat dimension: " + dimensionKey.location()));
        }
        UUID ownerUUID = resolvePlayerDimensionOwner(dimensionKey, playerUUID);
        return ensureDimensionReady(server, dimensionKey, ownerUUID);
    }

    @Nullable
    public static ServerLevel getLoadedPlayerRetreat(MinecraftServer server, UUID playerUUID) {
        if (!Config.enablePrivateDimensions) {
            return getLoadedSharedRetreat(server);
        }
        ResourceKey<Level> dimensionKey = TheRetreatDimension.getPlayerRetreatDimension(playerUUID);
        return resolveLoadedDimension(server, dimensionKey, playerUUID, true);
    }

    @Nullable
    public static ServerLevel getLoadedSharedRetreat(MinecraftServer server) {
        return resolveLoadedDimension(server, SHARED_RETREAT_KEY, null, false);
    }

    @Deprecated
    @Nullable
    public static ServerLevel getOrCreatePlayerRetreat(MinecraftServer server, UUID playerUUID) {
        try {
            return getOrCreatePlayerRetreatAsync(server, playerUUID).getNow(null);
        } catch (CompletionException e) {
            return null;
        }
    }

    @Deprecated
    @Nullable
    public static ServerLevel getOrCreateSharedRetreat(MinecraftServer server) {
        try {
            return getOrCreateSharedRetreatAsync(server).getNow(null);
        } catch (CompletionException e) {
            return null;
        }
    }

    private static CompletableFuture<ServerLevel> ensureDimensionReady(MinecraftServer server,
                                                                       ResourceKey<Level> dimensionKey,
                                                                       @Nullable UUID playerUUID) {
        long epoch = SESSION_EPOCH.get();
        if (!isActiveSession(server, epoch)) {
            return CompletableFuture.failedFuture(new IllegalStateException(
                    "Retreat dimension requests are not accepted for this server session"));
        }

        ServerLevel loaded = resolveLoadedDimension(server, dimensionKey, playerUUID, true);
        if (loaded != null) {
            return CompletableFuture.completedFuture(loaded);
        }

        PendingCreation pending = PENDING_CREATIONS.get(dimensionKey);
        if (pending != null && pending.server() == server && pending.epoch() == epoch) {
            return pending.future();
        }
        if (pending != null && PENDING_CREATIONS.remove(dimensionKey, pending)) {
            pending.future().completeExceptionally(new IllegalStateException(
                    "Discarded a stale retreat dimension creation request: " + dimensionKey.location()));
        }

        CompletableFuture<ServerLevel> creationFuture = new CompletableFuture<>();
        PendingCreation creation = new PendingCreation(server, epoch, creationFuture);
        PendingCreation existing = PENDING_CREATIONS.putIfAbsent(dimensionKey, creation);
        if (existing != null) {
            if (existing.server() == server && existing.epoch() == epoch) {
                return existing.future();
            }
            creationFuture.completeExceptionally(new IllegalStateException(
                    "A stale retreat dimension creation request is still being cleared"));
            return creationFuture;
        }

        creationFuture.whenComplete((level, throwable) -> PENDING_CREATIONS.remove(dimensionKey, creation));
        if (!enqueueStartPhaseTask(server, epoch,
                () -> createDimensionOnStartPhase(dimensionKey, playerUUID, creation))) {
            creationFuture.completeExceptionally(new IllegalStateException(
                    "Server session ended before retreat dimension creation was queued"));
        }
        return creationFuture;
    }

    @Nullable
    private static ServerLevel resolveLoadedDimension(MinecraftServer server,
                                                      ResourceKey<Level> dimensionKey,
                                                      @Nullable UUID playerUUID,
                                                      boolean updateAccessTime) {
        UUID ownerUUID = resolvePlayerDimensionOwner(dimensionKey, playerUUID);
        if (ownerUUID != null) {
            ServerLevel cached = RetreatManager.getCachedPlayerRetreat(ownerUUID);
            if (cached != null
                    && cached.getServer() == server
                    && cached.dimension().equals(dimensionKey)
                    && server.getLevel(dimensionKey) == cached) {
                PRIVATE_IDLE_SINCE_TICK.remove(dimensionKey);
                cachePlayerDimension(dimensionKey, cached, ownerUUID);
                if (updateAccessTime) {
                    touchPlayerDimension(server, ownerUUID);
                }
                return cached;
            }
        }

        ServerLevel existingLevel = server.getLevel(dimensionKey);
        if (existingLevel != null) {
            PRIVATE_IDLE_SINCE_TICK.remove(dimensionKey);
            cachePlayerDimension(dimensionKey, existingLevel, ownerUUID);
            if (updateAccessTime) {
                touchPlayerDimension(server, ownerUUID);
            }
            return existingLevel;
        }
        return null;
    }

    private static void createDimensionOnStartPhase(ResourceKey<Level> dimensionKey,
                                                    @Nullable UUID playerUUID,
                                                    PendingCreation creation) {
        MinecraftServer server = creation.server();
        CompletableFuture<ServerLevel> creationFuture = creation.future();
        if (creationFuture.isDone()) {
            return;
        }
        if (!isActiveSession(server, creation.epoch())
                || PENDING_CREATIONS.get(dimensionKey) != creation) {
            creationFuture.completeExceptionally(new IllegalStateException(
                    "Retreat dimension creation belongs to an inactive server session"));
            return;
        }

        try {
            ServerLevel existingLevel = resolveLoadedDimension(server, dimensionKey, playerUUID, true);
            if (existingLevel != null) {
                creationFuture.complete(existingLevel);
                return;
            }

            restoreStructureGenerated(server, dimensionKey, playerUUID);
            @SuppressWarnings("null")
            boolean success = ((MinecraftServerAccessor) server).maidspell$createWorld(dimensionKey, RETREAT_TEMPLATE);
            if (!success) {
                IllegalStateException exception =
                        new IllegalStateException("Failed to create retreat dimension: " + dimensionKey.location());
                logCreationFailure(playerUUID, dimensionKey, exception);
                creationFuture.completeExceptionally(exception);
                return;
            }

            if (!isActiveSession(server, creation.epoch())
                    || PENDING_CREATIONS.get(dimensionKey) != creation) {
                creationFuture.completeExceptionally(new IllegalStateException(
                        "Server session ended while creating retreat dimension: " + dimensionKey.location()));
                return;
            }

            ServerLevel newLevel = server.getLevel(dimensionKey);
            if (newLevel == null) {
                IllegalStateException exception =
                        new IllegalStateException("Created retreat dimension but level was unavailable: " + dimensionKey.location());
                logCreationFailure(playerUUID, dimensionKey, exception);
                creationFuture.completeExceptionally(exception);
                return;
            }

            UUID ownerUUID = resolvePlayerDimensionOwner(dimensionKey, playerUUID);
            cachePlayerDimension(dimensionKey, newLevel, ownerUUID);
            PRIVATE_IDLE_SINCE_TICK.remove(dimensionKey);
            registerPlayerDimension(server, ownerUUID);
            logCreationSuccess(ownerUUID);
            creationFuture.complete(newLevel);
        } catch (Exception e) {
            logCreationFailure(playerUUID, dimensionKey, e);
            creationFuture.completeExceptionally(e);
        }
    }

    public static synchronized void preloadPersistedRetreatState(MinecraftServer server) {
        long epoch = SESSION_EPOCH.get();
        if (!isActiveSession(server, epoch) || startupRestoreComplete) {
            return;
        }

        RetreatManager.init();
        RetreatDimensionData data = RetreatDimensionData.get(server);
        PlayerDataRetreatReferences playerDataReferences = scanRetreatDimensionsFromPlayerData(server);
        Map<ResourceKey<Level>, UUID> startupDimensions = playerDataReferences.dimensions();

        int existingDimensions = 0;
        int createdDimensions = 0;
        int failedDimensions = 0;
        for (Map.Entry<ResourceKey<Level>, UUID> entry : startupDimensions.entrySet()) {
            ResourceKey<Level> dimensionKey = entry.getKey();
            UUID ownerUUID = SHARED_RETREAT_KEY.equals(dimensionKey) ? null : entry.getValue();

            if (server.getLevel(dimensionKey) != null) {
                resolveLoadedDimension(server, dimensionKey, ownerUUID, false);
                existingDimensions++;
                continue;
            }

            ServerLevel createdLevel = ensureDimensionReadyImmediately(server, epoch, dimensionKey, ownerUUID);
            if (createdLevel != null) {
                createdDimensions++;
            } else {
                failedDimensions++;
            }
        }

        Set<UUID> protectedPlayers = new HashSet<>(playerDataReferences.players());
        startupDimensions.values().forEach(ownerUUID -> {
            if (ownerUUID != null) {
                protectedPlayers.add(ownerUUID);
            }
        });
        server.getPlayerList().getPlayers().forEach(player -> protectedPlayers.add(player.getUUID()));
        int cleanedMetadata = 0;
        if (Config.retreatRecordRetentionDays > 0) {
            long retentionMillis = TimeUnit.DAYS.toMillis(Config.retreatRecordRetentionDays);
            cleanedMetadata = data.cleanupOldDimensions(retentionMillis, protectedPlayers);
        }

        if (!isActiveSession(server, epoch)) {
            return;
        }
        startupRestoreComplete = true;
        MaidSpellMod.LOGGER.info(
            "Preloaded referenced retreat levels during server load: existingDimensions={}, createdDimensions={}, failedDimensions={}, playerDataRetreats={}, protectedPlayers={}, cleanedMetadata={}",
            existingDimensions,
            createdDimensions,
            failedDimensions,
            startupDimensions.size(),
            protectedPlayers.size(),
            cleanedMetadata
        );
    }

    private static boolean enqueueStartPhaseTask(MinecraftServer server, long epoch, Runnable task) {
        if (task == null || !isActiveSession(server, epoch)) {
            return false;
        }
        START_PHASE_TASKS.add(new StartPhaseTask(server, epoch, task));
        return true;
    }

    private static void cachePlayerDimension(ResourceKey<Level> dimensionKey,
                                             ServerLevel level,
                                             @Nullable UUID ownerUUID) {
        if (ownerUUID != null) {
            RetreatManager.cachePlayerRetreat(ownerUUID, level);
            restoreStructureGenerated(level.getServer(), dimensionKey, ownerUUID);
        }
    }

    /**
     * 私人维度已经生成过结构时恢复内存里的名额。建维度之前就要调用：
     * createWorld 恢复强加载后立即派发区块生成，名额没恢复的话，新推进到 STRUCTURE_STARTS 的候选区块会再放一座。
     */
    private static void restoreStructureGenerated(MinecraftServer server, ResourceKey<Level> dimensionKey,
                                                  @Nullable UUID playerUUID) {
        UUID ownerUUID = resolvePlayerDimensionOwner(dimensionKey, playerUUID);
        if (ownerUUID == null) {
            return;
        }
        RetreatDimensionData.DimensionInfo info = RetreatDimensionData.get(server).getDimensionInfo(ownerUUID);
        if (info != null && info.structureGenerated) {
            RetreatManager.restoreStructureGenerated(dimensionKey);
        }
    }

    private static void registerPlayerDimension(MinecraftServer server, @Nullable UUID playerUUID) {
        if (playerUUID != null) {
            RetreatDimensionData.get(server).registerDimension(playerUUID);
        }
    }

    private static void touchPlayerDimension(MinecraftServer server, @Nullable UUID playerUUID) {
        if (playerUUID != null) {
            RetreatDimensionData.get(server).updateAccessTime(playerUUID);
        }
    }

    private static void logCreationSuccess(@Nullable UUID playerUUID) {
        if (playerUUID != null) {
            MaidSpellMod.LOGGER.info("Created retreat dimension for player: {}", playerUUID);
        } else {
            MaidSpellMod.LOGGER.info("Created shared retreat dimension");
        }
    }

    private static void logCreationFailure(@Nullable UUID playerUUID,
                                           ResourceKey<Level> dimensionKey,
                                           Throwable throwable) {
        if (playerUUID != null) {
            MaidSpellMod.LOGGER.error("Failed to create retreat dimension for player: {}", playerUUID, throwable);
        } else {
            MaidSpellMod.LOGGER.error("Failed to create shared retreat dimension: {}", dimensionKey.location(), throwable);
        }
    }

    /**
     * 使当前会话失效，终止所有待创建的维度并重置启动恢复标记
     */
    private static void invalidateSession(String reason) {
        acceptingRequests = false;
        SESSION_EPOCH.incrementAndGet();
        START_PHASE_TASKS.clear();
        PRIVATE_IDLE_SINCE_TICK.clear();
        PENDING_CREATIONS.forEach((dimensionKey, creation) -> creation.future().completeExceptionally(
                new IllegalStateException(reason + ": " + dimensionKey.location())));
        PENDING_CREATIONS.clear();
        startupRestoreComplete = false;
    }

    @Nullable
    private static ServerLevel ensureDimensionReadyImmediately(MinecraftServer server,
                                                               long epoch,
                                                               ResourceKey<Level> dimensionKey,
                                                               @Nullable UUID playerUUID) {
        if (!isActiveSession(server, epoch)) {
            return null;
        }
        ServerLevel loaded = resolveLoadedDimension(server, dimensionKey, playerUUID, false);
        if (loaded != null) {
            return loaded;
        }

        restoreStructureGenerated(server, dimensionKey, playerUUID);
        @SuppressWarnings("null")
        boolean success = ((MinecraftServerAccessor) server).maidspell$createWorld(dimensionKey, RETREAT_TEMPLATE);
        if (!success) {
            logCreationFailure(playerUUID, dimensionKey,
                    new IllegalStateException("Failed to create retreat dimension during startup: " + dimensionKey.location()));
            return null;
        }

        if (!isActiveSession(server, epoch)) {
            return null;
        }

        ServerLevel createdLevel = server.getLevel(dimensionKey);
        if (createdLevel == null) {
            logCreationFailure(playerUUID, dimensionKey,
                    new IllegalStateException("Created retreat dimension during startup but level was unavailable: " + dimensionKey.location()));
            return null;
        }

        UUID ownerUUID = resolvePlayerDimensionOwner(dimensionKey, playerUUID);
        cachePlayerDimension(dimensionKey, createdLevel, ownerUUID);
        registerPlayerDimension(server, ownerUUID);
        return createdLevel;
    }

    private static boolean isActiveSession(MinecraftServer server, long epoch) {
        return server != null
                && activeServer == server
                && acceptingRequests
                && SESSION_EPOCH.get() == epoch;
    }

    private static PlayerDataRetreatReferences scanRetreatDimensionsFromPlayerData(MinecraftServer server) {
        Map<ResourceKey<Level>, UUID> retreatDimensions = new LinkedHashMap<>();
        Set<UUID> referencedPlayers = new HashSet<>();
        OfflinePlayerDataScan.playerDimensions(server).forEach((playerUUID, dimensionKey) -> {
            if (TheRetreatDimension.isRetreatDimension(dimensionKey.location())) {
                collectRetreatReference(dimensionKey, playerUUID, retreatDimensions, referencedPlayers);
            }
        });

        // 单人或局域网房主的数据以 level.dat 的 Data.Player 为准，需一并扫描
        OfflinePlayerDataScan.HostPlayerDimension host = OfflinePlayerDataScan.hostPlayerDimension(server);
        if (host != null && TheRetreatDimension.isRetreatDimension(host.dimension().location())) {
            collectRetreatReference(host.dimension(), host.player(), retreatDimensions, referencedPlayers);
        }

        // 锚定核心女仆所在的归隐之地也要预载，否则其中的强加载区块开服后不会恢复
        ChunkLoadingData.collectAllByOwner(server).forEach((owner, anchors) -> {
            for (ChunkLoadingData.LevelAndChunkPos anchor : anchors.values()) {
                ResourceKey<Level> anchorKey = anchor.levelKey();
                if (TheRetreatDimension.isRetreatDimension(anchorKey.location())) {
                    retreatDimensions.putIfAbsent(anchorKey, resolvePlayerDimensionOwner(anchorKey, owner));
                }
            }
        });

        return new PlayerDataRetreatReferences(retreatDimensions, referencedPlayers);
    }

    /** 记下停留在归隐之地的玩家；缺少玩家 UUID 时改记从维度名解析出的主人 */
    private static void collectRetreatReference(ResourceKey<Level> dimensionKey,
                                                @Nullable UUID playerUUID,
                                                Map<ResourceKey<Level>, UUID> retreatDimensions,
                                                Set<UUID> referencedPlayers) {
        UUID ownerUUID = resolvePlayerDimensionOwner(dimensionKey, playerUUID);
        UUID referencedPlayer = playerUUID != null ? playerUUID : ownerUUID;
        if (referencedPlayer != null) {
            referencedPlayers.add(referencedPlayer);
        }
        retreatDimensions.putIfAbsent(dimensionKey, ownerUUID);
    }

    /**
     * 私人归隐之地的主人；共享维度或其它维度返回 null。
     */
    @Nullable
    public static UUID getPrivateDimensionOwner(ResourceKey<Level> dimensionKey) {
        return resolvePlayerDimensionOwner(dimensionKey, null);
    }

    @Nullable
    private static UUID resolvePlayerDimensionOwner(ResourceKey<Level> dimensionKey,
                                                    @Nullable UUID fallbackPlayerUUID) {
        if (dimensionKey == null || SHARED_RETREAT_KEY.equals(dimensionKey)) {
            return null;
        }

        UUID parsed = TheRetreatDimension.privateRetreatOwner(dimensionKey.location());
        if (parsed != null) {
            return parsed;
        }

        if (fallbackPlayerUUID != null
                && TheRetreatDimension.getPlayerRetreatDimension(fallbackPlayerUUID).equals(dimensionKey)) {
            return fallbackPlayerUUID;
        }
        return null;
    }


    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Pre event) {
        MinecraftServer server = event.getServer();
        long epoch = SESSION_EPOCH.get();
        if (!isActiveSession(server, epoch)) {
            return;
        }

        // 每 tick 在 START 阶段尽快清空队列，避免堆积
        StartPhaseTask task;
        while ((task = START_PHASE_TASKS.poll()) != null) {
            if (task.server() != server || task.epoch() != epoch || !isActiveSession(server, epoch)) {
                continue;
            }
            try {
                task.action().run();
            } catch (Exception e) {
                MaidSpellMod.LOGGER.error("Error while running start-phase task", e);
            }
        }

        // 在 START 阶段定期回收长时间空闲（无玩家、无锚定女仆、无进行中搜索）的私人归隐维度
        if (server.getTickCount() > 0 && server.getTickCount() % IDLE_UNLOAD_CHECK_INTERVAL_TICKS == 0) {
            reclaimIdlePrivateDimensions(server);
        }
    }

    private static void reclaimIdlePrivateDimensions(MinecraftServer server) {
        long currentTick = server.getTickCount();
        for (ResourceKey<Level> dimensionKey : new ArrayList<>(server.levelKeys())) {
            if (!TheRetreatDimension.isPrivateRetreatDimension(dimensionKey.location())) {
                continue;
            }
            if (PENDING_CREATIONS.containsKey(dimensionKey)) {
                PRIVATE_IDLE_SINCE_TICK.remove(dimensionKey);
                continue;
            }
            ServerLevel level = server.getLevel(dimensionKey);
            if (level == null) {
                PRIVATE_IDLE_SINCE_TICK.remove(dimensionKey);
                continue;
            }

            boolean busy = !level.players().isEmpty()
                    || AnchorCoreBauble.hasTicketInDimension(dimensionKey)
                    || RetreatManager.hasActiveWorkInDimension(dimensionKey);
            if (busy) {
                PRIVATE_IDLE_SINCE_TICK.remove(dimensionKey);
                continue;
            }

            long idleSince = PRIVATE_IDLE_SINCE_TICK.computeIfAbsent(dimensionKey, ignored -> currentTick);
            if (currentTick - idleSince >= PRIVATE_DIMENSION_IDLE_UNLOAD_TICKS) {
                PRIVATE_IDLE_SINCE_TICK.remove(dimensionKey);
                MaidSpellMod.LOGGER.info(
                        "Reclaiming idle private retreat dimension {} after {} idle ticks",
                        dimensionKey.location(), currentTick - idleSince);
                ((MinecraftServerAccessor) server).maidspell$removeWorld(dimensionKey);
            }
        }
        PRIVATE_IDLE_SINCE_TICK.keySet().removeIf(key -> server.getLevel(key) == null);
    }

    // ========== 服务器事件 ==========

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        invalidateSession("Server session was replaced before retreat dimension creation completed");
        RetreatManager.shutdown();
        activeServer = event.getServer();
        acceptingRequests = true;
    }

    /** 归隐之地读档时、恢复强加载之前，剔除旧版寻风之铃残留的强加载。 */
    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level
                && TheRetreatDimension.isRetreatDimension(level.dimension().location())) {
            RetreatManager.releaseLegacyStructureForceloads(level);
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        if (isActiveSession(server, SESSION_EPOCH.get())) {
            preloadPersistedRetreatState(server);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        MinecraftServer server = event.getServer();
        if (activeServer != server) {
            return;
        }

        invalidateSession("Server stopped before retreat dimension creation completed");
        RetreatManager.shutdown();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        if (activeServer != event.getServer()) {
            return;
        }

        invalidateSession("Server session ended before retreat dimension creation completed");
        RetreatManager.shutdown();
        activeServer = null;
    }
}
