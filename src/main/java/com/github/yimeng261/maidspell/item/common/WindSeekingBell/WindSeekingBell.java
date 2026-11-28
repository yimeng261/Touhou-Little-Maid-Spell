package com.github.yimeng261.maidspell.item.common.WindSeekingBell;

import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.Global;
import com.github.yimeng261.maidspell.dimension.*;
import com.github.yimeng261.maidspell.entity.WindSeekingBellEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Nonnull;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 寻风之铃 - 用于前往归隐之地维度并寻找隐世之境
 * 1. 主世界右键：传送到归隐之地
 * 2. 归隐之地右键：搜索隐世之境结构
 * 3. Shift+右键：从归隐之地返回主世界
 */
public class WindSeekingBell extends Item {
    /**
     * 已发起搜索、结果回调还没在主线程处理完的玩家（只在主线程读写）。
     * 搜索完成到回调执行之间再次使用会另起一次搜索并绑定另一座结构，之后扣配额失败，那座结构就没人能领；
     * 同一搜索的重复回调也会再扣一次配额。期间再用铃只提示仍在搜索。
     */
    private static final Set<UUID> AWAITING_RESULT = new HashSet<>();

    /** 停服时回调可能再也不会执行，清掉等待标记，免得同一进程里下次进存档用不了铃。 */
    public static void clearAwaitingResults() {
        AWAITING_RESULT.clear();
    }

    private static final Component NO_STRUCTURE_MESSAGE = Component.translatable(
        "item.touhou_little_maid_spell.wind_seeking_bell.no_structure"
    ).withStyle(ChatFormatting.RED);

    private static final Component CLICK_SUGGEST_MESSAGE = Component.translatable(
        "item.touhou_little_maid_spell.wind_seeking_bell.click_to_suggest"
    ).withStyle(ChatFormatting.YELLOW);

    public WindSeekingBell() {
        super(new Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
    }

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(@Nonnull Level level, @Nonnull Player player, @Nonnull InteractionHand hand) {
        ItemStack itemStack = player.getItemInHand(hand);
        player.startUsingItem(hand);

        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
            if (RetreatTransition.isPending(serverPlayer)) {
                return InteractionResultHolder.success(itemStack);
            }
            BlockPos playerPos = player.blockPosition();

            // Shift+右键：从归隐之地返回主世界
            if (player.isShiftKeyDown() && TheRetreatDimension.isInRetreat(player)) {
                TheRetreatDimension.teleportFromRetreat(serverPlayer);
                player.displayClientMessage(
                    Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell.return_to_overworld")
                            .withStyle(ChatFormatting.GREEN), true);
                return InteractionResultHolder.success(itemStack);
            }

            if (TheRetreatDimension.isInRetreat(player)) {
                // 在归隐之地：搜索隐世之境
                findHiddenRetreat(serverLevel, playerPos, player, itemStack);
            } else {
                // 在主世界：传送到归隐之地
                teleportToRetreat(serverPlayer);
            }

            return InteractionResultHolder.success(itemStack);
        }

        return InteractionResultHolder.pass(itemStack);
    }

    private void teleportToRetreat(ServerPlayer player) {
        if (Config.enablePrivateDimensions) {
            teleportToPrivateRetreat(player);
        } else {
            teleportToSharedRetreat(player);
        }
    }

    private void teleportToPrivateRetreat(ServerPlayer player) {
        MinecraftServer server = player.server;
        ServerLevel retreatLevel = PlayerRetreatManager.getLoadedPlayerRetreat(server, player.getUUID());
        if (retreatLevel == null) {
            ServerLevel source = player.serverLevel();
            UUID playerUUID = player.getUUID();
            PlayerRetreatManager.getOrCreatePlayerRetreatAsync(server, playerUUID).whenComplete((createdLevel, throwable) ->
                    server.execute(() -> {
                        ServerPlayer currentPlayer = server.getPlayerList().getPlayer(playerUUID);
                        if (currentPlayer != player || currentPlayer.level() != source) {
                            return;
                        }

                        if (throwable != null || createdLevel == null) {
                            Global.LOGGER.error("Failed to prepare retreat dimension for player: {}", playerUUID, throwable);
                            currentPlayer.displayClientMessage(
                                    Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell.teleport_failed")
                                            .withStyle(ChatFormatting.RED), true);
                            return;
                        }

                        RetreatTransition.enter(currentPlayer, createdLevel);
                    }));
            return;
        }

        RetreatTransition.enter(player, retreatLevel);
    }

