package com.github.yimeng261.maidspell.compat.irons_spellbooks;

import com.github.yimeng261.maidspell.compat.irons_spellbooks.client.IronsSpellbooksCompatClient;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.WinefoxNonLethalGuard;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.AuthoritativeHealthReturnTransformer;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.item.StarShadowLongswordItem;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.item.StarShadowStaffItem;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.item.StarWitchHatItem;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.VoidPhaseDamageHandler;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.StaranchorStunSpellInterrupt;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.PalmBlackHoleScrollVisibility;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.WinefoxBossSleepGuard;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.WinefoxCounterspellGuard;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.WinefoxKnockbackGuard;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.WinefoxMovementGuardEvents;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.WinefoxSpellPowerBonus;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatEffects;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatEntities;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatItems;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatSpells;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;

public final class IronsSpellbooksCompat {
    public static final String MOD_ID = "irons_spellbooks";
    private static final boolean LOADED = ModList.get().isLoaded(MOD_ID);

    private IronsSpellbooksCompat() {
    }

    public static boolean isLoaded() {
        return LOADED;
    }

    public static void init(IEventBus eventBus) {
        if (!isLoaded()) {
            return;
        }
        IronsSpellbooksCompatItems.register(eventBus);
        IronsSpellbooksCompatEntities.register(eventBus);
        IronsSpellbooksCompatEffects.register(eventBus);
        IronsSpellbooksCompatSpells.register(eventBus);
        eventBus.register(PalmBlackHoleScrollVisibility.class);
        eventBus.addListener((FMLLoadCompleteEvent event) ->
                event.enqueueWork(AuthoritativeHealthReturnTransformer::install));
        MinecraftForge.EVENT_BUS.register(VoidPhaseDamageHandler.class);
        MinecraftForge.EVENT_BUS.register(StaranchorStunSpellInterrupt.class);
        MinecraftForge.EVENT_BUS.register(WinefoxBossSleepGuard.class);
        MinecraftForge.EVENT_BUS.register(WinefoxNonLethalGuard.class);
        MinecraftForge.EVENT_BUS.register(WinefoxCounterspellGuard.class);
        // 抗推力也挂在这儿而不是用 @Mod.EventBusSubscriber：那个类引用酒狐实体，
        // 而酒狐的父类来自铁魔法，没装铁魔法时类加载就炸。
        MinecraftForge.EVENT_BUS.register(WinefoxKnockbackGuard.class);
        // 法强倍率同理：它要在酒狐进世界时按配置挂属性修饰符，也得解析酒狐实体类。
        MinecraftForge.EVENT_BUS.register(WinefoxSpellPowerBonus.class);
        // 移动判定要在实体 join 的第一时间武装，同样只能等确认铁魔法存在后再注册。
        MinecraftForge.EVENT_BUS.register(WinefoxMovementGuardEvents.class);
    }

    public static void initClient(EntityRenderersEvent.RegisterRenderers event) {
        if (!isLoaded()) {
            return;
        }
        IronsSpellbooksCompatClient.onRegisterEntityRenderers(event);
    }

    /**
     * 星影长剑、星影法杖和星之魔女法帽物品栏用的平面图标模型。
     *
     * <p>两把武器的物品模型是 {@code builtin/entity}，没任何东西引用这两份平面模型，
     * 不登记就不会被烘焙，取出来是紫黑方块。放在这儿而不是通用客户端类里，
     * 是因为读它们的 {@code GUI_MODEL} 会加载这两个类，而它们的父类来自铁魔法。
     */
    public static void initClientModels(ModelEvent.RegisterAdditional event) {
        if (!isLoaded()) {
            return;
        }
        event.register(StarShadowLongswordItem.GUI_MODEL);
        event.register(StarShadowStaffItem.GUI_MODEL);
        event.register(StarWitchHatItem.GUI_MODEL);
    }

    /** 客户端 setup 阶段要做的铁魔法相关注册，从通用的 {@code ClientSetup} 里调进来。 */
    public static void initClientSetup() {
        if (!isLoaded()) {
            return;
        }
        IronsSpellbooksCompatClient.onClientSetup();
    }
}
