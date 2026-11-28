package com.github.yimeng261.maidspell.dimension;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitEntities;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.item.bauble.dreamCatCrystal.DreamCatCrystalBauble;
import com.github.yimeng261.maidspell.utils.MaidHardRemovalProtection;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.util.UUID;

@GameTestHolder(MaidSpellMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RetreatImprintGameTest {
    private RetreatImprintGameTest() {
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, batch = "retreat_imprint")
    public static void retreatImprintCopiesAndRecovers(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        BlockPos anchor = helper.absolutePos(new BlockPos(1, 1, 1));
        int top = level.getMinBuildHeight();
        for (int x = anchor.getX() - 2; x <= anchor.getX() + 12; x++) {
            for (int z = anchor.getZ() - 2; z <= anchor.getZ() + 4; z++) {
                top = Math.max(top, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z));
            }
        }
        BlockPos origin = anchor.atY(top + 8);
        BlockPos target = origin.east(8);
        BlockPos copiedMaidPosition = target.above();
        BoundingBox sourceBox = new BoundingBox(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + 2, origin.getY() + 3, origin.getZ() + 2);
        BlockPos chosen = sourceBox.getCenter().east(8).atY(origin.getY() - 1);
        BoundingBox area = RetreatImprintTerrain.footprint(sourceBox, chosen);

        // Give the synthetic source and destination the same flat ground without relying on the test world's surface.
        for (int x = origin.getX() - 2; x <= target.getX() + 4; x++) {
            for (int z = origin.getZ() - 2; z <= origin.getZ() + 4; z++) {
                level.setBlockAndUpdate(new BlockPos(x, origin.getY() - 1, z), Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }
        var chestState = Blocks.CHEST.defaultBlockState();
        level.setBlockAndUpdate(origin, chestState);
        ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(origin);
        chest.setItem(3, new ItemStack(Items.DIAMOND, 7));
        // The confirmed copy may overwrite existing containers, water and built blocks.
        level.setBlockAndUpdate(target, chestState);
        ((ChestBlockEntity) level.getBlockEntity(target)).setItem(3, new ItemStack(Items.EMERALD, 4));
        BlockPos water = target.east();
        BlockPos masonry = target.south();
        level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
        level.setBlockAndUpdate(masonry, Blocks.STONE_BRICKS.defaultBlockState());
        EntityMaid sourceMaid = InitEntities.MAID.get().create(level);
        UUID owner = UUID.randomUUID();
        sourceMaid.setTame(true);
        sourceMaid.setOwnerUUID(owner);
        sourceMaid.setNoAi(true);
        sourceMaid.getMaidBauble().setStackInSlot(0, new ItemStack(MaidSpellItems.ANCHOR_CORE.get()));
        sourceMaid.setPos(origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 0.5);
        helper.assertTrue(level.addFreshEntity(sourceMaid), "source maid must spawn");
        sourceMaid.getSchedulePos().setWorkPos(origin);
        sourceMaid.getSchedulePos().setDimension(level.dimension().location());
        var player = new ServerPlayer(level.getServer(), level, new GameProfile(owner, "retreat-imprint-test"));
        var journal = new RetreatImprintJournal(UUID.randomUUID(), area);
        var biomeChunk = new ChunkPos(target);
        int qx = QuartPos.fromBlock(target.getX());
        int qy = QuartPos.fromBlock(target.getY());
        int qz = QuartPos.fromBlock(target.getZ());
        var before = level.getNoiseBiome(qx, qy, qz);
        journal.recordBiome(BlockPos.asLong(qx, qy, qz), before);
        var temp = Files.createTempDirectory("maidspell-imprint-test-");
        var file = temp.resolve("pending.nbt");
        var completion = temp.resolve("imprint.done");
        try {
            var terrain = new RetreatImprintTerrain(level, level, sourceBox, chosen, scanTrees(level, sourceBox));
            terrain.planColumn(target.getX(), target.getZ(), player, journal);
            terrain.planColumn(water.getX(), water.getZ(), player, journal);
            terrain.planColumn(masonry.getX(), masonry.getZ(), player, journal);
            terrain.recordMaids(owner, journal);
            journal.write(file);
            // Simulate a neighbor update changing a block after the plan was captured.
            level.setBlockAndUpdate(masonry, Blocks.CRACKED_STONE_BRICKS.defaultBlockState());
            for (int i = 0; i < journal.size(); i++) {
                journal.applyBlock(level, i);
            }
            for (int i = 0; i < journal.blockEntityCount(); i++) {
                journal.applyBlockEntity(level, i);
            }
            journal.updateBiomes(level, biomeChunk, false);
            helper.assertTrue(level.getEntitiesOfClass(EntityMaid.class, new AABB(copiedMaidPosition).inflate(0.1)).isEmpty(),
                    "terrain, container and biome writes must not spawn maid copies");
            journal.commit(level, completion, terrain.destinationBounds());
            helper.assertTrue(level.getNoiseBiome(qx, qy, qz).is(Biomes.CHERRY_GROVE), "surface biome must be cherry grove");
            helper.assertTrue(level.getBlockEntity(target) instanceof ChestBlockEntity copy
                    && copy.getItem(3).is(Items.DIAMOND) && copy.getItem(3).getCount() == 7, "chest must preserve its inventory");
            helper.assertTrue(level.getBlockState(water).isAir() && level.getBlockState(masonry).isAir(),
                    "water and built blocks in the confirmed write area must be overwritten");
            helper.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new AABB(target).inflate(1)).isEmpty(), "overwritten inventory must not drop items");
            var copies = level.getEntitiesOfClass(EntityMaid.class, new AABB(copiedMaidPosition).inflate(0.1));
            helper.assertTrue(copies.size() == 1, "one maid copy must occupy the translated position");
            EntityMaid maid = copies.get(0);
            helper.assertTrue(owner.equals(maid.getOwnerUUID()) && !sourceMaid.getUUID().equals(maid.getUUID()),
                    "maid copy must preserve its owner and have a new UUID");
            CompoundTag maidTag = maid.saveWithoutId(new CompoundTag());
            helper.assertTrue(NbtUtils.readBlockPos(maidTag.getCompound("MaidSchedulePos").getCompound("Work")).equals(target),
                    "maid work position must be translated");

            var recovery = RetreatImprintJournal.read(file, level);
            recovery.removeMaidCopies(level);
            for (int i = recovery.size() - 1; i >= 0; i--) {
                recovery.restoreBlock(level, i);
            }
            recovery.updateBiomes(level, biomeChunk, true);
            helper.assertTrue(level.getBlockEntity(target) instanceof ChestBlockEntity restored
                    && restored.getItem(3).is(Items.EMERALD) && restored.getItem(3).getCount() == 4,
                    "recovery must restore the overwritten container and its original contents");
            helper.assertTrue(level.getBlockState(water).is(Blocks.WATER) && level.getBlockState(masonry).is(Blocks.STONE_BRICKS),
                    "recovery must restore water and built blocks");
            helper.assertTrue(level.getNoiseBiome(qx, qy, qz).equals(before), "recovery must restore the previous biome");
            helper.assertTrue(level.getEntity(maid.getUUID()) == null, "recovery must remove the copied maid");
            try {
                journal.commit(level, completion, terrain.destinationBounds());
                helper.fail("final commit must fail if its completion marker already exists");
            } catch (FileAlreadyExistsException expected) {
                helper.assertTrue(level.getEntity(maid.getUUID()) == null,
                        "commit failure must immediately remove the anchored maid copy");
            }
            helper.assertTrue(chest.getItem(3).getCount() == 7 && sourceMaid.isAlive(), "source must stay intact");
            helper.succeed();
        } catch (RetreatImprint.Refused refusal) {
            throw new IllegalStateException(refusal.getMessage() + java.util.Arrays.toString(refusal.args)
                    + ", expected level " + chosen.getY() + ", ground "
                    + level.getHeight(Heightmap.Types.WORLD_SURFACE, chosen.getX(), chosen.getZ()));
        } finally {
            journal.removeMaidCopies(level);
            MaidHardRemovalProtection.runAuthorizedRemoval(sourceMaid, sourceMaid::discard);
            Files.deleteIfExists(completion);
            Files.deleteIfExists(file);
            Files.deleteIfExists(temp);
        }
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, batch = "retreat_imprint_trees")
    public static void retreatImprintKeepsBoundaryCherryTrees(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(1, 1, 1)).atY(level.getMaxBuildHeight() - 50);
        BoundingBox core = new BoundingBox(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + 2, origin.getY() + 4, origin.getZ() + 2);
        BlockPos innerTrunk = origin.east(2);
        BlockPos outerTrunk = origin.west(3).south(2);
        BlockPos unrelatedTrunk = origin.west(8).south(2);
        var log = Blocks.CHERRY_LOG.defaultBlockState();
        var branch = log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        var leaves = Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int i = 0; i < 4; i++) {
            level.setBlockAndUpdate(innerTrunk.above(i), log);
            level.setBlockAndUpdate(outerTrunk.above(i), log);
        }
        BlockPos diagonalBranch = innerTrunk.east().above(4);
        BlockPos highCanopy = diagonalBranch.east().above();
        level.setBlockAndUpdate(diagonalBranch, branch);
        level.setBlockAndUpdate(diagonalBranch.east(), leaves);
        level.setBlockAndUpdate(highCanopy, leaves);
        for (int i = 1; i <= 3; i++) {
            level.setBlockAndUpdate(outerTrunk.above(3).east(i), leaves);
        }
        level.setBlockAndUpdate(unrelatedTrunk, log);
        for (int x = -4; x <= 5; x++) {
            for (int z = -2; z <= 4; z++) {
                level.setBlockAndUpdate(origin.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState());
                level.setBlockAndUpdate(origin.offset(x + 48, -1, z), Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }
        BlockPos chosen = core.getCenter().east(48);
        var area = RetreatImprintTerrain.footprint(core, chosen);
        var journal = new RetreatImprintJournal(UUID.randomUUID(), area);
        var terrain = new RetreatImprintTerrain(level, level, core, chosen, scanTrees(level, core));
        var player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "imprint-tree-test"));
        for (int dx = -8; dx <= 5; dx++) {
            for (int dz = 0; dz <= 2; dz++) {
                terrain.planColumn(origin.getX() + 48 + dx, origin.getZ() + dz, player, journal);
            }
        }
        for (int i = 0; i < journal.size(); i++) {
            journal.applyBlock(level, i);
        }
        helper.assertTrue(level.getBlockState(diagonalBranch.east(48)) == branch,
                "the diagonal branch must extend beyond the core with its original axis");
        helper.assertTrue(level.getBlockState(highCanopy.east(48)).is(Blocks.CHERRY_LEAVES),
                "the crown must extend above and outside the core");
        helper.assertTrue(level.getBlockState(outerTrunk.east(48)).is(Blocks.CHERRY_LOG),
                "a tree whose crown intersects the core must keep its outside trunk");
        helper.assertTrue(!level.getBlockState(unrelatedTrunk.east(48)).is(Blocks.CHERRY_LOG),
                "a neighboring tree outside the core must not be added");
        for (int i = journal.size() - 1; i >= 0; i--) {
            journal.restoreBlock(level, i);
        }
        helper.assertTrue(level.getBlockState(highCanopy.east(48)).isAir(),
                "rollback must remove the crown added beyond the core");
        helper.succeed();
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, batch = "retreat_imprint_slopes")
    public static void retreatImprintBlendsSteepTerrainFromCopiedEdge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(1, 1, 1)).south(96).atY(level.getMaxBuildHeight() - 110);
        BoundingBox core = new BoundingBox(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + 12, origin.getY() + 52, origin.getZ() + 12);
        BlockPos chosen = core.getCenter().east(64);
        int ground = origin.getY() - 1;
        int cliffHeight = 44;
        for (int x = -2; x <= 14; x++) {
            for (int z = -RetreatImprintTerrain.PADDING; z <= 14; z++) {
                BlockPos pos = origin.offset(x, -1, z);
                level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
                level.setBlockAndUpdate(pos.east(64), Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }
        for (int x = 0; x <= 12; x++) {
            BlockPos pos = origin.offset(x, -1, 0);
            for (int y = 1; y < cliffHeight; y++) {
                level.setBlockAndUpdate(pos.above(y), Blocks.STONE.defaultBlockState());
            }
            level.setBlockAndUpdate(pos.above(cliffHeight), Blocks.GRASS_BLOCK.defaultBlockState());
        }
        BlockPos edge = origin.east(70).below();
        for (int y = 1; y <= 12; y++) {
            level.setBlockAndUpdate(edge.north(2).above(y), Blocks.OAK_LOG.defaultBlockState());
        }
        var terrain = new RetreatImprintTerrain(level, level, core, chosen, scanTrees(level, core));
        var journal = new RetreatImprintJournal(UUID.randomUUID(), RetreatImprintTerrain.footprint(core, chosen));
        var player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "imprint-slope-test"));
        for (int distance = 0; distance <= RetreatImprintTerrain.PADDING; distance++) {
            BlockPos column = edge.north(distance);
            terrain.planColumn(column.getX(), column.getZ(), player, journal);
        }
        for (int index = 0; index < journal.size(); index++) {
            journal.applyBlock(level, index);
        }
        int copiedEdge = ground + cliffHeight + terrain.destinationBounds().minY() - core.minY();
        for (int distance = 0; distance <= RetreatImprintTerrain.PADDING; distance++) {
            BlockPos column = edge.north(distance);
            int expected = ground + (int) Math.round((copiedEdge - ground) * RetreatImprintTerrain.blendWeight(distance));
            int actual = level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()) - 1;
            helper.assertTrue(actual == expected,
                    "the slope at distance " + distance + " must reach Y=" + expected + ", got " + actual);
        }
        helper.succeed();
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, batch = "retreat_imprint_sites")
    public static void retreatImprintSitesReloadForLocateAndDreamCrystal(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        BlockPos origin = helper.absolutePos(new BlockPos(1, 1, 1));
        BoundingBox bounds = BoundingBox.fromCorners(origin, origin.offset(6, 8, 6));
        BlockPos center = bounds.getCenter();
        var completion = RetreatImprintSites.completion(server, UUID.randomUUID());
        var emptyLegacyMarker = RetreatImprintSites.completion(server, UUID.randomUUID());
        var source = server.createCommandSourceStack().withLevel(level).withPermission(2).withSuppressedOutput()
                .withPosition(Vec3.atBottomCenterOf(center.west(5)));
        try {
            RetreatImprintSites.writeCompletion(completion, bounds);
            Files.createFile(emptyLegacyMarker);
            RetreatImprintSites.unload(server);
            RetreatImprintSites.load(server);
            helper.assertTrue(center.equals(RetreatImprintSites.nearest(level, origin)), "site must reload at its saved center");
            var commands = server.getCommands();
            helper.assertTrue(commands.performPrefixedCommand(source, "locate structure " + MaidSpellMod.MOD_ID + ":hidden_retreat") == 5,
                    "locate must find the closest imprint by structure ID");
            helper.assertTrue(commands.performPrefixedCommand(source, "locate structure #" + MaidSpellMod.MOD_ID + ":hidden_retreat") == 5,
                    "locate must find the closest imprint by structure tag");
            helper.assertTrue(!RetreatImprintSites.contains(server.getLevel(net.minecraft.world.level.Level.NETHER), center),
                    "same coordinates in another dimension must not use the imprint bounds");

            EntityMaid maid = InitEntities.MAID.get().create(level);
            var crystal = new DreamCatCrystalBauble();
            var stack = new ItemStack(MaidSpellItems.DREAM_CAT_CRYSTAL.get());
            maid.tickCount = 23;
            maid.setPos(Vec3.atBottomCenterOf(center));
            crystal.tickWearer(maid, stack);
            helper.assertTrue(stack.getOrCreateTag().getInt(DreamCatCrystalBauble.NBT_INVULNERABLE_TIME) == 40,
                    "the crystal must refresh retreat protection inside the copy");
            maid.setPos(Vec3.atBottomCenterOf(center.atY(bounds.maxY() + 1)));
            maid.tickCount = 43;
            crystal.tickWearer(maid, stack);
            helper.assertTrue(stack.getOrCreateTag().getInt(DreamCatCrystalBauble.NBT_INVULNERABLE_TIME) == 39,
                    "directly above the core the existing timer must count down");
            maid.setPos(Vec3.atBottomCenterOf(new BlockPos(bounds.maxX() + 1, center.getY(), center.getZ())));
            maid.tickCount = 63;
            crystal.tickWearer(maid, stack);
            helper.assertTrue(stack.getOrCreateTag().getInt(DreamCatCrystalBauble.NBT_INVULNERABLE_TIME) == 38,
                    "outside the core the existing timer must count down");
            helper.succeed();
        } finally {
            Files.deleteIfExists(completion);
            Files.deleteIfExists(emptyLegacyMarker);
            RetreatImprintSites.load(server);
        }
    }

    private static RetreatImprintCherryTrees scanTrees(ServerLevel source, BoundingBox core) {
        var trees = new RetreatImprintCherryTrees(source, core, RetreatImprintTerrain.FOUNDATION);
        while (!trees.scan(Long.MAX_VALUE, 128)) {
            // Exercise the same incremental scan that the imprint job uses.
        }
        return trees;
    }

}
