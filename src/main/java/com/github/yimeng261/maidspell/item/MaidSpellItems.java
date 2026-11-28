package com.github.yimeng261.maidspell.item;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.block.MaidSpellBlocks;
import com.github.yimeng261.maidspell.item.bauble.arcCross.ArcCross;
import com.github.yimeng261.maidspell.item.bauble.bleedingHeart.BleedingHeart;
import com.github.yimeng261.maidspell.item.block.JingxuYoulanItem;
import com.github.yimeng261.maidspell.item.block.ScarletZhuhuaItem;
import com.github.yimeng261.maidspell.item.block.StarGlowFlowerClusterItem;
import com.github.yimeng261.maidspell.item.block.SuppressionStoneItem;
import com.github.yimeng261.maidspell.item.block.YueLinglanItem;
import com.github.yimeng261.maidspell.item.bauble.spellWhiteList.SpellWhiteList;
import com.github.yimeng261.maidspell.item.bauble.doubleHeartChain.DoubleHeartChain;
import com.github.yimeng261.maidspell.item.bauble.flowCore.FlowCore;
import com.github.yimeng261.maidspell.item.bauble.quickChantRing.QuickChantRing;
import com.github.yimeng261.maidspell.item.bauble.rockCrystal.RockCrystal;
import com.github.yimeng261.maidspell.item.bauble.silverCercis.SilverCercis;
import com.github.yimeng261.maidspell.item.bauble.spellCore.SpellEnhancementCore;
import com.github.yimeng261.maidspell.item.bauble.springRing.SpringRing;
import com.github.yimeng261.maidspell.item.bauble.hairpin.Hairpin;
import com.github.yimeng261.maidspell.item.bauble.chaosBook.ChaosBook;
import com.github.yimeng261.maidspell.item.bauble.soulBook.SoulBook;
import com.github.yimeng261.maidspell.item.bauble.transmogNecklace.TransmogNecklace;
import com.github.yimeng261.maidspell.item.bauble.fragrantIngenuity.FragrantIngenuity;
import com.github.yimeng261.maidspell.item.bauble.enderPocket.EnderPocket;
import com.github.yimeng261.maidspell.item.bauble.floatingFoxLeaf.FloatingFoxLeaf;
import com.github.yimeng261.maidspell.item.bauble.moltenFoxLeaf.MoltenFoxLeaf;
import com.github.yimeng261.maidspell.item.bauble.woundRimeBlade.WoundRimeBlade;
import com.github.yimeng261.maidspell.item.bauble.anchorCore.AnchorCore;
import com.github.yimeng261.maidspell.item.bauble.spellOverlimitCore.SpellOverlimitCore;
import com.github.yimeng261.maidspell.item.bauble.spellRangeTable.SpellRangeTable;
import com.github.yimeng261.maidspell.item.bauble.dreamCatCrystal.DreamCatCrystal;
import com.github.yimeng261.maidspell.item.bauble.springBloomReturn.SpringBloomReturn;
import com.github.yimeng261.maidspell.item.bauble.staranchorPearl.StaranchorPearl;
import com.github.yimeng261.maidspell.item.common.WindSeekingBell.WindSeekingBell;
import com.github.yimeng261.maidspell.item.common.RetreatImprintItem;
import com.github.yimeng261.maidspell.item.common.NebulaCoreItem;
import com.github.yimeng261.maidspell.item.common.OwnerClearTool;
import com.github.yimeng261.maidspell.item.common.StarglintDaggerItem;
import com.github.yimeng261.maidspell.item.common.StarglintMaterialItem;
import com.github.yimeng261.maidspell.item.common.StarwatchCompassItem;
import com.github.yimeng261.maidspell.item.taskIcon.MeleeTaskIcon;
import com.github.yimeng261.maidspell.item.taskIcon.FarTaskIcon;
import com.github.yimeng261.maidspell.sound.MaidSpellSounds;
import net.minecraft.Util;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.RecordItem;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.lang.reflect.Field;

/**
 * 女仆法术饰品物品注册
 */
public class MaidSpellItems {

