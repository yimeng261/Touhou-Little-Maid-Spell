package com.github.yimeng261.maidspell.stagewright.scenes;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.MagicalWinefoxBossEntity;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.WinefoxAction;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.WinefoxBossHealthController;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.WinefoxBossSpellAction;
import com.github.yimeng261.maidspell.effect.MaidSpellEffects;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatEffects;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatSpells;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.spell.VoidPhaseSpell;
import net.minecraft.world.effect.MobEffectInstance;
import com.github.yimeng261.maidspell.item.MaidSpellCreativeTab;
import com.github.yimeng261.maidspell.stagewright.support.Actors;
import com.github.yimeng261.maidspell.stagewright.support.Lang;
import com.github.yimeng261.maidspell.stagewright.support.Owners;
import com.github.yimeng261.maidspell.stagewright.support.Reflect;
import com.github.yimeng261.maidspell.stagewright.support.Stage;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellSlot;
import net.magicterra.stagewright.test.Game;
import net.magicterra.stagewright.test.KnownIssue;
import net.magicterra.stagewright.test.Locks;
import net.magicterra.stagewright.test.Plot;
import net.magicterra.stagewright.test.Scene;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static com.github.yimeng261.maidspell.stagewright.support.Checks.NS;

/**
 * 星之魔女系列内容（需要铁魔法）：9 个法术的获取限制与文案、创造物品栏两页、长剑/法杖/法帽/投枪的附魔与属性、
 * 星锚珍珠、归星配方、投枪投掷。
 */
@Scene("tlms")
@DisplayName("星之魔女系列内容")
@ResourceLock(Locks.TICK_RATE)
class StellarContentTest {
    private static final List<String> EXCLUSIVE_SPELLS = List.of("starfall_modified", "magic_shotgun", "void_phase",
            "sword_prison", "teleport_modified", "star_shadow_strike", "triple_star_arrow",
            "palm_black_hole", "seven_star_guidance", "three_enclosures");
    private static final List<String> OBTAINABLE_SPELLS = List.of("companion_black_hole", "spellbreaking_echo");
    /** 只有星之魔女自己放、卷轴玩家拿不到的法术，没有说明文本。 */
    private static final String NO_GUIDE = "palm_black_hole";
    private static final String NO_ICON = "three_enclosures";
    private static final String SPEAR = NS + "star_shadow_spear";

