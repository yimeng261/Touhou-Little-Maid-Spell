package com.github.yimeng261.maidspell.test;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.api.MaidSpellHooks;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.Iss4Access;
import com.github.yimeng261.maidspell.spell.manager.SpellBookManager;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(MaidSpellMod.MOD_ID)
@PrefixGameTestTemplate(false)
public class IronsCastingGameTest {
    private static final String IRONS = "irons_spellbooks";

    @GameTest(template = "iron_cast", timeoutTicks = 80)
    public static void loadStellarEndshoreBoss(GameTestHelper test) {
        var id = ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "stellar_witch");
        if ("none".equals(System.getProperty("maidspell.expectedIrons"))) {
            test.assertTrue(!BuiltInRegistries.ENTITY_TYPE.containsKey(id), "Boss registered without Iron's");
            test.succeed();
            return;
        }

        // Match StructureTemplate's load path, including the equipment and state saved in the real structure.
        var level = test.getLevel();
        var structure = ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "stellar_endshore/stellar_endshore_8");
        var template = level.getStructureManager().get(structure).orElseThrow();
        var entities = template.save(new CompoundTag()).getList("entities", Tag.TAG_COMPOUND);
        for (int i = 0; i < entities.size(); i++) {
            var tag = entities.getCompound(i).getCompound("nbt");
            if (!id.toString().equals(tag.getString("id"))) continue;
            var boss = EntityType.create(tag.copy(), level).orElseThrow();
            test.assertTrue(boss.getType() == BuiltInRegistries.ENTITY_TYPE.get(id), "Wrong boss entity");
            test.assertTrue(boss.isAlive(), "Boss not alive after loading the structure");
            test.succeed();
            return;
        }
        test.fail("Stellar Endshore template contains no stellar_witch");
    }

    @GameTest(template = "iron_cast", timeoutTicks = 80)
    public static void castFromLegacyBook(GameTestHelper test) {
        var provider = SpellBookManager.getProvider(IRONS);
        String expected = System.getProperty("maidspell.expectedIrons");
        if ("none".equals(expected)) {
            test.assertTrue(provider == null && !Iss4Access.enabled(), "Iron's integration loaded without Iron's");
            test.succeed();
            return;
        }
        test.assertTrue(provider != null, "Missing spellbook provider");
        test.assertTrue(Iss4Access.enabled() == "4".equals(expected), "Wrong adapter selected");

        var maid = (EntityMaid) test.spawn(BuiltInRegistries.ENTITY_TYPE.get(
                ResourceLocation.parse("touhou_little_maid:maid")), 2, 2, 3);
        var target = test.spawn(EntityType.HUSK, 8, 2, 3);
        target.setNoAi(true);
        maid.setNoAi(true);
        maid.setTarget(target);
        maid.setItemSlot(EquipmentSlot.MAINHAND, legacyBook(test, "firebolt"));
        provider.handleItemStack(maid, maid.getMainHandItem(), true);
        provider.setTarget(maid, target);
        float before = target.getHealth();
        provider.castSpell(maid);
        test.runAfterDelay(12, () -> {
            test.assertTrue(target.getHealth() < before, "Firebolt did not hit");
            test.assertTrue(!provider.isCasting(maid), "Casting slot was not released");
            test.assertTrue(MaidSpellHooks.getCooldownRemaining(maid, IRONS, "irons_spellbooks:firebolt") > 0,
                    "No firebolt cooldown");
            if (!Iss4Access.enabled()) {
                test.succeed();
                return;
            }
            provider.clearSpellItems(maid);
            maid.setItemSlot(EquipmentSlot.MAINHAND, legacyBook(test, "fireball"));
            provider.handleItemStack(maid, maid.getMainHandItem(), true);
            provider.setTarget(maid, target);
            provider.castSpell(maid);
            test.assertTrue(provider.isCasting(maid), "Long cast did not start");
            test.runAfterDelay(2, () -> {
                test.assertTrue(provider.isCasting(maid), "Cast interrupted before unequipping the book");
                maid.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            });
            test.runAfterDelay(9, () -> {
                test.assertTrue(!provider.isCasting(maid), "Unequipping the spellbook did not interrupt the cast");
                test.assertTrue(MaidSpellHooks.getCooldownRemaining(maid, IRONS, "irons_spellbooks:fireball") > 0,
                        "Interrupted cast did not apply its cooldown");
                test.succeed();
            });
        });
    }

    // Both APIs must handle the exact same item saved by 3.x.
    static ItemStack legacyBook(GameTestHelper test, String spell) {
        try {
            var tag = TagParser.parseTag("""
                    {id:'irons_spellbooks:gold_spell_book',count:1,components:{
                        'irons_spellbooks:spell_container':{maxSpells:1,mustEquip:0b,spellWheel:1b,
                        data:[{id:'%s',index:0,level:1,locked:0b}]}}}
                    """.formatted(spell.contains(":") ? spell : IRONS + ":" + spell));
            return ItemStack.parse(test.getLevel().registryAccess(), tag).orElseThrow();
        } catch (CommandSyntaxException e) {
            throw new AssertionError(e);
        }
    }
}
