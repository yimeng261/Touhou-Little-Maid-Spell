package com.github.yimeng261.maidspell.winefox;

import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.compat.touhou_little_maid.StellarWitchStarterMaid;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 星之魔女挑战的玩家进度：已击败、挑战进行中、常规胜利次数、专属胜利、是否听过星锚珍珠的教学、已缔结誓约、待发放的誓约信物。
 * 按 UUID 记在主世界存档里，挑战者离线或在别的维度时 Boss 也能记账和收尾。
 * 挑战中标记按 Boss 和维度记录：玩家不在 Boss 所在维度时不算挑战中，记录留到这只 Boss 收场时清除。
 */
@EventBusSubscriber(modid = MaidSpellMod.MOD_ID)
public final class WinefoxChallengeProgress extends SavedData {
    private static final String DATA_NAME = MaidSpellMod.MOD_ID + "_winefox_challenge";

    /** 旧版本写在玩家数据里的标记，读到时搬进存档。 */
    private static final String LEGACY_DEFEATED_TAG = "MaidSpellWinefoxDefeated";
    private static final String LEGACY_ACTIVE_TAG = "MaidSpellWinefoxChallengeActive";

    private final Set<UUID> defeated = new HashSet<>();
    /** 挑战中的玩家 → 这一场的 Boss 与所在维度；旧存档迁入的条目两者都为空，按任意维度、任意 Boss 处理。 */
    private final Map<UUID, ActiveChallenge> active = new HashMap<>();
    /**
     * 挑战者死亡时被清掉的那一场：玩家 → Boss（旧存档条目为空，算作任意 Boss）。
     * Boss 战斗中会每秒补记标记，不挡住的话死亡清除一秒后就被写回；这一场收场时移除。不落盘。
     */
    private final Map<UUID, UUID> forfeited = new HashMap<>();
    /** 玩家以常规手段战胜她的次数。 */
    private final Map<UUID, Integer> wins = new HashMap<>();
    /** 已经完成过「女仆不造成伤害且玩家伤害占比足够」的那场专属胜利的玩家。 */
    private final Set<UUID> soloWins = new HashSet<>();
    /** 已经听过二阶段落败后那段星锚珍珠教学的玩家。 */
    private final Set<UUID> voidLessonSeen = new HashSet<>();
    /** 誓约魂符与蛋糕已经交出、但还没到手的玩家；延迟窗口内下线或停服，重登时补发。 */
    private final Set<UUID> pendingVowCharm = new HashSet<>();
    /** 已经用归星与她缔结誓约的玩家；按玩家记，一位玩家缔约不影响其他玩家的仪式。 */
    private final Set<UUID> vowSealed = new HashSet<>();

    private WinefoxChallengeProgress() {
    }

    private static WinefoxChallengeProgress load(CompoundTag tag, HolderLookup.Provider registries) {
        WinefoxChallengeProgress data = new WinefoxChallengeProgress();
        readUuids(tag.getList("Defeated", Tag.TAG_INT_ARRAY), data.defeated);
        Set<UUID> legacyActive = new HashSet<>();
        readUuids(tag.getList("Active", Tag.TAG_INT_ARRAY), legacyActive);
        legacyActive.forEach(playerId -> data.active.put(playerId, new ActiveChallenge(null, null)));
        // 逐条解码：损坏的条目整条丢弃，维度写坏的条目不能退化成按任意维度判定的旧存档条目
        for (Tag entry : tag.getList("ActiveChallenges", Tag.TAG_COMPOUND)) {
            ActiveChallengeEntry.CODEC.parse(NbtOps.INSTANCE, entry)
                    .ifSuccess(activeEntry -> data.active.put(activeEntry.playerId(), activeEntry.challenge()))
                    .ifError(error -> MaidSpellMod.LOGGER.warn("跳过无法解析的星之魔女挑战中条目 {}：{}", entry, error.message()));
        }
        readUuids(tag.getList("SoloWins", Tag.TAG_INT_ARRAY), data.soloWins);
        readUuids(tag.getList("VoidLessonSeen", Tag.TAG_INT_ARRAY), data.voidLessonSeen);
        readUuids(tag.getList("PendingVowCharm", Tag.TAG_INT_ARRAY), data.pendingVowCharm);
        readUuids(tag.getList("VowSealed", Tag.TAG_INT_ARRAY), data.vowSealed);
        for (Tag entry : tag.getList("Wins", Tag.TAG_COMPOUND)) {
            CompoundTag winEntry = (CompoundTag) entry;
            if (winEntry.contains("Id", Tag.TAG_INT_ARRAY)) {
                data.wins.put(NbtUtils.loadUUID(winEntry.get("Id")), Math.max(0, winEntry.getInt("Count")));
            }
        }
        return data;
    }

