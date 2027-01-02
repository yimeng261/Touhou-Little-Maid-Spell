package com.github.yimeng261.maidspell.stagewright.scenes;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.MaidSchedule;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.api.ISpellBookProvider;
import com.github.yimeng261.maidspell.api.MaidSpellHooks;
import com.github.yimeng261.maidspell.stagewright.support.Actors;
import com.github.yimeng261.maidspell.stagewright.support.Owners;
import com.github.yimeng261.maidspell.stagewright.support.SpellEngineProbe;
import com.github.yimeng261.maidspell.stagewright.support.SpellItemFixtures;
import com.github.yimeng261.maidspell.stagewright.support.Stage;
import com.github.yimeng261.maidspell.task.SpellCombatFarTask;
import com.github.yimeng261.maidspell.task.SpellCombatMeleeTask;
import net.magicterra.stagewright.test.Game;
import net.magicterra.stagewright.test.Plot;
import net.magicterra.stagewright.test.Scene;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;

import java.util.List;
import java.util.UUID;

import static com.github.yimeng261.maidspell.stagewright.scenes.SpellEngineFixtures.ARCANE_STAFF;
import static com.github.yimeng261.maidspell.stagewright.scenes.SpellEngineFixtures.FIRE_STAFF;
import static com.github.yimeng261.maidspell.stagewright.scenes.SpellEngineFixtures.FROST_STAFF;
import static com.github.yimeng261.maidspell.stagewright.scenes.SpellEngineFixtures.HOLY_STAFF;
import static com.github.yimeng261.maidspell.stagewright.scenes.SpellEngineFixtures.MOD_ID;

/**
 * Spell Engine 适配器（专用服，装 Spell Engine、Wizards 与 Paladins & Priests）：
 * 认法术物品、对敌施法生效、冷却写入、不伤主人一方、引导法术能开始并结束。
 */
@DisplayName("Spell Engine 适配器")
@Scene("tlms.spellEngine")
class SpellEngineTest {
    private static final String SCORCH = "wizards:fire_scorch";
    private static final String FROST_NOVA = "wizards:frost_nova";
    private static final String FROST_SPIKES = "wizards:frost_spikes";
    private static final String ARCANE_BEAM = "wizards:arcane_beam";
    private static final String ARCANE_BLAST = "wizards:arcane_blast";
    private static final String HEAL = "paladins:heal";
    private static final String CIRCLE_OF_HEALING = "paladins:circle_of_healing";
    private static final String HASTE_ATTRIBUTE = "spell_power:haste";
    private static final String FROZEN = "wizards:frozen";
    /** 女仆索敌、走位到施法距离、读条并打出第一发的上限 */
    private static final int FIRST_CAST_TICKS = 300;

    @DisplayName("提供者已登记；认得 Wizards 的法杖与带法术容器组件的物品，不认普通物品")
    @Test
    void recognizesSpellItems(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        ctx.run(() -> {
            ISpellBookProvider<?, ?> provider = SpellItemFixtures.provider(ctx, MOD_ID);
            ctx.check(provider.isSpellBook(Actors.stack(FIRE_STAFF))).as("Wizards 的火焰法杖").isTrue();
            ctx.check(provider.isSpellBook(Actors.stack(HOLY_STAFF))).as("Paladins & Priests 的神圣法杖").isTrue();
            ctx.check(provider.isSpellBook(SpellEngineFixtures.staff(ctx, "minecraft:stick", SCORCH)))
                    .as("带法术容器组件的木棍").isTrue();
            ctx.check(provider.isSpellBook(Actors.stack("minecraft:stick"))).as("普通木棍").isFalse();
            ctx.check(provider.isSpellBook(ItemStack.EMPTY)).as("空物品").isFalse();

            ServerPlayer owner = Owners.visitor(ctx, "TlmsSpellEngineOwner", -4, 0, -4);
            EntityMaid maid = SpellEngineFixtures.caster(ctx, owner, 0, 0,
                    SpellEngineFixtures.staff(ctx, FIRE_STAFF, SCORCH), SpellCombatFarTask.UID);
            ctx.check(SpellEngineProbe.isSpellCaster(maid)).as("女仆实现了 Spell Engine 的施法者接口").isTrue();
            ctx.check(SpellEngineProbe.castingSpellId(maid)).as("空闲的女仆没有施法进程").isEqualTo("");
        });
    }

