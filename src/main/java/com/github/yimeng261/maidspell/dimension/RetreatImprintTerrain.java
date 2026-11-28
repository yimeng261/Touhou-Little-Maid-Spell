package com.github.yimeng261.maidspell.dimension;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

import com.github.yimeng261.maidspell.MaidSpellMod;

import java.util.Arrays;
import java.util.UUID;

/** Plans a rigid core transplant and blends its ground into the destination around the edges. */
final class RetreatImprintTerrain {
    static final int PADDING = 24;
    static final int FOUNDATION = 6;
    private static final int SURFACE_SEARCH_DEPTH = 48;
    private static final TagKey<Block> NATURAL_GROUND = TagKey.create(Registries.BLOCK,
            new ResourceLocation(MaidSpellMod.MOD_ID, "retreat_imprint_ground"));

    private final ServerLevel source;
    private final ServerLevel target;
    private final BoundingBox sourceBox;
    private final int dx;
    private final int dz;
    private final int dy;
    private final int sourceBottom;
    private final RetreatImprintCherryTrees cherryTrees;
    private final int[] leftEdge;
    private final int[] rightEdge;
    private final int[] northEdge;
    private final int[] southEdge;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    RetreatImprintTerrain(ServerLevel source, ServerLevel target, BoundingBox box, BlockPos destination,
                          RetreatImprintCherryTrees cherryTrees) {
        this.source = source;
        this.target = target;
        this.sourceBox = box;
        this.cherryTrees = cherryTrees;
        this.sourceBottom = Math.max(source.getMinBuildHeight(), box.minY() - FOUNDATION);
        this.dx = destination.getX() - box.getCenter().getX();
        this.dz = destination.getZ() - box.getCenter().getZ();
        leftEdge = new int[box.getZSpan()];
        rightEdge = new int[box.getZSpan()];
        northEdge = new int[box.getXSpan()];
        southEdge = new int[box.getXSpan()];
        for (int z = box.minZ(); z <= box.maxZ(); z++) {
            leftEdge[z - box.minZ()] = copiedGround(box.minX(), z);
            rightEdge[z - box.minZ()] = copiedGround(box.maxX(), z);
        }
        for (int x = box.minX(); x <= box.maxX(); x++) {
            northEdge[x - box.minX()] = copiedGround(x, box.minZ());
            southEdge[x - box.minX()] = copiedGround(x, box.maxZ());
        }
        int[] offsets = new int[12];
        for (int i = 0; i < 3; i++) {
            int x = Mth.lerpInt(0.25f * (i + 1), box.minX(), box.maxX());
            int z = Mth.lerpInt(0.25f * (i + 1), box.minZ(), box.maxZ());
            offsets[i * 4] = targetGround(box.minX() - 2 + dx, z + dz) - leftEdge[z - box.minZ()];
            offsets[i * 4 + 1] = targetGround(box.maxX() + 2 + dx, z + dz) - rightEdge[z - box.minZ()];
            offsets[i * 4 + 2] = targetGround(x + dx, box.minZ() - 2 + dz) - northEdge[x - box.minX()];
            offsets[i * 4 + 3] = targetGround(x + dx, box.maxZ() + 2 + dz) - southEdge[x - box.minX()];
        }
        Arrays.sort(offsets);
        int minShift = target.getMinBuildHeight() - cherryTrees.minY();
        int maxShift = target.getMaxBuildHeight() - 1 - cherryTrees.maxY();
        if (minShift > maxShift) {
            throw new RetreatImprint.Refused("height");
        }
        this.dy = Mth.clamp(Math.floorDiv(offsets[5] + offsets[6], 2), minShift, maxShift);
    }

    BoundingBox destinationBounds() {
        return sourceBox.moved(dx, dy, dz);
    }

