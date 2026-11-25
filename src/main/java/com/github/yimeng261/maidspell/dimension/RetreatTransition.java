package com.github.yimeng261.maidspell.dimension;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.network.NetworkHandler;
import com.github.yimeng261.maidspell.network.message.RetreatTransitionAckMessage;
import com.github.yimeng261.maidspell.network.message.RetreatTransitionMessage;
import com.github.yimeng261.maidspell.network.message.RetreatTransitionMessage.Stage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Coordinates the visual handoff on the server thread for Wind Seeking Bell entries. */
@Mod.EventBusSubscriber(modid = MaidSpellMod.MOD_ID)
public final class RetreatTransition {
    private static final int COVER_TIMEOUT_TICKS = 100;
    private static final int ARRIVAL_TIMEOUT_TICKS = 700;
    private static final Map<UUID, PendingEntry> PENDING = new HashMap<>();

    private RetreatTransition() {
    }

    private record PendingEntry(UUID token, ServerPlayer player, ServerLevel target, BlockPos position,
                                int deadline, boolean arrived) {
    }

    public static boolean isPending(ServerPlayer player) {
        return PENDING.containsKey(player.getUUID());
    }

    public static void enter(ServerPlayer player, ServerLevel target) {
        if (isPending(player)) {
            return;
        }
        BlockPos position = player.blockPosition();
        if (!Level.OVERWORLD.equals(player.level().dimension())) {
            teleport(player, target, position);
            return;
        }

        PendingEntry entry = new PendingEntry(UUID.randomUUID(), player, target, position,
                player.server.getTickCount() + COVER_TIMEOUT_TICKS, false);
        PENDING.put(player.getUUID(), entry);
        send(player, new RetreatTransitionMessage(entry.token(), Stage.BEGIN, target.dimension().location()));
    }

    public static void onAcknowledged(ServerPlayer player, RetreatTransitionAckMessage message) {
        PendingEntry entry = PENDING.get(player.getUUID());
        if (entry == null || entry.player() != player || !entry.token().equals(message.token())) {
            return;
        }
        if (!entry.arrived() && message.stage() == RetreatTransitionAckMessage.Stage.COVERED) {
            transfer(entry);
        } else if (entry.arrived() && message.stage() == RetreatTransitionAckMessage.Stage.TERRAIN_READY
                && player.isAlive() && player.level() == entry.target()) {
            PENDING.remove(player.getUUID());
            // Correct any local movement prediction made while the destination terrain was loading.
            player.connection.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
            send(player, new RetreatTransitionMessage(entry.token(), Stage.REVEAL, null));
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) {
            return;
        }
        for (PendingEntry entry : List.copyOf(PENDING.values())) {
            boolean expired = event.getServer().getTickCount() - entry.deadline() >= 0;
            if (entry.arrived()) {
                if (expired || !entry.player().isAlive() || entry.player().level() != entry.target()) {
                    cancel(entry);
                } else {
                    entry.player().resetFallDistance();
                    Vec3 motion = entry.player().getDeltaMovement();
                    if (motion.y < 0.0D) {
                        entry.player().setDeltaMovement(motion.x, 0.0D, motion.z);
                    }
                }
            } else if (expired || !canTravel(entry)) {
                // Preserve the teleport if the client stops rendering and never confirms the cover frame.
                transfer(entry);
            } else {
                entry.player().resetFallDistance();
            }
        }
    }

    @SubscribeEvent
    public static void onLivingAttack(LivingAttackEvent event) {
        if (PENDING.isEmpty() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (PENDING.containsKey(player.getUUID())
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        PENDING.clear();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PENDING.clear();
    }

    private static boolean canTravel(PendingEntry entry) {
        ServerPlayer player = entry.player();
        return player.isAlive() && Level.OVERWORLD.equals(player.level().dimension())
                && player.server.getLevel(entry.target().dimension()) == entry.target();
    }

    private static void transfer(PendingEntry entry) {
        ServerPlayer player = entry.player();
        if (!canTravel(entry) || !teleport(player, entry.target(), entry.position())) {
            cancel(entry);
            return;
        }
        PENDING.replace(player.getUUID(), entry, new PendingEntry(entry.token(), player, entry.target(), entry.position(),
                player.server.getTickCount() + ARRIVAL_TIMEOUT_TICKS, true));
    }

    private static void cancel(PendingEntry entry) {
        if (PENDING.remove(entry.player().getUUID(), entry)) {
            send(entry.player(), new RetreatTransitionMessage(entry.token(), Stage.CANCEL, null));
        }
    }

    private static boolean teleport(ServerPlayer player, ServerLevel target, BlockPos position) {
        TheRetreatDimension.teleportToRetreat(player, target, position);
        boolean entered = player.level() == target;
        String message = entered ? "entered_retreat" : "teleport_failed";
        player.displayClientMessage(Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell." + message)
                .withStyle(entered ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.RED), true);
        return entered;
    }

    private static void send(ServerPlayer player, RetreatTransitionMessage message) {
        NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }
}
