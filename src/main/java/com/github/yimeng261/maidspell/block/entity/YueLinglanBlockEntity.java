package com.github.yimeng261.maidspell.block.entity;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.block.custom.YueLinglanBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@EventBusSubscriber(modid = MaidSpellMod.MOD_ID)
public class YueLinglanBlockEntity extends BlockEntity {
    private static final int TICK_INTERVAL = 40;
    private static final int PARTICLE_INTERVAL = 8;
    private static final int STRUCTURE_SEARCH_CACHE_REGION_CHUNKS = 16;
    private static final ResourceLocation ELVEN_REALM_ID = ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "elven_realm");
    private static final TagKey<Structure> ELVEN_REALM_TAG =
        TagKey.create(Registries.STRUCTURE, ELVEN_REALM_ID);
    private static final ResourceKey<StructureSet> ELVEN_REALM_SET =
        ResourceKey.create(Registries.STRUCTURE_SET, ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "elven_realm_set"));
    private static final int STRUCTURE_SEARCH_RADIUS_BLOCKS = 5120;
    /** 结构集读不到或不是随机分布时的回退值，与 elven_realm_set.json 的 spacing 一致。 */
    private static final int DEFAULT_PLACEMENT_SPACING_CHUNKS = 32;
    private static final double MIN_PARTICLE_DISTANCE_TO_STRUCTURE = 48.0;
    private static final double MIN_PARTICLE_DISTANCE_TO_STRUCTURE_SQR =
        MIN_PARTICLE_DISTANCE_TO_STRUCTURE * MIN_PARTICLE_DISTANCE_TO_STRUCTURE;
    private static final double BOUNDING_BOX_CHECK_RANGE_SQR = 256.0 * 256.0;
    private static final Map<StructureSearchCacheKey, StructureSearchCacheEntry> STRUCTURE_SEARCH_CACHE =
        new ConcurrentHashMap<>();
    private static volatile long lastUncachedSearchTick = Long.MIN_VALUE;

    @Nullable
    private BlockPos cachedStructurePos;
    @Nullable
    private BoundingBox cachedStructureBoundingBox;
    private boolean structureSearchComplete;
    private boolean structureTrailInitialized;
    private boolean structureTrailDisabled;

    public YueLinglanBlockEntity(BlockPos pos, BlockState state) {
        super(MaidSpellBlockEntities.YUE_LINGLAN.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, YueLinglanBlockEntity blockEntity) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }

        long gameTime = serverLevel.getGameTime();
        blockEntity.tickStructureTrail(serverLevel, pos, gameTime);

        int offset = Math.floorMod(pos.asLong(), TICK_INTERVAL);
        if ((gameTime + offset) % TICK_INTERVAL != 0) {
            return;
        }

        YueLinglanBlock.applyAura(serverLevel, pos);
    }

    private void tickStructureTrail(ServerLevel level, BlockPos pos, long gameTime) {
        if (structureTrailDisabled) {
            return;
        }

        if (!structureTrailInitialized) {
            structureTrailInitialized = true;
            if (isInsideTrackedStructure(level, pos)) {
                structureTrailDisabled = true;
                return;
            }
        }

        if (!structureSearchComplete) {
            StructureSearchCacheEntry searchResult = tryFindNearestTrackedStructure(level, pos);
            if (searchResult == null) {
                // 本 tick 已有其他未缓存结构查询占用预算，留待后续 tick 再查，避免主线程突发卡顿
                return;
            }
            structureSearchComplete = true;
            cachedStructurePos = searchResult.structurePos();
            if (cachedStructurePos != null) {
                cachedStructureBoundingBox = resolveStructureBoundingBox(level);
                if (isWithinSuppressionRange(pos)) {
                    structureTrailDisabled = true;
                    return;
                }
            }
        }

        if (cachedStructurePos == null) {
            structureTrailDisabled = true;
            return;
        }

        int particleOffset = Math.floorMod(pos.asLong(), PARTICLE_INTERVAL);
        if ((gameTime + particleOffset) % PARTICLE_INTERVAL != 0) {
            return;
        }

        double dx = cachedStructurePos.getX() + 0.5 - (pos.getX() + 0.5);
        double dz = cachedStructurePos.getZ() + 0.5 - (pos.getZ() + 0.5);
        double horizontalDistanceSqr = dx * dx + dz * dz;
        if (cachedStructureBoundingBox == null && horizontalDistanceSqr <= BOUNDING_BOX_CHECK_RANGE_SQR) {
            cachedStructureBoundingBox = resolveStructureBoundingBox(level);
        }

        if (isWithinSuppressionRange(pos)) {
            structureTrailDisabled = true;
            return;
        }

        if (horizontalDistanceSqr <= MIN_PARTICLE_DISTANCE_TO_STRUCTURE_SQR) {
            return;
        }
        double horizontalLength = Math.sqrt(horizontalDistanceSqr);
        if (horizontalLength < 1.0e-4) {
            return;
        }

        double dirX = dx / horizontalLength;
        double dirZ = dz / horizontalLength;
        double perpX = -dirZ;
        double perpZ = dirX;
        double phase = (gameTime % 40L) / 40.0 * (Math.PI * 2.0);

        for (int i = 0; i < 9; i++) {
            double progress = 0.06 + i * 0.11;
            double nextProgress = progress + 0.24;
            double curve = Math.sin(phase + progress * 2.9) * 0.18;
            double nextCurve = Math.sin(phase + nextProgress * 2.9) * 0.18;
            double fan = (level.random.nextDouble() - 0.5) * 0.05;
            double x = pos.getX() + 0.5 + dirX * progress + perpX * (curve + fan);
            double y = pos.getY() + 0.70 + i * 0.018 + Math.sin(phase + i * 0.6) * 0.03;
            double z = pos.getZ() + 0.5 + dirZ * progress + perpZ * (curve + fan);

            double nextX = pos.getX() + 0.5 + dirX * nextProgress + perpX * nextCurve;
            double nextY = pos.getY() + 0.74 + i * 0.02 + Math.sin(phase + i * 0.6 + 0.45) * 0.03;
            double nextZ = pos.getZ() + 0.5 + dirZ * nextProgress + perpZ * nextCurve;

            double vx = (nextX - x) * 0.18;
            double vy = (nextY - y) * 0.18 + 0.004;
            double vz = (nextZ - z) * 0.18;
            level.sendParticles(
                new DustParticleOptions(new Vector3f(0.92f, 1.0f, 0.97f), i > 7 ? 1.28f : 1.08f),
                x, y, z,
                0,
                vx, vy, vz,
                1.0
            );
        }

        double tipX = pos.getX() + 0.5 + dirX * 1.75 + perpX * Math.sin(phase + 1.4) * 0.08;
        double tipY = pos.getY() + 1.05 + Math.sin(phase + 0.8) * 0.04;
        double tipZ = pos.getZ() + 0.5 + dirZ * 1.75 + perpZ * Math.sin(phase + 1.4) * 0.08;
        level.sendParticles(
            new DustParticleOptions(new Vector3f(0.98f, 1.0f, 1.0f), 1.5f),
            tipX, tipY, tipZ,
            0,
            dirX * 0.04, 0.018, dirZ * 0.04,
            1.0
        );
    }

    @Nullable
    private StructureSearchCacheEntry tryFindNearestTrackedStructure(ServerLevel level, BlockPos origin) {
        StructureSearchCacheKey key = StructureSearchCacheKey.create(level, origin);
        StructureSearchCacheEntry cached = STRUCTURE_SEARCH_CACHE.get(key);
        if (cached != null) {
            return cached;
        }

        long serverTick = level.getServer().getTickCount();
        if (lastUncachedSearchTick == serverTick) {
            return null;
        }
        lastUncachedSearchTick = serverTick;

        BlockPos structurePos = level.findNearestMapStructure(ELVEN_REALM_TAG, origin, structureSearchRadius(level), false);
        StructureSearchCacheEntry entry = new StructureSearchCacheEntry(structurePos);
        STRUCTURE_SEARCH_CACHE.put(key, entry);
        return entry;
    }

    /**
     * findNearestMapStructure 的半径单位是按结构集间距划分的搜索圈数，而不是方块数。
     * 间距从结构集注册表读取，数据包改了 spacing 时搜索范围仍保持约 5120 格。
     */
    private static int structureSearchRadius(ServerLevel level) {
        int spacingChunks = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET)
            .getOptional(ELVEN_REALM_SET)
            .map(StructureSet::placement)
            .filter(RandomSpreadStructurePlacement.class::isInstance)
            .map(placement -> ((RandomSpreadStructurePlacement) placement).spacing())
            .orElse(DEFAULT_PLACEMENT_SPACING_CHUNKS);
        return Math.max(1, STRUCTURE_SEARCH_RADIUS_BLOCKS / (spacingChunks * 16));
    }

    @Nullable
    private BoundingBox resolveStructureBoundingBox(ServerLevel level) {
        if (cachedStructurePos == null) {
            return null;
        }

        // 仅读取已加载区块中的 2D StructureStart，绝不触发远程区块同步加载；
        // 同时规避 findNearestMapStructure 返回 Y=0 导致 3D getStructureAt 恒无效的问题。
        LevelChunk chunk = level.getChunkSource().getChunkNow(
                cachedStructurePos.getX() >> 4,
                cachedStructurePos.getZ() >> 4);
        if (chunk == null) {
            return null;
        }

        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOptional(ELVEN_REALM_ID);
        if (structure.isEmpty()) {
            return null;
        }

        StructureStart start = chunk.getStartForStructure(structure.get());
        return start != null && start.isValid() ? start.getBoundingBox() : null;
    }

    private boolean isInsideTrackedStructure(ServerLevel level, BlockPos pos) {
        return level.structureManager().getStructureWithPieceAt(pos, ELVEN_REALM_TAG).isValid();
    }

    private boolean isWithinSuppressionRange(BlockPos pos) {
        if (cachedStructureBoundingBox == null) {
            return false;
        }

        int padding = (int) MIN_PARTICLE_DISTANCE_TO_STRUCTURE;
        return pos.getX() >= cachedStructureBoundingBox.minX() - padding
            && pos.getX() <= cachedStructureBoundingBox.maxX() + padding
            && pos.getZ() >= cachedStructureBoundingBox.minZ() - padding
            && pos.getZ() <= cachedStructureBoundingBox.maxZ() + padding;
    }

    public static void clearStructureSearchCache(ServerLevel level) {
        STRUCTURE_SEARCH_CACHE.keySet().removeIf(key -> key.level() == level);
    }

    public static void clearAllStructureSearchCaches() {
        STRUCTURE_SEARCH_CACHE.clear();
        lastUncachedSearchTick = Long.MIN_VALUE;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            clearStructureSearchCache(level);
        }
    }

    @SuppressWarnings("unchecked")
    public static <T extends BlockEntity> BlockEntityTicker<T> createTicker(BlockEntityType<T> type) {
        return type == MaidSpellBlockEntities.YUE_LINGLAN.get()
            ? (level, pos, state, blockEntity) -> serverTick(level, pos, state, (YueLinglanBlockEntity) blockEntity)
            : null;
    }

    private record StructureSearchCacheKey(ServerLevel level, int regionX, int regionZ) {
        private static StructureSearchCacheKey create(ServerLevel level, BlockPos pos) {
            int chunkX = pos.getX() >> 4;
            int chunkZ = pos.getZ() >> 4;
            return new StructureSearchCacheKey(
                level,
                Math.floorDiv(chunkX, STRUCTURE_SEARCH_CACHE_REGION_CHUNKS),
                Math.floorDiv(chunkZ, STRUCTURE_SEARCH_CACHE_REGION_CHUNKS)
            );
        }

        @Override
        public boolean equals(Object obj) {
            return this == obj || obj instanceof StructureSearchCacheKey other
                && level == other.level
                && regionX == other.regionX
                && regionZ == other.regionZ;
        }

        @Override
        public int hashCode() {
            int result = System.identityHashCode(level);
            result = 31 * result + regionX;
            return 31 * result + regionZ;
        }
    }

    private record StructureSearchCacheEntry(@Nullable BlockPos structurePos) {
    }
}
