package com.github.yimeng261.maidspell.winefox;

import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.github.yimeng261.maidspell.compat.touhou_little_maid.StellarWitchStarterMaid;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.items.ItemHandlerHelper;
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
    public static final String PENDING_VOW_CHARM_TAG = "MaidSpellWinefoxPendingVowCharm";
    public static final String VOW_SEALED_TAG = "MaidSpellWinefoxVowSealed";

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

    public static boolean hasSealedVow(Player player) {
        return player != null && player.getPersistentData().getBoolean(VOW_SEALED_TAG);
    }

    public static void markVowSealed(Player player) {
        if (player != null) {
            player.getPersistentData().putBoolean(VOW_SEALED_TAG, true);
        }
    }

    public static boolean hasPendingVowCharm(Player player) {
        return player != null && player.getPersistentData().getBoolean(PENDING_VOW_CHARM_TAG);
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
        if (source.getBoolean(PENDING_VOW_CHARM_TAG)) {
            target.putBoolean(PENDING_VOW_CHARM_TAG, true);
        }
        if (source.getBoolean(VOW_SEALED_TAG)) {
            target.putBoolean(VOW_SEALED_TAG, true);
        }
    }

    /** 持久化记录待发放的誓约魂符与蛋糕，防止 12 tick 延迟窗口内下线或停服导致永久丢奖。 */
    public static void markPendingVowCharm(Player player) {
        if (player != null) {
            player.getPersistentData().putBoolean(PENDING_VOW_CHARM_TAG, true);
        }
    }

    /** 若玩家存在未领取的誓约信物，清除标记并发放；保证不丢奖也不重复发放。 */
    public static boolean deliverPendingVowCharm(ServerPlayer receiver) {
        if (receiver == null) {
            return false;
        }
        CompoundTag data = receiver.getPersistentData();
        if (!data.getBoolean(PENDING_VOW_CHARM_TAG)) {
            return false;
        }
        data.remove(PENDING_VOW_CHARM_TAG);
        UUID playerId = receiver.getUUID();
        ItemStack soulCharm = StellarWitchStarterMaid.createSoulCharm(playerId);
        if (!soulCharm.isEmpty()) {
            ItemHandlerHelper.giveItemToPlayer(receiver, soulCharm);
        } else {
            ItemHandlerHelper.giveItemToPlayer(receiver, new ItemStack(InitItems.SMART_SLAB_EMPTY.get()));
            receiver.displayClientMessage(Component.translatable(
                    "entity.touhou_little_maid_spell.stellar_witch.vow_gift_missing"), false);
        }
        ItemHandlerHelper.giveItemToPlayer(receiver, new ItemStack(Items.CAKE));
        receiver.serverLevel().sendParticles(ParticleTypes.END_ROD,
                receiver.getX(), receiver.getY(0.9D), receiver.getZ(),
                16, 0.3D, 0.4D, 0.3D, 0.02D);
        return true;
    }

    public static boolean hasAnyActiveChallenge() {
        return !ACTIVE_CHALLENGES.isEmpty();
    }

    public static boolean hasActiveChallenge(@Nullable UUID playerId, @Nullable ResourceKey<Level> dimension) {
        if (playerId == null) {
            return false;
        }
        ActiveChallengeRef ref = ACTIVE_CHALLENGES.get(playerId);
        if (ref == null) {
            return false;
        }
        return ref.dimension() == null || dimension == null || dimension.equals(ref.dimension());
    }

    @Nullable
    public static Entity getActiveChallengeBoss(ServerLevel level, @Nullable UUID playerId) {
        if (level == null || playerId == null) {
            return null;
        }
        ActiveChallengeRef ref = ACTIVE_CHALLENGES.get(playerId);
        if (ref == null) {
            return null;
        }
        if (ref.dimension() != null && !level.dimension().equals(ref.dimension())) {
            return null;
        }
        if (ref.bossId() == null) {
            return null;
        }
        Entity boss = level.getEntity(ref.bossId());
        if (boss == null || boss.isRemoved()) {
            ACTIVE_CHALLENGES.remove(playerId, ref);
            return null;
        }
        return boss;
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
