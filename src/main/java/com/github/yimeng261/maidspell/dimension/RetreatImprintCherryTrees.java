package com.github.yimeng261.maidspell.dimension;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.BitSet;
import java.util.function.Predicate;

/** Collects complete cherry trees intersecting the source volume, including their parts outside it. */
final class RetreatImprintCherryTrees {
    // The scan fits inside the previewed transition ring, including at its corners.
    static final int MARGIN = 16;
    private static final int LEAF_REACH = 6;
    private static final Direction[] FACES = Direction.values();
    private static final Predicate<BlockState> CHERRY_BLOCK =
            state -> state.is(BlockTags.CHERRY_LOGS) || state.is(Blocks.CHERRY_LEAVES);

    private final ServerLevel source;
    private final BoundingBox copied;
    private final Long2ObjectOpenHashMap<BlockState> blocks = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<Int2ObjectOpenHashMap<BlockState>> columns = new Long2ObjectOpenHashMap<>();
    private int minY;
    private int maxY;
    private int minSection;
    private int maxSection;
    private int scannedColumns;
    private boolean finished;
    private LevelChunk scanChunk;
    private boolean[] cherrySections;

    RetreatImprintCherryTrees(ServerLevel source, BoundingBox core, int foundation) {
        this.source = source;
        minY = Math.max(source.getMinBuildHeight(), core.minY() - foundation);
        maxY = core.maxY();
        copied = new BoundingBox(core.minX(), minY, core.minZ(), core.maxX(), maxY, core.maxZ());
    }

    boolean scan(long deadline, int workLimit) {
        int width = copied.getXSpan() + 2 * MARGIN;
        int total = width * (copied.getZSpan() + 2 * MARGIN);
        int end = Math.min(scannedColumns + workLimit, total);
        while (scannedColumns < end && System.nanoTime() < deadline) {
            int x = copied.minX() - MARGIN + scannedColumns % width;
            int z = copied.minZ() - MARGIN + scannedColumns / width;
            scanColumn(x, z);
            scannedColumns++;
        }
        if (scannedColumns == total && !finished) {
            collectTrees();
        }
        return finished;
    }

    private void scanColumn(int x, int z) {
        if (scanChunk == null || scanChunk.getPos().x != (x >> 4) || scanChunk.getPos().z != (z >> 4)) {
            scanChunk = source.getChunk(x >> 4, z >> 4);
            LevelChunkSection[] sections = scanChunk.getSections();
            if (cherrySections == null) {
                cherrySections = new boolean[sections.length];
            }
            minSection = sections.length;
            maxSection = -1;
            for (int i = 0; i < sections.length; i++) {
                boolean hasCherry = sections[i].maybeHas(CHERRY_BLOCK);
                cherrySections[i] = hasCherry;
                if (hasCherry) {
                    minSection = Math.min(minSection, i);
                    maxSection = i;
                }
            }
        }
        for (int i = minSection; i <= maxSection; i++) {
            if (!cherrySections[i]) {
                continue;
            }
            LevelChunkSection section = scanChunk.getSection(i);
            int baseY = source.getSectionYFromSectionIndex(i) << 4;
            for (int localY = 0; localY < 16; localY++) {
                BlockState state = section.getBlockState(x & 15, localY, z & 15);
                if (CHERRY_BLOCK.test(state)) {
                    blocks.put(BlockPos.asLong(x, baseY + localY, z), state);
                }
            }
        }
    }

    private void collectTrees() {
        var owners = new Long2IntOpenHashMap();
        var branches = new LongArrayFIFOQueue();
        var foliage = new LongArrayFIFOQueue();
        var selected = new BitSet();
        int treeCount = 0;
        for (var entry : blocks.long2ObjectEntrySet()) {
            long seed = entry.getLongKey();
            if (!entry.getValue().is(BlockTags.CHERRY_LOGS) || owners.containsKey(seed)) {
                continue;
            }
            int owner = ++treeCount;
            owners.put(seed, owner);
            branches.enqueue(seed);
            while (!branches.isEmpty()) {
                long log = branches.dequeueLong();
                foliage.enqueue(log);
                if (insideCopy(log)) {
                    selected.set(owner);
                }
                int x = BlockPos.getX(log);
                int y = BlockPos.getY(log);
                int z = BlockPos.getZ(log);
                // Naturally generated cherry branches can take diagonal steps.
                for (BlockPos neighbor : BlockPos.betweenClosed(x - 1, y - 1, z - 1, x + 1, y + 1, z + 1)) {
                    long key = neighbor.asLong();
                    BlockState state = blocks.get(key);
                    if (state != null && state.is(BlockTags.CHERRY_LOGS) && !owners.containsKey(key)) {
                        owners.put(key, owner);
                        branches.enqueue(key);
                    }
                }
            }
        }
        // Assign leaves to the nearest trunk first. Touching crowns must not pull in an entire grove.
        for (int reach = 0; reach < LEAF_REACH && !foliage.isEmpty(); reach++) {
            int count = foliage.size();
            while (count-- > 0) {
                long current = foliage.dequeueLong();
                int owner = owners.get(current);
                for (Direction face : FACES) {
                    long key = BlockPos.offset(current, face);
                    BlockState state = blocks.get(key);
                    if (state != null && state.is(Blocks.CHERRY_LEAVES) && !owners.containsKey(key)) {
                        owners.put(key, owner);
                        foliage.enqueue(key);
                        if (insideCopy(key)) {
                            selected.set(owner);
                        }
                    }
                }
            }
        }
        for (var entry : owners.long2IntEntrySet()) {
            if (!selected.get(entry.getIntValue())) {
                continue;
            }
            long position = entry.getLongKey();
            int y = BlockPos.getY(position);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            columns.computeIfAbsent(ChunkPos.asLong(BlockPos.getX(position), BlockPos.getZ(position)),
                    ignored -> new Int2ObjectOpenHashMap<>()).put(y, blocks.get(position));
        }
        blocks.clear();
        scanChunk = null;
        finished = true;
    }

    private boolean insideCopy(long position) {
        return copied.isInside(BlockPos.getX(position), BlockPos.getY(position), BlockPos.getZ(position));
    }

    Int2ObjectOpenHashMap<BlockState> column(int x, int z) {
        return columns.get(ChunkPos.asLong(x, z));
    }

    int minY() {
        return minY;
    }

    int maxY() {
        return maxY;
    }
}