    private static volatile boolean goetyItemsResolved = false;
    private static Item cachedUnholyHat;
    private static Item cachedUnholyHatHalo;

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MaidSpellMod.MOD_ID);

    public static final RegistryObject<Item> SPELL_ENHANCEMENT_CORE = ITEMS.register("spell_enhancement_core", SpellEnhancementCore::new);
    public static final RegistryObject<Item> ARC_CROSS = ITEMS.register("arc_cross", ArcCross::new);
    public static final RegistryObject<Item> BLEEDING_HEART = ITEMS.register("bleeding_heart", BleedingHeart::new);
    public static final RegistryObject<Item> FLOW_CORE = ITEMS.register("flow_core", FlowCore::new);
    public static final RegistryObject<Item> QUICK_CHANT_RING = ITEMS.register("quick_chant_ring", QuickChantRing::new);
    public static final RegistryObject<Item> SPRING_RING = ITEMS.register("spring_ring", SpringRing::new);
    public static final RegistryObject<Item> SPELL_WHITE_LIST = ITEMS.register("blue_note", SpellWhiteList::new);
    
    // 新增饰品
    public static final RegistryObject<Item> DOUBLE_HEART_CHAIN = ITEMS.register("double_heart_chain", DoubleHeartChain::new);
    public static final RegistryObject<Item> ROCK_CRYSTAL = ITEMS.register("rock_crystal", RockCrystal::new);
    public static final RegistryObject<Item> SLIVER_CERCIS = ITEMS.register("sliver_cercis", SilverCercis::new);
    public static final RegistryObject<Item> HAIRPIN = ITEMS.register("hairpin", Hairpin::new);
    public static final RegistryObject<Item> TRANSMOG_NECKLACE = ITEMS.register("transmog_necklace", TransmogNecklace::new);
    public static final RegistryObject<Item> CHAOS_BOOK = ITEMS.register("chaos_book", ChaosBook::new);
    public static final RegistryObject<Item> SOUL_BOOK = ITEMS.register("soul_book", SoulBook::new);
    public static final RegistryObject<Item> ENDER_POCKET = ITEMS.register("ender_pocket", EnderPocket::new);
    public static final RegistryObject<Item> FLOATING_FOX_LEAF = ITEMS.register("floating_fox_leaf", FloatingFoxLeaf::new);
    public static final RegistryObject<Item> MOLTEN_FOX_LEAF = ITEMS.register("molten_fox_leaf", MoltenFoxLeaf::new);
    public static final RegistryObject<Item> WOUND_RIME_BLADE = ITEMS.register("wound_rime_blade", WoundRimeBlade::new);
    public static final RegistryObject<Item> ANCHOR_CORE = ITEMS.register("anchor_core", AnchorCore::new);
    public static final RegistryObject<Item> SPELL_OVERLIMIT_CORE = ITEMS.register("spell_overlimit_core", SpellOverlimitCore::new);
    public static final RegistryObject<Item> SPELL_RANGE_TABLE = ITEMS.register("spell_range_table", SpellRangeTable::new);
    public static final RegistryObject<Item> SPRING_BLOOM_RETURN = ITEMS.register("spring_bloom_return", SpringBloomReturn::new);
    public static final RegistryObject<Item> FRAGRANT_INGENUITY = ITEMS.register("fragrant_ingenuity", FragrantIngenuity::new);
    // 星锚珍珠：玩家右键获得 35 秒虚空漫步，女仆佩戴可代挡虚空伤害并消耗耐久
    public static final RegistryObject<Item> STARANCHOR_PEARL = ITEMS.register("staranchor_pearl", StaranchorPearl::new);
    //public static final RegistryObject<Item> CRYSTAL_CIRCUIT = ITEMS.register("crystal_circuit", CrystalCircuit::new);

    // 梦云水晶
    public static final RegistryObject<Item> DREAM_CAT_CRYSTAL = ITEMS.register("dream_cat_crystal", DreamCatCrystal::new);

    // 寻风之铃
    public static final RegistryObject<Item> WIND_SEEKING_BELL = ITEMS.register("wind_seeking_bell", WindSeekingBell::new);
    public static final RegistryObject<Item> RETREAT_IMPRINT = ITEMS.register("retreat_imprint", RetreatImprintItem::new);

    // 观星罗盘：守塔人的战利品，在末地指向星途终岸
    public static final RegistryObject<Item> STARWATCH_COMPASS = ITEMS.register("starwatch_compass", StarwatchCompassItem::new);

    // 星途终岸与星之魔女战斗曲的原版格式唱片。
    public static final RegistryObject<Item> MUSIC_DISC_STELLAR_ENDSHORE =
        ITEMS.register("music_disc_stellar_endshore",
            () -> new RecordItem(15, MaidSpellSounds.WINEFOX_STARFALL_ENDSHORE_BGM,
                musicDiscProperties(), 3703));
    public static final RegistryObject<Item> MUSIC_DISC_CONCERTO_NO_10_B_MINOR =
        ITEMS.register("music_disc_concerto_no_10_b_minor",
            () -> new RecordItem(15, MaidSpellSounds.WINEFOX_BGM,
                musicDiscProperties(), 4227));

    // 星云核心仅由合格的魔女挑战发放。
    public static final RegistryObject<Item> NEBULA_CORE = ITEMS.register("nebula_core", NebulaCoreItem::new);
    public static final RegistryObject<Item> STAR_METEORITE = ITEMS.register("star_meteorite",
        () -> new StarglintMaterialItem("item.touhou_little_maid_spell.star_meteorite.desc"));
    public static final RegistryObject<Item> RITUAL_HILT = ITEMS.register("ritual_hilt",
        () -> new StarglintMaterialItem("item.touhou_little_maid_spell.ritual_hilt.desc"));
    public static final RegistryObject<Item> STARGLINT_DAGGER = ITEMS.register("starglint_dagger",
        StarglintDaggerItem::new);
    // 归星：星之魔女的誓约信物。合成它要秘银碎片，所以配方也挂在铁魔法上（见同目录的
    // data/touhou_little_maid_spell/recipes/returning_star.json，条件与星芒短剑同一写法）。
    public static final RegistryObject<Item> RETURNING_STAR = ITEMS.register("returning_star",
        () -> new StarglintMaterialItem("item.touhou_little_maid_spell.returning_star.desc"));

    public static final RegistryObject<Item> SCARLET_ZHUHUA = ITEMS.register("scarlet_zhuhua",
        () -> new ScarletZhuhuaItem(MaidSpellBlocks.SCARLET_ZHUHUA.get()));
    public static final RegistryObject<Item> YUE_LINGLAN = ITEMS.register("yue_linglan",
        () -> new YueLinglanItem(MaidSpellBlocks.YUE_LINGLAN.get()));
    public static final RegistryObject<Item> JINGXU_YOULAN = ITEMS.register("jingxu_youlan",
        () -> new JingxuYoulanItem(MaidSpellBlocks.JINGXU_YOULAN.get()));
    public static final RegistryObject<Item> STAR_GLOW_FLOWER_CLUSTER = ITEMS.register("star_glow_flower_cluster",
        () -> new StarGlowFlowerClusterItem(MaidSpellBlocks.STAR_GLOW_FLOWER_CLUSTER.get()));
    public static final RegistryObject<Item> SUPPRESSION_STONE = ITEMS.register("suppression_stone",
        () -> new SuppressionStoneItem(MaidSpellBlocks.SUPPRESSION_STONE.get()));
    public static final RegistryObject<Item> BLACK_FRAMED_GLASS = ITEMS.register("black_framed_glass",
        () -> new BlockItem(MaidSpellBlocks.BLACK_FRAMED_GLASS.get(), new Item.Properties()));
    // 管理员工具
    public static final RegistryObject<Item> OWNER_CLEAR_TOOL = ITEMS.register("owner_clear_tool", OwnerClearTool::new);

    // 任务图标物品
    public static final RegistryObject<Item> MELEE_TASK_ICON = ITEMS.register("melee_task_icon", MeleeTaskIcon::new);
    public static final RegistryObject<Item> FAR_TASK_ICON = ITEMS.register("far_task_icon", FarTaskIcon::new);

    /**
     * 注册物品
     */
    public static void register(IEventBus eventBus) {
        ITEMS.register(eventBus);
    }

    public static String itemDesc(RegistryObject<Item> item) {
        return Util.makeDescriptionId("item", item.getId());
    }

    private static Item.Properties musicDiscProperties() {
        return new Item.Properties().stacksTo(1).rarity(Rarity.RARE);
    }

    /**
     * 获取原版 Goety 模组的不洁圣冠
     * 如果模组未加载，返回 null
     */
    public static Item getUnholyHat() {
        ensureGoetyItemsResolved();
        return cachedUnholyHat;
    }

    /**
     * 获取原版 Goety 模组的不洁圣冠光环（另一种皮肤）
     * 如果模组未加载，返回 null
     */
    public static Item getUnholyHatHalo() {
        ensureGoetyItemsResolved();
        return cachedUnholyHatHalo;
    }

    private static void ensureGoetyItemsResolved() {
        if (goetyItemsResolved) {
            return;
        }

        synchronized (MaidSpellItems.class) {
            if (goetyItemsResolved) {
                return;
            }

            if (ModList.get().isLoaded("goety")) {
                cachedUnholyHat = resolveOptionalGoetyItem("unholy_hat", "UNHOLY_HAT");
                cachedUnholyHatHalo = resolveOptionalGoetyItem("unholy_hat_halo", "UNHOLY_HAT_HALO");
            }

            goetyItemsResolved = true;
        }
    }

    private static Item resolveOptionalGoetyItem(String itemId, String fieldName) {
        Item itemFromRegistry = ForgeRegistries.ITEMS.getValue(new ResourceLocation("goety", itemId));
        if (itemFromRegistry != null) {
            return itemFromRegistry;
        }

        try {
            Class<?> modItemsClass = Class.forName("com.Polarice3.Goety.common.items.ModItems");
            Field field = modItemsClass.getField(fieldName);
            Object value = field.get(null);

            if (value instanceof RegistryObject<?> registryObject) {
                Object item = registryObject.get();
                if (item instanceof Item resolvedItem) {
                    return resolvedItem;
                }
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // 旧版 Goety 可能没有该字段，直接忽略即可
        }

        return null;
    }

} 
