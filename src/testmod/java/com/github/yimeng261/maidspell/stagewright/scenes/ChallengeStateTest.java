package com.github.yimeng261.maidspell.stagewright.scenes;

import com.github.yimeng261.maidspell.stagewright.support.Actors;
import com.github.yimeng261.maidspell.stagewright.support.Owners;
import com.github.yimeng261.maidspell.stagewright.support.Reflect;
import com.github.yimeng261.maidspell.stagewright.support.Stage;
import com.github.yimeng261.maidspell.winefox.WinefoxChallengeProgress;
import com.github.yimeng261.maidspell.winefox.WinefoxVowProgress;
import com.mojang.authlib.GameProfile;
import net.magicterra.stagewright.test.Game;
import net.magicterra.stagewright.test.Plot;
import net.magicterra.stagewright.test.Scene;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.github.yimeng261.maidspell.stagewright.support.Checks.NS;

/**
 * 星之魔女挑战进度记在主世界存档：旧版记在玩家身上的已击败/进行中标记的迁入与清除、挑战者死亡清掉进行中、
 * 挑战中标记按 Boss 所在维度判定并只被同一只 Boss 清除、Boss 读档补记不覆盖另一只 Boss 的挑战、
 * 旧存档条目读档后补全、存档里维度写坏的条目被丢弃、已击败的玩家潜行右键星芒短剑能打开挑战配置。
 */
@DisplayName("星之魔女挑战进度")
@Scene("tlms")
class ChallengeStateTest {
    private static final String LEGACY_DEFEATED = "MaidSpellWinefoxDefeated";
    private static final String LEGACY_ACTIVE = "MaidSpellWinefoxChallengeActive";

