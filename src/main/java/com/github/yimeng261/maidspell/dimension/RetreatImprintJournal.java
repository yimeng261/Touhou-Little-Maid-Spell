package com.github.yimeng261.maidspell.dimension;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.utils.MaidHardRemovalProtection;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.level.BlockEvent;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Only the overwritten destination cells are journaled. The source is always read-only. */
final class RetreatImprintJournal {
    private static final int VERSION = 1;
    private static final int MAX_CHANGES = 2_500_000;
    private static final int MAX_MAIDS = 64;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    final UUID sourceId;
    final BoundingBox area;
    private final LongArrayList positions = new LongArrayList();
    private final IntArrayList oldBlocks = new IntArrayList();
    private final IntArrayList newBlocks = new IntArrayList();
    private final List<BlockState> palette = new ArrayList<>();
    private final Map<BlockState, Integer> paletteIndices = new HashMap<>();
    private final Long2ObjectOpenHashMap<Holder<Biome>> oldBiomes = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<CompoundTag> originalBlockEntities = new Long2ObjectOpenHashMap<>();
    private final List<CompoundTag> blockEntities = new ArrayList<>();
    private final List<CompoundTag> maids = new ArrayList<>();
    private final List<UUID> maidIds = new ArrayList<>();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    RetreatImprintJournal(UUID sourceId, BoundingBox area) {
        this.sourceId = sourceId;
        this.area = area;
    }

    void recordBlock(long position, BlockState before, BlockState after) {
        if (positions.size() >= MAX_CHANGES) {
            throw new RetreatImprint.Refused("too_large");
        }
        positions.add(position);
        oldBlocks.add(paletteIndex(before));
        newBlocks.add(paletteIndex(after));
    }

    private int paletteIndex(BlockState state) {
        return paletteIndices.computeIfAbsent(state, key -> {
            int index = palette.size();
            palette.add(key);
            return index;
        });
    }

    void recordBiome(long quartPosition, Holder<Biome> before) {
        oldBiomes.put(quartPosition, before);
    }

    void recordOriginalBlockEntity(long position, CompoundTag data) {
        originalBlockEntities.put(position, data);
    }

    void recordBlockEntity(CompoundTag data) {
        blockEntities.add(data);
    }

    void recordMaid(CompoundTag data) {
        if (maids.size() >= MAX_MAIDS) {
            throw new RetreatImprint.Refused("too_large");
        }
        maids.add(data);
        maidIds.add(data.getUUID("UUID"));
    }