    private static WinefoxChallengeProgress get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(WinefoxChallengeProgress::new, WinefoxChallengeProgress::load),
                DATA_NAME);
    }

    public static boolean hasDefeated(ServerPlayer player) {
        WinefoxChallengeProgress data = get(player.server);
        CompoundTag playerData = player.getPersistentData();
        CompoundTag persisted = playerData.getCompound(Player.PERSISTED_NBT_TAG);
        if (playerData.getBoolean(LEGACY_DEFEATED_TAG) || persisted.getBoolean(LEGACY_DEFEATED_TAG)) {
            playerData.remove(LEGACY_DEFEATED_TAG);
            persisted.remove(LEGACY_DEFEATED_TAG);
            data.update(data.defeated, player.getUUID(), true);
        }
        return data.defeated.contains(player.getUUID());
    }

    public static void markDefeated(MinecraftServer server, UUID playerId) {
        WinefoxChallengeProgress data = get(server);
        data.update(data.defeated, playerId, true);
    }

    public static int getWins(MinecraftServer server, UUID playerId) {
        return get(server).wins.getOrDefault(playerId, 0);
    }

    public static boolean hasSoloWin(MinecraftServer server, UUID playerId) {
        return get(server).soloWins.contains(playerId);
    }

    public static void setProgress(MinecraftServer server, UUID playerId, int wins, boolean soloWin) {
        WinefoxChallengeProgress data = get(server);
        int clamped = Math.max(0, wins);
        if (!Integer.valueOf(clamped).equals(data.wins.put(playerId, clamped))) {
            data.setDirty();
        }
        data.update(data.soloWins, playerId, soloWin);
    }

    public static boolean hasSeenVoidLesson(MinecraftServer server, UUID playerId) {
        return get(server).voidLessonSeen.contains(playerId);
    }

    public static void markVoidLessonSeen(MinecraftServer server, UUID playerId) {
        WinefoxChallengeProgress data = get(server);
        data.update(data.voidLessonSeen, playerId, true);
    }

    public static boolean hasSealedVow(MinecraftServer server, UUID playerId) {
        return get(server).vowSealed.contains(playerId);
    }

    public static void markVowSealed(MinecraftServer server, UUID playerId) {
        WinefoxChallengeProgress data = get(server);
        data.update(data.vowSealed, playerId, true);
    }

    public static boolean hasPendingVowCharm(MinecraftServer server, UUID playerId) {
        return get(server).pendingVowCharm.contains(playerId);
    }

    /** 记下待发放的誓约魂符与蛋糕，延迟发放前下线或停服也不会丢。 */
    public static void markPendingVowCharm(MinecraftServer server, UUID playerId) {
        WinefoxChallengeProgress data = get(server);
        data.update(data.pendingVowCharm, playerId, true);
    }

    /** 玩家有未领取的誓约信物时先清标记再发放，不丢也不重复发。 */
    public static boolean deliverPendingVowCharm(ServerPlayer receiver) {
        WinefoxChallengeProgress data = get(receiver.server);
        UUID playerId = receiver.getUUID();
        if (!data.pendingVowCharm.remove(playerId)) {
            return false;
        }
        data.setDirty();
        ItemStack soulCharm = StellarWitchStarterMaid.createSoulCharm(playerId);
        if (!soulCharm.isEmpty()) {
            ItemHandlerHelper.giveItemToPlayer(receiver, soulCharm);
        } else {
            // 模板缺失时给替代信物并提示玩家。
            ItemHandlerHelper.giveItemToPlayer(receiver, new ItemStack(InitItems.SMART_SLAB_EMPTY.get()));
            receiver.displayClientMessage(Component.translatable(
                    "entity.touhou_little_maid_spell.stellar_witch.vow_gift_missing"), false);
        }
        // 蛋糕始终发放；模板缺失时上面的空魂符代替已装魂符。
        ItemHandlerHelper.giveItemToPlayer(receiver, new ItemStack(Items.CAKE));
        receiver.serverLevel().sendParticles(ParticleTypes.END_ROD,
                receiver.getX(), receiver.getY(0.9D), receiver.getZ(),
                16, 0.3D, 0.4D, 0.3D, 0.02D);
        return true;
    }

    /** 玩家在这一场 Boss 所在的维度里才算挑战中；离开该维度时记录保留，回来后照常算挑战中。 */
    public static boolean hasActiveChallenge(ServerPlayer player) {
        // 旧版本的挑战中标记可能因为挑战者离线或换维度而残留，直接丢弃
        player.getPersistentData().remove(LEGACY_ACTIVE_TAG);
        return isActiveIn(get(player.server).active.get(player.getUUID()), player.level().dimension());
    }

    public static boolean hasAnyActiveChallenge(MinecraftServer server) {
        return !get(server).active.isEmpty();
    }

    /** 同 {@link #hasActiveChallenge(ServerPlayer)}，按给定维度判定，供挑战者离线或只知道 UUID 时使用。 */
    public static boolean hasActiveChallenge(ServerLevel level, @Nullable UUID playerId) {
        return playerId != null && isActiveIn(get(level.getServer()).active.get(playerId), level.dimension());
    }

    private static boolean isActiveIn(@Nullable ActiveChallenge challenge, ResourceKey<Level> dimension) {
        return challenge != null && (challenge.dimension() == null || challenge.dimension().equals(dimension));
    }

    public static void markChallengeActive(MinecraftServer server, UUID playerId, UUID bossId, ResourceKey<Level> dimension) {
        WinefoxChallengeProgress data = get(server);
        ActiveChallenge challenge = new ActiveChallenge(bossId, dimension);
        if (!challenge.equals(data.active.put(playerId, challenge))) {
            data.setDirty();
        }
    }

    /**
     * Boss 补记挑战中标记：玩家没有记录、记录来自旧存档、或记录就是这只 Boss 的那一场时写入；
     * 玩家已在和另一只 Boss 挑战、或已在这一场中死亡时不改动。
     */
    public static void restoreChallengeActive(MinecraftServer server, UUID playerId, UUID bossId, ResourceKey<Level> dimension) {
        WinefoxChallengeProgress data = get(server);
        if (data.forfeited.containsKey(playerId)) {
            UUID forfeitedBoss = data.forfeited.get(playerId);
            if (forfeitedBoss == null || forfeitedBoss.equals(bossId)) {
                return;
            }
        }
        ActiveChallenge existing = data.active.get(playerId);
        if (existing == null || existing.belongsTo(bossId)) {
            markChallengeActive(server, playerId, bossId, dimension);
        }
    }

    /**
     * 清除玩家的挑战中标记。传入 bossId 时只清这只 Boss 记下的那一场，旧 Boss 收场不会清掉玩家新开的挑战；
     * 传 null 时无条件清除。
     */
    public static void clearChallengeActive(MinecraftServer server, @Nullable UUID playerId, @Nullable UUID bossId) {
        if (playerId == null) {
            return;
        }
        WinefoxChallengeProgress data = get(server);
        if (bossId != null && data.forfeited.containsKey(playerId)) {
            UUID forfeitedBoss = data.forfeited.get(playerId);
            if (forfeitedBoss == null || forfeitedBoss.equals(bossId)) {
                data.forfeited.remove(playerId);
            }
        }
        ActiveChallenge challenge = data.active.get(playerId);
        if (challenge != null && (bossId == null || challenge.belongsTo(bossId))) {
            data.active.remove(playerId);
            data.setDirty();
        }
    }

    /**
     * 挑战者死亡时清掉自己的挑战中标记，Boss 实体丢失时标记也不会一直卡住短剑配置。
     * 这一场本身仍由 Boss 收场：没有可打的目标 30 秒后判玩家落败，女仆还在打时继续到分出胜负，
     * 收场时再清一次是空操作；这一场的规则开战时已存进 Boss，中途改短剑配置不影响战局。
     * 最低优先级且不接收已取消的事件，被其他模组复活拦下的死亡不算。
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            WinefoxChallengeProgress data = get(player.server);
            ActiveChallenge challenge = data.active.get(player.getUUID());
            if (challenge != null) {
                data.forfeited.put(player.getUUID(), challenge.bossId());
            }
            clearChallengeActive(player.server, player.getUUID(), null);
        }
    }

    private void update(Set<UUID> set, UUID playerId, boolean present) {
        if (present ? set.add(playerId) : set.remove(playerId)) {
            this.setDirty();
        }
    }

    @Override
    public @NotNull CompoundTag save(@NotNull CompoundTag tag, @NotNull HolderLookup.Provider registries) {
        tag.put("Defeated", writeUuids(this.defeated));
        ListTag activeList = new ListTag();
        this.active.forEach((playerId, challenge) -> activeList.add(ActiveChallengeEntry.CODEC
                .encodeStart(NbtOps.INSTANCE, new ActiveChallengeEntry(playerId, challenge)).getOrThrow()));
        tag.put("ActiveChallenges", activeList);
        tag.put("SoloWins", writeUuids(this.soloWins));
        tag.put("VoidLessonSeen", writeUuids(this.voidLessonSeen));
        tag.put("PendingVowCharm", writeUuids(this.pendingVowCharm));
        tag.put("VowSealed", writeUuids(this.vowSealed));
        ListTag winList = new ListTag();
        this.wins.forEach((playerId, count) -> {
            CompoundTag entry = new CompoundTag();
            entry.put("Id", NbtUtils.createUUID(playerId));
            entry.putInt("Count", count);
            winList.add(entry);
        });
        tag.put("Wins", winList);
        return tag;
    }

    private record ActiveChallenge(@Nullable UUID bossId, @Nullable ResourceKey<Level> dimension) {
        // 旧存档的条目没有记下 Boss，算作任何一只 Boss 的那一场
        boolean belongsTo(UUID bossId) {
            return this.bossId == null || this.bossId.equals(bossId);
        }
    }

    /** 存档里的一条挑战中记录；UUID 存为 int 数组，维度存为字符串。 */
    private record ActiveChallengeEntry(UUID playerId, ActiveChallenge challenge) {
        // optionalFieldOf 对字段存在但解析失败的情况返回错误，不会当作缺省
        static final Codec<ActiveChallengeEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("Player").forGetter(ActiveChallengeEntry::playerId),
                UUIDUtil.CODEC.optionalFieldOf("Boss").forGetter(entry -> Optional.ofNullable(entry.challenge().bossId())),
                Level.RESOURCE_KEY_CODEC.optionalFieldOf("Dimension").forGetter(entry -> Optional.ofNullable(entry.challenge().dimension()))
        ).apply(instance, (playerId, bossId, dimension) ->
                new ActiveChallengeEntry(playerId, new ActiveChallenge(bossId.orElse(null), dimension.orElse(null)))));
    }

    private static void readUuids(ListTag list, Set<UUID> out) {
        UUIDUtil.CODEC_SET.parse(NbtOps.INSTANCE, list).resultOrPartial(MaidSpellMod.LOGGER::error).ifPresent(out::addAll);
    }

    private static Tag writeUuids(Set<UUID> uuids) {
        return UUIDUtil.CODEC_SET.encodeStart(NbtOps.INSTANCE, uuids).getOrThrow();
    }
}