    private void teleportToSharedRetreat(ServerPlayer player) {
        MinecraftServer server = player.server;
        ServerLevel sharedRetreat = PlayerRetreatManager.getLoadedSharedRetreat(server);
        if (sharedRetreat != null) {
            enterSharedRetreat(player, sharedRetreat);
            return;
        }

        ServerLevel source = player.serverLevel();
        UUID playerUUID = player.getUUID();
        PlayerRetreatManager.getOrCreateSharedRetreatAsync(server).whenComplete((createdLevel, throwable) ->
                server.execute(() -> {
                    ServerPlayer currentPlayer = server.getPlayerList().getPlayer(playerUUID);
                    if (currentPlayer != player || currentPlayer.level() != source) {
                        return;
                    }

                    if (throwable != null || createdLevel == null) {
                        Global.LOGGER.error("Failed to prepare shared retreat dimension", throwable);
                        currentPlayer.displayClientMessage(
                                Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell.teleport_failed")
                                        .withStyle(ChatFormatting.RED), true);
                        return;
                    }

                    enterSharedRetreat(currentPlayer, createdLevel);
                }));
    }

    private void enterSharedRetreat(ServerPlayer player, ServerLevel sharedRetreat) {
        RetreatDimensionData data = RetreatDimensionData.get(player.getServer());
        if (data.getDimensionInfo(player.getUUID()) != null) {
            RetreatTransition.enter(player, sharedRetreat);
            return;
        }
        // 登记与配额说明一起在进入提示时做：转场被打断时既不登记也不提示，下次进入仍按首次处理
        RetreatTransition.enter(player, sharedRetreat, arrived -> announceFirstSharedEntry(arrived, sharedRetreat));
    }

