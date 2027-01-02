package com.github.yimeng261.maidspell.stagewright.scenes;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.api.ISpellBookProvider;
import com.github.yimeng261.maidspell.api.MaidSpellHooks;
import com.github.yimeng261.maidspell.compat.MaidSpellAllyResolver;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.Iss4Access;
import com.github.yimeng261.maidspell.item.bauble.arcCross.ArcCrossBauble;
import com.github.yimeng261.maidspell.spell.manager.SpellBookManager;
import com.github.yimeng261.maidspell.stagewright.support.Actors;
import com.github.yimeng261.maidspell.stagewright.support.IronsDualTestBridge;
import com.github.yimeng261.maidspell.stagewright.support.Stage;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.magicterra.stagewright.test.Game;
import net.magicterra.stagewright.test.Locks;
import net.magicterra.stagewright.test.Plot;
import net.magicterra.stagewright.test.Scene;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.api.parallel.ResourceLock;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 铁魔法 3.x 与 4.x 通用兼容回归测试：同一套场景可在默认（3.x）与 -PrunIrons4（4.x）下运行，
 * 覆盖结构 NBT 加载、旧格式法术书、女仆与星之魔女施法、打断、召唤、重施、冷却、归属与饰品。
 */
@DisplayName("铁魔法双版本兼容回归")
@ResourceLock(Locks.TICK_RATE)
@Scene("tlms")
class IronsDualCompatTest {
    private static final String IRONS = "irons_spellbooks";
    private static final String BARRAGE = "irons_spellbooks:flaming_barrage";
    private static final String SWORDS = "irons_spellbooks:summon_swords";
    private static final String WALL = "irons_spellbooks:wall_of_fire";

