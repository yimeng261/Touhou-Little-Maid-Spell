package com.github.yimeng261.maidspell.task;

import com.github.tartaricacid.touhoulittlemaid.compat.gun.common.GunCommonUtil;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.MaidSchedule;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;
import com.github.yimeng261.maidspell.MaidSpellMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(MaidSpellMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SpellCombatGunGameTest {
    private static final ResourceLocation GUN = new ResourceLocation("superbwarfare", "glock_17");
    private static final ResourceLocation AMMO = new ResourceLocation("superbwarfare", "handgun_ammo");

    private SpellCombatGunGameTest() {
    }

    @GameTest(template = "gametest/empty", batch = "spell_gun", timeoutTicks = 220)
    public static void meleeSpellTaskFiresOnlyAfterCoverIsRemoved(GameTestHelper helper) {
        firesOnlyAfterCoverIsRemoved(helper, SpellCombatMeleeTask.UID);
    }

    @GameTest(template = "gametest/empty", batch = "spell_gun", timeoutTicks = 220)
    public static void farSpellTaskFiresOnlyAfterCoverIsRemoved(GameTestHelper helper) {
        firesOnlyAfterCoverIsRemoved(helper, SpellCombatFarTask.UID);
    }

    private static void firesOnlyAfterCoverIsRemoved(GameTestHelper helper, ResourceLocation taskId) {
        if (!ModList.get().isLoaded("superbwarfare")) {
            helper.succeed();
            return;
        }
        Item gun = ForgeRegistries.ITEMS.getValue(GUN);
        Item ammo = ForgeRegistries.ITEMS.getValue(AMMO);
        helper.assertTrue(gun != null && ammo != null, "missing the Superb Warfare test gun or ammo");
        helper.assertTrue(GunCommonUtil.isGun(new ItemStack(gun)), "TLM does not recognize the test gun");

        BlockPos lowerCover = new BlockPos(1, 1, 1);
        BlockPos upperCover = lowerCover.above();
        helper.setBlock(lowerCover, Blocks.STONE);
        helper.setBlock(upperCover, Blocks.STONE);

        EntityMaid maid = new EntityMaid(helper.getLevel());
        maid.moveTo(helper.absolutePos(new BlockPos(0, 1, 1)), -90.0F, 0.0F);
        maid.setNoGravity(true);
        maid.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0D);
        maid.setTask(TaskManager.findTask(taskId).orElseThrow());
        maid.setSchedule(MaidSchedule.ALL);
        maid.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(gun));
        maid.getMaidInv().setStackInSlot(0, new ItemStack(ammo, 64));
        helper.getLevel().addFreshEntity(maid);

        Mob target = helper.spawn(EntityType.HUSK, new BlockPos(3, 1, 1));
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPersistenceRequired();
        maid.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, target);
        float initialHealth = target.getHealth();

        helper.startSequence()
                .thenIdle(70)
                .thenExecute(() -> {
                    helper.assertTrue(target.getHealth() == initialHealth, "target was hit through cover or with a gun melee attack");
                    helper.setBlock(lowerCover, Blocks.AIR);
                    helper.setBlock(upperCover, Blocks.AIR);
                })
                .thenWaitUntil(() -> helper.assertTrue(target.getHealth() < initialHealth, "maid did not shoot after cover was removed"))
                .thenSucceed();
    }
}