    static BoundingBox footprint(BoundingBox source, BlockPos destination) {
        BlockPos center = source.getCenter();
        int dx = destination.getX() - center.getX();
        int dz = destination.getZ() - center.getZ();
        return new BoundingBox(source.minX() + dx - PADDING, destination.getY(), source.minZ() + dz - PADDING,
                source.maxX() + dx + PADDING, destination.getY(), source.maxZ() + dz + PADDING);
    }

    void planColumn(int x, int z, ServerPlayer player, RetreatImprintJournal plan) {
        double distance = distanceToCore(sourceBox, x - dx, z - dz);
        var tree = cherryTrees.column(x - dx, z - dz);
        if (distance >= PADDING && tree == null) {
            return;
        }
        int original = targetGround(x, z);
        int top = target.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        int surface;
        if (distance == 0) {
            surface = copyColumn(x, z, original, top, tree, plan);
        } else {
            double weight = blendWeight(distance);
            int edge = sourceEdge(x - dx, z - dz) + dy;
            surface = Mth.clamp((int) Math.round(Mth.lerp(weight, original, edge)),
                    target.getMinBuildHeight(), target.getMaxBuildHeight() - 1);
            surface = groundUnderTree(x - dx, z - dz, surface, tree);
            if (surface != original) {
                sculptColumn(x, z, original, top, surface, tree, plan);
            } else {
                extendTree(x, z, 1, 0, tree, plan);
            }
        }
        // Edit quart cells once at their centers; preserve cave biomes and avoid a whole-chunk border.
        if (Math.floorMod(x, 4) == 2 && Math.floorMod(z, 4) == 2 && acceptsCherry(x, z, distance)) {
            BlockPos ground = new BlockPos(x, original, z);
            RetreatImprintJournal.checkPermission(target, player, ground, target.getBlockState(ground), true);
            int quartX = QuartPos.fromBlock(x);
            int quartZ = QuartPos.fromBlock(z);
            for (int qy = QuartPos.fromBlock(surface - 8); qy <= QuartPos.fromBlock(surface + 32)
                    && QuartPos.toBlock(qy) < target.getMaxBuildHeight(); qy++) {
                if (QuartPos.toBlock(qy) >= target.getMinBuildHeight()) {
                    Holder<Biome> old = target.getNoiseBiome(quartX, qy, quartZ);
                    if (!old.is(net.minecraft.world.level.biome.Biomes.CHERRY_GROVE)) {
                        plan.recordBiome(new BlockPos(quartX, qy, quartZ).asLong(), old);
                    }
                }
            }
        }
    }

