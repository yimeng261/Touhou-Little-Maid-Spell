package com.github.yimeng261.maidspell.test;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.api.MaidSpellHooks;
import com.github.yimeng261.maidspell.compat.MaidSpellAllyResolver;
import com.github.yimeng261.maidspell.spell.manager.SpellBookManager;
import com.github.yimeng261.maidspell.item.bauble.arcCross.ArcCrossBauble;
import io.redspace.ironsspellbooks.entity.spells.wall_of_fire.WallOfFireEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

@GameTestHolder(MaidSpellMod.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = MaidSpellMod.MOD_ID)
public class IronsCombatGameTest {
    private static final String IRONS = "irons_spellbooks";
    private static final String BARRAGE = "irons_spellbooks:flaming_barrage";
    private static final String SWORDS = "irons_spellbooks:summon_swords";
    private static final Map<Entity, List<String>> SHOTS = new WeakHashMap<>();

    @SubscribeEvent
    public static void countShots(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        var entity = event.getEntity();
        Entity owner = entity instanceof Projectile shot ? shot.getOwner()
                : entity instanceof WallOfFireEntity wall ? wall.getOwner() : null;
        if (owner == null) return;
        var record = SHOTS.get(owner);
        if (record != null) record.add(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
    }

    private static Mob enemy(GameTestHelper test) {
        var target = test.spawn(EntityType.HUSK, 8, 2, 3);
        target.setNoAi(true);
        target.setInvulnerable(true);
        return target;
    }

    private static EntityMaid maid(GameTestHelper test, String name) {
        var maid = (EntityMaid) test.spawn(BuiltInRegistries.ENTITY_TYPE.get(
                ResourceLocation.parse("touhou_little_maid:maid")), 2, 2, 3);
        var target = enemy(test);
        maid.setNoAi(true);
        maid.setTarget(target);
        maid.setItemSlot(EquipmentSlot.MAINHAND, IronsCastingGameTest.legacyBook(test, name));
        var provider = SpellBookManager.getProvider(IRONS);
        provider.handleItemStack(maid, maid.getMainHandItem(), true);
        provider.setTarget(maid, target);
        SHOTS.put(maid, new ArrayList<>());
        provider.castSpell(maid);
        test.assertTrue(provider.isCasting(maid), "Maid did not start " + name);
        return maid;
    }

    private static Mob boss(GameTestHelper test) {
        var boss = (Mob) test.spawn(BuiltInRegistries.ENTITY_TYPE.get(
                ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "stellar_witch")), 2, 2, 3);
        var target = enemy(test);
        // Keep customServerAiStep running for 3.x while preventing random skill selection.
        boss.removeAllGoals(goal -> true);
        boss.hurt(test.getLevel().damageSources().mobAttack(target), 1.0F);
        boss.setTarget(target);
        test.assertTrue(boss.getTarget() == target, "Boss not in combat");
        SHOTS.put(boss, new ArrayList<>());
        return boss;
    }

    private static void shots(GameTestHelper test, Mob caster, String id, int count) {
        var shots = SHOTS.get(caster);
        test.assertTrue(shots.stream().filter(id::equals).count() == count, "Expected " + count + " " + id + ", got " + shots);
    }

    private static void settled(GameTestHelper test, EntityMaid maid, String spell) {
        test.assertTrue(!SpellBookManager.getProvider(IRONS).isCasting(maid), "Maid still casting " + spell);
        test.assertTrue(!IronsTestApi.hasRecast(maid, spell), "Maid retained recast for " + spell);
        test.assertTrue(MaidSpellHooks.getCooldownRemaining(maid, IRONS, spell) > 0, "Missing cooldown for " + spell);
    }

