package com.github.yimeng261.maidspell.dimension;

import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.compat.touhou_little_maid.HiddenRetreatMaidRegistry;
import com.github.yimeng261.maidspell.utils.PortableTimerMath;
import com.github.yimeng261.maidspell.worldgen.structure.HiddenRetreatStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 归隐之地统一状态管理器。
 * 管理维度缓存、结构生成标记、结构位置缓存和分帧搜索。
 */
public class RetreatManager {

    // ========== 维度注册 ==========

    /**
     * 维度 ResourceKey → ServerLevel 映射
     */
    private static final Map<ResourceKey<Level>, ServerLevel> dimensionRegistry = new ConcurrentHashMap<>();

    /**
     * 已成功生成隐世之境结构的维度集合（持久到服务器关闭）
     */
    private static final Set<ResourceKey<Level>> generatedDimensions = ConcurrentHashMap.newKeySet();

    /**
     * 正在尝试生成结构的维度集合（Mixin 预约槽位，generate() 成功后移入 generatedDimensions）。
     * 与 generatedDimensions 分离，避免 Mixin 和 generate() 使用同一标记导致双重标记冲突。
     */
    private static final Set<ResourceKey<Level>> pendingGenerations = ConcurrentHashMap.newKeySet();

    /**
     * 玩家 UUID → ServerLevel 缓存
     */
    private static final Map<UUID, ServerLevel> playerRetreats = new ConcurrentHashMap<>();

    // ========== 结构缓存 ==========

    /**
     * 服务器实例 + 维度 + 玩家 UUID → 结构位置缓存
     */
    private static final Map<StructureCacheKey, CacheEntry> structureCache = new ConcurrentHashMap<>();

    /**
     * 结构生成临时区域票据配置：非持久化且带自动过期，避免写入 chunks.dat 造成永久泄漏。
     * distance = 3 在 5x5 范围内达到 TICKING、7x7 范围内达到 FULL，足以触发结构装饰与 afterPlace。
     */
    private static final int STRUCTURE_TICKET_TIMEOUT_TICKS = 30 * 20;
    private static final int STRUCTURE_TICKET_DISTANCE = 3;
    private static final boolean STRUCTURE_TICKET_FORCE_TICKS = false;
    private static final int STRUCTURE_RELEASE_FALLBACK_RADIUS = 2;
    private static final TicketType<ChunkPos> STRUCTURE_TICKET_TYPE = TicketType.create(
            "maidspell_retreat_structure",
            Comparator.comparingLong(ChunkPos::toLong),
            STRUCTURE_TICKET_TIMEOUT_TICKS);

    /**
     * 当前活跃的结构临时加载票据：维度 ResourceKey → (票据中心区块 → 预期过期服务器 tick)
     */
    private static final Map<ResourceKey<Level>, Map<ChunkPos, Long>> activeStructureTickets = new ConcurrentHashMap<>();

    /**
     * 结构搜索信号量（计数器）。
     * SearchWorker 开始搜索时 +1，generate() 成功后 -1。
     * generate() 通过检查 counter > 0 判断当前是否有搜索在进行。
     * 使用 AtomicInteger 保证在 C2ME 等并发区块生成下的线程安全。
     */
    private static final AtomicInteger searchingCounter = new AtomicInteger(0);

    /**
     * generate() 成功后存储的结构位置（维度 → 位置）。
     * 让 SearchWorker 在下一次 doWork() 时立即得知结构已生成并短路搜索。
     */
    private static final ConcurrentHashMap<ResourceKey<Level>, BlockPos> generatedStructurePositions = new ConcurrentHashMap<>();

    /**
     * 负缓存 TTL：5 分钟
     */
    private static final long NEGATIVE_CACHE_TTL_TICKS = 5 * 60 * 20L;

    private static class CacheEntry {
        final BlockPos position; // null = 负缓存
        final long timestamp;

