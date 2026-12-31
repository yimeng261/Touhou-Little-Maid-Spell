package com.github.yimeng261.maidspell.stagewright.client;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.client.ClientMaidRemovalGuard;
import com.github.yimeng261.maidspell.stagewright.support.Actors;
import com.github.yimeng261.maidspell.stagewright.support.Logs;
import com.github.yimeng261.maidspell.stagewright.support.Maids;
import com.github.yimeng261.maidspell.stagewright.support.Owners;
import com.github.yimeng261.maidspell.stagewright.support.Players;
import com.github.yimeng261.maidspell.stagewright.support.Stage;
import com.github.yimeng261.maidspell.utils.MaidHardRemovalProtection;
import net.magicterra.stagewright.test.Game;
import net.magicterra.stagewright.test.Player;
import net.magicterra.stagewright.test.Plot;
import net.magicterra.stagewright.test.Requires;
import net.magicterra.stagewright.test.Scene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.github.yimeng261.maidspell.stagewright.support.Checks.NS;

/**
 * 客户端上戴锚定核心的女仆的移除：只在客户端发生的移除（直接 discard、ClientLevel.removeEntity、伪造的移除包）
 * 一律拦下，客户端那只仍接收服务端同步；服务端真正移除女仆（魂符收起、白名单调用者、死亡、换维度）
 * 或玩家离开追踪范围、换维度时，客户端照常移除，不留残影，回来后恰好一只且编号与服务端一致。
 */
@Scene("tlms.integrated")
@DisplayName("锚定核心：客户端移除女仆")
class AnchorClientDiscardTest {
    private static final String ANCHOR = NS + "anchor_core";
    /** 把玩家挪开的水平距离：超出女仆的追踪范围和视距。 */
    private static final int FAR = 320;
    private static final int SYNC_TICKS = 200;

    @DisplayName("客户端对戴锚定核心的女仆调 discard 被拦下，客户端那只仍接收同步，不记拦截日志")
    @Test
    @Requires(Requires.Capability.CLIENT)
    void clientDiscardBlocked(Game game, @Plot.Size(32) @Plot.Centered Plot plot, Player host, TestReporter reporter) {
        Staged s = stage(game, plot, host, reporter, true);
        Stage ctx = s.ctx();
        UUID uuid = s.uuid();
        int logBefore = logSize();
        String result = ClientSide.call(ctx, () -> {
            Entity entity = clientEntity(uuid);
            if (entity == null) {
                return "客户端没有这只女仆";
            }
            entity.discard();
            return "removed=" + entity.isRemoved() + " stillInLevel=" + (clientEntity(uuid) != null);
        });
        ctx.check(result).as("客户端 discard 之后").isEqualTo("removed=false stillInLevel=true");
        ctx.ticks(40);
        ctx.check(ClientSide.call(ctx, () -> clientCount(uuid))).as("40 tick 后客户端这只女仆的数量").isEqualTo(1);
        ctx.check(ctx.get(() -> s.maid().isAlive() && !s.maid().isRemoved())).as("服务端女仆仍在").isTrue();
        Vec3 target = ctx.get(() -> {
            s.maid().teleportTo(s.maid().getX() + 3, s.maid().getY(), s.maid().getZ());
            return s.maid().position();
        });
        ctx.await(100, "客户端那只女仆跟到服务端的新位置", () -> Minecraft.getInstance().submit(() -> {
            Entity entity = clientEntity(uuid);
            return entity != null && entity.position().distanceTo(target) < 0.5;
        }).join());
        List<String> lines = Logs.lines();
        List<String> blocked = lines == null ? List.of() : lines.subList(Math.min(logBefore, lines.size()), lines.size()).stream()
                .filter(line -> line.contains("anchor_core protection") || line.contains("untrusted caller"))
                .toList();
        ctx.check(blocked).as("客户端 discard 期间的拦截日志").isEmpty();
    }