    void commit(ServerLevel target, Path completion, BoundingBox bounds) throws IOException {
        try {
            if (!maids.isEmpty()) {
                spawnMaidCopies(target);
            }
            target.save(null, true, false);
            RetreatImprintSites.writeCompletion(completion, bounds);
        } catch (IOException | RuntimeException failure) {
            try {
                removeMaidCopies(target);
            } catch (RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    private void spawnMaidCopies(ServerLevel target) {
        for (CompoundTag data : maids) {
            Entity maid = EntityType.create(data, target).orElseThrow(() -> new RetreatImprint.Refused("maid_failed"));
            maid.setDeltaMovement(0, 0, 0);
            if (!target.addFreshEntity(maid)) {
                throw new RetreatImprint.Refused("maid_failed");
            }
        }
    }

    void removeMaidCopies(ServerLevel target) {
        for (UUID id : maidIds) {
            Entity maid = target.getEntity(id);
            if (maid instanceof EntityMaid copy) {
                MaidHardRemovalProtection.runAuthorizedRemoval(copy, copy::discard);
                if (!copy.isRemoved() || target.getEntity(id) == copy) {
                    throw new IllegalStateException("Could not remove retreat imprint maid " + id);
                }
            }
        }
        maidIds.clear();
    }

    int size() {
        return positions.size();
    }

    BlockPos position(int index) {
        return BlockPos.of(positions.getLong(index));
    }

    void checkPermission(ServerLevel target, ServerPlayer player, BlockPos position, int index) {
        checkPermission(target, player, position, palette.get(oldBlocks.getInt(index)),
                !palette.get(newBlocks.getInt(index)).isAir());
    }

    static void checkPermission(ServerLevel target, ServerPlayer player, BlockPos position, BlockState before,
                                boolean placing) {
        if (!target.mayInteract(player, position)
                || (!before.isAir() && MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(target, position, before, player)))
                || (placing && MinecraftForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(
                        BlockSnapshot.create(target.dimension(), target, position), before, player)))) {
            throw new RetreatImprint.Refused("protected", position.getX(), position.getY(), position.getZ());
        }
    }

    void applyBlock(ServerLevel target, int index) {
        setCursor(index);
        BlockState desired = palette.get(newBlocks.getInt(index));
        removeBlockEntity(target);
        setBlock(target, desired);
        ensureBlockEntity(target, desired);
    }

    int blockEntityCount() {
        return blockEntities.size();
    }

    void applyBlockEntity(ServerLevel target, int index) {
        CompoundTag data = blockEntities.get(index);
        cursor.set(data.getInt("x"), data.getInt("y"), data.getInt("z"));
        loadBlockEntity(target, data);
    }

    void restoreBlock(ServerLevel target, int index) {
        setCursor(index);
        BlockState desired = palette.get(oldBlocks.getInt(index));
        BlockState current = target.getBlockState(cursor);
        CompoundTag original = originalBlockEntities.get(positions.getLong(index));
        if (current != desired && current.getBlock() != palette.get(newBlocks.getInt(index)).getBlock()) {
            return;
        }
        if (current == desired && original == null) {
            return;
        }
        removeBlockEntity(target);
        setBlock(target, desired);
        ensureBlockEntity(target, desired);
        if (original != null) {
            loadBlockEntity(target, original);
        }
    }

    private void loadBlockEntity(ServerLevel target, CompoundTag data) {
        BlockState state = target.getBlockState(cursor);
        ensureBlockEntity(target, state);
        BlockEntity blockEntity = target.getBlockEntity(cursor);
        if (blockEntity == null) {
            throw new IllegalStateException("Missing retreat imprint block entity at " + cursor);
        }
        blockEntity.load(data.copy());
        blockEntity.setChanged();
        target.sendBlockUpdated(cursor, state, state, Block.UPDATE_CLIENTS);
    }

    private void ensureBlockEntity(ServerLevel target, BlockState desired) {
        if (!desired.hasBlockEntity() || target.getBlockEntity(cursor) != null) {
            return;
        }
        if (desired.getBlock() instanceof EntityBlock entityBlock) {
            BlockEntity fresh = entityBlock.newBlockEntity(cursor.immutable(), desired);
            if (fresh != null) {
                target.setBlockEntity(fresh);
            }
        }
    }

    private void removeBlockEntity(ServerLevel target) {
        if (target.getBlockState(cursor).hasBlockEntity()) {
            // Remove inventory data before onRemove so confirmed overwrites cannot also drop those items.
            BlockEntity blockEntity = target.getBlockEntity(cursor);
            if (blockEntity != null) {
                Clearable.tryClear(blockEntity);
                target.removeBlockEntity(cursor);
            }
        }
    }

    private void setCursor(int index) {
        long pos = positions.getLong(index);
        cursor.set(BlockPos.getX(pos), BlockPos.getY(pos), BlockPos.getZ(pos));
    }

    private void setBlock(ServerLevel target, BlockState state) {
        if (target.getBlockState(cursor) != state && !target.setBlock(cursor, state, FLAGS)) {
            throw new IllegalStateException("Could not write retreat imprint block at " + cursor);
        }
    }

    boolean updateBiomes(ServerLevel target, ChunkPos pos, boolean undo) {
        LevelChunk chunk = target.getChunk(pos.x, pos.z);
        Holder<Biome> cherry = target.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.CHERRY_GROVE);
        boolean[] changed = {false};
        chunk.fillBiomesFromNoise((x, y, z, sampler) -> {
            Holder<Biome> current = chunk.getNoiseBiome(x, y, z);
            Holder<Biome> saved = oldBiomes.get(BlockPos.asLong(x, y, z));
            if (saved == null) {
                return current;
            }
            Holder<Biome> desired = undo ? saved : cherry;
            changed[0] |= !current.equals(desired);
            return desired;
        }, target.getChunkSource().randomState().sampler());
        if (changed[0]) {
            chunk.setUnsaved(true);
        }
        return changed[0];
    }

