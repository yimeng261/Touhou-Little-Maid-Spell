package com.github.yimeng261.maidspell.gametest;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitEntities;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.mixin.accessor.AnchorEntityCallbackAccessor;
import com.github.yimeng261.maidspell.utils.MaidHardRemovalProtection;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntityTickList;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Map;
import java.util.UUID;

/** Neutral game fixture: these write sites must be discovered and transformed at launch. */
@GameTestHolder(MaidSpellMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AnchorIndexGameTest {
    private AnchorIndexGameTest() {}

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, timeoutTicks = 100)
    public static void protectsRawIndexWrites(GameTestHelper helper) throws Throwable {
        var world = helper.getLevel();
        EntityMaid maid = InitEntities.MAID.get().create(world);
        Entity other = EntityType.PIG.create(world);
        if (maid == null || other == null) throw new IllegalStateException("could not construct fixtures");
        maid.setNoAi(true);
        maid.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
        helper.assertTrue(world.addFreshEntity(maid), "maid must join world");
        MaidHardRemovalProtection.rememberProtected(maid);
        try {
            VarHandle flag = handle(Entity.class, Entity.RemovalReason.class, "removalReason", "f_146795_");
            flag.set(maid, Entity.RemovalReason.KILLED);
            helper.assertTrue(!maid.isRemoved(), "direct assignment must be rejected before it takes effect");
            var removalField = Entity.class.getDeclaredField(flagFieldName());
            var removalLookup = MethodHandles.privateLookupIn(Entity.class, MethodHandles.lookup());
            VarHandle fieldHandle = removalLookup.unreflectVarHandle(removalField);
            fieldHandle.set(maid, Entity.RemovalReason.DISCARDED);
            helper.assertTrue(!maid.isRemoved(), "VarHandle derived from a field must use the same gate");

            EntityLookup<Entity> lookup = new EntityLookup<>();
            lookup.add(maid);
            lookup.add(other);
            VarHandle uuidField = handle(EntityLookup.class, Map.class, "byUuid", "f_156808_");
            @SuppressWarnings("unchecked") Map<UUID, Entity> byUuid = (Map<UUID, Entity>) uuidField.get(lookup);
            byUuid.remove(maid.getUUID());
            byUuid.remove(other.getUUID());
            helper.assertTrue(lookup.getEntity(maid.getUUID()) == maid, "direct UUID map deletion must be rejected");
            helper.assertTrue(lookup.getEntity(other.getUUID()) == null, "unprotected entry must remain writable");
            byUuid.keySet().clear();
            helper.assertTrue(lookup.getEntity(maid.getUUID()) == maid, "deletion through a map view must be rejected");

            EntityTickList tickList = new EntityTickList();
            tickList.add(maid);
            tickList.add(other);
            VarHandle active = handle(EntityTickList.class, Int2ObjectMap.class, "active", "f_156903_");
            VarHandle passive = handle(EntityTickList.class, Int2ObjectMap.class, "passive", "f_156904_");
            @SuppressWarnings("unchecked") Int2ObjectMap<Entity> oldActive = (Int2ObjectMap<Entity>) active.get(tickList);
            @SuppressWarnings("unchecked") Int2ObjectMap<Entity> scratch = (Int2ObjectMap<Entity>) passive.get(tickList);
            tickList.forEach(entity -> {
                if (entity != maid) return;
                scratch.clear();
                active.set(tickList, scratch);
                passive.set(tickList, oldActive);
            });
            helper.assertTrue(tickList.contains(maid), "published table must retain protected entry");
            helper.assertTrue(!tickList.contains(other), "other entries must not be rolled back");
            helper.assertTrue(active.get(tickList) == scratch && passive.get(tickList) == oldActive,
                    "rotation must commit both references");
            helper.assertTrue(world.getEntity(maid.getUUID()) == maid, "authoritative identity must remain unchanged");
        } finally {
            MaidHardRemovalProtection.forgetRegistration(maid);
            maid.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, timeoutTicks = 100)
    public static void protectsMaidLifecycleState(GameTestHelper helper) throws Throwable {
        var world = helper.getLevel();
        var maid = InitEntities.MAID.get().create(world);
        var ordinary = InitEntities.MAID.get().create(world);
        if (maid == null || ordinary == null) throw new IllegalStateException("could not construct maid fixtures");
        maid.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
        maid.getMaidBauble().setStackInSlot(0, new ItemStack(MaidSpellItems.ANCHOR_CORE.get()));
        helper.assertTrue(world.addFreshEntity(maid), "a maid wearing the anchor must still join the world");
        var accessor = (AnchorEntityCallbackAccessor) maid;
        try {
            var attached = accessor.maidspell$levelCallback();
            helper.assertTrue(attached != null && attached != EntityInLevelCallback.NULL, "vanilla must attach a real callback");
            var flag = handle(Entity.class, Entity.RemovalReason.class, "removalReason", "f_146795_");
            flag.set(maid, Entity.RemovalReason.KILLED);
            helper.assertTrue(!maid.isRemoved(), "direct flag writes must fail for a maid wearing the anchor");

            maid.setLevelCallback(EntityInLevelCallback.NULL);
            maid.setLevelCallback(null);
            helper.assertTrue(accessor.maidspell$levelCallback() == attached, "public setter must not detach a live maid");
            var callback = handle(Entity.class, EntityInLevelCallback.class, "levelCallback", "f_146801_");
            callback.set(maid, EntityInLevelCallback.NULL);
            boolean replaced = callback.compareAndSet(maid, attached, null);
            helper.assertTrue(!replaced && accessor.maidspell$levelCallback() == attached, "field setters must keep the original callback");

            var testGoal = new Goal() {
                @Override public boolean canUse() { return false; }
            };
            maid.goalSelector.addGoal(0, testGoal);
            maid.targetSelector.addGoal(0, testGoal);
            int goals = maid.goalSelector.getAvailableGoals().size();
            int targets = maid.targetSelector.getAvailableGoals().size();
            maid.goalSelector.removeAllGoals(goal -> true);
            maid.targetSelector.removeAllGoals(goal -> true);
            helper.assertTrue(maid.goalSelector.getAvailableGoals().size() == goals
                            && maid.targetSelector.getAvailableGoals().size() == targets,
                    "bulk AI cleanup must leave both selectors unchanged");
            maid.goalSelector.removeGoal(testGoal);
            helper.assertTrue(maid.goalSelector.getAvailableGoals().size() == goals - 1,
                    "normal removal of an individual goal must still work");

            ordinary.goalSelector.addGoal(0, testGoal);
            ordinary.goalSelector.removeAllGoals(goal -> true);
            helper.assertTrue(ordinary.goalSelector.getAvailableGoals().isEmpty(), "bulk removal must still work without the anchor");
            helper.assertTrue(world.getEntity(maid.getUUID()) == maid, "the same maid must remain queryable");
        } finally {
            MaidHardRemovalProtection.runAuthorizedRemoval(maid, maid::discard);
            MaidHardRemovalProtection.forgetRegistration(maid);
        }
        helper.assertTrue(maid.isRemoved() && accessor.maidspell$levelCallback() == EntityInLevelCallback.NULL,
                "an authorized removal must still detach the callback");
        helper.succeed();
    }

    static VarHandle handle(Class<?> owner, Class<?> fieldType, String named, String srg) throws ReflectiveOperationException {
        var lookup = MethodHandles.privateLookupIn(owner, MethodHandles.lookup());
        try {
            return lookup.findVarHandle(owner, named, fieldType);
        } catch (NoSuchFieldException ignored) {
            return lookup.findVarHandle(owner, srg, fieldType);
        }
    }

    private static String flagFieldName() {
        try {
            return Entity.class.getDeclaredField("removalReason").getName();
        } catch (NoSuchFieldException ignored) {
            return "f_146795_";
        }
    }
}