    @DisplayName("客户端 ClientLevel.removeEntity 和服务端并未发出的移除包都被拦下，服务端女仆仍在")
    @Test
    @Requires(Requires.Capability.CLIENT)
    void clientLevelRemovalAndForgedPacketBlocked(Game game, @Plot.Size(32) @Plot.Centered Plot plot, Player host,
                                                  TestReporter reporter) {
        Staged s = stage(game, plot, host, reporter, true);
        Stage ctx = s.ctx();
        UUID uuid = s.uuid();
        int id = s.maid().getId();
        String afterRemoveEntity = ClientSide.call(ctx, () -> {
            Minecraft.getInstance().level.removeEntity(id, Entity.RemovalReason.DISCARDED);
            return clientState(uuid);
        });
        ctx.check(afterRemoveEntity).as("ClientLevel.removeEntity 之后").isEqualTo("count=1 removed=false");
        String afterPacket = ClientSide.call(ctx, () -> {
            Minecraft.getInstance().getConnection().handleRemoveEntities(new ClientboundRemoveEntitiesPacket(id));
            return clientState(uuid);
        });
        ctx.check(afterPacket).as("伪造的移除包之后").isEqualTo("count=1 removed=false");
        ctx.ticks(40);
        ctx.check(ClientSide.call(ctx, () -> clientCount(uuid))).as("40 tick 后客户端这只女仆的数量").isEqualTo(1);
        ctx.check(ctx.get(() -> s.maid().isAlive() && !s.maid().isRemoved())).as("服务端女仆仍在").isTrue();
    }

    @DisplayName("没戴锚定核心的女仆在客户端 discard 后照常从客户端消失")
    @Test
    @Requires(Requires.Capability.CLIENT)
    void unprotectedMaidRemovedOnClient(Game game, @Plot.Size(32) @Plot.Centered Plot plot, Player host,
                                        TestReporter reporter) {
        Staged s = stage(game, plot, host, reporter, false);
        Stage ctx = s.ctx();
        UUID uuid = s.uuid();
        String result = ClientSide.call(ctx, () -> {
            Entity entity = clientEntity(uuid);
            if (entity == null) {
                return "客户端没有这只女仆";
            }
            entity.discard();
            return "removed=" + entity.isRemoved() + " stillInLevel=" + (clientEntity(uuid) != null);
        });
        ctx.check(result).as("客户端 discard 之后").isEqualTo("removed=true stillInLevel=false");
    }

    @DisplayName("锚定女仆被收进魂符后客户端照常移除，不留残影")
    @Test
    @Requires(Requires.Capability.CLIENT)
    void storedInSlabRemovedOnClient(Game game, @Plot.Size(32) @Plot.Centered Plot plot, Player host, TestReporter reporter) {
        Staged s = stage(game, plot, host, reporter, true);
        serverRemovalReachesClient(s, "收进魂符", () -> {
            Players.storeInSlab(s.player(), s.maid());
            s.ctx().check(s.maid().isRemoved()).as("女仆已收进魂符").isTrue();
        });
    }

    @DisplayName("白名单调用者在服务端移除锚定女仆后客户端照常移除，不留残影")
    @Test
    @Requires(Requires.Capability.CLIENT)
    void whitelistedDiscardRemovedOnClient(Game game, @Plot.Size(32) @Plot.Centered Plot plot, Player host,
                                           TestReporter reporter) {
        Staged s = stage(game, plot, host, reporter, true);
        serverRemovalReachesClient(s, "白名单调用者移除", () -> {
            MaidHardRemovalProtection.runAllowingHardRemoval(s.maid()::discard);
            s.ctx().check(s.maid().isRemoved()).as("服务端女仆已移除").isTrue();
        });
    }

    @DisplayName("锚定女仆死亡后客户端照常移除，不留残影")
    @Test
    @Requires(Requires.Capability.CLIENT)
    void deathRemovedOnClient(Game game, @Plot.Size(32) @Plot.Centered Plot plot, Player host, TestReporter reporter) {
        Staged s = stage(game, plot, host, reporter, true);
        serverRemovalReachesClient(s, "死亡", () -> Maids.kill(s.maid()));
    }

    @DisplayName("锚定女仆换到下界后主世界客户端照常移除，不留残影")
    @Test
    @Requires(Requires.Capability.CLIENT)
    void dimensionChangeRemovedOnClient(Game game, @Plot.Size(32) @Plot.Centered Plot plot, Player host,
                                        TestReporter reporter) {
        Staged s = stage(game, plot, host, reporter, true);
        Stage ctx = s.ctx();
        serverRemovalReachesClient(s, "换维度", () -> {
            ServerLevel nether = ctx.server().getLevel(Level.NETHER);
            ChunkPos target = new ChunkPos(new BlockPos(ctx.originX() / 8, 64, ctx.originZ() / 8));
            nether.setChunkForced(target.x, target.z, true);
            ctx.cleanup(() -> nether.setChunkForced(target.x, target.z, false));
            Vec3 pos = new Vec3(target.getMiddleBlockX() + 0.5, 128, target.getMiddleBlockZ() + 0.5);
            Maids.copyToDimension(ctx, s.maid(), nether, pos);
            ctx.check(s.maid().isRemoved()).as("主世界的女仆已移除").isTrue();
        });
    }

