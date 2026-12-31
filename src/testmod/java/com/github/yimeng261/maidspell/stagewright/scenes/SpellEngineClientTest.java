package com.github.yimeng261.maidspell.stagewright.scenes;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.ISpellBookProvider;
import com.github.yimeng261.maidspell.stagewright.support.CastProcessProbe;
import com.github.yimeng261.maidspell.stagewright.support.Players;
import com.github.yimeng261.maidspell.stagewright.support.SpellEngineProbe;
import com.github.yimeng261.maidspell.stagewright.support.SpellItemFixtures;
import com.github.yimeng261.maidspell.stagewright.support.Stage;
import com.github.yimeng261.maidspell.task.SpellCombatFarTask;
import net.magicterra.stagewright.test.Game;
import net.magicterra.stagewright.test.Player;
import net.magicterra.stagewright.test.Plot;
import net.magicterra.stagewright.test.Requires;
import net.magicterra.stagewright.test.Scene;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;

import static com.github.yimeng261.maidspell.stagewright.scenes.SpellEngineFixtures.ARCANE_STAFF;
import static com.github.yimeng261.maidspell.stagewright.scenes.SpellEngineFixtures.MOD_ID;

/** Spell Engine 施法进程经真实网络（专用服 + 加入的客户端）同步到客户端一侧的女仆，客户端据此摆施法姿势、播放循环吟唱声。 */
@DisplayName("Spell Engine 适配器：施法进程同步到客户端")
@Scene("tlms.spellEngineClient")
class SpellEngineClientTest {
    private static final String ARCANE_BEAM = "wizards:arcane_beam";
    private static final String ARCANE_BEAM_LOOP_SOUND = "wizards:arcane_beam_casting";
    private static final String SCORCH = "wizards:fire_scorch";
    private static final String FIRE_LOOP_SOUND = "spell_engine:generic_fire_casting";

    @DisplayName("女仆引导奥秘射线时客户端一侧读到同一个法术的施法进程、摆出持续施法姿势并播放光束的循环吟唱声，引导结束后三者都清空")
    @Test
    @Requires(Requires.Capability.CLIENT)
    void channelProcessReachesClient(Game game, @Plot.Size(32) @Plot.Centered Plot plot, Player host, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        ServerPlayer owner = Players.host(ctx, host);
        Mob[] enemy = new Mob[1];
        EntityMaid maid = ctx.get(() -> {
            enemy[0] = SpellEngineFixtures.dummy(ctx, 8, 4);
            return SpellEngineFixtures.caster(ctx, owner, 0, 4,
                    SpellEngineFixtures.staff(ctx, ARCANE_STAFF, ARCANE_BEAM), SpellCombatFarTask.UID);
        });
        ISpellBookProvider<?, ?> provider = ctx.get(() -> SpellItemFixtures.provider(ctx, MOD_ID));
        CastProcessProbe.awaitSpell(ctx, owner, maid.getId(), "", 100);
        ctx.await(300, "女仆开始引导奥秘射线",
                () -> provider.isCasting(maid) && SpellEngineProbe.castingSpellId(maid).equals(ARCANE_BEAM));
        CastProcessProbe.Reply during = CastProcessProbe.awaitReply(ctx, owner, maid.getId(), "客户端一侧的女仆在引导奥秘射线并播放循环吟唱声", 60,
                reply -> reply.spellId().equals(ARCANE_BEAM) && !reply.loopSound().isEmpty());
        ctx.run(() -> {
            ctx.check(during.loopSound()).as("引导期间客户端播放的循环吟唱声").isEqualTo(ARCANE_BEAM_LOOP_SOUND);
            ctx.check(during.pose()).as("引导期间客户端的施法姿势").isEqualTo("CHANNEL");
        });
        ctx.await(140, "引导结束", () -> !provider.isCasting(maid));
        CastProcessProbe.Reply after = CastProcessProbe.awaitReply(ctx, owner, maid.getId(), "客户端一侧的女仆不在施法且循环吟唱声已停", 60,
                reply -> reply.spellId().isEmpty() && reply.loopSound().isEmpty());
        ctx.run(() -> ctx.check(after.pose()).as("引导结束后客户端的施法姿势").isEqualTo("NONE"));
        ctx.run(() -> ctx.check(enemy[0].getHealth() < enemy[0].getMaxHealth()).as("引导期间敌人掉血").isTrue());
    }

    @DisplayName("女仆吟唱灼烧的读条期间客户端摆出吟唱姿势并播放火系的循环吟唱声，法术放出后姿势与声音都清空")
    @Test
    @Requires(Requires.Capability.CLIENT)
    void windUpPoseAndLoopSoundOnClient(Game game, @Plot.Size(32) @Plot.Centered Plot plot, Player host, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        ServerPlayer owner = Players.host(ctx, host);
        Mob[] enemy = new Mob[1];
        EntityMaid maid = ctx.get(() -> {
            enemy[0] = SpellEngineFixtures.dummy(ctx, 8, 4);
            return SpellEngineFixtures.caster(ctx, owner, 0, 4,
                    SpellEngineFixtures.staff(ctx, SpellEngineFixtures.FIRE_STAFF, SCORCH), SpellCombatFarTask.UID);
        });
        // 灼烧读条 1.2 秒后进入 1.2 秒的冷却，女仆会反复吟唱；客户端只要有一次在读条期间回报就够
        CastProcessProbe.Reply during = CastProcessProbe.awaitReply(ctx, owner, maid.getId(), "客户端一侧的女仆在吟唱灼烧并播放循环吟唱声", 300,
                reply -> reply.spellId().equals(SCORCH) && !reply.loopSound().isEmpty());
        ctx.run(() -> {
            ctx.check(during.loopSound()).as("吟唱期间客户端播放的循环吟唱声").isEqualTo(FIRE_LOOP_SOUND);
            ctx.check(during.pose()).as("吟唱期间客户端的施法姿势").isEqualTo("WIND_UP");
        });
        ctx.await(100, "敌人被灼烧打掉血", () -> enemy[0].getHealth() < enemy[0].getMaxHealth());
        ctx.run(enemy[0]::discard);
        CastProcessProbe.Reply after = CastProcessProbe.awaitReply(ctx, owner, maid.getId(), "没有敌人后客户端一侧的女仆不在施法且循环吟唱声已停", 100,
                reply -> reply.spellId().isEmpty() && reply.loopSound().isEmpty());
        ctx.run(() -> ctx.check(after.pose()).as("施法结束后客户端的施法姿势").isEqualTo("NONE"));
    }
}
