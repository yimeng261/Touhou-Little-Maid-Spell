package com.github.yimeng261.maidspell.dimension;

import com.github.yimeng261.maidspell.Global;
import com.github.yimeng261.maidspell.MaidSpellMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;
import java.util.function.Function;

/**
 * 归隐之地维度工具类。
 * 职责：提供维度 {@code ResourceKey} 生成、玩家传送（进出归隐之地）、维度状态检查、安全传送位置查找。
 * 维度特性：坐标与主世界完全相同；单一樱花林群系；每个玩家一个独立维度；只生成一个隐世之境结构。
 */
@Mod.EventBusSubscriber(modid = MaidSpellMod.MOD_ID)
public class TheRetreatDimension {
    private static final String PRIVATE_RETREAT_PREFIX = "the_retreat_";
    private static final ResourceLocation SHARED_RETREAT_LOCATION =
        new ResourceLocation(MaidSpellMod.MOD_ID, "the_retreat");

    /**
     * 获取玩家专属的归隐之地维度ResourceKey
     * 格式：touhou_little_maid_spell:the_retreat_<player_uuid>
     */
    @SuppressWarnings("removal")
    public static ResourceKey<Level> getPlayerRetreatDimension(UUID playerUUID) {
        return ResourceKey.create(
            Registries.DIMENSION,
            new ResourceLocation(MaidSpellMod.MOD_ID, "the_retreat_" + playerUUID.toString().replace("-", "_"))
        );
    }

    @SuppressWarnings("removal")
    public static ResourceKey<Level> getSharedRetreatDimension() {
        return ResourceKey.create(Registries.DIMENSION, SHARED_RETREAT_LOCATION);
    }

    public static boolean isRetreatDimension(ResourceLocation dimensionLocation) {
        return isSharedRetreatDimension(dimensionLocation)
            || isPrivateRetreatDimension(dimensionLocation);
    }

    /**
     * Returns whether the location is the shared retreat dimension. This is
     * also the sentinel dimension used by FTB Quests for an "any retreat"
     * task condition.
     */
    public static boolean isSharedRetreatDimension(ResourceLocation dimensionLocation) {
        return SHARED_RETREAT_LOCATION.equals(dimensionLocation);
    }