    @DisplayName("玩家走出追踪范围后客户端移除锚定女仆，回来后恰好一只且编号与服务端一致")
    @Test
    @Requires(Requires.Capability.CLIENT)
    void hostLeavesTrackingRangeAndReturns(Game game, @Plot.Size(32) @Plot.Centered Plot plot, Player host,
                                           TestReporter reporter) {
        Staged s = stage(game, plot, host, reporter, true);
        leaveAndReturn(s);
    }

    @DisplayName("玩家去下界再回主世界后客户端恰好一只锚定女仆且编号与服务端一致")
    @Test
    @Requires(Requires.Capability.CLIENT)
    void hostDimensionRoundTrip(Game game, @Plot.Size(32) @Plot.Centered Plot plot, Player host, TestReporter reporter) {
        Staged s = stage(game, plot, host, reporter, true);
        Stage ctx = s.ctx();
        UUID uuid = s.uuid();
        ServerPlayer player = s.player();
        ctx.run(() -> {
            ServerLevel nether = ctx.server().getLevel(Level.NETHER);
            // 下界基岩顶上方一格，落点安全
            player.teleportTo(nether, ctx.originX() / 8 + 0.5, 128, ctx.originZ() / 8 + 0.5, Set.of(), 0, 0);
        });
        Players.settled(ctx, player);
        ctx.await(SYNC_TICKS, "客户端进入下界", () -> Minecraft.getInstance().submit(() -> {
            ClientLevel level = Minecraft.getInstance().level;
            return level != null && level.dimension() == Level.NETHER;
        }).join());
        ctx.check(ClientSide.call(ctx, () -> clientCount(uuid))).as("下界客户端里这只女仆的数量").isEqualTo(0);
        ctx.check(ctx.get(() -> s.maid().isAlive() && !s.maid().isRemoved())).as("玩家在下界时服务端女仆仍在").isTrue();
        ctx.run(() -> player.teleportTo(ctx.level(), ctx.originX() + 0.5, ctx.originY(), ctx.originZ() + 0.5, Set.of(), 0, 0));
        Players.settled(ctx, player);
        awaitClientCount(ctx, uuid, 1, SYNC_TICKS);
        ctx.ticks(20);
        checkSingleMatchingServer(s, "回到主世界后");
    }

    @DisplayName("客户端卸下锚定女仆所在区块不移除女仆，服务端重新同步后不出现重复实体")
    @Test
    @Requires(Requires.Capability.CLIENT)
    void clientChunkDropKeepsMaid(Game game, @Plot.Size(32) @Plot.Centered Plot plot, Player host, TestReporter reporter) {
        Staged s = stage(game, plot, host, reporter, true);
        Stage ctx = s.ctx();
        UUID uuid = s.uuid();
        ChunkPos chunk = ctx.get(() -> s.maid().chunkPosition());
        String result = ClientSide.call(ctx, () -> {
            ClientLevel level = Minecraft.getInstance().level;
            level.getChunkSource().drop(chunk);
            return "chunkLoaded=" + level.getChunkSource().hasChunk(chunk.x, chunk.z) + " " + clientState(uuid);
        });
        ctx.check(result).as("客户端卸下区块之后").isEqualTo("chunkLoaded=false count=1 removed=false");
        leaveAndReturn(s);
        ctx.check(ClientSide.call(ctx, () -> Minecraft.getInstance().level.getChunkSource().hasChunk(chunk.x, chunk.z)))
                .as("重新同步后客户端有这个区块").isTrue();
    }

    private record Staged(Stage ctx, ServerPlayer player, EntityMaid maid, UUID uuid) {
    }

    /** 房主身边一只属于房主的女仆，等到客户端恰好看到一只；anchored 时戴锚定核心并等客户端登记受保护。 */
    private static Staged stage(Game game, Plot plot, Player host, TestReporter reporter, boolean anchored) {
        Stage ctx = Stage.flat(game, plot, reporter);
        ServerPlayer player = Players.host(ctx, host);
        ClientSide.awaitIdle(ctx);
        EntityMaid maid = ctx.get(() -> {
            EntityMaid owned = Owners.maid(ctx, player, 3, 0, 0);
            if (anchored) {
                Actors.equipBauble(owned, ANCHOR);
            }
            return owned;
        });
        UUID uuid = maid.getUUID();
        int id = maid.getId();
        awaitClientCount(ctx, uuid, 1, 100);
        if (anchored) {
            ctx.await(100, "客户端登记这只女仆受保护", () -> Minecraft.getInstance().submit(() -> registered(id, uuid)).join());
        }
        ClientSide.awaitIdle(ctx);
        return new Staged(ctx, player, maid, uuid);
    }

