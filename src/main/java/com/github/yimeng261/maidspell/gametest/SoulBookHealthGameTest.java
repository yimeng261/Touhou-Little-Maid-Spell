package com.github.yimeng261.maidspell.gametest;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitEntities;
import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.mixin.accessor.LivingEntityHealthAccessor;
import com.github.yimeng261.maidspell.mixin.accessor.SynchedEntityDataMixin;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Objects;

@GameTestHolder(MaidSpellMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulBookHealthGameTest {
    private SoulBookHealthGameTest() {}

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID)
    public static void soulBookRejectsDirectWritesAndDeath(GameTestHelper helper) throws Throwable {
        EntityMaid maid = createMaid(helper);
        maid.setNoAi(true);
        helper.assertTrue(helper.getLevel().addFreshEntity(maid), "the fixture must enter the level");
        var accessor = LivingEntityHealthAccessor.maidspell$getHealthAccessor();
        var health = healthEntry(maid);
        float before = maid.getHealth();
        DamageSource source = maid.damageSources().magic();
        maid.getCombatTracker().recordDamage(source, before);
        maid.setHealth(0.0F);
        maid.getEntityData().set(accessor, 0.0F, true);
        health.setValue(0.0F);
        health.setValue(Float.NaN);
        maid.setHealth(Float.POSITIVE_INFINITY);
        maid.die(source);
        String baseDeathMethod = FMLEnvironment.production ? "m_6667_" : "die";
        MethodHandles.privateLookupIn(LivingEntity.class, MethodHandles.lookup())
                .findSpecial(LivingEntity.class, baseDeathMethod, MethodType.methodType(void.class, DamageSource.class),
                        LivingEntity.class)
                .invokeExact((LivingEntity) maid, source);
        helper.assertTrue(maid.getHealth() == before && maid.getPose() != Pose.DYING && maid.isAlive(),
                "all direct damage and death paths must leave the protected maid alive");

        int beforeTick = maid.tickCount;
        helper.runAfterDelay(3, () -> {
            try {
                helper.assertTrue(maid.isAlive() && maid.tickCount > beforeTick,
                        "the protected maid must keep ticking after a rejected death");
                maid.getMaidBauble().setStackInSlot(0, ItemStack.EMPTY);
                health.setValue(before - 1.0F);
                helper.assertTrue(maid.getHealth() == before - 1.0F, "removing the book must release the entry guard");
                helper.succeed();
            } finally {
                maid.discard();
            }
        });
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID)
    public static void soulBookAllowsLimitedDamageTotemAndDeath(GameTestHelper helper) {
        EntityMaid maid = createMaid(helper);
        float initial = maid.getHealth();
        DamageSource source = maid.damageSources().magic();
        maid.hurt(source, initial * 2.0F); // Establish the book's existing initial cooldown.
        advancePastSoulBookCooldown(maid);
        maid.hurt(source, initial * 2.0F);
        float cap = maid.getMaxHealth() * (float) Config.soulBookDamageThresholdPercent;
        float reduced = Math.max(0.0F, initial - cap);
        helper.assertTrue(maid.getHealth() == reduced, "real damage must be capped once");
        maid.invulnerableTime = 0;
        maid.hurt(source, initial * 2.0F);
        helper.assertTrue(maid.getHealth() == reduced, "the book's cooldown must block the second hit");

        // Restore the same low-health fixture through the vanilla NBT load site before joining the level.
        CompoundTag tag = maid.saveWithoutId(new CompoundTag());
        tag.putFloat("Health", cap / 2.0F);
        maid.load(tag);
        helper.assertTrue(maid.getHealth() == cap / 2.0F, "load must preserve finite residual health");
        maid.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        advancePastSoulBookCooldown(maid);
        maid.hurt(source, initial * 2.0F);
        helper.assertTrue(maid.getHealth() == 1.0F && maid.getMainHandItem().isEmpty() && maid.isAlive(),
                "the vanilla totem must revive the maid without committing death");
        maid.removeAllEffects();
        maid.setAbsorptionAmount(0.0F);
        advancePastSoulBookCooldown(maid);
        maid.hurt(source, initial * 2.0F);
        helper.assertTrue(maid.getHealth() == 0.0F && maid.getPose() == Pose.DYING,
                "settled lethal damage must enter the normal maid death flow");
        helper.succeed();
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID)
    public static void soulBookPreservesHealthAcrossSaveAndLoad(GameTestHelper helper) {
        EntityMaid maid = createMaid(helper);
        CompoundTag tag = maid.saveWithoutId(new CompoundTag());
        tag.putFloat("Health", 7.0F);
        EntityMaid loaded = Objects.requireNonNull(InitEntities.MAID.get().create(helper.getLevel()));
        loaded.load(tag);
        helper.assertTrue(loaded.getHealth() == 7.0F, "loading must restore health before the baubles are read");
        helper.assertTrue(loaded.getMaidBauble().getStackInSlot(0).is(MaidSpellItems.SOUL_BOOK.get()),
                "the soul book must survive the NBT round trip");
        loaded.setHealth(0.0F);
        helper.assertTrue(loaded.getHealth() == 7.0F, "protection must be active after loading");
        helper.succeed();
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID)
    public static void soulBookScopesWritesAcrossSyncCallbacks(GameTestHelper helper) {
        var maid = new CallbackMaid(helper.getLevel());
        prepareMaid(helper, maid);
        EntityMaid other = createMaid(helper);
        var source = maid.damageSources().magic();
        float before = maid.getHealth();
        float otherBefore = other.getHealth();
        maid.hurt(source, 1.0F);
        advancePastSoulBookCooldown(maid);
        var interrupted = new IllegalStateException("test sync callback failure");
        maid.afterHealthWrite = () -> {
            other.setHealth(0.0F);
            healthEntry(other).setValue(0.0F);
            throw interrupted;
        };
        try {
            maid.hurt(source, 1.0F);
            throw new AssertionError("test callback must run during the authorized write");
        } catch (IllegalStateException ex) {
            if (ex != interrupted) throw ex;
        }
        helper.assertTrue(other.getHealth() == otherBefore, "the write permit must not reach another maid");
        float lastCommittedHealth = maid.getHealth();
        helper.assertTrue(lastCommittedHealth < before, "the write must reach the health entry before notification");
        maid.setHealth(before);
        healthEntry(maid).setValue(lastCommittedHealth);
        helper.assertTrue(maid.getHealth() == before, "an interrupted commit must not allow a later direct write");
        helper.succeed();
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID)
    public static void soulBookAllowsMaxHealthClampAfterBuffRemoval(GameTestHelper helper) {
        EntityMaid maid = createMaid(helper);
        var maxHealth = Objects.requireNonNull(maid.getAttribute(Attributes.MAX_HEALTH));
        var bonusId = java.util.UUID.fromString("6d3b66f2-4a47-4a76-9f6d-b4c57ef73d88");
        float baseMax = maid.getMaxHealth();
        maxHealth.addTransientModifier(new AttributeModifier(bonusId, "test max hp", 20.0D,
                AttributeModifier.Operation.ADDITION));
        maid.setHealth(maid.getMaxHealth());
        helper.assertTrue(maid.getHealth() > baseMax, "boosted maid health must exceed base max health");

        maxHealth.removeModifier(bonusId);
        maid.setHealth(maid.getMaxHealth());
        helper.assertTrue(maid.getHealth() == maid.getMaxHealth(),
                "removing a max-health buff must allow clamping health down to the new max");

        maid.setHealth(maid.getMaxHealth() - 1.0F);
        helper.assertTrue(maid.getHealth() == maid.getMaxHealth(),
                "non-clamp direct health reduction must still be blocked");
        helper.succeed();
    }

    @SuppressWarnings("unchecked")
    private static SynchedEntityData.DataItem<Float> healthEntry(EntityMaid maid) {
        int id = LivingEntityHealthAccessor.maidspell$getHealthAccessor().getId();
        return (SynchedEntityData.DataItem<Float>) ((SynchedEntityDataMixin) maid.getEntityData()).getItemsById().get(id);
    }

    private static EntityMaid createMaid(GameTestHelper helper) {
        EntityMaid maid = Objects.requireNonNull(InitEntities.MAID.get().create(helper.getLevel()));
        prepareMaid(helper, maid);
        return maid;
    }

    private static void prepareMaid(GameTestHelper helper, EntityMaid maid) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        maid.setPos(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
        maid.getMaidBauble().setStackInSlot(0, new ItemStack(MaidSpellItems.SOUL_BOOK.get()));
    }

    private static final class CallbackMaid extends EntityMaid {
        Runnable afterHealthWrite;

        CallbackMaid(Level level) {
            super(level);
        }

        @Override
        public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
            super.onSyncedDataUpdated(accessor);
            if (afterHealthWrite != null && accessor == LivingEntityHealthAccessor.maidspell$getHealthAccessor()) {
                Runnable callback = afterHealthWrite;
                afterHealthWrite = null;
                callback.run();
            }
        }
    }

    private static void advancePastSoulBookCooldown(EntityMaid maid) {
        maid.tickCount += Config.soulBookDamageIntervalThreshold + 1;
        maid.invulnerableTime = 0;
    }
}