        CacheEntry(BlockPos position, long timestamp) {
            this.position = position;
            this.timestamp = timestamp;
        }

        boolean isExpiredNegative(long currentTime) {
            return position == null
                    && PortableTimerMath.saturatingSubtract(currentTime, timestamp) >= NEGATIVE_CACHE_TTL_TICKS;
        }
    }

    // ========== 搜索状态 ==========

    /**
     * 正在进行的搜索，防止重复搜索
     */
    private static final Map<String, StructureSearchWorker> ongoingSearches = new ConcurrentHashMap<>();
    // The existing generation permit/position mailbox is dimension-wide. Shared
    // searches must run in order so one player's result cannot be assigned to another.
    private static final SharedRetreatSearchQueue sharedSearchQueue = new SharedRetreatSearchQueue();

    /**
     * 结构 HolderSet 缓存（延迟初始化）
     */
    private static volatile HolderSet<Structure> cachedStructureSet = null;
    private static final Object STRUCTURE_SET_LOCK = new Object();

    private static final ResourceKey<Structure> HIDDEN_RETREAT_KEY =
            ResourceKey.create(Registries.STRUCTURE,
                    new ResourceLocation(MaidSpellMod.MOD_ID, "hidden_retreat"));

    private static final ResourceKey<StructureSet> HIDDEN_RETREAT_SET_KEY =
            ResourceKey.create(Registries.STRUCTURE_SET,
                    new ResourceLocation(MaidSpellMod.MOD_ID, "hidden_retreat_set"));

    // ========== 生命周期 ==========

    /**
     * 服务器启动时调用
     */
    public static void init() {
        clearAll();
        MaidSpellMod.LOGGER.info("RetreatManager initialized");
    }

    /**
     * 无可用服务器实例时的静态兜底清理。
     */
    public static void shutdown() {
        cancelRuntimeWork();
        clearAll();
        MaidSpellMod.LOGGER.info("RetreatManager static state cleared");
    }

    /**
     * 服务器关闭时调用。必须先归还本管理器创建的 vanilla 强加载，再清理静态状态。
     */
    public static void shutdown(MinecraftServer server) {
        if (server == null) {
            shutdown();
            return;
        }
        if (!server.isSameThread()) {
            server.execute(() -> shutdown(server));
            return;
        }

        cancelRuntimeWork();
        releaseAllForcedChunks(server);
        clearAll();
        MaidSpellMod.LOGGER.info("RetreatManager shutdown");
    }

    private static void cancelRuntimeWork() {
        ongoingSearches.values().forEach(StructureSearchWorker::cancel);
        HiddenRetreatStructure.cleanupProcessedStructures("");
    }

    public static void releaseAllForcedChunks(MinecraftServer server) {
        if (server == null) {
            return;
        }
        if (!server.isSameThread()) {
            server.execute(() -> releaseAllForcedChunks(server));
            return;
        }

        int released = 0;
        for (Map.Entry<ResourceKey<Level>, Map<ChunkPos, Long>> entry : activeStructureTickets.entrySet()) {
            ResourceKey<Level> dimensionKey = entry.getKey();
            try {
                ServerLevel level = resolveLevel(server, dimensionKey);
                if (level == null) {
                    MaidSpellMod.LOGGER.warn("无法在停服时释放归隐之地结构临时票据，维度不存在: {}",
                            dimensionKey.location());
                    continue;
                }

                for (ChunkPos ticketCenter : entry.getValue().keySet()) {
                    try {
                        removeStructureTicket(level, ticketCenter);
                        released++;
                    } catch (Exception e) {
                        MaidSpellMod.LOGGER.error("释放归隐之地结构临时票据失败: dimension={}, chunk={}",
                                dimensionKey.location(), ticketCenter, e);
                    }
                }
            } catch (Exception e) {
                MaidSpellMod.LOGGER.error("释放归隐之地维度临时票据状态失败: {}", dimensionKey.location(), e);
            }
        }
        activeStructureTickets.clear();
        MaidSpellMod.LOGGER.info("停服时释放了 {} 个归隐之地结构临时票据", released);
    }

