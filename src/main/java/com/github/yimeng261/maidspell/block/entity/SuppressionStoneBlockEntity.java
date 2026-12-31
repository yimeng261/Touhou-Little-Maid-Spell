package com.github.yimeng261.maidspell.block.entity;

import com.github.yimeng261.maidspell.MaidSpellMod;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 镇石方块实体，用于追踪各维度内的镇石位置以阻止敌对生物生成。
 * 维护按区块键索引的引用计数，实现热路径 O(1) 判定，并在维度卸载/停服时完整清理。
 */
@EventBusSubscriber(modid = MaidSpellMod.MOD_ID)
public class SuppressionStoneBlockEntity extends BlockEntity {

    /** 按维度存储已加载镇石坐标（防止重复加载/卸载时计数失衡）。 */
    private static final Map<ResourceLocation, Set<BlockPos>> ACTIVE_STONES = new ConcurrentHashMap<>();
    /** 按维度存储被镇石覆盖的区块引用计数，供刷怪热路径 O(1) 查询。 */
    private static final Map<ResourceLocation, Map<Long, Integer>> SUPPRESSED_CHUNKS = new ConcurrentHashMap<>();

    /** 检测范围：以镇石所在区块为中心，向四周各延伸 CHUNK_RANGE 个区块。 */
    private static final int CHUNK_RANGE = 3;

    public SuppressionStoneBlockEntity(BlockPos pos, BlockState state) {
        super(MaidSpellBlockEntities.SUPPRESSION_STONE.get(), pos, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide()) {
            registerStone(level.dimension().location(), worldPosition.immutable());
        }
    }

    @Override
    public void setRemoved() {
        // 必须在 super.setRemoved() 之前保存引用，super 会将 level 置为 null
        Level currentLevel = level;
        BlockPos currentPos = worldPosition;
        super.setRemoved();
        if (currentLevel != null && !currentLevel.isClientSide()) {
            unregisterStone(currentLevel.dimension().location(), currentPos);
        }
    }

    private static synchronized void registerStone(ResourceLocation dimKey, BlockPos pos) {
        Set<BlockPos> stones = ACTIVE_STONES.computeIfAbsent(dimKey, k -> ConcurrentHashMap.newKeySet());
        if (!stones.add(pos)) {
            return;
        }
        Map<Long, Integer> chunks = SUPPRESSED_CHUNKS.computeIfAbsent(dimKey, k -> new ConcurrentHashMap<>());
        int centerX = pos.getX() >> 4;
        int centerZ = pos.getZ() >> 4;
        for (int dx = -CHUNK_RANGE; dx <= CHUNK_RANGE; dx++) {
            for (int dz = -CHUNK_RANGE; dz <= CHUNK_RANGE; dz++) {
                long chunkKey = ChunkPos.asLong(centerX + dx, centerZ + dz);
                chunks.merge(chunkKey, 1, Integer::sum);
            }
        }
    }

    private static synchronized void unregisterStone(ResourceLocation dimKey, BlockPos pos) {
        Set<BlockPos> stones = ACTIVE_STONES.get(dimKey);
        if (stones == null || !stones.remove(pos)) {
            return;
        }
        if (stones.isEmpty()) {
            ACTIVE_STONES.remove(dimKey, stones);
        }
        Map<Long, Integer> chunks = SUPPRESSED_CHUNKS.get(dimKey);
        if (chunks == null) {
            return;
        }
        int centerX = pos.getX() >> 4;
        int centerZ = pos.getZ() >> 4;
        for (int dx = -CHUNK_RANGE; dx <= CHUNK_RANGE; dx++) {
            for (int dz = -CHUNK_RANGE; dz <= CHUNK_RANGE; dz++) {
                long chunkKey = ChunkPos.asLong(centerX + dx, centerZ + dz);
                chunks.computeIfPresent(chunkKey, (ignored, count) -> count <= 1 ? null : count - 1);
            }
        }
        if (chunks.isEmpty()) {
            SUPPRESSED_CHUNKS.remove(dimKey, chunks);
        }
    }

    /**
     * 检查给定位置是否在任何镇石的区块压制范围内（O(1) 哈希查询）。
     */
    public static boolean isWithinSuppressionRange(LevelAccessor levelAccessor, BlockPos pos) {
        Level level;
        if (levelAccessor instanceof Level l) {
            level = l;
        } else if (levelAccessor instanceof ServerLevelAccessor sla) {
            level = sla.getLevel();
        } else {
            return false;
        }
        Map<Long, Integer> chunks = SUPPRESSED_CHUNKS.get(level.dimension().location());
        if (chunks == null || chunks.isEmpty()) {
            return false;
        }
        long chunkKey = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
        Integer count = chunks.get(chunkKey);
        return count != null && count > 0;
    }

    /**
     * 获取当前已加载的镇石数量（调试用）
     */
    public static int getActiveStoneCount(ResourceLocation dimKey) {
        Set<BlockPos> positions = ACTIVE_STONES.get(dimKey);
        return positions == null ? 0 : positions.size();
    }

    public static synchronized void clearAll() {
        ACTIVE_STONES.clear();
        SUPPRESSED_CHUNKS.clear();
    }

    public static synchronized void clearDimension(ResourceLocation dimKey) {
        ACTIVE_STONES.remove(dimKey);
        SUPPRESSED_CHUNKS.remove(dimKey);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            clearDimension(serverLevel.dimension().location());
        }
    }

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        clearAll();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        clearAll();
    }
}
