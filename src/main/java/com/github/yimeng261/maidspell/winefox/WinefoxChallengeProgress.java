package com.github.yimeng261.maidspell.winefox;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Persistent per-player progression for the Stellar Witch challenge tools. */
public final class WinefoxChallengeProgress {
    public static final String DEFEATED_TAG = "MaidSpellWinefoxDefeated";
    /** Legacy persisted tag cleaned on login/clear; active challenge state is now server-side runtime only. */
    public static final String ACTIVE_TAG = "MaidSpellWinefoxChallengeActive";
    public static final String WINS_TAG = "MaidSpellWinefoxWins";
    public static final String SOLO_TAG = "MaidSpellWinefoxSoloWin";
    public static final String VOID_LESSON_TAG = "MaidSpellWinefoxVoidLessonSeen";

    private static final Map<UUID, ActiveChallengeRef> ACTIVE_CHALLENGES = new ConcurrentHashMap<>();

    private record ActiveChallengeRef(@Nullable UUID bossId, @Nullable ResourceKey<Level> dimension) {
    }

    private WinefoxChallengeProgress() {
    }

    public static boolean hasDefeated(Player player) {
        return player != null && player.getPersistentData().getBoolean(DEFEATED_TAG);
    }

    public static void markDefeated(Player player) {
        if (player != null) {
            player.getPersistentData().putBoolean(DEFEATED_TAG, true);
        }
    }

    public static int getWins(Player player) {
        return player == null ? 0 : player.getPersistentData().getInt(WINS_TAG);
    }

    public static boolean hasSoloWin(Player player) {
        return player != null && player.getPersistentData().getBoolean(SOLO_TAG);
    }

    public static void setProgress(Player player, int wins, boolean soloWin) {
        if (player == null) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        data.putInt(WINS_TAG, Math.max(0, wins));
        data.putBoolean(SOLO_TAG, soloWin);
    }

    public static boolean hasSeenVoidLesson(Player player) {
        return player != null && player.getPersistentData().getBoolean(VOID_LESSON_TAG);
    }

    public static void markVoidLessonSeen(Player player) {
        if (player != null) {
            player.getPersistentData().putBoolean(VOID_LESSON_TAG, true);
        }
    }

    public static void copy(Player from, Player to) {
        if (from == null || to == null) {
            return;
        }
        CompoundTag source = from.getPersistentData();
        CompoundTag target = to.getPersistentData();
        if (source.contains(WINS_TAG)) {
            target.putInt(WINS_TAG, source.getInt(WINS_TAG));
        }
        if (source.contains(SOLO_TAG)) {
            target.putBoolean(SOLO_TAG, source.getBoolean(SOLO_TAG));
        }
        if (source.getBoolean(DEFEATED_TAG)) {
            target.putBoolean(DEFEATED_TAG, true);
        }
        if (source.getBoolean(VOID_LESSON_TAG)) {
            target.putBoolean(VOID_LESSON_TAG, true);
        }
    }

    public static boolean hasActiveChallenge(Player player) {
        if (player == null || player.level().isClientSide()) {
            return false;
        }
        ActiveChallengeRef ref = ACTIVE_CHALLENGES.get(player.getUUID());
        if (ref == null) {
            return false;
        }
        if (ref.dimension() != null && !player.level().dimension().equals(ref.dimension())) {
            ACTIVE_CHALLENGES.remove(player.getUUID(), ref);
            return false;
        }
        if (ref.bossId() != null && player.level() instanceof ServerLevel serverLevel) {
            Entity boss = serverLevel.getEntity(ref.bossId());
            if (boss == null || boss.isRemoved()) {
                ACTIVE_CHALLENGES.remove(player.getUUID(), ref);
                return false;
            }
        }
        return true;
    }

    public static void markChallengeActive(Player player) {
        if (player != null) {
            markChallengeActive(player, null, player.level().dimension());
        }
    }

    public static void markChallengeActive(Player player, @Nullable UUID bossId, @Nullable ResourceKey<Level> dimension) {
        if (player == null || player.level().isClientSide()) {
            return;
        }
        // 清理旧存档可能遗留的持久化活跃标记，改为纯服务端运行期表。
        player.getPersistentData().remove(ACTIVE_TAG);
        ACTIVE_CHALLENGES.put(player.getUUID(), new ActiveChallengeRef(bossId, dimension));
    }

    public static void clearChallengeActive(@Nullable Player player) {
        if (player == null) {
            return;
        }
        player.getPersistentData().remove(ACTIVE_TAG);
        ACTIVE_CHALLENGES.remove(player.getUUID());
    }

    public static void clearChallengeActive(@Nullable UUID playerId, @Nullable UUID bossId) {
        if (playerId == null) {
            return;
        }
        if (bossId == null) {
            ACTIVE_CHALLENGES.remove(playerId);
            return;
        }
        ACTIVE_CHALLENGES.computeIfPresent(playerId, (ignored, ref) ->
                ref.bossId() == null || bossId.equals(ref.bossId()) ? null : ref);
    }

    public static void clearLegacyPersistedActiveTag(@Nullable Player player) {
        if (player != null) {
            player.getPersistentData().remove(ACTIVE_TAG);
        }
    }

    public static void clearAllActiveChallenges() {
        ACTIVE_CHALLENGES.clear();
    }

}