    private static void clearAll() {
        dimensionRegistry.clear();
        generatedDimensions.clear();
        pendingGenerations.clear();
        playerRetreats.clear();
        structureCache.clear();
        ongoingSearches.clear();
        sharedSearchQueue.clear();
        activeStructureTickets.clear();
        cachedStructureSet = null;
        searchingCounter.set(0);
        generatedStructurePositions.clear();
    }

    // ========== 维度注册 API ==========

    public static void registerDimension(ResourceKey<Level> key, ServerLevel level) {
        dimensionRegistry.put(key, level);
        MaidSpellMod.LOGGER.debug("Registered dimension: {}", key.location());
    }

    public static void unregisterDimension(ResourceKey<Level> key) {
        ServerLevel removedLevel = dimensionRegistry.remove(key);
        generatedDimensions.remove(key);
        pendingGenerations.remove(key);

        String dimId = key.location().toString();
        String dimSearchPrefix = dimId + ":";
        for (Map.Entry<String, StructureSearchWorker> entry : ongoingSearches.entrySet()) {
            String searchKey = entry.getKey();
            if (searchKey.equals(dimId) || searchKey.startsWith(dimSearchPrefix)) {
                StructureSearchWorker worker = entry.getValue();
                if (ongoingSearches.remove(searchKey, worker) && worker != null) {
                    worker.cancel();
                }
            }
        }

        structureCache.keySet().removeIf(cacheKey -> cacheKey.dimension().equals(key));
        playerRetreats.entrySet().removeIf(entry -> entry.getValue().dimension().equals(key));

        // 清理该维度的结构临时加载票据
        Map<ChunkPos, Long> tickets = activeStructureTickets.remove(key);
        if (tickets != null && !tickets.isEmpty()) {
            ServerLevel level = removedLevel != null ? removedLevel : resolveLevel(ServerLifecycleHooks.getCurrentServer(), key);
            if (level != null) {
                Runnable releaseTask = () -> {
                    for (ChunkPos ticketCenter : tickets.keySet()) {
                        removeStructureTicket(level, ticketCenter);
                    }
                    MaidSpellMod.LOGGER.info("清理维度结构临时票据 - 维度: {}, 数量: {}", key.location(), tickets.size());
                };
                MinecraftServer server = level.getServer();
                if (server.isSameThread()) {
                    releaseTask.run();
                } else {
                    server.execute(releaseTask);
                }
            }
        }

        // 清理已生成结构位置缓存
        generatedStructurePositions.remove(key);

        // 清理结构去重记录（使用前缀匹配）
        String dimPrefix = key.location() + "@";
        HiddenRetreatStructure.cleanupProcessedStructures(dimPrefix);
        MaidSpellMod.LOGGER.debug("Unregistered dimension: {}", key.location());
    }

    /**
     * 判断指定归隐维度当前是否仍有正在进行的结构搜索、待完成生成或活跃临时票据。
     */
    public static boolean hasActiveWorkInDimension(ResourceKey<Level> key, long currentServerTick) {
        if (key == null) {
            return false;
        }
        if (pendingGenerations.contains(key)) {
            return true;
        }
        String dimId = key.location().toString();
        String dimSearchPrefix = dimId + ":";
        for (String searchKey : ongoingSearches.keySet()) {
            if (searchKey.equals(dimId) || searchKey.startsWith(dimSearchPrefix)) {
                return true;
            }
        }
        Map<ChunkPos, Long> tickets = activeStructureTickets.get(key);
        if (tickets != null && !tickets.isEmpty()) {
            pruneExpiredTicketEntries(tickets, currentServerTick);
            if (!tickets.isEmpty()) {
                return true;
            }
            activeStructureTickets.remove(key, tickets);
        }
        return false;
    }

    // ========== 搜索信号量 ==========

