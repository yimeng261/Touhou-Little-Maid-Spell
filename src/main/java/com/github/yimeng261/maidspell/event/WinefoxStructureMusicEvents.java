package com.github.yimeng261.maidspell.event;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.network.NetworkHandler;
import com.github.yimeng261.maidspell.network.message.WinefoxStructureMusicMessage;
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
import java.util.Map;
import java.util.UUID;

/** Sends structure membership to the client that owns the local music controller. */
public final class WinefoxStructureMusicEvents {
    private static final int CHECK_INTERVAL_TICKS = 20;
    private static final ResourceKey<Structure> STELLAR_ENDSHORE = ResourceKey.create(
            Registries.STRUCTURE, new ResourceLocation(MaidSpellMod.MOD_ID, "stellar_endshore"));
    private static final Map<UUID, PlayerMusicState> PLAYER_STATES = new HashMap<>();

    private static final class PlayerMusicState {
        ResourceKey<Level> dimension;
        ChunkPos chunkPos;
        int lastCheckTick = Integer.MIN_VALUE;
        Boolean inside;
    }

    private WinefoxStructureMusicEvents() {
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

        PlayerMusicState state = PLAYER_STATES.get(playerId);
        if (state != null
                && dimension.equals(state.dimension)
                && chunkPos.equals(state.chunkPos)
                && currentTick - state.lastCheckTick >= 0
                && currentTick - state.lastCheckTick < CHECK_INTERVAL_TICKS) {
            return;
        }

        boolean inside = isInsideStellarEndshore(player);
        if (state == null) {
            state = new PlayerMusicState();
            PLAYER_STATES.put(playerId, state);
        }
        Boolean previous = state.inside;
        state.dimension = dimension;
        state.chunkPos = chunkPos;
        state.lastCheckTick = currentTick;
        state.inside = inside;

        if (previous == null || previous != inside) {
            NetworkHandler.CHANNEL.send(
                    PacketDistributor.PLAYER.with(() -> player),
                    new WinefoxStructureMusicMessage(inside));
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

    private static boolean isInsideStellarEndshore(ServerPlayer player) {
        var registry = player.serverLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        Structure structure = registry.get(STELLAR_ENDSHORE);
        return structure != null
                && player.serverLevel().structureManager()
                .getStructureWithPieceAt(player.blockPosition(), structure)
                .isValid();
    }
}
