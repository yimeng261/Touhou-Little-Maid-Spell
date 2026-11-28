package com.github.yimeng261.maidspell.dimension;

import com.github.yimeng261.maidspell.MaidSpellMod;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Tracks committed copies without registering them as world-generation starts. Server thread only. */
public final class RetreatImprintSites {
    private static final Map<UUID, BoundingBox> SITES = new HashMap<>();
    private static ServerLevel overworld;

    private RetreatImprintSites() {
    }

    static Path directory(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(MaidSpellMod.MOD_ID + "_retreat_imprints");
    }

    static Path completion(MinecraftServer server, UUID site) {
        return directory(server).resolve(site + ".done");
    }

    static void load(MinecraftServer server) {
        overworld = server.overworld();
        SITES.clear();
        Path directory = directory(server);
        if (!Files.isDirectory(directory)) {
            return;
        }
        try (var files = Files.newDirectoryStream(directory, "*.done")) {
            for (Path file : files) {
                try {
                    if (Files.size(file) == 0) {
                        continue; // Older copies have a completion marker but no destination coordinates.
                    }
                    String name = file.getFileName().toString();
                    UUID id = UUID.fromString(name.substring(0, name.length() - ".done".length()));
                    remember(overworld, id, readBounds(file));
                } catch (IOException | IllegalArgumentException e) {
                    MaidSpellMod.LOGGER.warn("Could not read retreat imprint site {}", file, e);
                }
            }
        } catch (IOException e) {
            MaidSpellMod.LOGGER.error("Could not load retreat imprint sites", e);
        }
    }

    static void unload(MinecraftServer server) {
        if (overworld != null && overworld.getServer() == server) {
            SITES.clear();
            overworld = null;
        }
    }

    static void remember(ServerLevel level, UUID id, BoundingBox bounds) {
        if (overworld == level) {
            SITES.put(id, bounds);
        }
    }

    public static boolean contains(ServerLevel level, BlockPos pos) {
        if (overworld != level) {
            return false;
        }
        for (BoundingBox bounds : SITES.values()) {
            if (bounds.isInside(pos)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    public static BlockPos nearest(ServerLevel level, BlockPos origin) {
        if (overworld != level) {
            return null;
        }
        BlockPos nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (BoundingBox box : SITES.values()) {
            BlockPos center = box.getCenter();
            double candidate = horizontalDistanceSquared(origin, center);
            if (candidate < distance) {
                distance = candidate;
                nearest = center;
            }
        }
        return nearest;
    }

    public static double horizontalDistanceSquared(BlockPos first, BlockPos second) {
        double dx = (double) first.getX() - second.getX();
        double dz = (double) first.getZ() - second.getZ();
        return dx * dx + dz * dz;
    }

    static void writeCompletion(Path file, BoundingBox bounds) throws IOException {
        if (Files.exists(file)) {
            throw new FileAlreadyExistsException(file.toString());
        }
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("Bounds", new int[]{bounds.minX(), bounds.minY(), bounds.minZ(),
                bounds.maxX(), bounds.maxY(), bounds.maxZ()});
        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), "site-", ".tmp");
        try {
            NbtIo.writeCompressed(tag, temporary.toFile());
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException | AccessDeniedException fallback) {
                if (Files.exists(file)) {
                    throw new FileAlreadyExistsException(file.toString());
                }
                Files.move(temporary, file);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    static BoundingBox readBounds(Path file) throws IOException {
        int[] box = NbtIo.readCompressed(file.toFile()).getIntArray("Bounds");
        if (box.length != 6 || box[0] > box[3] || box[1] > box[4] || box[2] > box[5]) {
            throw new IOException("Invalid retreat imprint bounds");
        }
        return new BoundingBox(box[0], box[1], box[2], box[3], box[4], box[5]);
    }

    static void registerLegacy(ServerLevel level, BoundingBox bounds) throws IOException {
        if (overworld != level || !Level.OVERWORLD.equals(level.dimension())
                || bounds.minY() < level.getMinBuildHeight() || bounds.maxY() >= level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(bounds.minX(), bounds.minZ())
                || !level.getWorldBorder().isWithinBounds(bounds.maxX(), bounds.maxZ())
                || !RetreatImprint.supported(bounds)) {
            throw new IllegalArgumentException("Invalid retreat imprint bounds");
        }
        UUID id = UUID.randomUUID();
        writeCompletion(completion(level.getServer(), id), bounds);
        remember(level, id, bounds);
    }
}