    /**
     * Returns whether the location is one of the UUID-backed player retreat
     * dimensions. Their path is {@code the_retreat_<uuid with underscores>}.
     */
    public static boolean isPrivateRetreatDimension(ResourceLocation dimensionLocation) {
        if (!MaidSpellMod.MOD_ID.equals(dimensionLocation.getNamespace())
                || !dimensionLocation.getPath().startsWith(PRIVATE_RETREAT_PREFIX)) {
            return false;
        }

        String encodedUuid = dimensionLocation.getPath().substring(PRIVATE_RETREAT_PREFIX.length());
        if (encodedUuid.isEmpty()) {
            return false;
        }

        try {
            UUID uuid = UUID.fromString(encodedUuid.replace('_', '-'));
            return uuid.toString().replace('-', '_').equals(encodedUuid);
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    /** A fixed retreat task ID matches the family; all other task IDs stay exact. */
    public static boolean matchesTaskDimension(ResourceLocation required, ResourceLocation actual) {
        return required.equals(actual)
            || isSharedRetreatDimension(required) && isPrivateRetreatDimension(actual);
    }


    public static void teleportToRetreat(ServerPlayer player, ServerLevel retreatLevel) {
        teleportToRetreat(player, retreatLevel, player.blockPosition());
    }

    public static void teleportToRetreat(ServerPlayer player, ServerLevel retreatLevel, BlockPos targetPos) {
        try {
            // 查找安全位置（changeDimension会自动加载区块）
            BlockPos safePos = findSafePosition(retreatLevel, targetPos);

            // 使用自定义传送器传送玩家
            player.changeDimension(retreatLevel, new RetreatTeleporter(safePos));

            MaidSpellMod.LOGGER.info("Teleported player {} to retreat dimension at {}",
                player.getName().getString(), safePos);
        } catch (Exception e) {
            MaidSpellMod.LOGGER.error("Error during teleportation for player {}: {}",
                player.getName().getString(), e.getMessage(), e);
        }
    }
    
    /**
     * 将玩家从归隐之地传送回主世界（同步版本，修复死锁问题）
     * changeDimension 方法会自动处理区块加载，无需手动异步加载
     * @param player 要传送的玩家
     */
    public static void teleportFromRetreat(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) return;

        ServerLevel overworld = server.getLevel(Level.OVERWORLD);
        if (overworld == null) return;

        try {
            BlockPos targetPos = player.blockPosition();

            // 查找安全位置（changeDimension会自动加载区块）
            BlockPos safePos = findSafePosition(overworld, targetPos);

            // 使用自定义传送器传送玩家
            player.changeDimension(overworld, new RetreatTeleporter(safePos));

            MaidSpellMod.LOGGER.info("Teleported player {} from retreat dimension to overworld at {}",
                player.getName().getString(), safePos);
        } catch (Exception e) {
            MaidSpellMod.LOGGER.error("Error during teleportation from retreat for player {}: {}",
                player.getName().getString(), e.getMessage(), e);
        }
    }
    
    /**
     * 检查玩家是否在归隐之地维度
     */
    public static boolean isInRetreat(Entity entity) {
        ResourceLocation dimensionLocation = entity.level().dimension().location();
        return isRetreatDimension(dimensionLocation);
    }
    
    /**
     * 检查玩家是否在自己的归隐之地
     */
    public static boolean isInOwnRetreat(ServerPlayer player) {
        ResourceKey<Level> playerRetreat = getPlayerRetreatDimension(player.getUUID());
        return player.level().dimension().equals(playerRetreat);
    }
    /**
     * 查找安全的传送位置。优先复用目标坐标或密度估算的落点，估算位置被占用时使用落点区块的高度图。
     */
    private static BlockPos findSafePosition(ServerLevel level, BlockPos targetPos) {
        int fallbackY = Math.max(level.getSeaLevel() + 5, 100);
        try {
            ensureChunkLoaded(level, targetPos.getX(), targetPos.getZ());

            if (isSafeStandingPosition(level, targetPos)) {
                MaidSpellMod.LOGGER.debug("Found direct safe position at {}", targetPos);
                return targetPos.immutable();
            }

            DensityFunction depthFn = level.getChunkSource().randomState().router().depth();
            int estimatedY = estimateSurfaceHeight(depthFn, targetPos.getX(), targetPos.getZ(), level);
            BlockPos estimatedPos = new BlockPos(targetPos.getX(), estimatedY, targetPos.getZ());
            if (isSafeStandingPosition(level, estimatedPos)) {
                return estimatedPos;
            }

            // Density does not account for every placed block, cave or overhang.
            int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, targetPos.getX(), targetPos.getZ());
            BlockPos surfacePos = new BlockPos(targetPos.getX(), surfaceY, targetPos.getZ());
            if (isSafeStandingPosition(level, surfacePos)) {
                return surfacePos;
            }
            if (!level.isOutsideBuildHeight(surfaceY + 1) && surfaceY >= level.getMinBuildHeight() + 1) {
                fallbackY = Math.max(fallbackY, surfaceY);
            }
        } catch (Exception e) {
            MaidSpellMod.LOGGER.error("Error while finding safe position at {}: {}", targetPos, e.getMessage(), e);
        }
        
        BlockPos platformPos = new BlockPos(targetPos.getX(), fallbackY, targetPos.getZ());
        MaidSpellMod.LOGGER.info("No safe ground found, creating platform at {}", platformPos);
        return createSafePlatform(level, platformPos);
    }

    private static int estimateSurfaceHeight(DensityFunction depthFn, int x, int z, ServerLevel level) {
        int lo = level.getMinBuildHeight();
        int hi = level.getMaxBuildHeight();

        while (hi - lo > 2) {
            int mid = lo + ((hi - lo) >> 1);
            double depthAtMid = depthFn.compute(new DensityFunction.SinglePointContext(x, mid, z));
            if (depthAtMid > 0) {
                lo = mid;
            } else {
                hi = mid;
            }
        }

        return hi + 5;
    }

    private static boolean isSafeStandingPosition(ServerLevel level, BlockPos pos) {
        if (pos.getY() <= level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight() - 1) {
            return false;
        }

        BlockPos floorPos = pos.below();
        BlockState floorState = level.getBlockState(floorPos);
        if (!floorState.isFaceSturdy(level, floorPos, Direction.UP) || isHazardousFloor(floorState)) {
            return false;
        }

        return isOpenForPlayer(level, pos) && isOpenForPlayer(level, pos.above());
    }

    private static boolean isOpenForPlayer(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        FluidState fluidState = level.getFluidState(pos);
        return fluidState.isEmpty() && state.getCollisionShape(level, pos).isEmpty();
    }