    /** 服务端经 removal 移除女仆后，客户端那只消失、不再登记受保护，之后也不会重新出现。 */
    private static void serverRemovalReachesClient(Staged s, String what, Runnable removal) {
        Stage ctx = s.ctx();
        UUID uuid = s.uuid();
        int id = s.maid().getId();
        ctx.run(removal);
        awaitClientCount(ctx, uuid, 0, SYNC_TICKS);
        ctx.check(ClientSide.call(ctx, () -> registered(id, uuid))).as(what + "后客户端仍登记受保护").isFalse();
        ctx.ticks(20);
        ctx.check(ClientSide.call(ctx, () -> clientCount(uuid))).as(what + "后 20 tick 客户端这只女仆的数量").isEqualTo(0);
    }

    /** 房主飞到追踪范围以外：客户端移除女仆、服务端那只仍在；回来后客户端恰好一只且编号与服务端一致。 */
    private static void leaveAndReturn(Staged s) {
        Stage ctx = s.ctx();
        UUID uuid = s.uuid();
        ServerPlayer player = s.player();
        int id = s.maid().getId();
        ctx.run(() -> {
            boolean flying = player.getAbilities().flying;
            ctx.cleanup(() -> {
                player.getAbilities().flying = flying;
                player.onUpdateAbilities();
            });
            // 远处地形未知，悬停飞行免得坠落或掉出世界
            player.setGameMode(GameType.CREATIVE);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(ctx.level(), ctx.originX() + FAR + 0.5, ctx.originY() + 2, ctx.originZ() + 0.5, Set.of(), 0, 0);
        });
        Players.settled(ctx, player);
        awaitClientCount(ctx, uuid, 0, SYNC_TICKS);
        ctx.check(ClientSide.call(ctx, () -> registered(id, uuid))).as("走出追踪范围后客户端仍登记受保护").isFalse();
        ctx.check(ctx.get(() -> s.maid().isAlive() && !s.maid().isRemoved())).as("玩家远离时服务端女仆仍在").isTrue();
        ctx.run(() -> player.teleportTo(ctx.level(), ctx.originX() + 0.5, ctx.originY(), ctx.originZ() + 0.5, Set.of(), 0, 0));
        Players.settled(ctx, player);
        awaitClientCount(ctx, uuid, 1, SYNC_TICKS);
        ctx.ticks(20);
        checkSingleMatchingServer(s, "回到女仆身边后");
    }

    private static void checkSingleMatchingServer(Staged s, String when) {
        Stage ctx = s.ctx();
        UUID uuid = s.uuid();
        int serverId = ctx.get(() -> s.maid().getId());
        ctx.check(ClientSide.call(ctx, () -> clientCount(uuid))).as(when + "客户端这只女仆的数量").isEqualTo(1);
        ctx.check(ClientSide.call(ctx, () -> {
            Entity entity = clientEntity(uuid);
            return entity == null ? -1 : entity.getId();
        })).as(when + "客户端实体编号").isEqualTo(serverId);
        ctx.check(ClientSide.call(ctx, () -> registered(serverId, uuid))).as(when + "客户端登记受保护").isTrue();
    }

    private static void awaitClientCount(Stage ctx, UUID uuid, int expected, int ticks) {
        ctx.await(ticks, "客户端恰有 " + expected + " 只这只女仆",
                () -> Minecraft.getInstance().submit(() -> clientCount(uuid)).join() == expected);
    }

    /** 客户端实体表里这个 UUID 出现的次数：0 以外的多余计数就是重复实体（客户端线程）。 */
    private static int clientCount(UUID uuid) {
        return clientMatches(uuid).size();
    }

    private static Entity clientEntity(UUID uuid) {
        return first(clientMatches(uuid));
    }

    private static Entity first(List<Entity> matches) {
        return matches.isEmpty() ? null : matches.get(0);
    }

    /** 客户端实体表里 UUID 相同的全部实体（客户端线程）。 */
    private static List<Entity> clientMatches(UUID uuid) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return List.of();
        }
        List<Entity> matches = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity.getUUID().equals(uuid)) {
                matches.add(entity);
            }
        }
        return matches;
    }

    private static String clientState(UUID uuid) {
        List<Entity> matches = clientMatches(uuid);
        Entity entity = first(matches);
        return "count=" + matches.size() + " removed=" + (entity == null || entity.isRemoved());
    }

    /** 当前客户端世界是否按编号和 UUID 登记了这只女仆受保护（客户端线程）。 */
    private static boolean registered(int id, UUID uuid) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && ClientMaidRemovalGuard.isTracked(level, id, uuid);
    }

    private static int logSize() {
        List<String> lines = Logs.lines();
        return lines == null ? 0 : lines.size();
    }
}
