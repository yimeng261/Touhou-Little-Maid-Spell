package com.github.yimeng261.maidspell.stagewright.scenes;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.MaidSchedule;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.spell.manager.SpellBookManager;
import com.github.yimeng261.maidspell.stagewright.support.Actors;
import com.github.yimeng261.maidspell.stagewright.support.Owners;
import com.github.yimeng261.maidspell.stagewright.support.SpellItemFixtures;
import com.github.yimeng261.maidspell.stagewright.support.Stage;
import com.github.yimeng261.maidspell.task.SpellCombatFarTask;
import net.magicterra.stagewright.test.Game;
import net.magicterra.stagewright.test.Plot;
import net.magicterra.stagewright.test.Scene;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;

import java.util.Arrays;

/** 不装 Spell Engine（只装车万女仆的场景）：本模组照常加载，适配器的提供者与条件 mixin 都不出现。 */
@DisplayName("Spell Engine 适配器：不装 Spell Engine")
@Scene("tlms.minimal")
class SpellEngineAbsentTest {
    @DisplayName("没有 Spell Engine 的提供者，女仆没有被加上施法者接口，同步附件照常注册，女仆能进入法术战斗而不出错")
    @Test
    void loadsWithoutSpellEngine(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        Mob[] enemy = new Mob[1];
        EntityMaid maid = ctx.get(() -> {
            ctx.check(ModList.get().isLoaded("spell_engine")).as("本场景装了 Spell Engine").isFalse();
            ctx.check(ModList.get().isLoaded(MaidSpellMod.MOD_ID)).as("本模组已加载").isTrue();
            ctx.check(SpellBookManager.getProvider("spell_engine")).as("Spell Engine 的提供者").isNull();
            ctx.check(Arrays.stream(EntityMaid.class.getInterfaces()).map(Class::getName)
                    .anyMatch(name -> name.startsWith("net.spell_engine."))).as("女仆类带有 Spell Engine 的接口").isFalse();
            // 附件类型两端都要有，与是否安装 Spell Engine 无关
            ctx.check(NeoForgeRegistries.ATTACHMENT_TYPES.containsKey(
                    ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "spell_engine_cast_process")))
                    .as("施法进程同步附件已注册").isTrue();

            ServerPlayer owner = Owners.visitor(ctx, "TlmsSpellEngineOwner", -2, 0, -2);
            enemy[0] = Actors.spawn(ctx, "minecraft:zombie", 6, 0, 0, true);
            EntityMaid spawned = Actors.spawn(ctx, Actors.MAID, 0, 0, 0, false, (EntityMaid created) -> {
                created.setTame(true, false);
                created.setOwnerUUID(owner.getUUID());
                created.setPersistenceRequired();
                created.setSchedule(MaidSchedule.ALL);
            });
            SpellItemFixtures.assign(ctx, spawned, SpellCombatFarTask.UID);
            return spawned;
        });
        ctx.await(300, "女仆锁定敌人", () -> maid.getTarget() == enemy[0]);
        ctx.ticks(40);
        ctx.run(() -> ctx.check(maid.isAlive()).as("女仆在法术战斗里正常运转").isTrue());
    }
}