    private static AbstractSpell spell(String path) {
        return SpellRegistry.getSpell(ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, path));
    }

    @DisplayName("星之魔女专属法术已注册，不能在抄写台合成，也不会出现在战利品卷轴里")
    @Test
    void exclusiveNotCraftableOrLootable(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter).fastForward();
        ctx.run(() -> {
            for (String id : EXCLUSIVE_SPELLS) {
                AbstractSpell spell = spell(id);
                ctx.check(spell.getSpellName()).as(id + " 已注册").isEqualTo(id);
                ctx.check(spell.allowCrafting()).as(id + " 能在抄写台合成").isFalse();
                ctx.check(spell.allowLooting()).as(id + " 会出现在战利品卷轴里").isFalse();
            }
        });
    }

    @DisplayName("伴星黑洞与破法回响能在抄写台合成")
    @Test
    void companionSpellsCraftable(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter).fastForward();
        ctx.run(() -> {
            for (String id : OBTAINABLE_SPELLS) {
                ctx.check(spell(id).allowCrafting()).as(id + " 能在抄写台合成").isTrue();
            }
        });
    }

    /**
     * 名称（spell.&lt;ns&gt;.&lt;id&gt;）与说明（.guide）中英日三种语言都有，图标贴图存在。
     * 掌心黑洞的卷轴玩家拿不到，不查说明；三垣连星缺图标由 {@link #threeEnclosuresIcon} 单独记为已知问题。
     */
    @DisplayName("星之魔女系列法术的名称与说明在中英日文下都有，图标贴图存在")
    @Test
    void namesDescriptionsIcons(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter).fastForward();
        ctx.run(() -> {
            Map<String, String> en = Lang.read("en_us");
            Map<String, String> zh = Lang.read("zh_cn");
            Map<String, String> ja = Lang.read("ja_jp");
            List<String> missing = new ArrayList<>();
            for (String id : concat(EXCLUSIVE_SPELLS, OBTAINABLE_SPELLS)) {
                AbstractSpell spell = spell(id);
                List<String> keys = id.equals(NO_GUIDE) ? List.of(spell.getComponentId())
                        : List.of(spell.getComponentId(), spell.getComponentId() + ".guide");
                for (String key : keys) {
                    if (!en.containsKey(key)) {
                        missing.add("en_us " + key);
                    }
                    if (!zh.containsKey(key)) {
                        missing.add("zh_cn " + key);
                    }
                    if (!ja.containsKey(key)) {
                        missing.add("ja_jp " + key);
                    }
                }
                if (!id.equals(NO_ICON) && !hasIcon(spell)) {
                    missing.add("图标 " + spell.getSpellIconResource());
                }
            }
            ctx.check(missing).as("缺少的法术文案与图标").isEmpty();
        });
    }

    @DisplayName("三垣连星的法术图标存在")
    @Test
    @KnownIssue("上游没有提供 textures/gui/spell_icons/three_enclosures.png，卷轴与配置界面显示缺失贴图")
    void threeEnclosuresIcon(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter);
        ctx.run(() -> ctx.check(hasIcon(spell(NO_ICON))).as("三垣连星图标").isTrue());
    }

    private static boolean hasIcon(AbstractSpell spell) {
        ResourceLocation icon = spell.getSpellIconResource();
        return StellarContentTest.class.getResource("/assets/" + icon.getNamespace() + "/" + icon.getPath()) != null;
    }

    private static List<String> concat(List<String> a, List<String> b) {
        List<String> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    private static Set<String> tabItems(Stage ctx, CreativeModeTab tab) {
        CreativeModeTabs.tryRebuildTabContents(FeatureFlags.DEFAULT_FLAGS, true, ctx.server().registryAccess());
        Set<String> out = new TreeSet<>();
        tab.getDisplayItems().forEach(stack -> out.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()));
        return out;
    }

    /** 饰品页有星锚珍珠；杂项页有装备、材料、寻风之铃、花草、压制石和管理员工具，且排在饰品页之后。 */
    @DisplayName("创造物品栏饰品页有星锚珍珠，杂项页有相关物品且排在饰品页之后")
    @Test
    void creativeTabs(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter).fastForward();
        ctx.run(() -> {
            Set<String> baubles = tabItems(ctx, MaidSpellCreativeTab.MAID_SPELL_BAUBLE_TAB.get());
            Set<String> misc = tabItems(ctx, MaidSpellCreativeTab.MAID_SPELL_MISC_TAB.get());
            ctx.check(baubles.contains(NS + "staranchor_pearl")).as("饰品页有星锚珍珠").isTrue();
            List<String> missing = new ArrayList<>();
            for (String id : List.of("star_shadow_longsword", "star_shadow_staff", "star_witch_hat", "starglint_dagger",
                    "nebula_core", "star_meteorite", "ritual_hilt", "returning_star", "wind_seeking_bell", "scarlet_zhuhua",
                    "yue_linglan", "jingxu_youlan", "star_glow_flower_cluster", "suppression_stone", "owner_clear_tool")) {
                if (!misc.contains(NS + id)) {
                    missing.add(id);
                }
            }
            ctx.check(missing).as("杂项页缺少的物品").isEmpty();
            List<CreativeModeTab> tabs = CreativeModeTabs.allTabs();
            ctx.check(tabs.indexOf(MaidSpellCreativeTab.MAID_SPELL_MISC_TAB.get()))
                    .as("杂项页的位置（饰品页在 " + tabs.indexOf(MaidSpellCreativeTab.MAID_SPELL_BAUBLE_TAB.get()) + "）")
                    .isGreaterThan(tabs.indexOf(MaidSpellCreativeTab.MAID_SPELL_BAUBLE_TAB.get()));
        });
    }

    private static Holder<Enchantment> enchantment(Stage ctx, ResourceKey<Enchantment> key) {
        return ctx.server().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key);
    }

    /** 附魔台/铁砧上能附的附魔：长剑剑类、法帽头盔类、法杖可附耐久、经验修补及剑类附魔、投枪三叉戟类。 */
    @DisplayName("星之魔女系列装备与投枪在附魔台和铁砧上能附的附魔符合设计")
    @Test
    void enchantability(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter).fastForward();
        ctx.run(() -> {
            Map<String, Boolean> actual = new TreeMap<>();
            Map<String, Boolean> expected = new TreeMap<>();
            record Case(String item, ResourceKey<Enchantment> enchantment, boolean allowed) {
            }
            List<Case> cases = List.of(
                    new Case("star_shadow_longsword", Enchantments.SHARPNESS, true),
                    new Case("star_shadow_longsword", Enchantments.LOOTING, true),
                    new Case("star_witch_hat", Enchantments.PROTECTION, true),
                    new Case("star_witch_hat", Enchantments.RESPIRATION, true),
                    new Case("star_witch_hat", Enchantments.SHARPNESS, false),
                    new Case("star_shadow_staff", Enchantments.UNBREAKING, true),
                    new Case("star_shadow_staff", Enchantments.MENDING, true),
                    new Case("star_shadow_staff", Enchantments.SHARPNESS, true),
                    new Case("star_shadow_spear", Enchantments.LOYALTY, true),
                    new Case("star_shadow_spear", Enchantments.CHANNELING, true),
                    new Case("star_shadow_spear", Enchantments.IMPALING, true),
                    new Case("star_shadow_spear", Enchantments.RIPTIDE, true),
                    new Case("star_shadow_spear", Enchantments.UNBREAKING, true),
                    new Case("star_shadow_spear", Enchantments.MENDING, true));
            for (Case c : cases) {
                ItemStack stack = Actors.stack(NS + c.item());
                String name = c.item() + " + " + c.enchantment().location().getPath();
                actual.put(name, enchantment(ctx, c.enchantment()).value().canEnchant(stack));
                expected.put(name, c.allowed());
            }
            ctx.check(actual).as("能否附魔").isEqualTo(expected);
        });
    }

    /** 长剑自带虚空相变、可用紫水晶修复；法帽加法力上限、法术强度、冷却缩减；投枪伤害与三叉戟相同。 */
    @DisplayName("星影长剑自带虚空相变且可用紫水晶修复，星之魔女法帽加法力上限、法术强度与冷却缩减，投枪伤害与三叉戟相同")
    @Test
    void longswordAndHat(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter).fastForward();
        ctx.run(() -> {
            ItemStack sword = Actors.stack(NS + "star_shadow_longsword");
            List<String> spells = new ArrayList<>();
            if (ISpellContainer.isSpellContainer(sword)) {
                for (SpellSlot slot : ISpellContainer.get(sword).getAllSpells()) {
                    spells.add(slot.getSpell().getSpellResource().toString());
                }
            }
            ctx.check(spells.contains(NS + "void_phase")).as("长剑自带的法术 " + spells + " 含虚空相变").isTrue();
            ctx.check(sword.getItem().isValidRepairItem(sword, new ItemStack(Items.AMETHYST_SHARD))).as("紫水晶能修长剑").isTrue();
            Set<String> hat = new TreeSet<>();
            Actors.stack(NS + "star_witch_hat").getAttributeModifiers().modifiers()
                    .forEach(entry -> hat.add(entry.attribute().getRegisteredName()));
            for (String attribute : List.of("irons_spellbooks:max_mana", "irons_spellbooks:spell_power", "irons_spellbooks:cooldown_reduction")) {
                ctx.check(hat.contains(attribute)).as("法帽属性 " + hat + " 含 " + attribute).isTrue();
            }
            ctx.check(attackDamage(Actors.stack(SPEAR))).as("投枪的攻击伤害加成（与三叉戟对照）")
                    .isEqualTo(attackDamage(new ItemStack(Items.TRIDENT)));
        });
    }

    private static List<Double> attackDamage(ItemStack stack) {
        List<Double> out = new ArrayList<>();
        ItemAttributeModifiers modifiers = stack.getAttributeModifiers();
        modifiers.modifiers().stream()
                .filter(e -> e.attribute().is(Attributes.ATTACK_DAMAGE) && e.slot() == EquipmentSlotGroup.MAINHAND)
                .forEach(e -> out.add(e.modifier().amount()));
        return out;
    }

    @DisplayName("四个秘银锭围着星陨石合成归星")
    @Test
    void returningStarRecipe(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter).fastForward();
        ctx.run(() -> {
            ItemStack mithril = Actors.stack("irons_spellbooks:mithril_ingot");
            ItemStack meteorite = Actors.stack(NS + "star_meteorite");
            ItemStack e = ItemStack.EMPTY;
            CraftingInput input = CraftingInput.of(3, 3, List.of(e, mithril, e, mithril, meteorite, mithril, e, mithril, e));
            ServerLevel level = ctx.level();
            String result = ctx.server().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                    .map(r -> BuiltInRegistries.ITEM.getKey(r.value().assemble(input, level.registryAccess()).getItem()).toString())
                    .orElse("<无配方>");
            ctx.check(result).as("四个秘银锭围着星陨石合成的结果").isEqualTo(NS + "returning_star");
        });
    }

    /** 玩家右键：耗 8 点耐久、获得 35 秒虚空漫步并进入 30 秒冷却，期间虚空伤害减免 95%；虚空漫步仍在时冷却结束可再次使用；耐久见底时碎掉；不可修复。 */
    @DisplayName("星锚珍珠玩家右键：耗 8 点耐久、获得虚空漫步并进入冷却，期间虚空伤害减免 95%，虚空漫步仍在时冷却结束可再次使用，耐久见底时碎掉且不可修复")
    @Test
    void playerUse(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter).fastForward();
        ctx.run(() -> {
            ServerPlayer player = Owners.visitor(ctx, "TlmsPearlUser", 0, 0, 0);
            ItemStack pearl = Actors.stack(NS + "staranchor_pearl");
            player.setItemInHand(InteractionHand.MAIN_HAND, pearl);
            pearl.getItem().use(ctx.level(), player, InteractionHand.MAIN_HAND);
            ctx.check(pearl.getDamageValue()).as("用一次后的耐久损耗").isEqualTo(8);
            ctx.check(player.hasEffect(MaidSpellEffects.VOID_WALK)).as("获得虚空漫步").isTrue();
            ctx.check(player.getEffect(MaidSpellEffects.VOID_WALK).getDuration()).as("虚空漫步时长").isBetween(690, 700);
            ctx.check(player.getCooldowns().isOnCooldown(pearl.getItem())).as("用后进入冷却").isTrue();
            float before = player.getHealth();
            player.invulnerableTime = 0;
            player.hurt(player.damageSources().fellOutOfWorld(), 4);
            ctx.check(player.getHealth()).as("虚空漫步期间受虚空伤害后的生命").isCloseTo(before - 4 * 0.05f, 1e-3f);
            ctx.check(pearl.isRepairable()).as("星锚珍珠可修复").isFalse();
            int damage = pearl.getDamageValue();
            pearl.getItem().use(ctx.level(), player, InteractionHand.MAIN_HAND);
            ctx.check(pearl.getDamageValue()).as("冷却中重复使用不消耗耐久").isEqualTo(damage);
            player.getCooldowns().removeCooldown(pearl.getItem());
            pearl.getItem().use(ctx.level(), player, InteractionHand.MAIN_HAND);
            ctx.check(pearl.getDamageValue()).as("虚空漫步仍在时再次使用的耐久损耗").isEqualTo(damage + 8);
            ctx.check(player.getCooldowns().isOnCooldown(pearl.getItem())).as("虚空漫步仍在时再次使用后进入冷却").isTrue();
            player.removeEffect(MaidSpellEffects.VOID_WALK);
            player.getCooldowns().removeCooldown(pearl.getItem());
            pearl.setDamageValue(pearl.getMaxDamage() - 4);
            pearl.getItem().use(ctx.level(), player, InteractionHand.MAIN_HAND);
            ctx.check(player.getMainHandItem().isEmpty()).as("耐久耗尽后珍珠碎掉").isTrue();
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        });
    }

    /** 右键的冲击波：6 格内的敌人眩晕 6 秒，自己、自己的女仆、创造模式玩家与 6 格外的不受影响；被眩晕的玩家攻击被取消。 */
    @DisplayName("星锚珍珠冲击波：6 格内敌人眩晕 6 秒，自己、友方、创造模式玩家与圈外不受影响，被眩晕的玩家攻击被取消")
    @Test
    void shockwaveScope(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        ctx.run(() -> {
            ServerPlayer player = Owners.visitor(ctx, "TlmsPearlShock", 0, 0, 0);
            Mob near = Actors.spawn(ctx, "minecraft:zombie", 5, 0, 0, true);
            Mob far = Actors.spawn(ctx, "minecraft:zombie", 8, 0, 0, true);
            EntityMaid maid = Owners.maid(ctx, player, 0, 0, 3);
            ServerPlayer creative = Owners.visitor(ctx, "TlmsPearlCreative", -3, 0, 0);
            creative.setGameMode(GameType.CREATIVE);
            ServerPlayer survivor = Owners.visitor(ctx, "TlmsPearlSurvivor", 0, 0, -3);
            ItemStack pearl = Actors.stack(NS + "staranchor_pearl");
            player.setItemInHand(InteractionHand.MAIN_HAND, pearl);
            pearl.getItem().use(ctx.level(), player, InteractionHand.MAIN_HAND);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            ctx.check(near.hasEffect(MaidSpellEffects.STARANCHOR_STUN)).as("5 格处的僵尸被眩晕").isTrue();
            if (near.hasEffect(MaidSpellEffects.STARANCHOR_STUN)) {
                ctx.check(near.getEffect(MaidSpellEffects.STARANCHOR_STUN).getDuration()).as("眩晕时长").isEqualTo(120);
            }
            ctx.check(far.hasEffect(MaidSpellEffects.STARANCHOR_STUN)).as("8 格处的僵尸被眩晕").isFalse();
            ctx.check(player.hasEffect(MaidSpellEffects.STARANCHOR_STUN)).as("使用者自己被眩晕").isFalse();
            ctx.check(maid.hasEffect(MaidSpellEffects.STARANCHOR_STUN)).as("使用者的女仆被眩晕").isFalse();
            ctx.check(creative.hasEffect(MaidSpellEffects.STARANCHOR_STUN)).as("创造模式玩家被眩晕").isFalse();
            ctx.check(survivor.hasEffect(MaidSpellEffects.STARANCHOR_STUN)).as("生存模式的另一名玩家被眩晕").isTrue();
            boolean canceled = NeoForge.EVENT_BUS.post(new AttackEntityEvent(survivor, near)).isCanceled();
            ctx.check(canceled).as("被眩晕的玩家攻击被取消").isTrue();
        });
    }

    /** 带虚空相变的攻击者同一 tick 先打 1 再打 2：第二击按差值 1 结算不被吞，两击各追加一次虚空伤害。 */
    @DisplayName("虚空相变同一 tick 连续两击：第二击不被吞，每次实际造成的伤害各追加一次")
    @Test
    void voidPhaseSameTickHits(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter);
        ctx.run(() -> {
            Mob attacker = Actors.spawn(ctx, "minecraft:zombie", 2, 0, 0, true);
            Mob target = Actors.spawn(ctx, "minecraft:pig", 0, 0, 0, true);
            target.setHealth(target.getMaxHealth());
            attacker.addEffect(new MobEffectInstance(IronsSpellbooksCompatEffects.VOID_PHASE, 200, 2));
            float bonus = ((VoidPhaseSpell) IronsSpellbooksCompatSpells.VOID_PHASE.get()).getBonusDamage(3, attacker);
            ctx.record("bonus", bonus);
            ctx.check(bonus).as("每次追加的虚空伤害").isGreaterThan(0.0F);
            float before = target.getHealth();
            target.hurt(target.damageSources().mobAttack(attacker), 1.0F);
            float afterFirst = target.getHealth();
            target.hurt(target.damageSources().mobAttack(attacker), 2.0F);
            ctx.check(before - afterFirst).as("第一击共掉血").isCloseTo(1.0F + bonus, 1e-3f);
            ctx.check(before - target.getHealth()).as("两击共掉血").isCloseTo(2.0F + 2 * bonus, 1e-3f);
        });
    }

    /**
     * 虚空漫步只减虚空伤害：摔落、生物攻击照常全额；在吸收之前结算，减免后的伤害再被吸收扣除；效果结束后虚空伤害恢复全额。
     */
    @DisplayName("虚空漫步只减虚空伤害，摔落照常全额，减免后的伤害再被吸收扣除，效果结束后恢复全额")
    @Test
    void voidWalkOnlyCutsVoidDamage(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter).fastForward();
        ctx.run(() -> {
            ServerPlayer player = Owners.visitor(ctx, "TlmsPearlVoid", 0, 0, 0);
            player.addEffect(new net.minecraft.world.effect.MobEffectInstance(MaidSpellEffects.VOID_WALK, 200, 0));

            float before = player.getHealth();
            player.invulnerableTime = 0;
            player.hurt(player.damageSources().fall(), 3);
            ctx.check(player.getHealth()).as("虚空漫步期间的摔落伤害").isCloseTo(before - 3, 1e-3f);

            player.setHealth(before);
            // 吸收量会被夹在最大吸收属性以内，默认是 0
            player.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(20.0D);
            player.setAbsorptionAmount(2.0F);
            player.invulnerableTime = 0;
            player.hurt(player.damageSources().fellOutOfWorld(), 4);
            ctx.check(player.getHealth()).as("吸收足够时虚空伤害不扣生命").isCloseTo(before, 1e-3f);
            ctx.check(player.getAbsorptionAmount()).as("减免后的 0.2 点被吸收扣除").isCloseTo(1.8f, 1e-3f);

            player.setAbsorptionAmount(0.0F);
            player.removeEffect(MaidSpellEffects.VOID_WALK);
            player.invulnerableTime = 0;
            player.hurt(player.damageSources().fellOutOfWorld(), 4);
            ctx.check(player.getHealth()).as("效果结束后的虚空伤害").isCloseTo(before - 4, 1e-3f);
            player.setHealth(before);
        });
    }

    /** 三种语言的 desc2 都写着减伤 95%，且格式化占位符个数与参数个数（耐久、秒数、冷却秒数）一致，百分号已转义。 */
    @DisplayName("星锚珍珠三种语言的 desc2 都写着减伤 95%，占位符个数正确且百分号已转义")
    @Test
    void tooltipSays95(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter).fastForward();
        ctx.run(() -> {
            String key = "item.touhou_little_maid_spell.staranchor_pearl.desc2";
            for (String code : List.of("zh_cn", "en_us", "ja_jp")) {
                String text = Lang.read(code).get(key);
                ctx.check(text != null).as(code + " 有 desc2").isTrue();
                if (text == null) {
                    continue;
                }
                ctx.check(text.contains("95%%")).as(code + " 百分号已转义为 95%%").isTrue();
                ctx.check(text.replace("%%", "").split("%s", -1).length - 1).as(code + " 的 %s 个数").isEqualTo(3);
                ctx.check(String.format(text, 8, 35, 30).contains("95%")).as(code + " 格式化后含 95%").isTrue();
            }
        });
    }

    @DisplayName("戴星锚珍珠的女仆受虚空伤害时挡下一次，珍珠损耗 1 点耐久")
    @Test
    void maidBlocksVoid(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter).fastForward();
        EntityMaid maid = ctx.get(() -> {
            EntityMaid spawned = Actors.stillMaid(ctx, 0, 0, 0);
            Actors.equipBauble(spawned, NS + "staranchor_pearl");
            return spawned;
        });
        ctx.ticks(2);
        ctx.run(() -> {
            float before = maid.getHealth();
            maid.invulnerableTime = 0;
            maid.hurt(maid.damageSources().fellOutOfWorld(), 4);
            ctx.check(maid.getHealth()).as("女仆受虚空伤害后的生命").isCloseTo(before, 1e-3f);
            ctx.check(maid.getMaidBauble().getStackInSlot(0).getDamageValue()).as("挡一次后的耐久损耗").isEqualTo(1);
        });
    }

    /** 生存模式投出：手上的投枪用掉，实体可捡回且捡回的是星影投枪；创造模式投出：手上不少，实体只许创造模式捡。 */
    @DisplayName("投枪生存模式投出后手上用掉、实体可捡回，创造模式投出后手上不少、实体只许创造模式捡")
    @Test
    void throwSurvivalAndCreative(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter).fastForward();
        ctx.run(() -> {
            ServerLevel level = ctx.level();
            ServerPlayer player = Owners.visitor(ctx, "TlmsSpearThrower", 0, 0, 0);
            ctx.check(BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(SPEAR)).create(level) != null).as("能召唤投枪实体").isTrue();
            Map<String, String> actual = new TreeMap<>();
            for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
                player.setGameMode(mode);
                ItemStack spear = Actors.stack(SPEAR);
                player.setItemInHand(InteractionHand.MAIN_HAND, spear);
                spear.getItem().releaseUsing(spear, level, player, spear.getUseDuration(player) - 20);
                AbstractArrow thrown = level.getEntitiesOfClass(AbstractArrow.class, new AABB(player.blockPosition()).inflate(4),
                        e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals(SPEAR)).stream().findFirst().orElse(null);
                if (thrown == null) {
                    actual.put(mode.getName(), "没投出");
                    continue;
                }
                CompoundTag saved = thrown.saveWithoutId(new CompoundTag());
                actual.put(mode.getName(), "手上剩 " + player.getMainHandItem().getCount() + "，拾取 " + thrown.pickup
                        + "，捡回 " + saved.getCompound("item").getString("id"));
                thrown.discard();
            }
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            ctx.check(actual).as("投出后的状态").isEqualTo(Map.of(
                    "survival", "手上剩 0，拾取 ALLOWED，捡回 " + SPEAR,
                    "creative", "手上剩 1，拾取 CREATIVE_ONLY，捡回 " + SPEAR));
        });
    }

    private static final List<WinefoxAction> SWORD_ACTIONS = List.of(
            WinefoxAction.SWORD_ATTACK_1, WinefoxAction.SWORD_ATTACK_2,
            WinefoxAction.SWORD_ATTACK_3, WinefoxAction.SWORD_ATTACK_4);
    private static final String WINEFOX_ARM_ANIMATION = "/assets/touhou_little_maid_spell/tlm_custom_pack/"
            + "star_witch_winefox-1.0.0/assets/touhou_little_maid_spell/animation/"
            + "touhou_little_maid_spell.stellar_witch.arm.animation.json";

    /** 每一击的出手 tick，最后一项是连段结束、AI 被放开的 tick。 */
    private static List<Integer> comboTimeline(Stage ctx, int hits) {
        List<Integer> ticks = new ArrayList<>();
        int tick = 0;
        ticks.add(tick);
        for (int i = 0; i < hits; i++) {
            WinefoxAction action = SWORD_ACTIONS.get(i);
            int cooldown = action.meleeCooldownTicks(i + 1 < hits);
            ctx.check(cooldown >= action.followUpTicks()).as(action.name() + " 冷却不短于接续窗口").isTrue();
            tick += cooldown;
            ticks.add(tick);
        }
        return ticks;
    }

    /** 连段中途按接续窗口出手，最后一击等完整收招后才放开 AI。 */
    @DisplayName("星之魔女近战连段中途按接续窗口出手，最后一击等完整收招后才放开 AI")
    @Test
    void meleeComboTimeline(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter).fastForward();
        ctx.run(() -> {
            ctx.check(comboTimeline(ctx, 3)).as("三连击时间线").isEqualTo(List.of(0, 12, 24, 42));
            ctx.check(comboTimeline(ctx, 4)).as("四连击时间线").isEqualTo(List.of(0, 12, 24, 36, 55));
        });
    }

    /** 只有剑系动作允许提前接续，其余动作的接续窗口就是总时长。 */
    @DisplayName("只有剑系动作允许提前接续，其余动作的接续窗口等于总时长")
    @Test
    void followUpOnlySwordActions(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter).fastForward();
        ctx.run(() -> {
            List<String> early = new ArrayList<>();
            for (WinefoxAction action : WinefoxAction.values()) {
                if (action.followUpTicks() != action.durationTicks()) {
                    early.add(action.name());
                }
            }
            ctx.check(early).as("接续窗口早于总时长的动作").isEqualTo(SWORD_ACTIONS.stream().map(Enum::name).toList());
        });
    }

    /** 剑系动作的事件都落在接续窗口之内，完整收招等于动画文件里的时长。 */
    @DisplayName("剑系动作的事件都落在接续窗口之内，完整收招等于动画文件里的时长")
    @Test
    void swordFollowUpKeepsEventsAndRecovery(Game game, Plot plot, TestReporter reporter) {
        Stage ctx = Stage.sky(game, plot, reporter).fastForward();
        ctx.run(() -> {
            JsonObject animations;
            try (InputStream in = StellarContentTest.class.getResourceAsStream(WINEFOX_ARM_ANIMATION)) {
                if (in == null) {
                    ctx.check(false).as("星之魔女手臂动画文件存在").isTrue();
                    return;
                }
                animations = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                        .getAsJsonObject().getAsJsonObject("animations");
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            for (WinefoxAction action : SWORD_ACTIONS) {
                double length = animations.getAsJsonObject(action.animationName()).get("animation_length").getAsDouble();
                ctx.check(action.meleeCooldownTicks(false)).as(action.name() + " 完整收招等于动画时长").isEqualTo((int) Math.ceil(length * 20));
                ctx.check(action.followUpTicks() > 0 && action.followUpTicks() < action.durationTicks())
                        .as(action.name() + " 接续窗口在总时长之内").isTrue();
                for (WinefoxAction.Event event : action.events()) {
                    ctx.check(event.tick() < action.followUpTicks()).as(action.name() + " 事件 " + event + " 落在接续窗口内").isTrue();
                }
            }
        });
    }

    /** 开战、压血到二阶段线以下、等 120t 转场播完，留足余量。 */
    private static final int SPELL_TURN_SETUP = 220;
    /** 一套连段最长 55t，收招后法术决策要等满收招时长，再加吟唱；900t 足够看到三套以上。 */
    private static final int SPELL_TURN_WATCH = 900;
    /** 每 tick 写回的检查冷却，远大于观察窗。 */
    private static final int SUPPRESSED = 100_000;

    /**
     * 目标钉在身边时，每套连段收招后先做一次法术决策，再起下一套。
     *
     * <p>投枪、虚空相位、治疗、追击传送、深渊庇佑、破法回响这些排在近战之前的分支每 tick 压住，
     * 只留近战与常规法术决策两条路。法术决策以 {@code spellDecisionCooldown} 在非收招 tick 被重新拉高为准，
     * 不论这次决策最后放没放出法术。
     */
    @DisplayName("星之魔女二阶段近战连段每套收招后先做一次法术决策，再起下一套")
    @Test
    void comboYieldsSpellTurn(Game game, @Plot.Size(32) @Plot.Centered Plot plot, TestReporter reporter) {
        Stage ctx = Stage.flat(game, plot, reporter).fastForward();
        MagicalWinefoxBossEntity boss = ctx.get(() -> Actors.spawn(ctx, NS + "stellar_witch", 0, 0, 0, false));
        Mob dummy = ctx.get(() -> {
            Mob husk = Actors.spawn(ctx, "minecraft:husk", 2, 0, 0, true);
            husk.setInvulnerable(true);
            return husk;
        });
        Vec3 anchor = ctx.get(dummy::position);
        ctx.await(20, "星之魔女入世", () -> boss.tickCount >= 2);
        boolean engaged = ctx.get(() -> Reflect.<Boolean>call(boss, MagicalWinefoxBossEntity.class, "beginMobCombat",
                new Class<?>[]{LivingEntity.class}, dummy));
        if (!engaged) {
            throw ctx.fail("星之魔女没有对假人开战");
        }
        Goal goal = ctx.get(() -> {
            Goal found = combatGoal(boss);
            float max = Reflect.<Float>call(boss, MagicalWinefoxBossEntity.class, "maidspell$bossMaxHealth", new Class<?>[0]);
            WinefoxBossHealthController.withCause(boss, WinefoxBossHealthController.Cause.ADMIN,
                    () -> boss.setHealth(max * 0.4F));
            return found;
        });
        ctx.await(SPELL_TURN_SETUP, "星之魔女进入二阶段且转场结束", () -> {
            pin(dummy, anchor);
            suppressSideBranches(goal);
            return boss.isPhaseTwo() && !boss.isTransitioning();
        });

        Class<?> type = goal.getClass();
        List<String> events = new ArrayList<>();
        int[] previous = ctx.get(() -> new int[]{Reflect.<Integer>field(goal, type, "meleeComboRemaining"),
                Reflect.<Integer>field(goal, type, "spellDecisionCooldown")});
        int start = ctx.tick();
        ctx.watch(SPELL_TURN_WATCH, () -> {
            pin(dummy, anchor);
            suppressSideBranches(goal);
            int combo = Reflect.field(goal, type, "meleeComboRemaining");
            int decision = Reflect.field(goal, type, "spellDecisionCooldown");
            int at = ctx.tick() - start;
            if (!boss.isPhaseTwo() && (events.isEmpty() || !events.getLast().startsWith("phase1@"))) {
                events.add("phase1@" + at + "/" + String.format("%.1f/%.1f", boss.getHealth(), boss.getMaxHealth())
                        + (boss.isAlive() ? "" : "/dead") + (boss.isRemoved() ? "/removed" : ""));
            }
            if (previous[0] > 0 && combo == 0) {
                events.add("end@" + at);
            } else if (previous[0] == 0 && combo > 0) {
                events.add("start@" + at);
            } else if (decision > previous[1]) {
                events.add("spell@" + at + "/" + String.format("%.1f", Math.sqrt(boss.distanceToSqr(dummy))));
            }
            previous[0] = combo;
            previous[1] = decision;
        });

        ctx.record("events", events);
        ctx.check(ctx.get(boss::isPhaseTwo)).as("观察窗结束时仍在二阶段").isTrue();
        int rounds = 0;
        List<String> starved = new ArrayList<>();
        for (int i = 0; i < events.size(); i++) {
            if (!events.get(i).startsWith("end@")) {
                continue;
            }
            int next = i + 1;
            while (next < events.size() && !events.get(next).startsWith("start@")) {
                ++next;
            }
            if (next == events.size()) {
                break;
            }
            ++rounds;
            if (events.subList(i + 1, next).stream().noneMatch(event -> event.startsWith("spell@"))) {
                starved.add(events.get(i) + " → " + events.get(next));
            }
        }
        ctx.check(rounds >= 2).as("观察到的「收招 → 下一套」轮次不少于 2").isTrue();
        ctx.check(starved).as("收招后没做法术决策就起下一套的轮次").isEqualTo(List.of());
    }

    /** 星之魔女战斗目标 AI 里的 WinefoxCombatGoal（服务端线程）。 */
    static Goal combatGoal(MagicalWinefoxBossEntity boss) {
        GoalSelector selector = Reflect.field(boss, Mob.class, "goalSelector");
        return selector.getAvailableGoals().stream().map(WrappedGoal::getGoal)
                .filter(goal -> goal.getClass().getSimpleName().equals("WinefoxCombatGoal"))
                .findFirst().orElseThrow(() -> new IllegalStateException("星之魔女没有 WinefoxCombatGoal"));
    }

    private static void pin(Mob dummy, Vec3 anchor) {
        dummy.teleportTo(anchor.x, anchor.y, anchor.z);
        dummy.setDeltaMovement(Vec3.ZERO);
    }

    /** 治疗留在冷却里：回血越过二阶段线会退回一阶段（服务端线程）。 */
    static void suppressSideBranches(Goal goal) {
        Class<?> type = goal.getClass();
        for (String cooldown : List.of("spearCheckCooldown", "voidPhaseCheckCooldown",
                "healCheckCooldown", "escapeTeleportCheckCooldown")) {
            Reflect.set(goal, type, cooldown, SUPPRESSED);
        }
        Reflect.set(goal, type, "abyssalShroudHealthThreshold", 0.0D);
        Reflect.set(goal, type, "stationaryEchoTriggered", true);
        Map<WinefoxBossSpellAction, Integer> cooldowns = Reflect.field(goal, type, "spellCooldowns");
        cooldowns.put(WinefoxBossSpellAction.HEAL, SUPPRESSED);
    }
}