    @DisplayName("远程任务：女仆吟唱灼烧打中敌人，敌人掉血，法术与它的共享冷却组进入冷却")
    @Test
    void castsAtEnemyAndWritesCooldown(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        Mob[] enemy = new Mob[1];
        EntityMaid maid = ctx.get(() -> {
            ServerPlayer owner = Owners.visitor(ctx, "TlmsSpellEngineOwner", -2, 0, -2);
            enemy[0] = SpellEngineFixtures.dummy(ctx, 8, 0);
            return SpellEngineFixtures.caster(ctx, owner, 0, 0,
                    SpellEngineFixtures.staff(ctx, FIRE_STAFF, SCORCH), SpellCombatFarTask.UID);
        });
        ctx.await(FIRST_CAST_TICKS, "敌人被灼烧打掉血", () -> enemy[0].getHealth() < enemy[0].getMaxHealth());
        SpellItemFixtures.awaitCooldown(ctx, maid, MOD_ID, SCORCH, 20);
        ctx.run(() -> {
            ctx.record("enemyHealth", enemy[0].getHealth());
            ctx.check(MaidSpellHooks.isOnCooldown(maid, MOD_ID, "spell_engine:cooldown_group/weapon"))
                    .as("灼烧所在的共享冷却组也进入冷却").isTrue();
        });
    }

    @DisplayName("近战任务：女仆贴身放冰霜新星，冷却按法术自带的 10 秒写入")
    @Test
    void writesTheSpellsOwnCooldown(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        Mob[] enemy = new Mob[1];
        EntityMaid maid = ctx.get(() -> {
            ServerPlayer owner = Owners.visitor(ctx, "TlmsSpellEngineOwner", -2, 0, -2);
            enemy[0] = SpellEngineFixtures.dummy(ctx, 3, 0);
            return SpellEngineFixtures.caster(ctx, owner, 0, 0,
                    SpellEngineFixtures.staff(ctx, FROST_STAFF, FROST_NOVA), SpellCombatMeleeTask.UID);
        });
        SpellItemFixtures.awaitCooldown(ctx, maid, MOD_ID, FROST_NOVA, FIRST_CAST_TICKS);
        ctx.run(() -> {
            int remaining = MaidSpellHooks.getCooldownRemaining(maid, MOD_ID, FROST_NOVA);
            ctx.record("cooldownRemaining", remaining);
            int expected = (int) Math.round(200 * Config.coolDownMultiplier);
            ctx.check(remaining).as("冰霜新星的剩余冷却（法术自带 10 秒）").isBetween(expected - 20, expected);
            ctx.check(enemy[0].getHealth() < enemy[0].getMaxHealth()).as("敌人掉血").isTrue();
        });
    }

    @DisplayName("远程任务：女仆朝敌人铺出冰刺，敌人掉血，冰刺进入冷却")
    @Test
    void laysDamagingCloudsTowardsEnemy(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        Mob[] enemy = new Mob[1];
        EntityMaid maid = ctx.get(() -> {
            ServerPlayer owner = Owners.visitor(ctx, "TlmsSpellEngineOwner", -2, 0, -2);
            enemy[0] = SpellEngineFixtures.dummy(ctx, 5, 0);
            return SpellEngineFixtures.caster(ctx, owner, 0, 0,
                    SpellEngineFixtures.staff(ctx, FROST_STAFF, FROST_SPIKES), SpellCombatFarTask.UID);
        });
        // 冰刺是唯一的法术，远程任务不普攻，敌人掉血只能来自冰刺
        ctx.await(FIRST_CAST_TICKS, "敌人被冰刺打掉血", () -> enemy[0].getHealth() < enemy[0].getMaxHealth());
        SpellItemFixtures.awaitCooldown(ctx, maid, MOD_ID, FROST_SPIKES, 20);
    }