    private int copyColumn(int x, int z, int original, int top, Int2ObjectOpenHashMap<BlockState> tree,
                           RetreatImprintJournal plan) {
        int fromX = x - dx;
        int fromZ = z - dz;
        int sourceTop = sourceBox.maxY();
        int bottom = sourceBottom + dy;
        int ground = copiedGround(fromX, fromZ) + dy;
        boolean exposedFoundation = ground == bottom - 1;
        int fromY = Math.min(bottom, original + 1);
        int toY = Math.max(sourceTop + dy, top);
        for (int y = fromY; y <= toY; y++) {
            BlockState state;
            if (y < bottom) {
                state = exposedFoundation && y == ground ? Blocks.GRASS_BLOCK.defaultBlockState()
                        : exposedFoundation && y >= ground - 3 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState();
            } else if (y <= sourceTop + dy) {
                state = source.getBlockState(cursor.set(fromX, y - dy, fromZ));
                if (state.is(Blocks.BEDROCK) || state.is(Blocks.STRUCTURE_BLOCK) || state.is(Blocks.JIGSAW)
                        || state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.COMMAND_BLOCK)
                        || state.is(Blocks.CHAIN_COMMAND_BLOCK) || state.is(Blocks.REPEATING_COMMAND_BLOCK)
                        || state.is(Blocks.SPAWNER)) {
                    state = Blocks.AIR.defaultBlockState();
                }
            } else {
                state = Blocks.AIR.defaultBlockState();
            }
            state = withTree(y, state, tree);
            replace(x, y, z, state, plan);
            if (state.hasBlockEntity()) {
                BlockEntity blockEntity = source.getBlockEntity(cursor.set(fromX, y - dy, fromZ));
                if (blockEntity != null) {
                    CompoundTag data = blockEntity.saveWithFullMetadata();
                    data.putInt("x", x);
                    data.putInt("y", y);
                    data.putInt("z", z);
                    plan.recordBlockEntity(data);
                }
            }
        }
        extendTree(x, z, fromY, toY, tree, plan);
        return ground;
    }

    private void sculptColumn(int x, int z, int original, int top, int surface, Int2ObjectOpenHashMap<BlockState> tree,
                              RetreatImprintJournal plan) {
        int bottom = Math.min(original, surface);
        int ceiling = Math.max(top, surface);
        BlockState originalCap = target.getBlockState(cursor.set(x, original, z));
        BlockState cap = originalCap.is(NATURAL_GROUND) ? originalCap : Blocks.GRASS_BLOCK.defaultBlockState();
        BlockState subsoil = cap.is(Blocks.GRASS_BLOCK) || cap.is(Blocks.PODZOL) || cap.is(Blocks.MYCELIUM)
                ? Blocks.DIRT.defaultBlockState() : cap;
        for (int y = bottom; y <= ceiling; y++) {
            BlockState state;
            if (y > surface) {
                state = Blocks.AIR.defaultBlockState();
            } else if (y == surface) {
                state = cap;
            } else {
                state = y >= surface - 3 ? subsoil : Blocks.STONE.defaultBlockState();
            }
            replace(x, y, z, withTree(y, state, tree), plan);
        }
        extendTree(x, z, bottom, ceiling, tree, plan);
    }

    private BlockState withTree(int y, BlockState terrain, Int2ObjectOpenHashMap<BlockState> tree) {
        return tree == null ? terrain : tree.getOrDefault(y - dy, terrain);
    }

    private void extendTree(int x, int z, int terrainBottom, int terrainTop, Int2ObjectOpenHashMap<BlockState> tree,
                            RetreatImprintJournal plan) {
        if (tree == null) {
            return;
        }
        for (var entry : tree.int2ObjectEntrySet()) {
            int y = entry.getIntKey() + dy;
            if (y < terrainBottom || y > terrainTop) {
                replace(x, y, z, entry.getValue(), plan);
            }
        }
    }

    private int groundUnderTree(int x, int z, int surface, Int2ObjectOpenHashMap<BlockState> tree) {
        if (tree == null) {
            return surface;
        }
        int base = Integer.MAX_VALUE;
        for (var entry : tree.int2ObjectEntrySet()) {
            if (entry.getValue().is(BlockTags.CHERRY_LOGS)) {
                base = Math.min(base, entry.getIntKey());
            }
        }
        if (base > source.getMinBuildHeight() && base < Integer.MAX_VALUE
                && source.getBlockState(cursor.set(x, base - 1, z)).is(NATURAL_GROUND)) {
            return Math.max(target.getMinBuildHeight(), base + dy - 1);
        }
        return surface;
    }

    private void replace(int x, int y, int z, BlockState desired, RetreatImprintJournal plan) {
        cursor.set(x, y, z);
        BlockState before = target.getBlockState(cursor);
        if (before != desired || before.hasBlockEntity()) {
            plan.recordBlock(cursor.asLong(), before, desired);
            if (before.hasBlockEntity()) {
                BlockEntity blockEntity = target.getBlockEntity(cursor);
                if (blockEntity != null) {
                    plan.recordOriginalBlockEntity(cursor.asLong(), blockEntity.saveWithFullMetadata());
                }
            }
        }
    }

    void recordMaids(UUID owner, RetreatImprintJournal plan) {
        AABB bounds = new AABB(sourceBox.minX(), sourceBox.minY(), sourceBox.minZ(),
                sourceBox.maxX() + 1, sourceBox.maxY() + 1, sourceBox.maxZ() + 1);
        for (EntityMaid maid : source.getEntitiesOfClass(EntityMaid.class, bounds,
                maid -> maid.isAlive() && sourceBox.isInside(maid.blockPosition())
                        && (maid.getOwnerUUID() == null || maid.getOwnerUUID().equals(owner)))) {
            CompoundTag data = new CompoundTag();
            if (!maid.saveAsPassenger(data)) {
                throw new RetreatImprint.Refused("maid_failed");
            }
            data.putUUID("UUID", UUID.randomUUID());
            data.remove("Passengers");
            data.remove("Leash");
            data.remove("Brain");
            data.remove("SleepingX");
            data.remove("SleepingY");
            data.remove("SleepingZ");
            ListTag position = new ListTag();
            position.add(DoubleTag.valueOf(maid.getX() + dx));
            position.add(DoubleTag.valueOf(maid.getY() + dy));
            position.add(DoubleTag.valueOf(maid.getZ() + dz));
            data.put("Pos", position);
            CompoundTag schedule = data.getCompound("MaidSchedulePos");
            if (schedule.getString("Dimension").equals(source.dimension().location().toString())) {
                for (String key : new String[]{"Work", "Idle", "Sleep"}) {
                    if (schedule.contains(key, Tag.TAG_COMPOUND)) {
                        BlockPos pos = NbtUtils.readBlockPos(schedule.getCompound(key));
                        schedule.put(key, NbtUtils.writeBlockPos(sourceBox.isInside(pos)
                                ? pos.offset(dx, dy, dz) : maid.blockPosition().offset(dx, dy, dz)));
                    }
                }
                schedule.putString("Dimension", target.dimension().location().toString());
            }
            plan.recordMaid(data);
        }
    }

    private int targetGround(int x, int z) {
        int top = Math.max(target.getMinBuildHeight(), target.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1);
        int bottom = Math.max(target.getMinBuildHeight(), top - SURFACE_SEARCH_DEPTH);
        for (int y = top; y >= bottom; y--) {
            BlockState state = target.getBlockState(cursor.set(x, y, z));
            if (state.is(NATURAL_GROUND) || state.is(Blocks.WATER)) {
                return y;
            }
        }
        return top;
    }

    private int copiedGround(int x, int z) {
        int top = Math.min(sourceBox.maxY(), source.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1);
        for (int y = top; y >= sourceBottom; y--) {
            if (source.getBlockState(cursor.set(x, y, z)).is(NATURAL_GROUND)) {
                return y;
            }
        }
        // Where the source ground sits below the copy volume, the new foundation is the edge.
        return sourceBottom - 1;
    }

    private int sourceEdge(int x, int z) {
        int edgeX = Mth.clamp(x, sourceBox.minX(), sourceBox.maxX());
        int edgeZ = Mth.clamp(z, sourceBox.minZ(), sourceBox.maxZ());
        if (x < sourceBox.minX()) {
            return leftEdge[edgeZ - sourceBox.minZ()];
        }
        if (x > sourceBox.maxX()) {
            return rightEdge[edgeZ - sourceBox.minZ()];
        }
        return (z < sourceBox.minZ() ? northEdge : southEdge)[edgeX - sourceBox.minX()];
    }

    static double distanceToCore(BoundingBox core, int x, int z) {
        int dx = Math.max(0, Math.max(core.minX() - x, x - core.maxX()));
        int dz = Math.max(0, Math.max(core.minZ() - z, z - core.maxZ()));
        return Math.hypot(dx, dz);
    }

    static double blendWeight(double distance) {
        double t = 1.0 - Mth.clamp(distance / PADDING, 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    private static boolean acceptsCherry(int x, int z, double distance) {
        if (distance <= 4) {
            return true;
        }
        double taper = blendWeight(distance);
        long mixed = Mth.getSeed(x, 0, z);
        return taper > (mixed & 255L) / 255.0;
    }
}
