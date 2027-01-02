package com.github.yimeng261.maidspell.event;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.network.message.TravelerTitlesStructureMessage;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** 同步玩家进入了哪个支持 Traveler's Titles 标题的结构。 */
public final class TravelerTitlesStructureEvents {
    /** 玩家停留在同一区块时结构查询按间隔进行，跨区块或换维度时立即查询。 */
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
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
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
            PacketDistributor.sendToPlayer(player, new TravelerTitlesStructureMessage(current));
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
        return ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, path);
    }
}