    private static boolean isHazardousFloor(BlockState state) {
        Block block = state.getBlock();
        return block == Blocks.MAGMA_BLOCK
            || block == Blocks.CAMPFIRE
            || block == Blocks.SOUL_CAMPFIRE
            || block == Blocks.CACTUS;
    }

    private static void ensureChunkLoaded(ServerLevel level, int x, int z) {
        level.getChunk(x >> 4, z >> 4);
    }

    
    /**
     * 创建安全平台：只填补缺失/纯流体/危险的落脚点，并优先向上寻找连续两格开放或可替换空间，
     * 避免破坏玩家建筑、含水建筑方块或方块实体。
     */
    private static BlockPos createSafePlatform(ServerLevel level, BlockPos pos) {
        BlockPos safePos = pos;
        int maxY = level.getMaxBuildHeight();
        while (safePos.getY() < maxY
                && (!canSafelyClearHeadroom(level, safePos) || !canSafelyClearHeadroom(level, safePos.above()))) {
            safePos = safePos.above();
        }

        // 仅为缺少稳固支撑（或为危险方块）的落脚格补齐地面，不破坏已有玩家建筑与含水方块
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                BlockPos platformPos = safePos.offset(x, -1, z);
                BlockState existing = level.getBlockState(platformPos);
                boolean needsSupport = isHazardousFloor(existing)
                        || (!existing.isFaceSturdy(level, platformPos, Direction.UP)
                                && isReplaceableOrLiquid(existing));
                if (needsSupport && level.getBlockEntity(platformPos) == null) {
                    level.setBlock(platformPos, Blocks.STONE.defaultBlockState(), 3);
                }
            }
        }

        // 仅清理非方块实体且可替换/纯流体类的头顶障碍，不破坏实心建筑方块
        if (canSafelyClearHeadroom(level, safePos) && !isOpenForPlayer(level, safePos)) {
            level.setBlock(safePos, Blocks.AIR.defaultBlockState(), 3);
        }
        if (canSafelyClearHeadroom(level, safePos.above()) && !isOpenForPlayer(level, safePos.above())) {
            level.setBlock(safePos.above(), Blocks.AIR.defaultBlockState(), 3);
        }

        return safePos;
    }

    private static boolean canSafelyClearHeadroom(ServerLevel level, BlockPos pos) {
        if (isOpenForPlayer(level, pos)) {
            return true;
        }
        if (level.getBlockEntity(pos) != null) {
            return false;
        }
        return isReplaceableOrLiquid(level.getBlockState(pos));
    }

    private static boolean isReplaceableOrLiquid(BlockState state) {
        return state.canBeReplaced() || state.getBlock() instanceof LiquidBlock;
    }

    /**
     * 自定义传送器，用于精确控制传送位置
     */
    public record RetreatTeleporter(BlockPos targetPos) implements ITeleporter {

    @Override
        public Entity placeEntity(Entity entity, ServerLevel currentWorld, ServerLevel destWorld,
                                  float yaw, Function<Boolean, Entity> repositionEntity) {
            // 重新定位实体到目标位置
            Entity repositioned = repositionEntity.apply(false);
            if (repositioned != null) {
                repositioned.setDeltaMovement(Vec3.ZERO);
                repositioned.resetFallDistance();
                repositioned.moveTo(
                        targetPos.getX() + 0.5,
                        targetPos.getY(),
                        targetPos.getZ() + 0.5,
                        yaw,
                        entity.getXRot()
                );
            }
            return repositioned;
        }

    @Override
        public PortalInfo getPortalInfo(Entity entity, ServerLevel destWorld,
                                        Function<ServerLevel, PortalInfo> defaultPortalInfo) {
            return new PortalInfo(
                    new Vec3(targetPos.getX() + 0.5, targetPos.getY(), targetPos.getZ() + 0.5),
                    Vec3.ZERO,
                    entity.getYRot(),
                    entity.getXRot()
            );
        }
    }
    
    /**
     * 监听维度卸载事件，清理资源
     */
    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            ResourceLocation dimensionLocation = serverLevel.dimension().location();
            if (isRetreatDimension(dimensionLocation) && !dimensionLocation.equals(SHARED_RETREAT_LOCATION)) {
                MaidSpellMod.LOGGER.info("Unloading retreat dimension: " + dimensionLocation);
            }
        }
    }
}