    @GameTest(template = "iron_cast", timeoutTicks = 100)
    public static void maidBarrage(GameTestHelper test) {
        var maid = maid(test, "flaming_barrage");
        test.runAfterDelay(5, () -> {
            shots(test, maid, "irons_spellbooks:small_fireball", 1);
            test.assertTrue(IronsTestApi.hasRecast(maid, BARRAGE), "No barrage recast");
            test.assertTrue(MaidSpellHooks.getCooldownRemaining(maid, IRONS, BARRAGE) == 0, "Premature cooldown");
        });
        test.runAfterDelay(54, () -> {
            shots(test, maid, "irons_spellbooks:small_fireball", 5);
            settled(test, maid, BARRAGE);
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast", timeoutTicks = 60)
    public static void maidInterruptedBarrage(GameTestHelper test) {
        var maid = maid(test, "flaming_barrage");
        test.runAfterDelay(5, () -> SpellBookManager.getProvider(IRONS).stopCasting(maid));
        test.runAfterDelay(23, () -> {
            shots(test, maid, "irons_spellbooks:small_fireball", 1);
            settled(test, maid, BARRAGE);
            test.succeed();
        });
    }

    private static List<Entity> swords(GameTestHelper test, Mob caster) {
        var summons = test.getLevel().getEntities(caster, caster.getBoundingBox().inflate(24),
                entity -> entity.isAlive() && IronsTestApi.owns(caster, entity));
        test.assertTrue(summons.size() == 3, "Expected three owned swords, got " + summons.size());
        for (Entity summon : summons) {
            test.assertTrue(MaidSpellAllyResolver.areFriendly(caster, summon), "Friendly summon unrecognised " + summon);
        }
        return summons;
    }

    @GameTest(template = "iron_cast", timeoutTicks = 90)
    public static void maidSwords(GameTestHelper test) {
        var maid = maid(test, "summon_swords");
        test.runAfterDelay(4, () -> test.assertTrue(SpellBookManager.getProvider(IRONS).isCasting(maid),
                "Summoning stopped before completing"));
        test.runAfterDelay(41, () -> {
            swords(test, maid);
            settled(test, maid, SWORDS);
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast", timeoutTicks = 90)
    public static void bossSwords(GameTestHelper test) {
        var boss = boss(test);
        test.assertTrue(IronsTestApi.cast(boss, boss.getTarget(), SWORDS), "Boss summon failed");
        test.runAfterDelay(35, () -> {
            var summons = swords(test, boss);
            test.assertTrue(!IronsTestApi.casting(boss), "Boss stuck in summon cast");
            IronsTestApi.endFight(boss);
            test.runAfterDelay(4, () -> {
                test.assertTrue(summons.stream().noneMatch(Entity::isAlive), "Swords survived end of combat");
                test.assertTrue(!IronsTestApi.hasRecast(boss, SWORDS), "Summon recast retained after fight");
                test.succeed();
            });
        });
    }

    @GameTest(template = "iron_cast", timeoutTicks = 100)
    public static void bossBarrage(GameTestHelper test) {
        var boss = boss(test);
        for (int i = 0; i < 5; i++) {
            int index = i;
            test.runAfterDelay(1 + i * 10, () -> {
                test.assertTrue(!IronsTestApi.casting(boss), "Previous cast did not finish");
                test.assertTrue(IronsTestApi.cast(boss, boss.getTarget(), BARRAGE), "Boss failed cast " + index);
            });
        }
        test.runAfterDelay(5, () -> test.assertTrue(IronsTestApi.hasRecast(boss, BARRAGE), "Boss lost recast window"));
        test.runAfterDelay(50, () -> {
            shots(test, boss, "irons_spellbooks:small_fireball", 5);
            test.assertTrue(!IronsTestApi.casting(boss), "Boss stuck casting");
            test.assertTrue(!IronsTestApi.hasRecast(boss, BARRAGE), "Boss did not consume final recast");
            IronsTestApi.endFight(boss);
            test.assertTrue(!IronsTestApi.hasRecast(boss, BARRAGE), "Recast survived end of combat");
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast", timeoutTicks = 70)
    public static void bossCopyLong(GameTestHelper test) {
        var boss = boss(test);
        test.assertTrue(IronsTestApi.copy(boss, boss.getTarget(), "irons_spellbooks:fireball"), "Copy did not start");
        test.runAfterDelay(5, () -> {
            shots(test, boss, "irons_spellbooks:fireball", 1);
            test.assertTrue(!IronsTestApi.casting(boss), "Copy left boss casting");
        });
        test.runAfterDelay(45, () -> {
            shots(test, boss, "irons_spellbooks:fireball", 1);
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast", timeoutTicks = 80)
    public static void maidWallOfFire(GameTestHelper test) {
        var maid = maid(test, "wall_of_fire");
        test.runAfterDelay(5, () -> {
            test.assertTrue(IronsTestApi.hasRecast(maid, "irons_spellbooks:wall_of_fire"), "No wall recast");
            shots(test, maid, "irons_spellbooks:wall_of_fire", 0);
        });
        test.runAfterDelay(35, () -> {
            shots(test, maid, "irons_spellbooks:wall_of_fire", 1);
            settled(test, maid, "irons_spellbooks:wall_of_fire");
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast", timeoutTicks = 100)
    public static void bossWallOfFire(GameTestHelper test) {
        var boss = boss(test);
        String wall = "irons_spellbooks:wall_of_fire";
        for (int i = 0; i < 3; i++) {
            test.runAfterDelay(1 + i * 10, () ->
                    test.assertTrue(IronsTestApi.cast(boss, boss.getTarget(), wall), "Boss wall failed"));
        }
        test.runAfterDelay(5, () -> {
            test.assertTrue(IronsTestApi.hasRecast(boss, wall), "Boss wall lost its first anchor");
            shots(test, boss, wall, 0);
        });
        test.runAfterDelay(33, () -> {
            shots(test, boss, wall, 1);
            test.assertTrue(!IronsTestApi.hasRecast(boss, wall), "Wall recast not consumed");
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast", timeoutTicks = 100)
    public static void maidChannel(GameTestHelper test) {
        var maid = maid(test, "blaze_storm");
        test.runAfterDelay(25, () -> {
            test.assertTrue(SpellBookManager.getProvider(IRONS).isCasting(maid), "Channel ended too early");
            test.assertTrue(SHOTS.get(maid).size() >= 4, "Maid did not channel multiple times");
        });
        test.runAfterDelay(73, () -> {
            shots(test, maid, "irons_spellbooks:small_fireball", IronsTestApi.BLAZE_SHOTS);
            settled(test, maid, "irons_spellbooks:blaze_storm");
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast", timeoutTicks = 100)
    public static void bossInterrupt(GameTestHelper test) {
        var boss = boss(test);
        var target = boss.getTarget();
        test.assertTrue(IronsTestApi.cast(boss, target, "irons_spellbooks:fireball"), "Boss long cast failed");
        test.runAfterDelay(8, () -> {
            test.assertTrue(IronsTestApi.casting(boss), "Boss not charging");
            IronsTestApi.interrupt(boss);
        });
        test.runAfterDelay(14, () -> {
            test.assertTrue(!IronsTestApi.casting(boss), "Interrupted boss stuck");
            test.assertTrue(IronsTestApi.cast(boss, target, BARRAGE), "Cannot cast after interrupt");
        });
        test.runAfterDelay(20, () -> {
            test.assertTrue(IronsTestApi.hasRecast(boss, BARRAGE), "No active recast to interrupt");
            IronsTestApi.endFight(boss);
            test.assertTrue(!IronsTestApi.hasRecast(boss, BARRAGE), "Unfinished recast survived combat");
        });
        test.runAfterDelay(50, () -> {
            shots(test, boss, "irons_spellbooks:fireball", 0);
            shots(test, boss, "irons_spellbooks:small_fireball", 1);
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast", timeoutTicks = 100)
    public static void bossChannel(GameTestHelper test) {
        var boss = boss(test);
        test.assertTrue(IronsTestApi.cast(boss, boss.getTarget(), "irons_spellbooks:blaze_storm"), "Boss channel failed");
        test.runAfterDelay(25, () -> {
            test.assertTrue(IronsTestApi.casting(boss), "Boss channel ended too early");
            test.assertTrue(SHOTS.get(boss).size() >= 4, "Boss did not channel multiple times");
        });
        test.runAfterDelay(73, () -> {
            shots(test, boss, "irons_spellbooks:small_fireball", IronsTestApi.BLAZE_SHOTS);
            test.assertTrue(!IronsTestApi.casting(boss), "Boss still channeling");
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast")
    public static void bossCopyChannel(GameTestHelper test) {
        var boss = boss(test);
        test.assertTrue(IronsTestApi.copy(boss, boss.getTarget(), "irons_spellbooks:blaze_storm"), "Copy did not start");
        test.runAfterDelay(12, () -> {
            shots(test, boss, "irons_spellbooks:small_fireball", 1);
            test.assertTrue(!IronsTestApi.casting(boss), "Copied channel still active");
        });
        test.runAfterDelay(65, () -> {
            shots(test, boss, "irons_spellbooks:small_fireball", 1);
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast")
    public static void arcCross(GameTestHelper test) {
        var maid = (EntityMaid) test.spawn(BuiltInRegistries.ENTITY_TYPE.get(
                ResourceLocation.parse("touhou_little_maid:maid")), 2, 2, 3);
        new ArcCrossBauble().onTick(maid, ItemStack.EMPTY);
        for (var name : List.of("thunderstorm", "fortify")) {
            var id = ResourceLocation.fromNamespaceAndPath(IRONS, name);
            test.assertTrue(maid.hasEffect(BuiltInRegistries.MOB_EFFECT.getHolder(id).orElseThrow()), "Missing " + id);
        }
        test.succeed();
    }

    @GameTest(template = "iron_cast")
    public static void maidShotgun(GameTestHelper test) {
        var id = MaidSpellMod.MOD_ID + ":magic_shotgun";
        var maid = maid(test, id);
        test.runAfterDelay(6, () -> {
            shots(test, maid, MaidSpellMod.MOD_ID + ":modified_magic_missile", 4);
            settled(test, maid, id);
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast")
    public static void bossShotgun(GameTestHelper test) {
        var boss = boss(test);
        test.assertTrue(IronsTestApi.cast(boss, boss.getTarget(), MaidSpellMod.MOD_ID + ":magic_shotgun"), "Shotgun failed");
        test.runAfterDelay(6, () -> {
            shots(test, boss, MaidSpellMod.MOD_ID + ":modified_magic_missile", 4);
            test.assertTrue(!IronsTestApi.casting(boss), "Shotgun did not finish");
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast", timeoutTicks = 160)
    public static void bossRecastTimeout(GameTestHelper test) {
        var boss = boss(test);
        test.assertTrue(IronsTestApi.cast(boss, boss.getTarget(), BARRAGE), "Barrage failed");
        test.runAfterDelay(6, () -> test.assertTrue(IronsTestApi.hasRecast(boss, BARRAGE), "No barrage window"));
        test.runAfterDelay(135, () -> {
            test.assertTrue(!IronsTestApi.hasRecast(boss, BARRAGE), "Expired barrage window still active");
            shots(test, boss, "irons_spellbooks:small_fireball", 1);
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast")
    public static void maidCurioOnly(GameTestHelper test) {
        var maid = (EntityMaid) test.spawn(BuiltInRegistries.ENTITY_TYPE.get(
                ResourceLocation.parse("touhou_little_maid:maid")), 2, 2, 3);
        var target = enemy(test);
        maid.setNoAi(true);
        maid.setTarget(target);
        SHOTS.put(maid, new ArrayList<>());
        var inventory = CuriosApi.getCuriosInventory(maid).orElseThrow();
        test.assertTrue(inventory.getStacksHandler("spellbook").filter(handler -> handler.getSlots() > 0).isPresent(),
                "Missing spellbook slot, available " + inventory.getCurios().keySet());
        inventory.setEquippedCurio("spellbook", 0, IronsCastingGameTest.legacyBook(test, "fireball"));
        var provider = SpellBookManager.getProvider(IRONS);
        test.runAfterDelay(4, () -> {
            test.assertTrue(maid.getMainHandItem().isEmpty() && maid.getOffhandItem().isEmpty(), "Hands not empty");
            provider.setTarget(maid, target);
            provider.castSpell(maid);
            test.assertTrue(provider.isCasting(maid), "Curio-only cast failed");
        });
        test.runAfterDelay(51, () -> {
            shots(test, maid, "irons_spellbooks:fireball", 1);
            settled(test, maid, "irons_spellbooks:fireball");
            test.succeed();
        });
    }

    @GameTest(template = "iron_cast")
    public static void customRegistry(GameTestHelper test) {
        for (var name : List.of("corrupted_knight", "shadow_assassin", "elf_templar", "astro_mancer",
                "holy_construct", "stellar_witch")) {
            var id = ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, name);
            var type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElseThrow();
            test.assertTrue(type.create(test.getLevel()) instanceof Mob, "Cannot create " + id);
        }
        for (var name : List.of("starfall_modified", "magic_shotgun", "void_phase", "sword_prison", "teleport_modified",
                "star_shadow_strike", "triple_star_arrow", "companion_black_hole", "spellbreaking_echo",
                "astral_foresight", "stellar_mirage", "seven_star_guidance", "palm_black_hole")) {
            var id = ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, name);
            test.assertTrue(IronsTestApi.registered(id), "Missing spell " + id);
        }
        test.succeed();
    }
}