    /**
     * 搜索开始，信号量 +1。
     * 由 SearchWorker.start() 调用。
     */
    public static void incrementSearching() {
        searchingCounter.incrementAndGet();
    }

    /**
     * 检查当前是否有搜索正在进行（信号量 > 0）。
     * 用于 canCreateStructure 路径判断是否应该缓存结果。
     */
    public static boolean isSearchActive() {
        return searchingCounter.get() > 0;
    }

    /**
     * CAS 获取一个搜索许可（信号量 -1）。
     * <p>
     * 由 generate() 在执行前调用：只有成功获取许可的 generate() 才允许执行，
     * 保证并发 generate() 不会同时通过。
     *
     * @return true 获取成功（counter 从 N>0 减到 N-1），false 没有可用许可
     */
    public static boolean tryAcquireSearchPermit() {
        int prev;
        do {
            prev = searchingCounter.get();
            if (prev <= 0) {
                return false;
            }
        } while (!searchingCounter.compareAndSet(prev, prev - 1));
        return true;
    }

    /**
     * 归还一个搜索许可（信号量 +1）。
     * <p>
     * generate() 获取许可后但生成失败（findGenerationPoint 返回空）时调用，
     * 归还许可以允许后续候选区块重试。
     */
    public static void releaseSearchPermit() {
        searchingCounter.incrementAndGet();
    }

    // ========== generate() 成功回调 ==========

    /**
     * generate() 成功生成结构后调用。
     * 存储结构位置，让 SearchWorker 在下一次 doWork() 时立即感知。
     * <p>
     * 注意：此方法不操作信号量——许可已在 {@link #tryAcquireSearchPermit()} 中扣减。
     */
    public static void setGeneratedStructurePos(ResourceKey<Level> dimKey, BlockPos pos) {
        generatedStructurePositions.put(dimKey, pos);
    }

    /**
     * SearchWorker 轮询：获取并移除 generate() 存储的结构位置。
     *
     * @return 结构位置，如果没有则返回 null
     */
    @Nullable
    public static BlockPos pollGeneratedStructurePos(ResourceKey<Level> dimKey) {
        return generatedStructurePositions.remove(dimKey);
    }

    /**
     * 非破坏性查看：检查是否有 generate() 存储的结构位置，但不移除。
     * 用于在 checkCandidate 中判断信号量状态，而不消费位置。
     *
     * @return 结构位置，如果没有则返回 null
     */
    @Nullable
    public static BlockPos peekGeneratedStructurePos(ResourceKey<Level> dimKey) {
        return generatedStructurePositions.get(dimKey);
    }

    // 结构生成先占 pending 名额；成功后标记完成，失败则释放名额供下个候选重试。

    /**
     * [Mixin 调用] 原子性预约生成槽位。
     * 只有当维度既不在 pending 也不在 generated 时才成功（CAS 语义）。
     *
     * @return true = 成功预约，本次 tryGenerateStructure 可继续；false = 已预约或已生成，应拦截
     */
    public static boolean tryBeginGeneration(ResourceKey<Level> key) {
        if (generatedDimensions.contains(key)) return false;
        return pendingGenerations.add(key);
    }

    /**
     * [generate() 调用] 生成成功，将维度从 pending 迁移到 generated。
     */
    public static void completeGeneration(ResourceKey<Level> key) {
        generatedDimensions.add(key);
        pendingGenerations.remove(key);
    }

    /**
     * [generate() 调用] 生成失败，释放 pending 槽位，允许下一个候选区块重试。
     */
    public static void cancelGeneration(ResourceKey<Level> key) {
        pendingGenerations.remove(key);
    }

    /**
     * 检查维度结构是否已成功生成。
     */
    public static boolean isStructureGenerated(ResourceKey<Level> key) {
        return generatedDimensions.contains(key);
    }