    @DisplayName("旧版记在玩家身上的已击败标记迁入主世界存档并从玩家身上清除")
    @Test
    void legacyDefeatedMigrates(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter);
        ctx.run(() -> legacyDefeated(ctx));
    }

    @DisplayName("旧版卡在玩家身上的挑战进行中标记被清除，不算进行中")
    @Test
    void legacyActiveCleared(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter);
        ctx.run(() -> legacyActive(ctx));
    }

    @DisplayName("挑战者死亡后清掉进行中的挑战标记")
    @Test
    void deathClearsActive(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter);
        ctx.run(() -> deathClears(ctx));
    }

    @DisplayName("Boss 在别的维度时玩家不算挑战中，记录保留到同一只 Boss 收场时清除")
    @Test
    void activeChecksDimension(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter);
        ctx.run(() -> otherDimension(ctx));
    }

    @DisplayName("别的 Boss 收场不会清掉玩家这一场的挑战中标记")
    @Test
    void clearMatchesBoss(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter);
        ctx.run(() -> clearByBoss(ctx));
    }

    @DisplayName("Boss 读档补记挑战中标记：不覆盖另一只 Boss 的挑战，同一只 Boss 换维度时跟着更新")
    @Test
    void restoreKeepsOtherBoss(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter);
        ctx.run(() -> restoreByBoss(ctx));
    }

    @DisplayName("旧存档的挑战中条目读档后由 Boss 补全，维度写坏的条目整条丢弃")
    @Test
    void legacyEntryRestored(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter);
        ctx.run(() -> legacyEntryRestore(ctx));
    }

    /** 誓约进度按玩家 UUID 累计：两场常规胜利后专属胜利才生效，旧版实体计数只在玩家无进度时迁入。 */
    @DisplayName("誓约进度按玩家累计，两场常规胜利后专属胜利才生效，旧版计数只在无进度时迁入")
    @Test
    void vowProgressPerPlayer(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter);
        ctx.run(() -> vowProgress(ctx));
    }

    /** 没击败过时打不开；击败后能打开；挑战进行中打不开。 */
    @DisplayName("潜行右键星芒短剑：未击败过和挑战进行中打不开挑战配置，击败后能打开")
    @Test
    void daggerConfigNeedsDefeat(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter);
        ctx.run(() -> daggerConfig(ctx));
    }

    private static FakePlayer freshPlayer(Stage ctx) {
        String name = "TlmsChallenger" + Integer.toHexString(ctx.tick() ^ (int) System.nanoTime());
        return FakePlayerFactory.get(ctx.level(), new GameProfile(UUID.randomUUID(), name));
    }

    private static void legacyDefeated(Stage ctx) {
        FakePlayer player = freshPlayer(ctx);
        CompoundTag persisted = new CompoundTag();
        persisted.putBoolean(LEGACY_DEFEATED, true);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        ctx.check(WinefoxChallengeProgress.hasDefeated(player)).as("旧版已击败标记迁入").isTrue();
        ctx.check(player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).contains(LEGACY_DEFEATED)).as("玩家身上仍留着旧标记").isFalse();
        ctx.check(WinefoxChallengeProgress.hasDefeated(player)).as("迁入后再查仍是已击败").isTrue();
    }

    private static void legacyActive(Stage ctx) {
        FakePlayer player = freshPlayer(ctx);
        player.getPersistentData().putBoolean(LEGACY_ACTIVE, true);
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(player)).as("旧版卡住的挑战进行中").isFalse();
        ctx.check(player.getPersistentData().contains(LEGACY_ACTIVE)).as("玩家身上仍留着旧的进行中标记").isFalse();
    }

    private static void deathClears(Stage ctx) {
        FakePlayer player = freshPlayer(ctx);
        UUID bossId = UUID.randomUUID();
        WinefoxChallengeProgress.markChallengeActive(ctx.server(), player.getUUID(), bossId, player.level().dimension());
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(player)).as("标记后挑战进行中").isTrue();
        CommonHooks.onLivingDeath(player, player.damageSources().generic());
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(player)).as("死亡后挑战进行中").isFalse();
        // Boss 战斗中每秒补记一次标记，死在这一场的挑战者不能被补回
        WinefoxChallengeProgress.restoreChallengeActive(ctx.server(), player.getUUID(), bossId, player.level().dimension());
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(player)).as("死亡后 Boss 补记标记后挑战进行中").isFalse();
        WinefoxChallengeProgress.clearChallengeActive(ctx.server(), player.getUUID(), bossId);
        WinefoxChallengeProgress.markChallengeActive(ctx.server(), player.getUUID(), bossId, player.level().dimension());
        WinefoxChallengeProgress.restoreChallengeActive(ctx.server(), player.getUUID(), bossId, player.level().dimension());
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(player)).as("收场后重新挑战同一只 Boss 时挑战进行中").isTrue();
        WinefoxChallengeProgress.clearChallengeActive(ctx.server(), player.getUUID(), bossId);
    }

    private static void otherDimension(Stage ctx) {
        FakePlayer player = freshPlayer(ctx);
        ResourceKey<Level> bossDimension = player.level().dimension() == Level.NETHER ? Level.END : Level.NETHER;
        ServerLevel bossLevel = ctx.server().getLevel(bossDimension);
        ctx.check(bossLevel).as("Boss 所在维度").isNotNull();
        UUID bossId = UUID.randomUUID();
        WinefoxChallengeProgress.markChallengeActive(ctx.server(), player.getUUID(), bossId, bossDimension);
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(player)).as("不在 Boss 所在维度时挑战进行中").isFalse();
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(bossLevel, player.getUUID())).as("Boss 所在维度里挑战进行中").isTrue();
        WinefoxChallengeProgress.clearChallengeActive(ctx.server(), player.getUUID(), bossId);
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(bossLevel, player.getUUID())).as("Boss 收场后挑战进行中").isFalse();
    }

    private static void clearByBoss(Stage ctx) {
        FakePlayer player = freshPlayer(ctx);
        UUID currentBoss = UUID.randomUUID();
        WinefoxChallengeProgress.markChallengeActive(ctx.server(), player.getUUID(), currentBoss, player.level().dimension());
        WinefoxChallengeProgress.clearChallengeActive(ctx.server(), player.getUUID(), UUID.randomUUID());
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(player)).as("别的 Boss 收场后挑战进行中").isTrue();
        WinefoxChallengeProgress.clearChallengeActive(ctx.server(), player.getUUID(), currentBoss);
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(player)).as("这一场的 Boss 收场后挑战进行中").isFalse();
    }

    private static void restoreByBoss(Stage ctx) {
        FakePlayer player = freshPlayer(ctx);
        ResourceKey<Level> playerDimension = player.level().dimension();
        ServerLevel otherLevel = otherLevel(ctx, playerDimension);
        UUID firstBoss = UUID.randomUUID();
        UUID secondBoss = UUID.randomUUID();
        WinefoxChallengeProgress.markChallengeActive(ctx.server(), player.getUUID(), firstBoss, playerDimension);
        WinefoxChallengeProgress.restoreChallengeActive(ctx.server(), player.getUUID(), secondBoss, otherLevel.dimension());
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(player)).as("另一只 Boss 补记后原维度里挑战进行中").isTrue();
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(otherLevel, player.getUUID())).as("另一只 Boss 补记后它的维度里挑战进行中").isFalse();
        WinefoxChallengeProgress.clearChallengeActive(ctx.server(), player.getUUID(), secondBoss);
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(player)).as("补记失败的 Boss 收场后挑战进行中").isTrue();

        WinefoxChallengeProgress.restoreChallengeActive(ctx.server(), player.getUUID(), firstBoss, otherLevel.dimension());
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(player)).as("同一只 Boss 换维度补记后原维度里挑战进行中").isFalse();
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(otherLevel, player.getUUID())).as("同一只 Boss 换维度补记后新维度里挑战进行中").isTrue();
        WinefoxChallengeProgress.clearChallengeActive(ctx.server(), player.getUUID(), firstBoss);
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(otherLevel, player.getUUID())).as("这一场的 Boss 收场后挑战进行中").isFalse();
    }

    private static void legacyEntryRestore(Stage ctx) {
        FakePlayer player = freshPlayer(ctx);
        ResourceKey<Level> playerDimension = player.level().dimension();
        ServerLevel otherLevel = otherLevel(ctx, playerDimension);
        UUID brokenEntryPlayer = UUID.randomUUID();
        reloadProgress(ctx, player.getUUID(), brokenEntryPlayer);
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(player)).as("旧存档条目在玩家所在维度挑战进行中").isTrue();
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(otherLevel, player.getUUID())).as("旧存档条目在别的维度挑战进行中").isTrue();
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(ctx.level(), brokenEntryPlayer)).as("维度写坏的条目挑战进行中").isFalse();
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(otherLevel, brokenEntryPlayer)).as("维度写坏的条目在别的维度挑战进行中").isFalse();

        UUID bossId = UUID.randomUUID();
        WinefoxChallengeProgress.restoreChallengeActive(ctx.server(), player.getUUID(), bossId, otherLevel.dimension());
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(player)).as("补全后原维度里挑战进行中").isFalse();
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(otherLevel, player.getUUID())).as("补全后 Boss 所在维度里挑战进行中").isTrue();
        WinefoxChallengeProgress.clearChallengeActive(ctx.server(), player.getUUID(), UUID.randomUUID());
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(otherLevel, player.getUUID())).as("补全后别的 Boss 收场时挑战进行中").isTrue();
        WinefoxChallengeProgress.clearChallengeActive(ctx.server(), player.getUUID(), bossId);
        ctx.check(WinefoxChallengeProgress.hasActiveChallenge(otherLevel, player.getUUID())).as("补全的 Boss 收场后挑战进行中").isFalse();
    }

    private static ServerLevel otherLevel(Stage ctx, ResourceKey<Level> dimension) {
        ServerLevel level = ctx.server().getLevel(dimension == Level.NETHER ? Level.END : Level.NETHER);
        ctx.check(level).as("另一个维度").isNotNull();
        return level;
    }

    /**
     * 把当前进度存档写出、追加一条旧版 Active 列表里的玩家和一条维度写坏的 ActiveChallenges 条目，
     * 再走存档读取换回存储，模拟升级后读档。
     */
    private static void reloadProgress(Stage ctx, UUID legacyPlayer, UUID brokenEntryPlayer) {
        MinecraftServer server = ctx.server();
        HolderLookup.Provider registries = server.registryAccess();
        WinefoxChallengeProgress current = Reflect.call(null, WinefoxChallengeProgress.class, "get",
                new Class<?>[]{MinecraftServer.class}, server);
        CompoundTag tag = current.save(new CompoundTag(), registries);
        ListTag legacyActive = new ListTag();
        legacyActive.add(NbtUtils.createUUID(legacyPlayer));
        tag.put("Active", legacyActive);
        CompoundTag brokenEntry = new CompoundTag();
        brokenEntry.putUUID("Player", brokenEntryPlayer);
        brokenEntry.putUUID("Boss", UUID.randomUUID());
        brokenEntry.putString("Dimension", "Not A Dimension!");
        tag.getList("ActiveChallenges", Tag.TAG_COMPOUND).add(brokenEntry);
        WinefoxChallengeProgress reloaded = Reflect.call(null, WinefoxChallengeProgress.class, "load",
                new Class<?>[]{CompoundTag.class, HolderLookup.Provider.class}, tag, registries);
        String dataName = Reflect.field(null, WinefoxChallengeProgress.class, "DATA_NAME");
        server.overworld().getDataStorage().set(dataName, reloaded);
    }

    private static void vowProgress(Stage ctx) {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        WinefoxVowProgress.recordVictory(ctx.server(), first, true);
        ctx.check(WinefoxVowProgress.isReady(ctx.server(), first)).as("只赢一场时专属胜利不生效").isFalse();
        WinefoxVowProgress.recordVictory(ctx.server(), first, false);
        WinefoxVowProgress.recordVictory(ctx.server(), first, true);
        ctx.check(WinefoxChallengeProgress.getWins(ctx.server(), first)).as("累计胜利").isEqualTo(3);
        ctx.check(WinefoxVowProgress.isReady(ctx.server(), first)).as("两场之后的专属胜利").isTrue();
        ctx.check(WinefoxChallengeProgress.getWins(ctx.server(), second)).as("别的玩家不受影响").isEqualTo(0);
        WinefoxVowProgress.migrateLegacy(ctx.server(), second, 2, true);
        ctx.check(WinefoxVowProgress.isReady(ctx.server(), second)).as("旧版计数迁入").isTrue();
        WinefoxVowProgress.migrateLegacy(ctx.server(), first, 0, false);
        WinefoxVowProgress.migrateLegacy(ctx.server(), second, 9, false);
        ctx.check(WinefoxChallengeProgress.getWins(ctx.server(), second)).as("已有进度时不被旧计数覆盖").isEqualTo(2);
    }

    private static void daggerConfig(Stage ctx) {
        ServerPlayer player = Owners.visitor(ctx, "Dagger" + UUID.randomUUID().toString().substring(0, 8), 0, 0, 0);
        player.setShiftKeyDown(true);
        List<String> results = new ArrayList<>();
        results.add("未击败 " + tryOpen(player));
        WinefoxChallengeProgress.markDefeated(ctx.server(), player.getUUID());
        results.add("已击败 " + tryOpen(player));
        UUID bossId = UUID.randomUUID();
        WinefoxChallengeProgress.markChallengeActive(ctx.server(), player.getUUID(), bossId, player.level().dimension());
        results.add("进行中 " + tryOpen(player));
        WinefoxChallengeProgress.clearChallengeActive(ctx.server(), player.getUUID(), bossId);
        player.setShiftKeyDown(false);
        ctx.check(results).as("潜行右键星芒短剑是否打开配置").isEqualTo(List.of("未击败 false", "已击败 true", "进行中 false"));
    }

    private static boolean tryOpen(ServerPlayer player) {
        player.closeContainer();
        ItemStack dagger = Actors.stack(NS + "starglint_dagger");
        player.setItemInHand(InteractionHand.MAIN_HAND, dagger);
        dagger.getItem().use(player.level(), player, InteractionHand.MAIN_HAND);
        boolean opened = player.containerMenu != player.inventoryMenu
                && player.containerMenu.getClass().getSimpleName().contains("WinefoxChallengeConfig");
        player.closeContainer();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        return opened;
    }
}
