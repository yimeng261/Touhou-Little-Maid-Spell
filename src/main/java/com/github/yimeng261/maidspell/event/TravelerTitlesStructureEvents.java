package com.github.yimeng261.maidspell.event;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.network.NetworkHandler;
import com.github.yimeng261.maidspell.network.message.TravelerTitlesStructureMessage;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Synchronizes entry into the structures that have Traveler's Titles support. */
public final class TravelerTitlesStructureEvents {
    private static final int CHECK_INTERVAL_TICKS = 20;
    private static final List<ResourceLocation> TITLED_STRUCTURES = List.of(
            id("relic_sanctum"),
            id("fallen_sanctum"),
            id("stellar_endshore"),
            id("starfall_garden"),
            id("hidden_retreat")
    );

    private static final Map<UUID, PlayerStructureState> PLAYER_STATES = new HashMap<>();

    private static final class PlayerStructureState {
        ResourceKey<Level> dimension;
        ChunkPos chunkPos;
        int lastCheckTick = Integer.MIN_VALUE;
        ResourceLocation lastStructure;
    }

    private TravelerTitlesStructureEvents() {
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide()
                || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        UUID playerId = player.getUUID();
        ResourceKey<Level> dimension = player.level().dimension();
        ChunkPos chunkPos = player.chunkPosition();
        int currentTick = player.tickCount;

        PlayerStructureState state = PLAYER_STATES.get(playerId);
        if (state != null
                && dimension.equals(state.dimension)
                && chunkPos.equals(state.chunkPos)
                && currentTick - state.lastCheckTick >= 0
                && currentTick - state.lastCheckTick < CHECK_INTERVAL_TICKS) {
            return;
        }

        ResourceLocation current = findStructure(player);
        if (state == null) {
            state = new PlayerStructureState();
            PLAYER_STATES.put(playerId, state);
        }
        ResourceLocation previous = state.lastStructure;
        state.dimension = dimension;
        state.chunkPos = chunkPos;
        state.lastCheckTick = currentTick;
        state.lastStructure = current;

        if (!Objects.equals(previous, current)) {
            NetworkHandler.CHANNEL.send(
                    PacketDistributor.PLAYER.with(() -> player),
                    new TravelerTitlesStructureMessage(current)
            );
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PLAYER_STATES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        PLAYER_STATES.clear();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PLAYER_STATES.clear();
    }

    private static ResourceLocation findStructure(ServerPlayer player) {
        var registry = player.serverLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        var structureManager = player.serverLevel().structureManager();

        for (ResourceLocation id : TITLED_STRUCTURES) {
            Structure structure = registry.get(id);
            if (structure != null && structureManager
                    .getStructureWithPieceAt(player.blockPosition(), structure)
                    .isValid()) {
                return id;
            }
        }
        return null;
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(MaidSpellMod.MOD_ID, path);
    }
}