    /**
     * [服务器重启恢复] 直接将维度标记为已生成（跳过 pending 阶段）。
     * 仅供 PlayerRetreatManager.onServerStarted() 在恢复持久化数据时使用。
     */
    public static void restoreStructureGenerated(ResourceKey<Level> key) {
        generatedDimensions.add(key);
    }

    /**
     * @deprecated 使用 {@link #cancelGeneration(ResourceKey)} 替代。
     * 保留仅为兼容现有调用点，将在后续版本移除。
     */
    @Deprecated
    public static void unmarkStructureGenerated(ResourceKey<Level> key) {
        cancelGeneration(key);
    }

    /**
     * @deprecated 使用 {@link #tryBeginGeneration(ResourceKey)} + {@link #completeGeneration(ResourceKey)} 替代。
     * 保留仅供 PlayerRetreatManager 的重启恢复代码使用。
     */
    @Deprecated
    public static boolean tryMarkStructureGenerated(ResourceKey<Level> key) {
        return generatedDimensions.add(key);
    }

    // ========== 玩家维度缓存 ==========

    public static void cachePlayerRetreat(UUID playerUUID, ServerLevel level) {
        playerRetreats.put(playerUUID, level);
    }

    @Nullable
    public static ServerLevel getCachedPlayerRetreat(UUID playerUUID) {
        return playerRetreats.get(playerUUID);
    }

    public static void removeCachedPlayerRetreat(UUID playerUUID) {
        playerRetreats.remove(playerUUID);
    }

    public static int getCachedPlayerRetreatCount() {
        return playerRetreats.size();
    }

    // ========== 结构缓存 API ==========

    public static CacheResult checkCache(ServerLevel level, UUID playerUUID) {
        StructureCacheKey cacheKey = new StructureCacheKey(level.getServer(), level.dimension(), playerUUID);
        CacheEntry entry = structureCache.get(cacheKey);
        if (entry == null) {
            return CacheResult.NO_CACHE;
        }
        if (entry.isExpiredNegative(level.getServer().overworld().getGameTime())) {
            structureCache.remove(cacheKey, entry);
            return CacheResult.NO_CACHE;
        }
        if (entry.position != null) {
            return CacheResult.found(entry.position);
        }
        return CacheResult.NEGATIVE;
    }

    public static void updateCache(ServerLevel level, UUID playerUUID, @Nullable BlockPos pos) {
        StructureCacheKey cacheKey = new StructureCacheKey(level.getServer(), level.dimension(), playerUUID);
        structureCache.put(cacheKey, new CacheEntry(pos, level.getServer().overworld().getGameTime()));
    }

    private record StructureCacheKey(MinecraftServer server, ResourceKey<Level> dimension, UUID playerUUID) {
    }

    /**
     * 缓存查询结果
     */
    public static class CacheResult {
        public static final CacheResult NO_CACHE = new CacheResult(false, false, null);
        public static final CacheResult NEGATIVE = new CacheResult(true, true, null);

        public final boolean hasCache;
        public final boolean isNegative;
        @Nullable
        public final BlockPos position;

        private CacheResult(boolean hasCache, boolean isNegative, @Nullable BlockPos position) {
            this.hasCache = hasCache;
            this.isNegative = isNegative;
            this.position = position;
        }

        public static CacheResult found(BlockPos pos) {
            return new CacheResult(true, false, pos);
        }
    }

    // ========== 搜索 API ==========