    void write(Path path) throws IOException {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Version", VERSION);
        tag.putUUID("Source", sourceId);
        tag.putIntArray("Area", new int[]{area.minX(), area.minY(), area.minZ(), area.maxX(), area.maxY(), area.maxZ()});
        tag.putLongArray("Positions", positions.toLongArray());
        tag.putIntArray("Blocks", oldBlocks.toIntArray());
        tag.putIntArray("AppliedBlocks", newBlocks.toIntArray());
        ListTag originalEntities = new ListTag();
        originalEntities.addAll(originalBlockEntities.values());
        tag.put("OriginalBlockEntities", originalEntities);
        ListTag entities = new ListTag();
        maidIds.forEach(id -> entities.add(NbtUtils.createUUID(id)));
        tag.put("MaidCopies", entities);
        ListTag states = new ListTag();
        palette.forEach(state -> states.add(NbtUtils.writeBlockState(state)));
        tag.put("Palette", states);
        ListTag biomes = new ListTag();
        oldBiomes.long2ObjectEntrySet().forEach(entry -> {
            CompoundTag biome = new CompoundTag();
            biome.putLong("Position", entry.getLongKey());
            biome.putString("Key", entry.getValue().unwrapKey().orElseThrow().location().toString());
            biomes.add(biome);
        });
        tag.put("Biomes", biomes);
        Files.createDirectories(path.getParent());
        Path temporary = path.resolveSibling("pending.tmp");
        NbtIo.writeCompressed(tag, temporary.toFile());
        try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
            channel.force(true);
        }
        try {
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException | AccessDeniedException fallback) {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static RetreatImprintJournal read(Path path, ServerLevel level) throws IOException {
        CompoundTag tag = NbtIo.readCompressed(path.toFile());
        if (tag.getInt("Version") != VERSION) {
            throw new IOException("Unknown retreat imprint journal version");
        }
        int[] box = tag.getIntArray("Area");
        long[] positions = tag.getLongArray("Positions");
        int[] blocks = tag.getIntArray("Blocks");
        int[] applied = tag.getIntArray("AppliedBlocks");
        if (box.length != 6 || positions.length != blocks.length || blocks.length != applied.length || positions.length > MAX_CHANGES) {
            throw new IOException("Invalid retreat imprint journal");
        }
        RetreatImprintJournal plan = new RetreatImprintJournal(tag.getUUID("Source"),
                new BoundingBox(box[0], box[1], box[2], box[3], box[4], box[5]));
        Registry<Block> registry = level.registryAccess().registryOrThrow(Registries.BLOCK);
        for (Tag state : tag.getList("Palette", Tag.TAG_COMPOUND)) {
            plan.palette.add(NbtUtils.readBlockState(registry.asLookup(), (CompoundTag) state));
        }
        for (int i = 0; i < positions.length; i++) {
            if (blocks[i] < 0 || blocks[i] >= plan.palette.size() || applied[i] < 0 || applied[i] >= plan.palette.size()) {
                throw new IOException("Invalid retreat imprint palette index");
            }
            plan.positions.add(positions[i]);
            plan.oldBlocks.add(blocks[i]);
            plan.newBlocks.add(applied[i]);
        }
        for (Tag value : tag.getList("OriginalBlockEntities", Tag.TAG_COMPOUND)) {
            CompoundTag data = (CompoundTag) value;
            plan.recordOriginalBlockEntity(BlockPos.asLong(data.getInt("x"), data.getInt("y"), data.getInt("z")), data);
        }
        for (Tag id : tag.getList("MaidCopies", Tag.TAG_INT_ARRAY)) {
            plan.maidIds.add(NbtUtils.loadUUID(id));
        }
        Registry<Biome> biomeRegistry = level.registryAccess().registryOrThrow(Registries.BIOME);
        for (Tag value : tag.getList("Biomes", Tag.TAG_COMPOUND)) {
            CompoundTag biome = (CompoundTag) value;
            ResourceKey<Biome> key = ResourceKey.create(Registries.BIOME, new ResourceLocation(biome.getString("Key")));
            plan.recordBiome(biome.getLong("Position"), biomeRegistry.getHolderOrThrow(key));
        }
        return plan;
    }
}
