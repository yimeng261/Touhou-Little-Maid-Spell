package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatEntities;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 星之魔女外部位移判定的集成回归测试。
 *
 * <p>与 {@code WinefoxMovementGuardTest}（纯状态机单测）互补：这里验证实体在真实
 * 服务端 tick 里 join 后会被武装、外部入口确实被拒绝、原版 {@code /tp} 静默失败、
 * 以及管理员 {@code tp} 通道仍可用。</p>
 */
@GameTestHolder(MaidSpellMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WinefoxMovementGuardGameTest {
    private WinefoxMovementGuardGameTest() {
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, timeoutTicks = 200)
    public static void rejectsExternalMovementWrites(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MagicalWinefoxBossEntity boss = spawnWitch(helper, level);
        helper.runAfterDelay(2L, () -> {
            helper.assertTrue(boss.maidspell$blocksExternalMovement(),
                "movement guard must be armed after join");
            Vec3 before = boss.position();
            Vec3 beforeDelta = boss.getDeltaMovement();
            boss.setPos(before.x + 3.0D, before.y, before.z);
            boss.moveTo(before.x + 3.0D, before.y, before.z, 0.0F, 0.0F);
            boss.teleportTo(before.x + 3.0D, before.y, before.z);
            boss.setDeltaMovement(1.0D, 1.0D, 1.0D);
            boss.addDeltaMovement(new Vec3(1.0D, 0.0D, 0.0D));
            boss.push(1.0D, 0.0D, 0.0D);
            helper.assertTrue(boss.position().distanceToSqr(before) < 1.0E-6D,
                "external position writes must be rejected");
            helper.assertTrue(boss.getDeltaMovement().distanceToSqr(beforeDelta) < 1.0E-6D,
                "external velocity writes must be rejected");
            helper.succeed();
        });
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, timeoutTicks = 200)
    public static void rejectsRidingInBothDirections(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MagicalWinefoxBossEntity boss = spawnWitch(helper, level);
        helper.runAfterDelay(2L, () -> {
            Boat boat = EntityType.BOAT.create(level);
            Pig pig = EntityType.PIG.create(level);
            if (boat == null || pig == null) {
                helper.fail("could not create boat/pig");
                return;
            }
            boat.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 1, 3))));
            pig.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 1, 3))));
            pig.setNoAi(true);
            level.addFreshEntity(boat);
            level.addFreshEntity(pig);

            helper.assertFalse(boss.startRiding(boat, true),
                "a guarded witch must not mount a vehicle");
            helper.assertFalse(pig.startRiding(boss, true),
                "other entities must not ride a guarded witch");
            helper.assertFalse(boss.isPassenger(), "witch must stay a non-passenger");
            helper.assertFalse(pig.isPassenger(), "the pig must never become her passenger");

            boat.discard();
            pig.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, timeoutTicks = 200)
    public static void silencesVanillaTpButAllowsAdminRelocate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MagicalWinefoxBossEntity boss = spawnWitch(helper, level);
        helper.runAfterDelay(2L, () -> {
            Vec3 before = boss.position();
            MinecraftServer server = level.getServer();
            CommandSourceStack source = server.createCommandSourceStack()
                .withSuppressedOutput()
                .withPermission(4);
            // 用局部坐标 + distance 限定，只命中这一只；批量测试里前面用例的魔女可能还在世界里。
            String selector = String.format(java.util.Locale.ROOT,
                "@e[type=touhou_little_maid_spell:stellar_witch,x=%.2f,y=%.2f,z=%.2f,distance=..16,limit=1]",
                before.x, before.y, before.z);
            int result = server.getCommands().performPrefixedCommand(source,
                "tp " + selector + " ~ ~5 ~");
            helper.assertTrue(result == 0,
                "guarded /tp must fail silently (result 0), got " + result);
            helper.assertTrue(boss.position().distanceToSqr(before) < 1.0E-6D,
                "guarded /tp must not move her");

            BlockPos target = helper.absolutePos(new BlockPos(5, 2, 5));
            Vec3 center = Vec3.atBottomCenterOf(target);
            helper.assertTrue(boss.maidspell$relocateAuthorized(center.x, center.y, center.z),
                "admin relocate must be accepted");
            helper.runAfterDelay(3L, () -> {
                helper.assertTrue(boss.position().distanceToSqr(center) < 1.0D,
                    "seated anchor must follow the relocated home, got " + boss.position());
                helper.succeed();
            });
        });
    }

    private static MagicalWinefoxBossEntity spawnWitch(GameTestHelper helper, ServerLevel level) {
        MagicalWinefoxBossEntity boss = IronsSpellbooksCompatEntities.MAGICAL_WINEFOX_BOSS.get().create(level);
        if (boss == null) {
            throw new IllegalStateException("Could not create the Stellar Witch");
        }
        boss.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
        level.addFreshEntity(boss);
        return boss;
    }
}