    /**
     * 搜索隐世之境结构，返回结果 Future。
     * 使用 StructureSearchWorker 在主线程分帧执行，不阻塞也无线程安全问题。
     */
    public static CompletableFuture<BlockPos> searchStructure(ServerLevel level, UUID playerUUID, BlockPos playerPos) {
        HiddenRetreatMaidRegistry.get(level.getServer());
        String searchKey = makeSearchKey(level, playerUUID);

        // 已有搜索在进行，返回已有 Future
        StructureSearchWorker existingSearch = ongoingSearches.get(searchKey);
        if (existingSearch != null) {
            return existingSearch.getResultFuture();
        }

        // 获取结构 Holder 和 StructurePlacement
        HolderSet<Structure> structureSet = getOrInitStructureSet(level);
        if (structureSet == null) {
            MaidSpellMod.LOGGER.error("Failed to init structure set for search");
            return CompletableFuture.completedFuture(null);
        }

        RandomSpreadStructurePlacement placement = getStructurePlacement(level);
        if (placement == null) {
            MaidSpellMod.LOGGER.error("Failed to get RandomSpreadStructurePlacement for hidden_retreat_set");
            return CompletableFuture.completedFuture(null);
        }

        // 确定搜索中心
        BlockPos searchCenter;
        if (Config.enablePrivateDimensions) {
            ResourceKey<Level> dimResourceKey = level.dimension();
            if (generatedDimensions.contains(dimResourceKey)) {
                searchCenter = level.getSharedSpawnPos();
            } else {
                searchCenter = playerPos;
            }
        } else {
            searchCenter = playerPos;
        }

        // 共享模式跳过已知结构
        boolean skipKnown = !Config.enablePrivateDimensions;

        // 创建分帧搜索器
        Set<Holder<Structure>> holderSet = new HashSet<>();
        for (Holder<Structure> h : structureSet) {
            holderSet.add(h);
        }

        StructureSearchWorker search = new StructureSearchWorker(
                level, holderSet, placement, searchCenter, 100, skipKnown, playerUUID
        );
        ongoingSearches.put(searchKey, search);

        // 搜索完成后清理
        search.getResultFuture().whenComplete((result, throwable) -> {
            ongoingSearches.remove(searchKey);
            if (throwable != null && !(throwable instanceof CancellationException)) {
                MaidSpellMod.LOGGER.error("结构搜索异常 - key: {}", searchKey, throwable);
            }
        });

        // 启动搜索（注册到 WorldWorkerManager）
        if (Config.enablePrivateDimensions) {
            search.start();
        } else {
            sharedSearchQueue.enqueue(level.dimension(), level.getServer(), search.getResultFuture(), () -> {
                if (level.getServer().getLevel(level.dimension()) == level) {
                    search.start();
                } else {
                    search.cancel();
                }
            });
        }

        return search.getResultFuture();
    }

    /**
     * 取消并移除指定玩家发起的全部进行中结构搜索（例如玩家断线时调用，防止幽灵任务阻塞共享搜索队列）。
     */
    public static void cancelPlayerSearches(UUID playerUUID) {
        if (playerUUID == null || ongoingSearches.isEmpty()) {
            return;
        }
        int cancelled = 0;
        for (Map.Entry<String, StructureSearchWorker> entry : ongoingSearches.entrySet()) {
            StructureSearchWorker worker = entry.getValue();
            if (worker != null && playerUUID.equals(worker.getPlayerUUID())) {
                if (ongoingSearches.remove(entry.getKey(), worker)) {
                    worker.cancel();
                    cancelled++;
                }
            }
        }
        if (cancelled > 0) {
            MaidSpellMod.LOGGER.info("已取消断线玩家 {} 的 {} 个隐世之境结构搜索任务", playerUUID, cancelled);
        }
    }

    /**
     * 构造搜索 key（私人模式用维度 key，共享模式用 "dimKey:playerUUID"）
     */
    private static String makeSearchKey(ServerLevel level, UUID playerUUID) {
        String dimKey = level.dimension().location().toString();
        if (Config.enablePrivateDimensions) {
            return dimKey;
        } else {
            return dimKey + ":" + playerUUID;
        }
    }

