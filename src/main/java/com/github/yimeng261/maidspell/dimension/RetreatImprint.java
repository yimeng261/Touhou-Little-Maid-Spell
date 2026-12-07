package com.github.yimeng261.maidspell.dimension;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.compat.touhou_little_maid.HiddenRetreatMaidRegistry;
import com.github.yimeng261.maidspell.item.MaidSpellDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@EventBusSubscriber(modid = MaidSpellMod.MOD_ID)
public final class RetreatImprint {
    private static final ResourceLocation STRUCTURE_ID = ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "hidden_retreat");
    private static final int MAX_SIDE = 320;
    private static final int MAX_VOLUME = 4_000_000;
    private static final int BLOCKS_PER_TICK = 2_048;
    private static final int COLUMNS_PER_TICK = 192;
    private static final long TICK_BUDGET = 5_000_000;
    private static final int CHUNK_BATCH = 4;
    private static final int CONFIRM_DISTANCE = 300;
    private static final int LOAD_TIMEOUT = 20 * 180;
    private static final TicketType<UUID> TICKET = TicketType.create("maidspell_retreat_imprint", Comparator.<UUID>naturalOrder());
    private static Job active;
    private static boolean unableToRecover;
    // 只在服务器主线程读写；只放行 postProbe 自己发出的那个事件，其他模组在处理器里同步发出的连锁破坏、放置照常上锁。
    private static Event probeEvent;

    private RetreatImprint() {
    }

    public static MutableComponent text(String key, Object... args) {
        return Component.translatable("item." + MaidSpellMod.MOD_ID + ".retreat_imprint." + key, args);
    }

    public static void tell(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(text(key, args), false);
    }

    private static MutableComponent winefoxLine(String line) {
        return text("winefox.speaker").withStyle(ChatFormatting.GOLD)
                .append(text("winefox." + line).withStyle(ChatFormatting.WHITE));
    }

    public static void bind(ServerPlayer player, ItemStack stack, BlockPos from) {
        ServerLevel level = player.serverLevel();
        if (!TheRetreatDimension.isRetreatDimension(level.dimension().location())) {
            tell(player, "source_dimension");
            return;
        }
        Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(STRUCTURE_ID);
        StructureStart start = level.structureManager().startsForStructure(new ChunkPos(from), s -> s == structure)
                .stream().filter(StructureStart::isValid).filter(s -> containsXZ(pieceBounds(s), from)).findFirst().orElse(null);
        if (start == null) {
            tell(player, "source_missing");
            return;
        }
        Source source = new Source(level.dimension(), start.getChunkPos(), pieceBounds(start));
        if (!owns(player, source)) {
            tell(player, "source_owner");
            return;
        }
        if (!supported(source.bounds)) {
            tell(player, "too_large");
            return;
        }
        if (Files.exists(RetreatImprintSites.completion(player.server, source.id()))) {
            tell(player, "already");
            return;
        }
        stack.set(MaidSpellDataComponents.RETREAT_IMPRINT_SOURCE, source.write());
        stack.remove(MaidSpellDataComponents.RETREAT_IMPRINT_TARGET);
        tell(player, "bound");
    }

    public static void preview(ServerPlayer player, ItemStack stack, BlockPos chosen) {
        try {
            Source source = checkedSource(player, stack);
            ServerLevel level = player.serverLevel();
            BoundingBox area = RetreatImprintTerrain.footprint(source.bounds, chosen);
            checkWorldBorder(level, area);
            CompoundTag selection = new CompoundTag();
            selection.putLong("Position", chosen.asLong());
            selection.putUUID("Player", player.getUUID());
            stack.set(MaidSpellDataComponents.RETREAT_IMPRINT_TARGET, selection);
            outline(player, level, area);
            player.displayClientMessage(winefoxLine("selected"), false);
            tell(player, "preview", area.minX(), area.minZ(), area.maxX(), area.maxZ());
        } catch (Refused refusal) {
            tell(player, refusal.getMessage(), refusal.args);
        }
    }

    private static void outline(ServerPlayer player, ServerLevel level, BoundingBox area) {
        double y = area.minY() + 1.3;
        for (int x = area.minX(); x <= area.maxX(); x += 6) {
            particle(player, level, x, y, area.minZ());
            particle(player, level, x, y, area.maxZ());
        }
        for (int z = area.minZ(); z <= area.maxZ(); z += 6) {
            particle(player, level, area.minX(), y, z);
            particle(player, level, area.maxX(), y, z);
        }
    }

    private static void particle(ServerPlayer player, ServerLevel level, int x, double y, int z) {
        level.sendParticles(player, ParticleTypes.END_ROD, true, x + 0.5, y, z + 0.5, 1, 0, 0, 0, 0);
    }

    public static void confirm(ServerPlayer player, ItemStack stack) {
        try {
            if (!player.serverLevel().dimension().equals(Level.OVERWORLD)) {
                throw new Refused("target_dimension");
            }
            if (active != null || unableToRecover) {
                throw new Refused("busy");
            }
            Source source = checkedSource(player, stack);
            CompoundTag selected = stack.getOrDefault(MaidSpellDataComponents.RETREAT_IMPRINT_TARGET, new CompoundTag());
            if (!selected.contains("Position", Tag.TAG_LONG) || !selected.hasUUID("Player")
                    || !selected.getUUID("Player").equals(player.getUUID())) {
                throw new Refused("select");
            }
            BlockPos chosen = BlockPos.of(selected.getLong("Position"));
            ServerLevel target = player.serverLevel();
            BoundingBox area = RetreatImprintTerrain.footprint(source.bounds, chosen);
            checkWorldBorder(target, area);
            if (Math.abs(chosen.getX() - player.getBlockX()) > CONFIRM_DISTANCE
                    || Math.abs(chosen.getZ() - player.getBlockZ()) > CONFIRM_DISTANCE) {
                throw new Refused("distance");
            }
            if (!playersOutside(target, area)) {
                throw new Refused("clear_area");
            }
            CompletableFuture<ServerLevel> loading = PlayerRetreatManager.getOrCreateRetreatByKeyAsync(
                    player.server, source.dimension, player.getUUID());
            active = new Job(target, player.getUUID(), source, chosen, area, loading);
            player.displayClientMessage(winefoxLine("start"), false);
        } catch (Refused refusal) {
            tell(player, refusal.getMessage(), refusal.args);
        }
    }

    private static Source checkedSource(ServerPlayer player, ItemStack stack) {
        CompoundTag tag = stack.get(MaidSpellDataComponents.RETREAT_IMPRINT_SOURCE);
        Source source = tag == null ? null : Source.read(tag);
        if (source == null) {
            throw new Refused("unbound");
        }
        if (!owns(player, source)) {
            throw new Refused("source_owner");
        }
        if (Files.exists(RetreatImprintSites.completion(player.server, source.id()))) {
            throw new Refused("already");
        }
        return source;
    }

    private static boolean owns(ServerPlayer player, Source source) {
        if (TheRetreatDimension.getPlayerRetreatDimension(player.getUUID()).equals(source.dimension)) {
            return true;
        }
        if (!TheRetreatDimension.getSharedRetreatDimension().equals(source.dimension)) {
            return false;
        }
        UUID owner = HiddenRetreatMaidRegistry.get(player.server).ownerAt(source.dimension.location(), source.bounds.getCenter());
        return player.getUUID().equals(owner);
    }

    private static BoundingBox pieceBounds(StructureStart start) {
        return BoundingBox.encapsulatingBoxes(start.getPieces().stream().map(piece -> piece.getBoundingBox()).toList()).orElseThrow();
    }

    static boolean supported(BoundingBox box) {
        return box.getXSpan() > 0 && box.getYSpan() > 0 && box.getZSpan() > 0 && box.getXSpan() <= MAX_SIDE
                && box.getZSpan() <= MAX_SIDE && (long) box.getXSpan() * box.getYSpan() * box.getZSpan() <= MAX_VOLUME;
    }

    private static boolean containsXZ(BoundingBox box, BlockPos pos) {
        return box.intersects(pos.getX(), pos.getZ(), pos.getX(), pos.getZ());
    }

    private static boolean playersOutside(ServerLevel level, BoundingBox box) {
        return level.players().stream().noneMatch(player -> !player.isSpectator() && containsXZ(box, player.blockPosition()));
    }

    private static void checkWorldBorder(ServerLevel level, BoundingBox box) {
        if (!level.getWorldBorder().isWithinBounds(box.minX(), box.minZ())
                || !level.getWorldBorder().isWithinBounds(box.maxX() + 0.99, box.maxZ() + 0.99)) {
            throw new Refused("border");
        }
    }

    private static Path pending(MinecraftServer server) {
        return RetreatImprintSites.directory(server).resolve("pending.nbt");
    }

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        RetreatImprintSites.load(server);
        if (!Files.exists(pending(server))) {
            return;
        }
        try {
            RetreatImprintJournal journal = RetreatImprintJournal.read(pending(server), server.overworld());
            if (Files.exists(RetreatImprintSites.completion(server, journal.sourceId))) {
                Files.deleteIfExists(pending(server));
            } else {
                active = new Job(server.overworld(), journal);
            }
        } catch (Exception e) {
            unableToRecover = true;
            MaidSpellMod.LOGGER.error("Unable to load the retreat imprint rollback journal", e);
        }
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        if (active != null && active.server == event.getServer()) {
            // 已落盘的待恢复日志会在这个世界下次启动时回滚。
            active.releaseTickets();
            active = null;
        }
        unableToRecover = false;
        RetreatImprintSites.unload(event.getServer());
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        Job job = active;
        if (job == null || job.server != event.getServer()) {
            return;
        }
        try {
            job.tick();
        } catch (Exception e) {
            if (!(e instanceof Refused)) {
                MaidSpellMod.LOGGER.error("Retreat imprint failed during {}", job.stage, e);
            }
            job.failed(e);
        }
    }

    // 拓境任务进行期间（从确认开始），落点范围拒绝玩家的常规交互。
    private static boolean isLocked(Level level, BlockPos pos) {
        return active != null && active.target == level && containsXZ(active.area, pos);
    }

    // 探测发出的是真实事件，其他模组可能按真实破坏或放置统计。
    static <T extends Event & ICancellableEvent> boolean postProbe(T event) {
        Event previous = probeEvent;
        probeEvent = event;
        try {
            NeoForge.EVENT_BUS.post(event);
        } finally {
            probeEvent = previous;
        }
        return event.isCanceled();
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event != probeEvent && event.getLevel() instanceof Level level && isLocked(level, event.getPos())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event != probeEvent && event.getLevel() instanceof Level level && isLocked(level, event.getPos())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.RightClickBlock event) {
        if (isLocked(event.getLevel(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    static final class Refused extends RuntimeException {
        final Object[] args;

        Refused(String message, Object... args) {
            super(message, null, false, false);
            this.args = args;
        }
    }

    private record Source(ResourceKey<Level> dimension, ChunkPos anchor, BoundingBox bounds) {
        UUID id() {
            return UUID.nameUUIDFromBytes((dimension.location() + "@" + anchor.x + ',' + anchor.z)
                    .getBytes(StandardCharsets.UTF_8));
        }

        CompoundTag write() {
            CompoundTag tag = new CompoundTag();
            tag.putString("Dimension", dimension.location().toString());
            tag.putLong("Anchor", anchor.toLong());
            tag.putIntArray("Bounds", new int[]{bounds.minX(), bounds.minY(), bounds.minZ(), bounds.maxX(), bounds.maxY(), bounds.maxZ()});
            return tag;
        }

        static Source read(CompoundTag tag) {
            ResourceLocation id = ResourceLocation.tryParse(tag.getString("Dimension"));
            int[] box = tag.getIntArray("Bounds");
            if (id == null || !TheRetreatDimension.isRetreatDimension(id) || !tag.contains("Anchor", Tag.TAG_LONG)
                    || box.length != 6 || box[0] > box[3] || box[1] > box[4] || box[2] > box[5]
                    || box[0] < -30_000_000 || box[3] > 30_000_000 || box[2] < -30_000_000 || box[5] > 30_000_000
                    || box[1] < -2048 || box[4] > 2047) {
                return null;
            }
            BoundingBox bounds = new BoundingBox(box[0], box[1], box[2], box[3], box[4], box[5]);
            if (!supported(bounds)) {
                return null;
            }
            ChunkPos anchor = new ChunkPos(tag.getLong("Anchor"));
            if (!bounds.intersects(anchor.getMinBlockX() - 16, anchor.getMinBlockZ() - 16,
                    anchor.getMaxBlockX() + 16, anchor.getMaxBlockZ() + 16)) {
                return null;
            }
            return new Source(ResourceKey.create(Registries.DIMENSION, id), anchor, bounds);
        }
    }

    private enum Stage { LOAD, SCAN_TREES, PLAN, VALIDATE, APPLY, BLOCK_ENTITIES, BIOMES, COMMIT, ROLLBACK, RESTORE_BIOMES }

    private static final class Job {
        private final MinecraftServer server;
        private final ServerLevel target;
        private final UUID playerId;
        private final UUID ticketId = UUID.randomUUID();
        private final Source source;
        private final BlockPos chosen;
        private final BoundingBox area;
        private final CompletableFuture<ServerLevel> loading;
        private final List<ChunkPos> targetChunks;
        private final List<ChunkRequest> requests = new ArrayList<>();
        private int batchStart;
        private ServerLevel origin;
        private RetreatImprintJournal journal;
        private RetreatImprintCherryTrees cherryTrees;
        private RetreatImprintTerrain terrain;
        private Stage stage = Stage.LOAD;
        private boolean durable;
        private boolean recover;
        private int loadTicks;
        private int clearAreaWaitTicks;
        private int chunkCursor;
        private int columnCursor;
        private int applied;
        private int biomeCursor;

        Job(ServerLevel target, UUID playerId, Source source, BlockPos chosen, BoundingBox area,
            CompletableFuture<ServerLevel> loading) {
            this.server = target.getServer();
            this.target = target;
            this.playerId = playerId;
            this.source = source;
            this.chosen = chosen;
            this.area = area;
            this.loading = loading;
            this.targetChunks = chunks(area, 0);
            this.journal = new RetreatImprintJournal(source.id(), area);
        }

        Job(ServerLevel target, RetreatImprintJournal journal) {
            this.server = target.getServer();
            this.target = target;
            this.playerId = null;
            this.source = null;
            this.chosen = null;
            this.area = journal.area;
            this.loading = CompletableFuture.completedFuture(null);
            this.targetChunks = chunks(area, 0);
            this.journal = journal;
            this.durable = true;
            this.recover = true;
            this.applied = journal.size();
            this.biomeCursor = targetChunks.size();
        }

        void tick() throws IOException {
            switch (stage) {
                case LOAD -> load();
                case SCAN_TREES -> scanTrees();
                case PLAN -> plan();
                case VALIDATE -> validate();
                case APPLY -> apply();
                case BLOCK_ENTITIES -> applyBlockEntities();
                case BIOMES -> biomes(false);
                case COMMIT -> commit();
                case ROLLBACK -> rollback();
                case RESTORE_BIOMES -> biomes(true);
            }
        }

        private void load() {
            if (++loadTicks > LOAD_TIMEOUT) {
                throw new Refused("load_failed");
            }
            if (!loading.isDone()) {
                return;
            }
            origin = loading.join();
            if (requests.isEmpty()) {
                if (!recover) {
                    if (origin == null || !origin.dimension().equals(source.dimension)) {
                        throw new Refused("source_missing");
                    }
                    chunks(source.bounds, RetreatImprintCherryTrees.MARGIN).forEach(pos -> requests.add(new ChunkRequest(origin, pos)));
                    if (requests.stream().noneMatch(r -> r.pos.equals(source.anchor))) {
                        requests.add(new ChunkRequest(origin, source.anchor));
                    }
                }
                targetChunks.forEach(pos -> requests.add(new ChunkRequest(target, pos)));
            }
            for (; batchStart < chunkCursor; batchStart++) {
                ChunkRequest request = requests.get(batchStart);
                if (request.level.getChunkSource().getChunkNow(request.pos.x, request.pos.z) == null
                        || !request.level.areEntitiesLoaded(request.pos.toLong())) {
                    return;
                }
            }
            if (chunkCursor < requests.size()) {
                int end = Math.min(requests.size(), chunkCursor + CHUNK_BATCH);
                for (; chunkCursor < end; chunkCursor++) {
                    ChunkRequest request = requests.get(chunkCursor);
                    request.level.getChunkSource().addRegionTicket(TICKET, request.pos, 2, ticketId);
                }
                return;
            }
            if (recover) {
                stage = Stage.ROLLBACK;
                return;
            }
            Structure structure = origin.registryAccess().registryOrThrow(Registries.STRUCTURE).get(STRUCTURE_ID);
            StructureStart start = origin.getChunk(source.anchor.x, source.anchor.z).getStartForStructure(structure);
            if (start == null || !start.isValid() || (!sameBounds(pieceBounds(start), source.bounds)
                    && !sameBounds(start.getBoundingBox(), source.bounds))) {
                throw new Refused("source_missing");
            }
            cherryTrees = new RetreatImprintCherryTrees(origin, source.bounds, RetreatImprintTerrain.FOUNDATION);
            stage = Stage.SCAN_TREES;
            speak("anchor");
        }

        private void scanTrees() {
            if (cherryTrees.scan(System.nanoTime() + TICK_BUDGET, 1024)) {
                terrain = new RetreatImprintTerrain(origin, target, source.bounds, chosen, cherryTrees);
                cherryTrees = null;
                stage = Stage.PLAN;
            }
        }

        private void plan() throws IOException {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player == null || player.serverLevel() != target || !playersOutside(target, area)) {
                throw new Refused("clear_area");
            }
            long deadline = System.nanoTime() + TICK_BUDGET;
            int width = area.getXSpan();
            int total = width * area.getZSpan();
            int end = Math.min(total, columnCursor + COLUMNS_PER_TICK);
            for (; columnCursor < end && System.nanoTime() < deadline; columnCursor++) {
                terrain.planColumn(area.minX() + columnCursor % width, area.minZ() + columnCursor / width, player, journal);
            }
            if (columnCursor < total) {
                return;
            }
            columnCursor = 0;
            stage = Stage.VALIDATE;
            speak("clear");
        }

        private void validate() throws IOException {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player == null || player.serverLevel() != target || !playersOutside(target, area)) {
                throw new Refused("clear_area");
            }
            long deadline = System.nanoTime() + TICK_BUDGET;
            int end = Math.min(journal.size(), columnCursor + BLOCKS_PER_TICK);
            for (; columnCursor < end && System.nanoTime() < deadline; columnCursor++) {
                BlockPos position = journal.position(columnCursor);
                journal.checkPermission(target, player, position, columnCursor);
            }
            if (columnCursor < journal.size()) {
                return;
            }
            checkWorldBorder(target, area);
            terrain.recordMaids(playerId, journal);
            journal.write(pending(server));
            durable = true;
            stage = Stage.APPLY;
            speak("move");
        }

        private static final int SAFE_WAIT_TIMEOUT_TICKS = 20 * 60;

        private boolean undoing() {
            return recover || stage == Stage.ROLLBACK || stage == Stage.RESTORE_BIOMES;
        }

        private boolean safeToWrite() {
            if (playersOutside(target, area)) {
                // 回滚与恢复阶段累计计时：玩家进出落点不会让已到期的超时重新开始
                if (!undoing()) {
                    clearAreaWaitTicks = 0;
                }
                return true;
            }
            if (clearAreaWaitTicks < SAFE_WAIT_TIMEOUT_TICKS && ++clearAreaWaitTicks % 100 == 1) {
                message("clear_area");
            }
            if (clearAreaWaitTicks < SAFE_WAIT_TIMEOUT_TICKS) {
                return false;
            }
            // 回滚与恢复不能被留在落点内的玩家无限阻塞：超时后不再等待，一直推进到回滚结束
            if (undoing()) {
                return true;
            }
            clearAreaWaitTicks = 0;
            throw new Refused("clear_area");
        }

        private void apply() {
            if (!safeToWrite()) {
                return;
            }
            long deadline = System.nanoTime() + TICK_BUDGET;
            int end = Math.min(journal.size(), applied + BLOCKS_PER_TICK);
            for (; applied < end && System.nanoTime() < deadline; applied++) {
                try {
                    journal.applyBlock(target, applied);
                } catch (RuntimeException e) {
                    // applyBlock 可能已清空这一格的容器，回滚要把它也覆盖进去。
                    applied++;
                    throw e;
                }
            }
            if (applied == journal.size()) {
                columnCursor = 0;
                stage = Stage.BLOCK_ENTITIES;
            }
        }

        private void applyBlockEntities() {
            if (!safeToWrite()) {
                return;
            }
            long deadline = System.nanoTime() + TICK_BUDGET;
            int end = Math.min(journal.blockEntityCount(), columnCursor + BLOCKS_PER_TICK);
            for (; columnCursor < end && System.nanoTime() < deadline; columnCursor++) {
                journal.applyBlockEntity(target, columnCursor);
            }
            if (columnCursor == journal.blockEntityCount()) {
                stage = Stage.BIOMES;
            }
        }

        private void rollback() {
            journal.removeMaidCopies(target);
            if (!safeToWrite()) {
                return;
            }
            long deadline = System.nanoTime() + TICK_BUDGET;
            int end = Math.max(0, applied - BLOCKS_PER_TICK);
            while (applied > end && System.nanoTime() < deadline) {
                journal.restoreBlock(target, applied - 1);
                applied--;
            }
            if (applied == 0) {
                stage = Stage.RESTORE_BIOMES;
            }
        }

        private void biomes(boolean undo) throws IOException {
            if (!safeToWrite()) {
                return;
            }
            int count = 0;
            List<ChunkAccess> synced = new ArrayList<>();
            while (count++ < CHUNK_BATCH && (undo ? biomeCursor > 0 : biomeCursor < targetChunks.size())) {
                ChunkPos pos = targetChunks.get(undo ? biomeCursor - 1 : biomeCursor);
                if (journal.updateBiomes(target, pos, undo)) {
                    synced.add(target.getChunk(pos.x, pos.z));
                }
                biomeCursor += undo ? -1 : 1;
            }
            if (!synced.isEmpty()) {
                target.getChunkSource().chunkMap.resendBiomesForChunks(synced);
            }
            if (undo && biomeCursor == 0) {
                target.save(null, true, false);
                Files.deleteIfExists(pending(server));
                message("rolled_back");
                finish();
            } else if (!undo && biomeCursor == targetChunks.size()) {
                stage = Stage.COMMIT;
            }
        }

        private void commit() throws IOException {
            if (!safeToWrite()) {
                return;
            }
            BoundingBox bounds = terrain.destinationBounds();
            journal.commit(target, RetreatImprintSites.completion(server, journal.sourceId), bounds);
            durable = false;
            RetreatImprintSites.remember(target, journal.sourceId, bounds);
            try {
                Files.deleteIfExists(pending(server));
            } catch (IOException e) {
                MaidSpellMod.LOGGER.warn("Committed retreat imprint journal could not be removed", e);
            }
            speak("settle");
            message("finished");
            finish();
        }

        private void failed(Exception e) {
            if (!durable) {
                reportFailure(e);
                finish();
            } else if (undoing()) {
                unableToRecover = true;
                message("recovery_failed");
                finish();
            } else {
                reportFailure(e);
                stage = Stage.ROLLBACK;
            }
        }

        private void reportFailure(Exception e) {
            if (e instanceof Refused refusal) {
                message(refusal.getMessage(), refusal.args);
            } else {
                message("failed");
            }
        }

        private void message(String key, Object... args) {
            if (playerId != null) {
                ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                if (player != null) {
                    tell(player, key, args);
                }
            }
        }

        private void speak(String line) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) {
                player.displayClientMessage(winefoxLine(line), false);
            }
        }

        private void finish() {
            releaseTickets();
            active = null;
        }

        void releaseTickets() {
            for (int i = 0; i < chunkCursor; i++) {
                ChunkRequest request = requests.get(i);
                request.level.getChunkSource().removeRegionTicket(TICKET, request.pos, 2, ticketId);
            }
        }

        private static List<ChunkPos> chunks(BoundingBox bounds, int margin) {
            return ChunkPos.rangeClosed(new ChunkPos((bounds.minX() - margin) >> 4, (bounds.minZ() - margin) >> 4),
                    new ChunkPos((bounds.maxX() + margin) >> 4, (bounds.maxZ() + margin) >> 4)).toList();
        }

        private static boolean sameBounds(BoundingBox first, BoundingBox second) {
            return first.minX() == second.minX() && first.minY() == second.minY() && first.minZ() == second.minZ()
                    && first.maxX() == second.maxX() && first.maxY() == second.maxY() && first.maxZ() == second.maxZ();
        }
    }

    private record ChunkRequest(ServerLevel level, ChunkPos pos) {
    }
}
