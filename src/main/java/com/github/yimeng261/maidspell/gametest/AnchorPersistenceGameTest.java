package com.github.yimeng261.maidspell.gametest;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitEntities;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.utils.AnchorCoreProtection;
import com.github.yimeng261.maidspell.utils.MaidHardRemovalProtection;
import it.unimi.dsi.fastutil.longs.LongSortedSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.LevelCallback;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@GameTestHolder(MaidSpellMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AnchorPersistenceGameTest {
    private AnchorPersistenceGameTest() {}

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, timeoutTicks = 100)
    public static void anchoredMaidSurvivesSectionDeletionAndReload(GameTestHelper helper) throws Throwable {
        var level = helper.getLevel();
        EntityMaid maid = InitEntities.MAID.get().create(level);
        if (maid == null) throw new IllegalStateException("could not construct maid fixture");
        UUID uuid = maid.getUUID();
        UUID owner = UUID.randomUUID();
        maid.setOwnerUUID(owner);
        maid.setTame(true);
        maid.getMaidBauble().setStackInSlot(0, new ItemStack(MaidSpellItems.ANCHOR_CORE.get()));
        BlockPos original = helper.absolutePos(new BlockPos(1, 1, 1));
        maid.setPos(original.getX() + 0.5, original.getY(), original.getZ() + 0.5);
        var chunk = new ChunkPos(original);
        var folder = Files.createTempDirectory("maidspell-anchor-persistence-");
        try {
            try (var first = manager(storage(level, folder))) {
                first.updateChunkStatus(chunk, Visibility.TICKING);
                Entity pig = EntityType.PIG.create(level);
                if (pig == null) throw new IllegalStateException("could not construct pig fixture");
                pig.setPos(maid.getX(), maid.getY(), maid.getZ());
                helper.assertTrue(first.addNewEntityWithoutEvent(pig), "ordinary entity must join first");

                @SuppressWarnings("unchecked")
                var sections = (EntitySectionStorage<Entity>) AnchorIndexGameTest.handle(PersistentEntitySectionManager.class,
                        EntitySectionStorage.class, "sectionStorage", "f_157495_").get(first);
                long key = SectionPos.asLong(maid.blockPosition());
                var section = sections.getSection(key);
                @SuppressWarnings("unchecked")
                var entries = (ClassInstanceMultiMap<Entity>) AnchorIndexGameTest.handle(EntitySection.class,
                        ClassInstanceMultiMap.class, "storage", "f_156827_").get(section);
                var listField = AnchorIndexGameTest.handle(ClassInstanceMultiMap.class, List.class, "allInstances", "f_13529_");
                @SuppressWarnings("unchecked")
                var oldAlias = (List<Entity>) listField.get(entries);
                helper.assertTrue(first.addNewEntityWithoutEvent(maid), "maid must join the persistence manager");
                @SuppressWarnings("unchecked")
                var rawList = (List<Entity>) listField.get(entries);
                helper.assertTrue(rawList != oldAlias && rawList.contains(pig), "managed section must retain its current entries with a private backing list");
                oldAlias.clear();
                helper.assertTrue(rawList.contains(pig) && rawList.contains(maid), "stale raw list must not change the active section");
                helper.assertTrue(!rawList.remove(maid), "equipped maid must be protected before registration");
                MaidHardRemovalProtection.rememberProtected(maid);
                maid.setRemoved(Entity.RemovalReason.KILLED);
                helper.assertTrue(!maid.isRemoved(), "hard removal must not set the removal flag");
                var sectionIds = (LongSortedSet) AnchorIndexGameTest.handle(EntitySectionStorage.class,
                        LongSortedSet.class, "sectionIds", "f_156853_").get(sections);
                var callback = (EntityInLevelCallback) AnchorIndexGameTest.handle(Entity.class,
                        EntityInLevelCallback.class, "levelCallback", "f_146801_").get(maid);

                callback.onRemove(Entity.RemovalReason.KILLED);
                helper.assertTrue(!section.remove(maid), "direct section removal must fail");
                helper.assertTrue(!entries.remove(maid), "direct multimap removal must fail");
                helper.assertTrue(!rawList.remove(maid), "direct backing list removal must fail");
                listField.set(entries, new ArrayList<>(rawList));
                helper.assertTrue(listField.get(entries) == rawList, "equivalent replacement must not strip the guard");
                helper.assertTrue(rawList.removeIf(entry -> true), "bulk removal must still remove an ordinary entity");
                helper.assertTrue(rawList.size() == 1 && rawList.get(0) == maid, "bulk removal must retain the same protected entry");
                rawList.subList(0, 1).clear();
                helper.assertTrue(rawList.size() == 1, "sublist clear must retain the protected entry");
                var iterator = rawList.listIterator();
                iterator.next();
                try {
                    iterator.remove();
                    helper.fail("iterator must reject protected removal");
                } catch (UnsupportedOperationException expected) {
                    // A list iterator cannot return false for a failed removal.
                }
                try {
                    Collections.replaceAll(rawList, maid, pig);
                    helper.fail("JDK helper must reject protected replacement");
                } catch (UnsupportedOperationException expected) {
                    // The list itself must reject the operation, including calls originating inside the JDK.
                }
                helper.assertTrue(rawList.size() == 1 && rawList.get(0) == maid,
                        "rejected writes must leave the authoritative list untouched");
                sections.remove(key);
                sectionIds.remove(key);
                helper.assertTrue(first.getEntityGetter().get(uuid) == maid
                                && sections.getExistingSectionsInChunk(chunk.toLong())
                                    .flatMap(EntitySection::getEntities).anyMatch(entry -> entry == maid),
                        "UUID lookup and persistence enumeration must both retain the maid");

                maid.setPos(maid.getX(), maid.getY() + 16, maid.getZ());
                helper.assertTrue(section.getEntities().noneMatch(entry -> entry == maid), "movement must detach the old section entry");
                var movedSection = sections.getSection(SectionPos.asLong(maid.blockPosition()));
                helper.assertTrue(movedSection != null && movedSection.getEntities().anyMatch(entry -> entry == maid),
                        "movement must register the same maid in the new section");
                // Simulate independently corrupted storage with the original UUID/ID still indexed.
                MaidHardRemovalProtection.runAuthorizedRemoval(maid, () -> movedSection.remove(maid));
                helper.assertTrue(movedSection.getEntities().noneMatch(entry -> entry == maid)
                                && first.getEntityGetter().get(uuid) == maid,
                        "fixture must reproduce a live maid missing from the save index");
                sectionIds.remove(SectionPos.asLong(maid.blockPosition()));
                // close() must repair the real save path and flush it to disk.
            } finally {
                MaidHardRemovalProtection.forgetRegistration(maid);
            }

            var disk = storage(level, folder);
            try (var reopened = manager(disk)) {
                reopened.updateChunkStatus(chunk, Visibility.TICKING);
                for (int i = 0; i < 10 && !reopened.areEntitiesLoaded(chunk.toLong()); i++) {
                    disk.flush(false);
                    reopened.tick();
                }
                helper.assertTrue(reopened.areEntitiesLoaded(chunk.toLong()), "reopened manager must finish loading the chunk");
                var restored = reopened.getEntityGetter().get(uuid);
                helper.assertTrue(restored instanceof EntityMaid && restored != maid, "a fresh manager must load the maid from disk");
                var restoredMaid = (EntityMaid) restored;
                helper.assertTrue(owner.equals(restoredMaid.getOwnerUUID()) && AnchorCoreProtection.hasAnchorCore(restoredMaid)
                                && restoredMaid.blockPosition().equals(maid.blockPosition()),
                        "reloaded maid must retain owner, anchor and new position");
                MaidHardRemovalProtection.rememberProtected(restoredMaid);
                try {
                    reopened.updateChunkStatus(chunk, Visibility.HIDDEN);
                    reopened.tick();
                    helper.assertTrue(restoredMaid.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK
                                    && reopened.getEntityGetter().get(uuid) == null,
                            "ordinary chunk unload must detach the protected maid");
                } finally {
                    MaidHardRemovalProtection.forgetRegistration(restoredMaid);
                }
                reopened.updateChunkStatus(chunk, Visibility.TICKING);
                for (int i = 0; i < 10 && !reopened.areEntitiesLoaded(chunk.toLong()); i++) {
                    disk.flush(false);
                    reopened.tick();
                }
                var reloaded = reopened.getEntityGetter().get(uuid);
                helper.assertTrue(reloaded instanceof EntityMaid && reloaded != restoredMaid,
                        "ordinary unload must save a maid that can be loaded again");
                var reloadedMaid = (EntityMaid) reloaded;
                MaidHardRemovalProtection.runAuthorizedRemoval(reloadedMaid, reloadedMaid::discard);
                MaidHardRemovalProtection.forgetRegistration(reloadedMaid);
                helper.assertTrue(reopened.getEntityGetter().get(uuid) == null, "authorized removal must detach the loaded maid");
            }
        } finally {
            try (var files = Files.newDirectoryStream(folder, "r.*.mca")) {
                for (Path file : files) Files.deleteIfExists(file);
            }
            Files.deleteIfExists(folder);
        }
        helper.succeed();
    }

    private static EntityStorage storage(ServerLevel level, Path folder) {
        return new EntityStorage(level, folder, DataFixers.getDataFixer(), true, Runnable::run);
    }

    private static PersistentEntitySectionManager<Entity> manager(EntityStorage storage) {
        return new PersistentEntitySectionManager<>(Entity.class, new LevelCallback<>() {
            @Override public void onCreated(Entity entity) {}
            @Override public void onDestroyed(Entity entity) {}
            @Override public void onTickingStart(Entity entity) {}
            @Override public void onTickingEnd(Entity entity) {}
            @Override public void onTrackingStart(Entity entity) {}
            @Override public void onTrackingEnd(Entity entity) {}
            @Override public void onSectionChange(Entity entity) {}
        }, storage);
    }
}
