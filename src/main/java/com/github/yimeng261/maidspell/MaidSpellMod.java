package com.github.yimeng261.maidspell;

import com.github.yimeng261.maidspell.block.MaidSpellBlocks;
import com.github.yimeng261.maidspell.block.entity.MaidSpellBlockEntities;
import com.github.yimeng261.maidspell.client.EnderPocketClientConfig;
import com.github.yimeng261.maidspell.compat.curios.CuriosCompat;
import com.github.yimeng261.maidspell.compat.goety.GoetyCompatItems;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.IronsSpellbooksCompat;
import com.github.yimeng261.maidspell.compat.spell_engine.MaidCastProcessSync;
import com.github.yimeng261.maidspell.compat.touhou_little_maid.TouhouLittleMaidLegacyModelPackCleaner;
import com.github.yimeng261.maidspell.compat.touhou_little_maid.TouhouLittleMaidModelPackInstaller;
import com.github.yimeng261.maidspell.crafting.MaidSpellIngredientTypes;
import com.github.yimeng261.maidspell.entity.MaidSpellEntities;
import com.github.yimeng261.maidspell.effect.MaidSpellEffects;
import com.github.yimeng261.maidspell.effect.StaranchorStunEffect;
import com.github.yimeng261.maidspell.event.FoxLeafOwnerWaterWalking;
import com.github.yimeng261.maidspell.event.MaidSpellEventHandler;
import com.github.yimeng261.maidspell.event.StaranchorPearlEvents;
import com.github.yimeng261.maidspell.event.TravelerTitlesStructureEvents;
import com.github.yimeng261.maidspell.event.WinefoxStructureMusicEvents;
import com.github.yimeng261.maidspell.item.MaidSpellCreativeTab;
import com.github.yimeng261.maidspell.item.MaidSpellDataComponents;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.item.bauble.anchorCore.AnchorCoreBauble;
import com.github.yimeng261.maidspell.item.bauble.spellWhiteList.contianer.MaidSpellContainers;
import com.github.yimeng261.maidspell.item.bauble.fragrantIngenuity.FragrantIngenuityBauble;
import com.github.yimeng261.maidspell.item.bauble.spellCore.SpellEnhancementBauble;
import com.github.yimeng261.maidspell.loot.OptionalModLootItem;
import com.github.yimeng261.maidspell.network.NetworkHandler;
import com.github.yimeng261.maidspell.player.ChunkLoadingData;
import com.github.yimeng261.maidspell.particle.MaidSpellParticles;
import com.github.yimeng261.maidspell.sound.MaidSpellSounds;
import com.github.yimeng261.maidspell.worldgen.MaidSpellStructurePieceTypes;
import com.github.yimeng261.maidspell.worldgen.MaidSpellStructurePlacements;
import com.github.yimeng261.maidspell.worldgen.MaidSpellStructures;
import com.github.yimeng261.maidspell.worldgen.structure.MaidSpellPoolElementTypes;
import com.github.yimeng261.maidspell.spell.manager.SpellBookManager;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(MaidSpellMod.MOD_ID)
public class MaidSpellMod {
    public static final String MOD_ID = "touhou_little_maid_spell";
    public static final String MOD_NAME = "Touhou Little Maid: Spell";

    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_NAME);

    public MaidSpellMod(IEventBus modEventBus, ModContainer modContainer, Dist dist) {
        TouhouLittleMaidLegacyModelPackCleaner.cleanGameDirectory();

        // 检查依赖
        modEventBus.addListener(this::setup);
        // 注册网络消息
        modEventBus.addListener(NetworkHandler::registerMessages);
        modEventBus.addListener(AnchorCoreBauble::registerTicketController);
        // 注册额外物品数据标签
        MaidSpellDataComponents.DATA_COMPONENTS.register(modEventBus);

        Registry.register(NeoForgeRegistries.ATTACHMENT_TYPES, ChunkLoadingData.ATTACHMENT_ID, ChunkLoadingData.ATTACHMENT_TYPE);

        // 手动注册事件处理器，确保事件能被正确监听
        NeoForge.EVENT_BUS.register(MaidSpellEventHandler.class);
        NeoForge.EVENT_BUS.register(FoxLeafOwnerWaterWalking.class);
        NeoForge.EVENT_BUS.register(StaranchorPearlEvents.class);
        NeoForge.EVENT_BUS.register(StaranchorStunEffect.class);
        NeoForge.EVENT_BUS.register(TravelerTitlesStructureEvents.class);
        if (IronsSpellbooksCompat.isLoaded()) {
            NeoForge.EVENT_BUS.register(WinefoxStructureMusicEvents.class);
        }
        MaidSpellBlocks.register(modEventBus);
        MaidSpellBlockEntities.register(modEventBus);
        MaidSpellItems.register(modEventBus);
        if (checkModLoaded("goety")) {
            // 虚拟法杖实现了 Goety 的 IWand，没有 Goety 时不能加载它
            GoetyCompatItems.register(modEventBus);
        }
        MaidSpellCreativeTab.register(modEventBus);
        MaidSpellContainers.register(modEventBus);
        MaidSpellSounds.SOUNDS.register(modEventBus);
        MaidSpellParticles.PARTICLES.register(modEventBus);
        MaidSpellEffects.register(modEventBus);
        MaidSpellEntities.register(modEventBus);
        MaidCastProcessSync.register(modEventBus);
        IronsSpellbooksCompat.init(modEventBus);
        CuriosCompat.init();
        modEventBus.addListener(FragrantIngenuityBauble::onRegisterEffects);
        // 注册自定义结构
        MaidSpellStructures.STRUCTURE_TYPES.register(modEventBus);
        MaidSpellStructurePlacements.STRUCTURE_PLACEMENTS.register(modEventBus);
        MaidSpellStructurePieceTypes.STRUCTURE_PIECE_TYPES.register(modEventBus);
        MaidSpellPoolElementTypes.POOL_ELEMENT_TYPES.register(modEventBus);
        MaidSpellIngredientTypes.INGREDIENT_TYPES.register(modEventBus);
        OptionalModLootItem.TYPES.register(modEventBus);

        // 铁魔法属性修改器获取
        if (IronsSpellbooksCompat.isLoaded()) {
            modEventBus.addListener(SpellEnhancementBauble::initializeAttributes);
        }

        // 配置文件按功能放进 config/<modid>/ 目录；旧的根目录配置先迁移，再注册新配置
        ConfigMigration.migrate();
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.COMBAT_SPEC, MOD_ID + "/combat.toml");
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.BAUBLES_SPEC, MOD_ID + "/baubles.toml");
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.RETREAT_SPEC, MOD_ID + "/retreat.toml");
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.COMPAT_SPEC, MOD_ID + "/compat.toml");
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.WINEFOX_SPEC, MOD_ID + "/boss.toml");
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.WORLDGEN_SPEC, MOD_ID + "/worldgen.toml");
        modContainer.registerConfig(ModConfig.Type.CLIENT, EnderPocketClientConfig.SPEC,
                MOD_ID + "/client/ender_pocket.toml");
        if (dist.isClient()) {
            modContainer.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        }
    }

    private void setup(final FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            SpellBookManager.finishRegistration();
            MaidSpellBlocks.registerPottedPlants();

            // 内置女仆模型包自解压：TLM 只从 gameDir/tlm_custom_pack 读模型包。
            // 装完后强制刷一次服务端包列表，因为 TLM 自己的 initPacks 也挂在 setup 上，顺序无保证。
            if (TouhouLittleMaidModelPackInstaller.installIfNeeded()) {
                TouhouLittleMaidModelPackInstaller.reloadServerPacks();
            }

            if (checkDependencies()) {
                LOGGER.info("Dependencies verified - initialization complete");
            }
        });
    }

    private boolean checkDependencies() {
        return checkModLoaded("touhou_little_maid");
    }

    private boolean checkModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }


}