    /**
     * 获取隐世之境结构的 RandomSpreadStructurePlacement
     */
    @Nullable
    private static RandomSpreadStructurePlacement getStructurePlacement(ServerLevel level) {
        try {
            var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
            Holder<StructureSet> setHolder = registry.getHolderOrThrow(HIDDEN_RETREAT_SET_KEY);
            StructurePlacement placement = setHolder.value().placement();
            if (placement instanceof RandomSpreadStructurePlacement rsp) {
                return rsp;
            }
            MaidSpellMod.LOGGER.error("hidden_retreat_set placement is not RandomSpreadStructurePlacement: {}",
                    placement.getClass().getSimpleName());
            return null;
        } catch (Exception e) {
            MaidSpellMod.LOGGER.error("Failed to get structure placement for hidden_retreat_set", e);
            return null;
        }
    }

    /**
     * 为结构所在区块添加带 TTL 的非持久化临时区域票据，触发结构完整生成。
     * 不再写入 vanilla ForcedChunksSavedData，即使 afterPlace 未再触发或服务器异常退出也会自动释放。
     */
    public static void forceLoadStructureChunks(ServerLevel level, BlockPos structureOrigin) {
        if (level == null || structureOrigin == null) {
            return;
        }
        MinecraftServer server = level.getServer();
        if (!server.isSameThread()) {
            server.execute(() -> forceLoadStructureChunks(level, structureOrigin));
            return;
        }

        ResourceKey<Level> dimKey = level.dimension();
        if (server.getLevel(dimKey) != level) {
            return;
        }

        ChunkPos centerChunk = new ChunkPos(structureOrigin);
        long nowTick = server.getTickCount();
        Map<ChunkPos, Long> tickets = activeStructureTickets.computeIfAbsent(dimKey, k -> new ConcurrentHashMap<>());
        pruneExpiredTicketEntries(tickets, nowTick);

        level.getChunkSource().addRegionTicket(
                STRUCTURE_TICKET_TYPE,
                centerChunk,
                STRUCTURE_TICKET_DISTANCE,
                centerChunk,
                STRUCTURE_TICKET_FORCE_TICKS);
        tickets.put(centerChunk, nowTick + STRUCTURE_TICKET_TIMEOUT_TICKS);

        MaidSpellMod.LOGGER.info("添加结构临时加载票据 - 维度: {}, 中心: {}, 半径: {}, TTL: {}t",
                dimKey.location(), centerChunk, STRUCTURE_TICKET_DISTANCE, STRUCTURE_TICKET_TIMEOUT_TICKS);
    }

    /**
     * 取消结构区块的临时加载票据（兼容旧签名，从当前服务器和维度注册表共同解析目标维度）。
     */
    public static void unforceLoadStructureChunks(ResourceKey<Level> dimKey, BlockPos structureCenter) {
        if (dimKey == null || structureCenter == null) {
            return;
        }
        ServerLevel level = resolveLevel(ServerLifecycleHooks.getCurrentServer(), dimKey);
        if (level == null) {
            MaidSpellMod.LOGGER.warn("取消结构临时加载失败：维度未加载 - {}", dimKey.location());
            return;
        }
        ChunkPos centerChunk = new ChunkPos(structureCenter);
        unforceLoadStructureChunks(level, centerChunk, null);
    }

    /**
     * 取消指定结构对应的临时加载票据。
     * 同时匹配 StructureStart 起点区块与结构外接包围盒（向外扩展 1 区块），避免拼图重心与起点偏移导致的泄漏，
     * 同时不误伤共享维度中邻近的其他结构票据。
     */
    public static void unforceLoadStructureChunks(ServerLevel level,
                                                  @Nullable ChunkPos structureStartChunk,
                                                  @Nullable BoundingBox structureBounds) {
        if (level == null) {
            return;
        }
        MinecraftServer server = level.getServer();
        if (!server.isSameThread()) {
            server.execute(() -> unforceLoadStructureChunks(level, structureStartChunk, structureBounds));
            return;
        }

        ResourceKey<Level> dimKey = level.dimension();
        if (server.getLevel(dimKey) != level) {
            return;
        }

        Map<ChunkPos, Long> tickets = activeStructureTickets.get(dimKey);
        if (tickets == null || tickets.isEmpty()) {
            return;
        }

        long nowTick = server.getTickCount();
        int released = 0;
        Iterator<Map.Entry<ChunkPos, Long>> iterator = tickets.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<ChunkPos, Long> entry = iterator.next();
            ChunkPos trackedCenter = entry.getKey();
            long expiresAtTick = entry.getValue();
            if (nowTick >= expiresAtTick) {
                iterator.remove();
                continue;
            }
            if (matchesStructureTicket(trackedCenter, structureStartChunk, structureBounds)) {
                removeStructureTicket(level, trackedCenter);
                iterator.remove();
                released++;
            }
        }