    @DisplayName("从星落彼岸真实结构 NBT 加载星之魔女")
    @Test
    void loadStellarEndshoreBoss(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter);
        ctx.run(() -> {
            var id = ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "stellar_witch");
            var structure = ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "stellar_endshore/stellar_endshore_8");
            var template = ctx.level().getStructureManager().get(structure).orElseThrow();
            var entities = template.save(new CompoundTag()).getList("entities", Tag.TAG_COMPOUND);
            Entity loaded = null;
            for (int i = 0; i < entities.size(); i++) {
                var tag = entities.getCompound(i).getCompound("nbt");
                if (!id.toString().equals(tag.getString("id"))) continue;
                loaded = EntityType.create(tag.copy(), ctx.level()).orElseThrow();
                break;
            }
            ctx.check(loaded).as("星落彼岸结构中的星之魔女").isNotNull();
            if (loaded != null) {
                ctx.check(loaded.getType()).as("星之魔女实体类型").isEqualTo(BuiltInRegistries.ENTITY_TYPE.get(id));
                ctx.check(loaded.isAlive()).as("加载后的星之魔女存活").isTrue();
            }
        });
    }

    @DisplayName("女仆使用旧版法术书施放火焰弹命中并结算冷却，4.x 下卸书打断吟唱")
    @Test
    void castFromLegacyBook(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        ISpellBookProvider<?, ?> provider = ctx.get(() -> SpellBookManager.getProvider(IRONS));
        ctx.check(provider).as("铁魔法施法提供者").isNotNull();
        String expectedIrons = System.getProperty("maidspell.expectedIrons");
        if (expectedIrons != null) {
            ctx.check(Iss4Access.enabled()).as("铁魔法版本适配选择（期望 " + expectedIrons + ".x）")
                    .isEqualTo("4".equals(expectedIrons));
        }
        EntityMaid maid = ctx.get(() -> {
            EntityMaid m = Actors.stillMaid(ctx, 0, 0, 0);
            m.setItemSlot(EquipmentSlot.MAINHAND, legacyBook(ctx, "firebolt"));
            return m;
        });
        Mob target = ctx.get(() -> Actors.spawn(ctx, "minecraft:husk", 6, 0, 0, true));
        // 等女仆入世界延后调度的 initSpellBooks 跑完再施法，避免建档清空把起手施法打断。
        ctx.ticks(2);
        float before = ctx.get(() -> {
            maid.setTarget(target);
            provider.handleItemStack(maid, maid.getMainHandItem(), true);
            provider.setTarget(maid, target);
            float hp = target.getHealth();
            provider.castSpell(maid);
            return hp;
        });
        ctx.ticks(14);
        ctx.run(() -> {
            ctx.check(target.getHealth()).as("火焰弹命中后目标生命").isLessThan(before);
            ctx.check(provider.isCasting(maid)).as("火焰弹施放后释放施法槽").isFalse();
            ctx.check(MaidSpellHooks.getCooldownRemaining(maid, IRONS, "irons_spellbooks:firebolt"))
                    .as("火焰弹冷却").isGreaterThan(0);
        });
        if (!Iss4Access.enabled()) {
            return;
        }
        ctx.run(() -> {
            provider.clearSpellItems(maid);
            maid.setItemSlot(EquipmentSlot.MAINHAND, legacyBook(ctx, "fireball"));
            provider.handleItemStack(maid, maid.getMainHandItem(), true);
            provider.setTarget(maid, target);
            provider.castSpell(maid);
            ctx.check(provider.isCasting(maid)).as("火球长吟唱已启动").isTrue();
        });
        ctx.ticks(2);
        ctx.run(() -> {
            ctx.check(provider.isCasting(maid)).as("卸书前仍在吟唱").isTrue();
            maid.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        });
        ctx.ticks(8);
        ctx.run(() -> {
            ctx.check(provider.isCasting(maid)).as("卸书后打断施法").isFalse();
            ctx.check(MaidSpellHooks.getCooldownRemaining(maid, IRONS, "irons_spellbooks:fireball"))
                    .as("被打断后的火球冷却").isGreaterThan(0);
        });
    }

    @DisplayName("女仆空手仅佩戴饰品栏法术书可正常施法并结算冷却")
    @Test
    void maidCurioOnly(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        EntityMaid maid = ctx.get(() -> Actors.stillMaid(ctx, 0, 0, 0));
        Mob target = ctx.get(() -> invulnerableEnemy(ctx));
        List<String> shots = trackShots(ctx, maid);
        ISpellBookProvider<?, ?> provider = ctx.get(() -> SpellBookManager.getProvider(IRONS));
        ctx.run(() -> {
            maid.setTarget(target);
            var inventory = CuriosApi.getCuriosInventory(maid).orElseThrow();
            ctx.check(inventory.getStacksHandler("spellbook").filter(h -> h.getSlots() > 0).isPresent())
                    .as("女仆具有 spellbook 饰品槽").isTrue();
            inventory.setEquippedCurio("spellbook", 0, legacyBook(ctx, "fireball"));
            ctx.cleanup(() -> inventory.setEquippedCurio("spellbook", 0, ItemStack.EMPTY));
        });
        ctx.ticks(4);
        ctx.run(() -> {
            ctx.check(maid.getMainHandItem().isEmpty() && maid.getOffhandItem().isEmpty())
                    .as("女仆双手为空").isTrue();
            provider.setTarget(maid, target);
            provider.castSpell(maid);
            ctx.check(provider.isCasting(maid)).as("仅靠饰品栏法术书起手施法").isTrue();
        });
        ctx.ticks(52);
        ctx.run(() -> {
            assertShotCount(ctx, shots, "irons_spellbooks:fireball", 1);
            assertMaidSettled(ctx, maid, "irons_spellbooks:fireball");
        });
    }

    @DisplayName("女仆施放烈焰连珠：完整五连发后统一结算冷却")
    @Test
    void maidBarrage(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        MaidCase c = startMaidCast(ctx, "flaming_barrage");
        ctx.ticks(5);
        ctx.run(() -> {
            assertShotCount(ctx, c.shots(), "irons_spellbooks:small_fireball", 1);
            ctx.check(IronsDualTestBridge.hasRecast(c.maid(), BARRAGE)).as("首段后保有重施窗口").isTrue();
            ctx.check(MaidSpellHooks.getCooldownRemaining(c.maid(), IRONS, BARRAGE)).as("未结束前不提前扣冷却").isEqualTo(0);
        });
        ctx.ticks(52);
        ctx.run(() -> {
            assertShotCount(ctx, c.shots(), "irons_spellbooks:small_fireball", 5);
            assertMaidSettled(ctx, c.maid(), BARRAGE);
        });
    }

    @DisplayName("女仆烈焰连珠中途被打断时立刻收尾并进入冷却")
    @Test
    void maidInterruptedBarrage(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        MaidCase c = startMaidCast(ctx, "flaming_barrage");
        ctx.ticks(5);
        ctx.run(() -> SpellBookManager.getProvider(IRONS).stopCasting(c.maid()));
        ctx.ticks(20);
        ctx.run(() -> {
            assertShotCount(ctx, c.shots(), "irons_spellbooks:small_fireball", 1);
            assertMaidSettled(ctx, c.maid(), BARRAGE);
        });
    }

    @DisplayName("女仆召唤圣剑：三把召唤剑归属与友军识别正确且首段即结算冷却")
    @Test
    void maidSwords(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        MaidCase c = startMaidCast(ctx, "summon_swords");
        ctx.ticks(4);
        ctx.run(() -> ctx.check(SpellBookManager.getProvider(IRONS).isCasting(c.maid()))
                .as("召唤吟唱中").isTrue());
        ctx.ticks(40);
        ctx.run(() -> {
            List<Entity> summons = assertThreeOwnedSwords(ctx, c.maid());
            summons.forEach(s -> ctx.cleanup(() -> Actors.cleanupEntity(s)));
            assertMaidSettled(ctx, c.maid(), SWORDS);
        });
    }

    @DisplayName("女仆施放火墙：连段结束后只生成一面火墙并结算冷却")
    @Test
    void maidWallOfFire(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        MaidCase c = startMaidCast(ctx, "wall_of_fire");
        ctx.ticks(5);
        ctx.run(() -> {
            ctx.check(IronsDualTestBridge.hasRecast(c.maid(), WALL)).as("火墙保有重施窗口").isTrue();
            assertShotCount(ctx, c.shots(), WALL, 0);
        });
        ctx.ticks(35);
        ctx.run(() -> {
            assertShotCount(ctx, c.shots(), WALL, 1);
            assertMaidSettled(ctx, c.maid(), WALL);
        });
    }

    @DisplayName("女仆施放持续法术烈焰风暴：按版本脉冲次数发射并正常收尾")
    @Test
    void maidChannel(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        MaidCase c = startMaidCast(ctx, "blaze_storm");
        ctx.ticks(25);
        ctx.run(() -> {
            ctx.check(SpellBookManager.getProvider(IRONS).isCasting(c.maid())).as("持续施法进行中").isTrue();
            ctx.check(c.shots().size()).as("持续施法已多次发射").isGreaterThan(3);
        });
        ctx.ticks(55);
        ctx.run(() -> {
            long count = c.shots().stream().filter("irons_spellbooks:small_fireball"::equals).count();
            ctx.check((int) count).as("烈焰风暴发射总数")
                    .isBetween(12, 13);
            assertMaidSettled(ctx, c.maid(), "irons_spellbooks:blaze_storm");
        });
    }

    @DisplayName("女仆施放自定义法术魔法霰弹：发射 4 枚追踪弹并结算冷却")
    @Test
    void maidShotgun(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        String id = MaidSpellMod.MOD_ID + ":magic_shotgun";
        MaidCase c = startMaidCast(ctx, id);
        ctx.ticks(8);
        ctx.run(() -> {
            assertShotCount(ctx, c.shots(), MaidSpellMod.MOD_ID + ":modified_magic_missile", 4);
            assertMaidSettled(ctx, c.maid(), id);
        });
    }

    @DisplayName("星之魔女召唤圣剑：三把召唤剑归属正确且退战时全部解散")
    @Test
    void bossSwords(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        BossCase c = spawnBoss(ctx);
        ctx.run(() -> ctx.check(IronsDualTestBridge.cast(c.boss(), c.boss().getTarget(), SWORDS))
                .as("星之魔女起手召唤圣剑").isTrue());
        ctx.ticks(38);
        List<Entity> summons = ctx.get(() -> {
            List<Entity> list = assertThreeOwnedSwords(ctx, c.boss());
            list.forEach(s -> ctx.cleanup(() -> Actors.cleanupEntity(s)));
            ctx.check(IronsDualTestBridge.casting(c.boss())).as("召唤后不再卡在施法中").isFalse();
            IronsDualTestBridge.endFight(c.boss());
            return list;
        });
        ctx.ticks(6);
        ctx.run(() -> {
            ctx.check(summons.stream().noneMatch(Entity::isAlive)).as("退战后召唤剑全部清除").isTrue();
            ctx.check(IronsDualTestBridge.hasRecast(c.boss(), SWORDS)).as("退战后不残留召唤重施").isFalse();
        });
    }

    @DisplayName("星之魔女五连发烈焰连珠：窗口保持并在末段后清空")
    @Test
    void bossBarrage(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        BossCase c = spawnBoss(ctx);
        for (int i = 0; i < 5; i++) {
            int index = i;
            ctx.run(() -> {
                ctx.check(IronsDualTestBridge.casting(c.boss())).as("第 " + index + " 发前已空闲").isFalse();
                ctx.check(IronsDualTestBridge.cast(c.boss(), c.boss().getTarget(), BARRAGE))
                        .as("星之魔女第 " + index + " 发烈焰连珠").isTrue();
            });
            if (i == 0) {
                ctx.ticks(5);
                ctx.run(() -> ctx.check(IronsDualTestBridge.hasRecast(c.boss(), BARRAGE))
                        .as("首段后保有重施窗口").isTrue());
                ctx.ticks(5);
            } else {
                ctx.ticks(10);
            }
        }
        ctx.run(() -> {
            assertShotCount(ctx, c.shots(), "irons_spellbooks:small_fireball", 5);
            ctx.check(IronsDualTestBridge.casting(c.boss())).as("五连发后空闲").isFalse();
            ctx.check(IronsDualTestBridge.hasRecast(c.boss(), BARRAGE)).as("末段消耗完重施窗口").isFalse();
            IronsDualTestBridge.endFight(c.boss());
        });
    }

    @DisplayName("星之魔女重施窗口超时自动清理")
    @Test
    void bossRecastTimeout(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        BossCase c = spawnBoss(ctx);
        ctx.run(() -> ctx.check(IronsDualTestBridge.cast(c.boss(), c.boss().getTarget(), BARRAGE))
                .as("星之魔女起手烈焰连珠").isTrue());
        ctx.ticks(6);
        ctx.run(() -> ctx.check(IronsDualTestBridge.hasRecast(c.boss(), BARRAGE)).as("首段后保有窗口").isTrue());
        ctx.ticks(135);
        ctx.run(() -> {
            ctx.check(IronsDualTestBridge.hasRecast(c.boss(), BARRAGE)).as("超时后窗口已过期").isFalse();
            assertShotCount(ctx, c.shots(), "irons_spellbooks:small_fireball", 1);
        });
    }

    @DisplayName("星之魔女三段火墙仅生成一面火墙并消费窗口")
    @Test
    void bossWallOfFire(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        BossCase c = spawnBoss(ctx);
        for (int i = 0; i < 3; i++) {
            int index = i;
            ctx.run(() -> ctx.check(IronsDualTestBridge.cast(c.boss(), c.boss().getTarget(), WALL))
                    .as("星之魔女第 " + index + " 段火墙").isTrue());
            if (i == 0) {
                ctx.ticks(5);
                ctx.run(() -> {
                    ctx.check(IronsDualTestBridge.hasRecast(c.boss(), WALL)).as("首段后保有火墙锚点窗口").isTrue();
                    assertShotCount(ctx, c.shots(), WALL, 0);
                });
                ctx.ticks(5);
            } else {
                ctx.ticks(10);
            }
        }
        ctx.ticks(5);
        ctx.run(() -> {
            assertShotCount(ctx, c.shots(), WALL, 1);
            ctx.check(IronsDualTestBridge.hasRecast(c.boss(), WALL)).as("火墙窗口已消费").isFalse();
        });
    }

    @DisplayName("星之魔女复制长吟唱法术可跳过吟唱直接发射一枚")
    @Test
    void bossCopyLong(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        BossCase c = spawnBoss(ctx);
        ctx.run(() -> ctx.check(IronsDualTestBridge.copy(c.boss(), c.boss().getTarget(), "irons_spellbooks:fireball"))
                .as("复制火球起手").isTrue());
        ctx.ticks(5);
        ctx.run(() -> {
            assertShotCount(ctx, c.shots(), "irons_spellbooks:fireball", 1);
            ctx.check(IronsDualTestBridge.casting(c.boss())).as("复制完成后不滞留施法").isFalse();
        });
        ctx.ticks(40);
        ctx.run(() -> assertShotCount(ctx, c.shots(), "irons_spellbooks:fireball", 1));
    }

    @DisplayName("星之魔女复制持续法术只触发首段效果后立即结束")
    @Test
    void bossCopyChannel(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        BossCase c = spawnBoss(ctx);
        ctx.run(() -> ctx.check(IronsDualTestBridge.copy(c.boss(), c.boss().getTarget(), "irons_spellbooks:blaze_storm"))
                .as("复制烈焰风暴起手").isTrue());
        ctx.ticks(12);
        ctx.run(() -> {
            assertShotCount(ctx, c.shots(), "irons_spellbooks:small_fireball", 1);
            ctx.check(IronsDualTestBridge.casting(c.boss())).as("复制持续法术后立即结束").isFalse();
        });
        ctx.ticks(55);
        ctx.run(() -> assertShotCount(ctx, c.shots(), "irons_spellbooks:small_fireball", 1));
    }

    @DisplayName("星之魔女长吟唱被打断后可正常续招，退战清除未完重施")
    @Test
    void bossInterrupt(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        BossCase c = spawnBoss(ctx);
        ctx.run(() -> ctx.check(IronsDualTestBridge.cast(c.boss(), c.boss().getTarget(), "irons_spellbooks:fireball"))
                .as("星之魔女起手火球").isTrue());
        ctx.ticks(8);
        ctx.run(() -> {
            ctx.check(IronsDualTestBridge.casting(c.boss())).as("火球吟唱中").isTrue();
            IronsDualTestBridge.interrupt(c.boss());
        });
        ctx.ticks(6);
        ctx.run(() -> {
            ctx.check(IronsDualTestBridge.casting(c.boss())).as("打断后解除施法").isFalse();
            ctx.check(IronsDualTestBridge.cast(c.boss(), c.boss().getTarget(), BARRAGE))
                    .as("打断后能继续施法").isTrue();
        });
        ctx.ticks(6);
        ctx.run(() -> {
            ctx.check(IronsDualTestBridge.hasRecast(c.boss(), BARRAGE)).as("重施窗口生效中").isTrue();
            IronsDualTestBridge.endFight(c.boss());
            ctx.check(IronsDualTestBridge.hasRecast(c.boss(), BARRAGE)).as("退战后重施窗口已清").isFalse();
        });
        ctx.ticks(30);
        ctx.run(() -> {
            assertShotCount(ctx, c.shots(), "irons_spellbooks:fireball", 0);
            assertShotCount(ctx, c.shots(), "irons_spellbooks:small_fireball", 1);
        });
    }

    @DisplayName("星之魔女持续法术烈焰风暴与自定义法术魔法霰弹均正常结算")
    @Test
    void bossChannelAndShotgun(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        BossCase c = spawnBoss(ctx);
        ctx.run(() -> ctx.check(IronsDualTestBridge.cast(c.boss(), c.boss().getTarget(), "irons_spellbooks:blaze_storm"))
                .as("星之魔女起手烈焰风暴").isTrue());
        ctx.ticks(25);
        ctx.run(() -> {
            ctx.check(IronsDualTestBridge.casting(c.boss())).as("烈焰风暴持续施法中").isTrue();
            ctx.check(c.shots().size()).as("持续法术已多次发射").isGreaterThan(3);
        });
        ctx.ticks(55);
        ctx.run(() -> {
            long count = c.shots().stream().filter("irons_spellbooks:small_fireball"::equals).count();
            ctx.check((int) count).as("星之魔女烈焰风暴发射总数").isBetween(12, 13);
            ctx.check(IronsDualTestBridge.casting(c.boss())).as("烈焰风暴已结束").isFalse();
            ctx.check(IronsDualTestBridge.cast(c.boss(), c.boss().getTarget(), MaidSpellMod.MOD_ID + ":magic_shotgun"))
                    .as("星之魔女起手魔法霰弹").isTrue();
        });
        ctx.ticks(8);
        ctx.run(() -> {
            assertShotCount(ctx, c.shots(), MaidSpellMod.MOD_ID + ":modified_magic_missile", 4);
            ctx.check(IronsDualTestBridge.casting(c.boss())).as("魔法霰弹已结束").isFalse();
        });
    }

    @DisplayName("弧光十字饰品与 6 种联动生物、12 个自定义法术在当前版本正常注册")
    @Test
    void arcCrossAndCustomRegistry(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        ctx.run(() -> {
            EntityMaid maid = Actors.stillMaid(ctx, 0, 0, 0);
            new ArcCrossBauble().onTick(maid, ItemStack.EMPTY);
            for (var name : List.of("thunderstorm", "fortify")) {
                var id = ResourceLocation.fromNamespaceAndPath(IRONS, name);
                ctx.check(maid.hasEffect(BuiltInRegistries.MOB_EFFECT.getHolder(id).orElseThrow()))
                        .as("弧光十字附加效果 " + id).isTrue();
            }
            for (var name : List.of("corrupted_knight", "shadow_assassin", "elf_templar", "astro_mancer",
                    "holy_construct", "stellar_witch")) {
                var id = ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, name);
                var type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElseThrow();
                ctx.check(type.create(ctx.level()) instanceof Mob).as("可创建联动生物 " + id).isTrue();
            }
            for (var name : List.of("starfall_modified", "magic_shotgun", "void_phase", "sword_prison",
                    "teleport_modified", "star_shadow_strike", "triple_star_arrow", "companion_black_hole",
                    "spellbreaking_echo", "seven_star_guidance", "palm_black_hole",
                    "astral_foresight", "stellar_mirage")) {
                var id = ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, name);
                ctx.check(IronsDualTestBridge.registered(id)).as("已注册自定义法术 " + id).isTrue();
            }
        });
    }

    // ---- 辅助方法 ----

    private record MaidCase(EntityMaid maid, List<String> shots) {
    }

    private record BossCase(Mob boss, List<String> shots) {
    }

    private static Mob invulnerableEnemy(Stage ctx) {
        Mob target = Actors.spawn(ctx, "minecraft:husk", 6, 0, 0, true);
        target.setInvulnerable(true);
        return target;
    }

    private static List<String> trackShots(Stage ctx, Entity caster) {
        UUID casterId = caster.getUUID();
        List<String> shots = new CopyOnWriteArrayList<>();
        Consumer<EntityJoinLevelEvent> listener = event -> {
            if (event.getLevel().isClientSide) return;
            Entity entity = event.getEntity();
            Entity owner = null;
            if (entity instanceof Projectile shot) {
                owner = shot.getOwner();
            } else if (entity instanceof TraceableEntity traceable) {
                owner = traceable.getOwner();
            } else if (BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals(WALL)) {
                owner = MaidSpellAllyResolver.resolveResponsibleEntity(entity).orElse(null);
            }
            if (owner != null && casterId.equals(owner.getUUID())) {
                shots.add(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        ctx.cleanup(() -> NeoForge.EVENT_BUS.unregister(listener));
        return shots;
    }

    private static MaidCase startMaidCast(Stage ctx, String spellName) {
        EntityMaid maid = ctx.get(() -> {
            EntityMaid m = Actors.stillMaid(ctx, 0, 0, 0);
            m.setItemSlot(EquipmentSlot.MAINHAND, legacyBook(ctx, spellName));
            return m;
        });
        Mob target = ctx.get(() -> invulnerableEnemy(ctx));
        // 等女仆入世界延后调度的 initSpellBooks 跑完再起手，避免被入世初始化清空。
        ctx.ticks(2);
        return ctx.get(() -> {
            maid.setTarget(target);
            var provider = SpellBookManager.getProvider(IRONS);
            provider.handleItemStack(maid, maid.getMainHandItem(), true);
            provider.setTarget(maid, target);
            List<String> shots = trackShots(ctx, maid);
            provider.castSpell(maid);
            ctx.check(provider.isCasting(maid)).as("女仆起手施放 " + spellName).isTrue();
            return new MaidCase(maid, shots);
        });
    }

    private static BossCase spawnBoss(Stage ctx) {
        return ctx.get(() -> {
            Mob boss = Actors.spawn(ctx, MaidSpellMod.MOD_ID + ":stellar_witch", 0, 0, 0, false);
            Mob target = invulnerableEnemy(ctx);
            // 保留 customServerAiStep 推进施法状态机，同时移除目标选择 AI 避免随机出招。
            boss.removeAllGoals(goal -> true);
            boss.hurt(ctx.level().damageSources().mobAttack(target), 1.0F);
            boss.setTarget(target);
            ctx.check(boss.getTarget()).as("星之魔女进入战斗").isSameAs(target);
            List<String> shots = trackShots(ctx, boss);
            return new BossCase(boss, shots);
        });
    }

    private static void assertShotCount(Stage ctx, List<String> shots, String entityId, int expected) {
        long actual = shots.stream().filter(entityId::equals).count();
        ctx.check((int) actual).as(entityId + " 发射次数（实际记录: " + shots + "）").isEqualTo(expected);
    }

    private static void assertMaidSettled(Stage ctx, EntityMaid maid, String spellId) {
        ctx.check(SpellBookManager.getProvider(IRONS).isCasting(maid)).as("女仆已完成施法 " + spellId).isFalse();
        ctx.check(IronsDualTestBridge.hasRecast(maid, spellId)).as("女仆已清除重施 " + spellId).isFalse();
        ctx.check(MaidSpellHooks.getCooldownRemaining(maid, IRONS, spellId)).as("女仆进入冷却 " + spellId).isGreaterThan(0);
    }

    private static List<Entity> assertThreeOwnedSwords(Stage ctx, Mob caster) {
        List<Entity> summons = ctx.level().getEntities(caster, caster.getBoundingBox().inflate(24),
                entity -> entity.isAlive() && IronsDualTestBridge.owns(caster, entity));
        ctx.check(summons.size()).as("归属召唤剑数量").isEqualTo(3);
        for (Entity summon : summons) {
            ctx.check(MaidSpellAllyResolver.areFriendly(caster, summon)).as("召唤剑被识别为友军 " + summon).isTrue();
        }
        return summons;
    }

    /** 构造 3.x 旧格式法术书，验证两代版本均能读取同一份存档物品数据。 */
    private static ItemStack legacyBook(Stage ctx, String spell) {
        try {
            var tag = TagParser.parseTag("""
                    {id:'irons_spellbooks:gold_spell_book',count:1,components:{
                        'irons_spellbooks:spell_container':{maxSpells:1,mustEquip:0b,spellWheel:1b,
                        data:[{id:'%s',index:0,level:1,locked:0b}]}}}
                    """.formatted(spell.contains(":") ? spell : IRONS + ":" + spell));
            return ItemStack.parse(ctx.level().registryAccess(), tag).orElseThrow();
        } catch (CommandSyntaxException e) {
            throw new AssertionError(e);
        }
    }
}