    private static void announceFirstSharedEntry(ServerPlayer player, ServerLevel sharedRetreat) {
        RetreatDimensionData data = RetreatDimensionData.get(player.getServer());
        if (data.getDimensionInfo(player.getUUID()) != null) {
            // 转场期间已在别处登记过（例如在归隐之地里先摇了铃），配额说明已由那里给出
            RetreatTransition.announceEntered(player);
            return;
        }

        data.registerDimension(player.getUUID());
        RetreatDimensionData.DimensionInfo entryInfo = data.getDimensionInfo(player.getUUID());
        // 配额限制开启时给予1个配额；关闭时不限制（配额不会被检查）
        if (Config.enableSharedQuotaLimit) {
            entryInfo.structureQuota = 1;
        }
        data.updateAccessTime(player.getUUID());

        // 首次进入先显示配额说明，过一会儿再补上进入提示，两条都能看清
        player.displayClientMessage(
                Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell.first_entry_shared")
                        .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        com.github.yimeng261.maidspell.compat.irons_spellbooks.DelayedServerTasks.scheduleForCaster(
                sharedRetreat, player, 60, () -> {
                    if (data.getDimensionInfo(player.getUUID()) == entryInfo) {
                        RetreatTransition.announceEntered(player);
                    }
                });
    }

    /**
     * 搜索隐世之境结构。
     * 搜索成功后消耗物品；共享模式复用已找到的坐标。
     */
    private void findHiddenRetreat(ServerLevel serverLevel, BlockPos playerPos, Player player, ItemStack itemStack) {
        // 冷却中：防止连续右键重复触发
        if (player.getCooldowns().isOnCooldown(this)) {
            return;
        }
        if (AWAITING_RESULT.contains(player.getUUID())) {
            player.displayClientMessage(
                    Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell.waiting_for_structure")
                            .withStyle(ChatFormatting.YELLOW), true);
            return;
        }

        long searchStartTime = System.currentTimeMillis();

        // 0. 共享模式 + 配额限制：首次使用铃时注册并分配配额（兼容 TP 直接进入维度的情况）
        if (!Config.enablePrivateDimensions && Config.enableSharedQuotaLimit) {
            RetreatDimensionData data = RetreatDimensionData.get(player.getServer());
            RetreatDimensionData.DimensionInfo info = data.getDimensionInfo(player.getUUID());
            if (info == null) {
                data.registerDimension(player.getUUID());
                info = data.getDimensionInfo(player.getUUID());
                info.structureQuota = 1;
                data.updateAccessTime(player.getUUID());

                player.displayClientMessage(
                        Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell.first_entry_shared")
                                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
            }
        }

        // 1. 共享模式 + 配额限制：已找到的结构免费查看
        if (!Config.enablePrivateDimensions && Config.enableSharedQuotaLimit) {
            RetreatDimensionData data = RetreatDimensionData.get(player.getServer());
            BlockPos persistedPos = data.getFoundStructurePos(player.getUUID());
            if (persistedPos != null) {
                ItemStack displayItem = itemStack.copy();
                displayItem.setCount(1);
                consumeItem(player, itemStack);
                player.getCooldowns().addCooldown(this, 20);
                handleSearchResult(serverLevel, playerPos, player, persistedPos,
                        System.currentTimeMillis() - searchStartTime, true, displayItem);
                return;
            }
        }

        // 2. 检查内存缓存
        RetreatManager.CacheResult cacheResult = RetreatManager.checkCache(serverLevel, player.getUUID());
        if (cacheResult.hasCache && !cacheResult.isNegative) {
            ItemStack displayItem = itemStack.copy();
            displayItem.setCount(1);
            consumeItem(player, itemStack);
            player.getCooldowns().addCooldown(this, 20);
            handleSearchResult(serverLevel, playerPos, player, cacheResult.position,
                    System.currentTimeMillis() - searchStartTime, true, displayItem);
            return;
        }

        // 3. 共享模式 + 配额限制：检查配额
        if (!Config.enablePrivateDimensions && Config.enableSharedQuotaLimit) {
            if (!SharedRetreatManager.hasQuota(player.getServer(), player.getUUID())) {
                player.displayClientMessage(
                        Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell.no_quota")
                                .withStyle(ChatFormatting.RED), true);
                return;
            }
        }

        // 4. 提示搜索中
        player.displayClientMessage(
                Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell.waiting_for_structure")
                        .withStyle(ChatFormatting.YELLOW), true);

        // 5. 发起搜索
        UUID playerId = player.getUUID();
        AWAITING_RESULT.add(playerId);
        CompletableFuture<BlockPos> future = RetreatManager.searchStructure(
                serverLevel, playerId, playerPos);

        // 6. 处理结果
        future.thenAccept(result -> {
            long searchTime = System.currentTimeMillis() - searchStartTime;
            serverLevel.getServer().execute(() -> {
                AWAITING_RESULT.remove(playerId);
                if (result != null) {
                    // 共享模式 + 配额限制：消耗配额，失败则中止
                    if (!Config.enablePrivateDimensions && Config.enableSharedQuotaLimit) {
                        if (!SharedRetreatManager.tryConsumeQuota(player.getServer(), player.getUUID())) {
                            player.displayClientMessage(
                                    Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell.no_quota")
                                            .withStyle(ChatFormatting.RED), true);
                            return;
                        }
                        RetreatDimensionData data = RetreatDimensionData.get(player.getServer());
                        data.setFoundStructurePos(player.getUUID(), result);
                    }
                    if (Config.enablePrivateDimensions) {
                        // 私人维度记在主人名下，缺位置时补写，之后以它为搜索中心
                        UUID owner = PlayerRetreatManager.getPrivateDimensionOwner(serverLevel.dimension());
                        if (owner != null) {
                            RetreatDimensionData.get(player.getServer()).markStructureGenerated(owner, result);
                        }
                    }
                    RetreatManager.updateCache(serverLevel, player.getUUID(), result);

                    // 检查玩家手上是否仍持有寻风之铃（异步搜索期间可能已切换物品）
                    ItemStack bell = heldBell(player, itemStack);
                    if (!bell.isEmpty()) {
                        ItemStack displayItem = bell.copy();
                        displayItem.setCount(1);
                        consumeItem(player, bell);
                        player.getCooldowns().addCooldown(WindSeekingBell.this, 20);
                        handleSearchResult(serverLevel, playerPos, player, result, searchTime, true, displayItem);
                    } else {
                        // 铃不在手上：仅展示坐标，不消耗物品，不飞铃
                        handleSearchResult(serverLevel, playerPos, player, result, searchTime, false, ItemStack.EMPTY);
                    }
                    player.sendSystemMessage(Component.translatable(
                            "item.touhou_little_maid_spell.wind_seeking_bell.first_use"
                    ).withStyle(ChatFormatting.LIGHT_PURPLE));
                } else {
                    // 搜索失败：不消耗物品，设置负缓存
                    RetreatManager.updateCache(serverLevel, player.getUUID(), null);
                    handleSearchResult(serverLevel, playerPos, player, null, searchTime, false, ItemStack.EMPTY);
                }
            });
        }).exceptionally(throwable -> {
            serverLevel.getServer().execute(() -> AWAITING_RESULT.remove(playerId));
            Throwable cause = throwable instanceof java.util.concurrent.CompletionException
                    ? throwable.getCause() : throwable;
            if (!(cause instanceof java.util.concurrent.CancellationException)) {
                Global.LOGGER.error("搜索请求异常 - 玩家: {}", player.getName().getString(), throwable);
            }
            return null;
        });
    }

    /**
     * 异步搜索期间发起时那组铃可能已被挪进背包或箱子，扣它就扣错了地方；它仍在手上时扣它，否则扣手上另一组，手上没有铃时返回空。
     */
    private static ItemStack heldBell(Player player, ItemStack original) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (!original.isEmpty() && player.getItemInHand(hand) == original) {
                return original;
            }
        }
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = player.getItemInHand(hand);
            if (held.getItem() instanceof WindSeekingBell) {
                return held;
            }
        }
        return ItemStack.EMPTY;
    }

    private void consumeItem(Player player, ItemStack itemStack) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.awardStat(Stats.ITEM_USED.get(this));
            if (!player.getAbilities().instabuild) {
                itemStack.shrink(1);
            }
        }
    }

    /**
     * 处理搜索结果（展示坐标信息，可选飞行实体）
     *
     * @param launchBell  true = 铃飞出（类似末影之眼）；false = 仅显示坐标
     * @param displayItem 飞行实体使用的显示物品（在消耗前拷贝），launchBell=false 时忽略
     */
    private void handleSearchResult(ServerLevel serverLevel, BlockPos playerPos, Player player,
                                    BlockPos structurePos, long searchTime, boolean launchBell,
                                    ItemStack displayItem) {
        serverLevel.getServer().execute(() -> {
            if (structurePos != null) {
                int height = serverLevel.getChunkSource().getGenerator().getFirstOccupiedHeight(
                    structurePos.getX(), structurePos.getZ(),
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    serverLevel.getChunk(structurePos).getHeightAccessorForGeneration(),
                    serverLevel.getChunkSource().randomState()
                );
                BlockPos structurePosXZ = new BlockPos(structurePos.getX(), 0, structurePos.getZ());
                BlockPos playerPosXZ = new BlockPos(playerPos.getX(), 0, playerPos.getZ());

                if (launchBell) {
                    WindSeekingBellEntity bell = new WindSeekingBellEntity(serverLevel, player);
                    bell.setItem(displayItem);
                    bell.signalTo(structurePosXZ.above(height + 3));
                    serverLevel.addFreshEntity(bell);
                }

                int distance = (int) Math.sqrt(structurePosXZ.distSqr(playerPosXZ));
                String tpCommand = String.format("/tp %f %d %f",
                        structurePos.getX() + 0.5, height + 3, structurePos.getZ() + 0.5);

                Component coordinateMessage = Component.translatable(
                    "item.touhou_little_maid_spell.wind_seeking_bell.found_structure",
                                structurePos.getX(), height, structurePos.getZ(), distance
                ).withStyle(ChatFormatting.GREEN)
                .withStyle(style -> style
                    .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, tpCommand))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, CLICK_SUGGEST_MESSAGE)));

                Component timingMessage = Component.translatable(
                        "item.touhou_little_maid_spell.wind_seeking_bell.search_time", searchTime
                ).withStyle(ChatFormatting.AQUA);

                player.sendSystemMessage(coordinateMessage);
                player.sendSystemMessage(timingMessage);
            } else {
                Component timingMessage = Component.translatable(
                        "item.touhou_little_maid_spell.wind_seeking_bell.search_time", searchTime
                ).withStyle(ChatFormatting.GREEN);
                player.displayClientMessage(NO_STRUCTURE_MESSAGE, true);
                player.sendSystemMessage(timingMessage);
            }
        });
    }

    @Override
    public void appendHoverText(@Nonnull ItemStack stack, @Nonnull Item.TooltipContext context,
                                @Nonnull List<Component> tooltip, @Nonnull TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell.desc1")
            .withStyle(ChatFormatting.LIGHT_PURPLE));
        tooltip.add(Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell.desc2")
            .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell.desc3")
            .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("item.touhou_little_maid_spell.wind_seeking_bell.desc4")
            .withStyle(ChatFormatting.GREEN));
    }

    @Override
    public boolean isFoil(@Nonnull ItemStack stack) {
        return true;
    }
}