    @DisplayName("范围法术不伤主人、主人的狼与主人的另一只女仆，也不给他们上冻结，敌人照常挨打")
    @Test
    void areaSpellSparesOwnerSide(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        Mob[] enemy = new Mob[1];
        LivingEntity[] friends = new LivingEntity[3];
        EntityMaid maid = ctx.get(() -> {
            ServerPlayer owner = Owners.visitor(ctx, "TlmsSpellEngineOwner", 0, 0, 2);
            friends[0] = owner;
            friends[1] = Owners.pet(ctx, "minecraft:wolf", owner, 0, 0, -2);
            friends[2] = Owners.maid(ctx, owner, -2, 0, 0);
            // 冻结只对生命上限不高的目标生效，僵尸的生命上限压在这条线以下
            enemy[0] = SpellEngineFixtures.dummy(ctx, 3, 0, 60);
            EntityMaid caster = SpellEngineFixtures.caster(ctx, owner, 0, 0,
                    SpellEngineFixtures.staff(ctx, FROST_STAFF, FROST_NOVA), SpellCombatMeleeTask.UID);
            // 近战任务会让女仆绕着敌人横移，绕到远侧时友军就出了新星半径；把移动速度压成 0，她留在原地施法
            caster.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            return caster;
        });
        float[] before = ctx.get(() -> new float[]{friends[0].getHealth(), friends[1].getHealth(), friends[2].getHealth()});
        // 近战任务里女仆同时会普攻，敌人掉血不代表新星已经放出；等新星进入冷却
        SpellItemFixtures.awaitCooldown(ctx, maid, MOD_ID, FROST_NOVA, FIRST_CAST_TICKS);
        ctx.run(() -> {
            var frozen = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.parse(FROZEN)).orElseThrow();
            ctx.check(enemy[0].hasEffect(frozen)).as("敌人被冻结").isTrue();
            String[] names = {"主人", "主人的狼", "主人的另一只女仆"};
            for (int i = 0; i < friends.length; i++) {
                ctx.check(maid.distanceTo(friends[i]) <= 6).as(names[i] + "在新星半径内").isTrue();
                ctx.check(friends[i].getHealth()).as(names[i] + "的生命").isEqualTo(before[i]);
                ctx.check(friends[i].hasEffect(frozen)).as(names[i] + "被冻结").isFalse();
                ctx.check(SpellEngineProbe.relation(maid, friends[i])).as("女仆对" + names[i] + "的关系").isEqualTo("ALLY");
            }
            ctx.check(SpellEngineProbe.relation(maid, enemy[0])).as("女仆对僵尸的关系").isEqualTo("HOSTILE");
        });
    }

    @DisplayName("主人不在线：同主人的女仆与狼仍算盟友，站在施法者与敌人之间也不挨指向法术，敌人照常挨打")
    @Test
    void absentOwnersPetsStayAllies(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        UUID absentOwner = UUID.nameUUIDFromBytes("TlmsSpellEngineAbsentOwner".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Mob[] enemy = new Mob[1];
        LivingEntity[] friends = new LivingEntity[2];
        EntityMaid maid = ctx.get(() -> {
            enemy[0] = SpellEngineFixtures.dummy(ctx, 8, 0);
            // 另一只同主人的女仆站在施法者与敌人之间；女仆走位时视线射线会扫过她
            friends[0] = Actors.spawn(ctx, Actors.MAID, 4, 0, 0, true, (EntityMaid blocker) -> {
                blocker.setTame(true, false);
                blocker.setOwnerUUID(absentOwner);
            });
            friends[1] = Actors.spawn(ctx, "minecraft:wolf", 2, 0, 2, true, (TamableAnimal wolf) -> {
                wolf.setTame(true, false);
                wolf.setOwnerUUID(absentOwner);
            });
            EntityMaid caster = Actors.spawn(ctx, Actors.MAID, 0, 0, 0, false, (EntityMaid spawned) -> {
                spawned.setTame(true, false);
                spawned.setOwnerUUID(absentOwner);
                spawned.setPersistenceRequired();
                spawned.setSchedule(MaidSchedule.ALL);
            });
            SpellItemFixtures.equip(ctx, SpellItemFixtures.provider(ctx, MOD_ID), caster,
                    SpellEngineFixtures.staff(ctx, FIRE_STAFF, SCORCH));
            SpellItemFixtures.assign(ctx, caster, SpellCombatFarTask.UID);
            return caster;
        });
        ctx.run(() -> {
            ctx.check(maid.getOwner()).as("主人不在线，取不到主人实体").isNull();
            ctx.check(SpellEngineProbe.relation(maid, friends[0])).as("女仆对同主人女仆的关系").isEqualTo("ALLY");
            ctx.check(SpellEngineProbe.relation(maid, friends[1])).as("女仆对同主人的狼的关系").isEqualTo("ALLY");
        });
        float[] before = ctx.get(() -> new float[]{friends[0].getHealth(), friends[1].getHealth()});
        ctx.await(FIRST_CAST_TICKS, "敌人被灼烧打掉血", () -> enemy[0].getHealth() < enemy[0].getMaxHealth());
        ctx.run(() -> {
            ctx.check(friends[0].getHealth()).as("同主人女仆的生命").isEqualTo(before[0]);
            ctx.check(friends[0].isOnFire()).as("同主人女仆着火").isFalse();
            ctx.check(friends[1].getHealth()).as("狼的生命").isEqualTo(before[1]);
        });
    }

    @DisplayName("引导法术奥秘射线：开始后女仆处于施法中并对外给出施法进程，期间敌人掉血，结束后进入冷却、进程清空")
    @Test
    void channelStartsAndEnds(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        Mob[] enemy = new Mob[1];
        EntityMaid maid = ctx.get(() -> {
            ServerPlayer owner = Owners.visitor(ctx, "TlmsSpellEngineOwner", -2, 0, -2);
            enemy[0] = SpellEngineFixtures.dummy(ctx, 8, 0);
            return SpellEngineFixtures.caster(ctx, owner, 0, 0,
                    SpellEngineFixtures.staff(ctx, ARCANE_STAFF, ARCANE_BEAM), SpellCombatFarTask.UID);
        });
        ISpellBookProvider<?, ?> provider = ctx.get(() -> SpellItemFixtures.provider(ctx, MOD_ID));
        ctx.await(FIRST_CAST_TICKS, "女仆开始引导奥秘射线",
                () -> provider.isCasting(maid) && SpellEngineProbe.castingSpellId(maid).equals(ARCANE_BEAM));
        ctx.run(() -> ctx.check(MaidSpellHooks.isOnCooldown(maid, MOD_ID, ARCANE_BEAM)).as("引导期间还没有进入冷却").isFalse());
        int started = ctx.tick();
        // 光束引导 5 秒，分 25 批生效
        ctx.await(140, "引导结束", () -> !provider.isCasting(maid));
        ctx.run(() -> {
            ctx.record("channelTicks", ctx.tick() - started);
            ctx.check(ctx.tick() - started).as("引导持续的 tick 数（法术声明 5 秒）").isBetween(80, 110);
            ctx.check(enemy[0].getHealth() < enemy[0].getMaxHealth()).as("引导期间敌人掉血").isTrue();
            ctx.check(SpellEngineProbe.castingSpellId(maid)).as("引导结束后的施法进程").isEqualTo("");
            ctx.check(MaidSpellHooks.isOnCooldown(maid, MOD_ID, ARCANE_BEAM)).as("引导结束后进入冷却").isTrue();
        });
    }

    @DisplayName("辅助法术：受伤的女仆对自己放治疗术回血，不治疗敌人；满血时不放")
    @Test
    void helpfulSpellTargetsSelf(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        Mob[] enemy = new Mob[1];
        EntityMaid maid = ctx.get(() -> {
            ServerPlayer owner = Owners.visitor(ctx, "TlmsSpellEngineOwner", -2, 0, -2);
            enemy[0] = SpellEngineFixtures.dummy(ctx, 8, 0);
            enemy[0].setHealth(100);
            return SpellEngineFixtures.caster(ctx, owner, 0, 0,
                    SpellEngineFixtures.staff(ctx, HOLY_STAFF, HEAL), SpellCombatFarTask.UID);
        });
        // 满血：等女仆锁定敌人后再观察一段时间，治疗术始终不进冷却
        ctx.await(FIRST_CAST_TICKS, "女仆锁定敌人", () -> maid.getTarget() == enemy[0]);
        ctx.watch(60, () -> {
            if (MaidSpellHooks.isOnCooldown(maid, MOD_ID, HEAL)) {
                throw ctx.fail("满血的女仆放了治疗术");
            }
        });
        float wounded = ctx.get(() -> {
            Actors.setMaidHealth(maid, maid.getMaxHealth() / 2);
            return maid.getHealth();
        });
        ctx.await(FIRST_CAST_TICKS, "受伤的女仆被治疗术回血", () -> maid.getHealth() > wounded);
        SpellItemFixtures.awaitCooldown(ctx, maid, MOD_ID, HEAL, 20);
        ctx.run(() -> ctx.check(enemy[0].getHealth()).as("敌人的生命没有被治疗").isEqualTo(100F));
    }

    @DisplayName("没有自带冷却的法术按它声明的吟唱时长折算冷却：奥秘冲击吟唱 1.5 秒，冷却 30 tick，共享冷却组同步写入")
    @Test
    void zeroCooldownSpellUsesItsCastTime(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        Mob[] enemy = new Mob[1];
        EntityMaid maid = ctx.get(() -> {
            ServerPlayer owner = Owners.visitor(ctx, "TlmsSpellEngineOwner", -2, 0, -2);
            enemy[0] = SpellEngineFixtures.dummy(ctx, 8, 0);
            return SpellEngineFixtures.caster(ctx, owner, 0, 0,
                    SpellEngineFixtures.staff(ctx, ARCANE_STAFF, ARCANE_BLAST), SpellCombatFarTask.UID);
        });
        SpellItemFixtures.awaitCooldown(ctx, maid, MOD_ID, ARCANE_BLAST, FIRST_CAST_TICKS);
        ctx.run(() -> {
            int remaining = MaidSpellHooks.getCooldownRemaining(maid, MOD_ID, ARCANE_BLAST);
            int group = MaidSpellHooks.getCooldownRemaining(maid, MOD_ID, "spell_engine:cooldown_group/weapon");
            ctx.record("cooldownRemaining", remaining);
            int expected = (int) Math.round(30 * Config.coolDownMultiplier);
            ctx.check(remaining).as("奥秘冲击的剩余冷却（吟唱 1.5 秒折算）").isBetween(expected - 6, expected);
            ctx.check(group).as("共享冷却组的剩余冷却").isBetween(expected - 6, expected);
            ctx.check(enemy[0].getHealth() < enemy[0].getMaxHealth()).as("敌人掉血").isTrue();
        });
    }

    /** 急速 125 时读条是声明值的 1/1.25，折算出的冷却跟着缩短；急速 300 时折算值低于下限，按下限算。 */
    @DisplayName("折算冷却计入女仆的急速属性：急速 125 时奥秘冲击冷却 24 tick；急速 300 时不低于 20 tick")
    @Test
    void zeroCooldownSpellCooldownFollowsHaste(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        Mob[] enemy = new Mob[1];
        EntityMaid maid = ctx.get(() -> {
            ServerPlayer owner = Owners.visitor(ctx, "TlmsSpellEngineOwner", -2, 0, -2);
            enemy[0] = SpellEngineFixtures.dummy(ctx, 8, 0);
            EntityMaid placed = Owners.maid(ctx, owner, 0, 0, 0);
            placed.setSchedule(MaidSchedule.ALL);
            var haste = placed.getAttribute(BuiltInRegistries.ATTRIBUTE.getHolder(ResourceLocation.parse(HASTE_ATTRIBUTE))
                    .orElseThrow(() -> ctx.fail("没有注册属性 " + HASTE_ATTRIBUTE)));
            if (haste == null) {
                throw ctx.fail("女仆没有属性 " + HASTE_ATTRIBUTE);
            }
            ctx.check(haste.getValue()).as("女仆急速属性的默认值").isEqualTo(100.0);
            ctx.check(SpellEngineProbe.cooldownTicks(placed, ARCANE_BLAST)).as("急速 100 时的折算冷却").isEqualTo(30);
            haste.setBaseValue(300);
            ctx.check(SpellEngineProbe.cooldownTicks(placed, ARCANE_BLAST)).as("急速 300 时的折算冷却（下限）").isEqualTo(20);
            haste.setBaseValue(125);
            ctx.check(SpellEngineProbe.cooldownTicks(placed, ARCANE_BLAST)).as("急速 125 时的折算冷却").isEqualTo(24);
            SpellItemFixtures.equip(ctx, SpellItemFixtures.provider(ctx, MOD_ID), placed, SpellEngineFixtures.staff(ctx, ARCANE_STAFF, ARCANE_BLAST));
            SpellItemFixtures.assign(ctx, placed, SpellCombatFarTask.UID);
            return placed;
        });
        SpellItemFixtures.awaitCooldown(ctx, maid, MOD_ID, ARCANE_BLAST, FIRST_CAST_TICKS);
        ctx.run(() -> {
            int remaining = MaidSpellHooks.getCooldownRemaining(maid, MOD_ID, ARCANE_BLAST);
            ctx.record("cooldownRemaining", remaining);
            int expected = (int) Math.round(24 * Config.coolDownMultiplier);
            ctx.check(remaining).as("急速 125 的女仆施放奥秘冲击后的剩余冷却").isBetween(expected - 6, expected);
            ctx.check(enemy[0].getHealth() < enemy[0].getMaxHealth()).as("敌人掉血").isTrue();
        });
    }

    @DisplayName("指向型治疗：女仆与主人都缺血时先治缺血比例更高的主人；只有主人缺血时也对主人施放")
    @Test
    void healTargetsTheMoreWoundedOfMaidAndOwner(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        Mob[] enemy = new Mob[1];
        ServerPlayer owner = ctx.get(() -> wounded(Owners.visitor(ctx, "TlmsSpellEngineOwner", -3, 0, 0), 1F));
        EntityMaid maid = ctx.get(() -> {
            enemy[0] = SpellEngineFixtures.dummy(ctx, 8, 0);
            return SpellEngineFixtures.caster(ctx, owner, 0, 0,
                    SpellEngineFixtures.staff(ctx, HOLY_STAFF, HEAL), SpellCombatFarTask.UID);
        });
        ctx.await(FIRST_CAST_TICKS, "女仆锁定敌人", () -> maid.getTarget() == enemy[0]);
        float[] before = ctx.get(() -> {
            Actors.setMaidHealth(maid, maid.getMaxHealth() * 0.75F);
            owner.setHealth(owner.getMaxHealth() * 0.25F);
            return new float[]{maid.getHealth(), owner.getHealth()};
        });
        SpellItemFixtures.awaitCooldown(ctx, maid, MOD_ID, HEAL, FIRST_CAST_TICKS);
        ctx.run(() -> {
            ctx.record("ownerHealth", owner.getHealth());
            ctx.check(owner.getHealth()).as("缺血更多的主人被第一发治疗术回血").isGreaterThan(before[1]);
            // 车万女仆会随机给女仆回 1 点血，治疗术一发远不止这点
            ctx.check(maid.getHealth()).as("第一发治疗术没有落在女仆身上").isAtMost(before[0] + 1);
            ctx.check(enemy[0].getHealth()).as("敌人的生命没有被治疗").isEqualTo(enemy[0].getMaxHealth());
        });

        // 只剩主人缺血：女仆满血也照样对主人施放
        float ownerOnly = ctx.get(() -> {
            Actors.setMaidHealth(maid, maid.getMaxHealth());
            owner.setHealth(owner.getMaxHealth() * 0.25F);
            return owner.getHealth();
        });
        ctx.await(FIRST_CAST_TICKS, "满血的女仆给缺血的主人回血", () -> owner.getHealth() > ownerOnly);
    }

    @DisplayName("陌生玩家缺血不触发治疗：女仆与主人满血时治疗术与治疗之环都不施放，陌生玩家的生命不变")
    @Test
    void strangerIsNotHealed(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        Mob[] enemy = new Mob[1];
        ServerPlayer[] stranger = new ServerPlayer[1];
        EntityMaid maid = ctx.get(() -> {
            ServerPlayer owner = Owners.visitor(ctx, "TlmsSpellEngineOwner", -3, 0, 0);
            stranger[0] = wounded(Owners.visitor(ctx, "TlmsSpellEngineStranger", 0, 0, 3), 0.25F);
            enemy[0] = SpellEngineFixtures.dummy(ctx, 8, 0);
            EntityMaid caster = SpellEngineFixtures.caster(ctx, owner, 0, 0,
                    SpellEngineFixtures.staff(ctx, HOLY_STAFF, HEAL, CIRCLE_OF_HEALING), SpellCombatFarTask.UID);
            // 远程任务会让女仆走位，走远了陌生玩家就出了射程；把移动速度压成 0，她留在原地
            caster.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            return caster;
        });
        float before = ctx.get(() -> stranger[0].getHealth());
        ctx.await(FIRST_CAST_TICKS, "女仆锁定敌人", () -> maid.getTarget() == enemy[0]);
        ctx.watch(100, () -> {
            if (MaidSpellHooks.isOnCooldown(maid, MOD_ID, HEAL) || MaidSpellHooks.isOnCooldown(maid, MOD_ID, CIRCLE_OF_HEALING)) {
                throw ctx.fail("女仆为陌生玩家施放了治疗法术");
            }
        });
        ctx.run(() -> {
            ctx.check(maid.distanceTo(stranger[0]) <= 8).as("陌生玩家在治疗术射程与治疗之环半径内").isTrue();
            ctx.check(stranger[0].getHealth()).as("陌生玩家的生命").isEqualTo(before);
        });
    }

    @DisplayName("以女仆为中心的范围治疗：女仆满血、半径内的主人缺血时也施放，主人回血")
    @Test
    void areaHealTriggersForWoundedOwner(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        Mob[] enemy = new Mob[1];
        ServerPlayer owner = ctx.get(() -> wounded(Owners.visitor(ctx, "TlmsSpellEngineOwner", -3, 0, 0), 1F));
        EntityMaid maid = ctx.get(() -> {
            enemy[0] = SpellEngineFixtures.dummy(ctx, 8, 0);
            EntityMaid caster = SpellEngineFixtures.caster(ctx, owner, 0, 0,
                    SpellEngineFixtures.staff(ctx, HOLY_STAFF, CIRCLE_OF_HEALING), SpellCombatFarTask.UID);
            // 远程任务会让女仆走位，主人可能出了治疗之环的半径；把移动速度压成 0，她留在原地施法
            caster.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            return caster;
        });
        ctx.await(FIRST_CAST_TICKS, "女仆锁定敌人", () -> maid.getTarget() == enemy[0]);
        ctx.watch(60, () -> {
            if (MaidSpellHooks.isOnCooldown(maid, MOD_ID, CIRCLE_OF_HEALING)) {
                throw ctx.fail("没有受益者缺血时女仆放了治疗之环");
            }
        });
        float before = ctx.get(() -> {
            owner.setHealth(owner.getMaxHealth() * 0.25F);
            return owner.getHealth();
        });
        SpellItemFixtures.awaitCooldown(ctx, maid, MOD_ID, CIRCLE_OF_HEALING, FIRST_CAST_TICKS);
        ctx.run(() -> {
            ctx.check(maid.getHealth()).as("女仆自己满血").isEqualTo(maid.getMaxHealth());
            ctx.check(owner.getHealth()).as("半径内缺血的主人被治疗之环回血").isGreaterThan(before);
        });
    }

    @DisplayName("法术黑名单：按完整注册名或 regex: 正则列入的法术女仆不施放")
    @Test
    void blacklistedSpellIsNotCast(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        Mob[] enemy = new Mob[1];
        EntityMaid maid = ctx.get(() -> {
            List<String> original = Config.ironsSpellBlacklist;
            ctx.cleanup(() -> Config.ironsSpellBlacklist = original);
            Config.ironsSpellBlacklist = List.of("regex:wizards:fire_.*");
            ServerPlayer owner = Owners.visitor(ctx, "TlmsSpellEngineOwner", -2, 0, -2);
            enemy[0] = SpellEngineFixtures.dummy(ctx, 8, 0);
            return SpellEngineFixtures.caster(ctx, owner, 0, 0,
                    SpellEngineFixtures.staff(ctx, FIRE_STAFF, SCORCH), SpellCombatFarTask.UID);
        });
        ISpellBookProvider<?, ?> provider = ctx.get(() -> SpellItemFixtures.provider(ctx, MOD_ID));
        ctx.await(FIRST_CAST_TICKS, "女仆锁定敌人", () -> maid.getTarget() == enemy[0]);
        ctx.watch(80, () -> {
            if (provider.isCasting(maid) || MaidSpellHooks.isOnCooldown(maid, MOD_ID, SCORCH)) {
                throw ctx.fail("女仆施放了黑名单里的法术");
            }
        });
        ctx.run(() -> {
            ctx.check(enemy[0].getHealth()).as("敌人的生命").isEqualTo(enemy[0].getMaxHealth());
            Config.ironsSpellBlacklist = List.of();
        });
        ctx.await(FIRST_CAST_TICKS, "解除黑名单后敌人被灼烧打掉血", () -> enemy[0].getHealth() < enemy[0].getMaxHealth());
    }

    /** 把测试玩家的生命设为上限的 ratio 倍，并压低饱食度，免得自然回血干扰对治疗的判断（服务端线程） */
    private static ServerPlayer wounded(ServerPlayer player, float ratio) {
        player.getFoodData().setFoodLevel(6);
        player.setHealth(player.getMaxHealth() * ratio);
        return player;
    }
}