        if (tickets.isEmpty()) {
            activeStructureTickets.remove(dimKey, tickets);
        }

        if (released > 0) {
            MaidSpellMod.LOGGER.info("取消结构临时加载票据 - 维度: {}, 起点: {}, 释放: {} 个",
                    dimKey.location(), structureStartChunk, released);
        }
    }

    private static boolean matchesStructureTicket(ChunkPos trackedCenter,
                                                  @Nullable ChunkPos structureStartChunk,
                                                  @Nullable BoundingBox structureBounds) {
        if (structureStartChunk != null) {
            if (trackedCenter.equals(structureStartChunk)) {
                return true;
            }
            if (structureBounds == null
                    && Math.abs(trackedCenter.x - structureStartChunk.x) <= STRUCTURE_RELEASE_FALLBACK_RADIUS
                    && Math.abs(trackedCenter.z - structureStartChunk.z) <= STRUCTURE_RELEASE_FALLBACK_RADIUS) {
                return true;
            }
        }
        if (structureBounds != null) {
            int minChunkX = (structureBounds.minX() >> 4) - 1;
            int maxChunkX = (structureBounds.maxX() >> 4) + 1;
            int minChunkZ = (structureBounds.minZ() >> 4) - 1;
            int maxChunkZ = (structureBounds.maxZ() >> 4) + 1;
            return trackedCenter.x >= minChunkX && trackedCenter.x <= maxChunkX
                    && trackedCenter.z >= minChunkZ && trackedCenter.z <= maxChunkZ;
        }
        return false;
    }

    private static void removeStructureTicket(ServerLevel level, ChunkPos centerChunk) {
        level.getChunkSource().removeRegionTicket(
                STRUCTURE_TICKET_TYPE,
                centerChunk,
                STRUCTURE_TICKET_DISTANCE,
                centerChunk,
                STRUCTURE_TICKET_FORCE_TICKS);
    }

    private static void pruneExpiredTicketEntries(Map<ChunkPos, Long> tickets, long nowTick) {
        tickets.entrySet().removeIf(entry -> nowTick >= entry.getValue());
    }

    @Nullable
    private static ServerLevel resolveLevel(@Nullable MinecraftServer server, ResourceKey<Level> dimensionKey) {
        if (server != null) {
            ServerLevel level = server.getLevel(dimensionKey);
            if (level != null) {
                return level;
            }
            ServerLevel registered = dimensionRegistry.get(dimensionKey);
            if (registered != null && registered.getServer() == server) {
                return registered;
            }
            return null;
        }
        return dimensionRegistry.get(dimensionKey);
    }

    @Nullable
    private static HolderSet<Structure> getOrInitStructureSet(ServerLevel level) {
        HolderSet<Structure> localRef = cachedStructureSet;
        if (localRef == null) {
            synchronized (STRUCTURE_SET_LOCK) {
                localRef = cachedStructureSet;
                if (localRef == null) {
                    try {
                        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
                        Holder<Structure> holder = registry.getHolderOrThrow(HIDDEN_RETREAT_KEY);
                        localRef = HolderSet.direct(holder);
                        cachedStructureSet = localRef;
                    } catch (Exception e) {
                        MaidSpellMod.LOGGER.error("Failed to init structure set", e);
                        return null;
                    }
                }
            }
        }
        return localRef;
    }
}
