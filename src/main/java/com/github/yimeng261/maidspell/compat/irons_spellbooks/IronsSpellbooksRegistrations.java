package com.github.yimeng261.maidspell.compat.irons_spellbooks;

import com.github.yimeng261.maidspell.compat.irons_spellbooks.client.IronsSpellbooksCompatClient;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.WinefoxNonLethalGuard;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.PalmBlackHoleScrollVisibility;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.StaranchorStunSpellInterrupt;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.VoidPhaseDamageHandler;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.WinefoxCounterspellGuard;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.WinefoxKnockbackGuard;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.WinefoxMovementGuardEvents;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.event.WinefoxSpellPowerBonus;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.item.StarShadowLongswordItem;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.item.StarShadowStaffItem;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.item.StarWitchArmorMaterial;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.item.StarWitchHatItem;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatEffects;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatEntities;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatItems;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.registry.IronsSpellbooksCompatSpells;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;

/** 铁魔法联动内容的实际注册与客户端回调，由 3.x 与 4.x 各自命名空间复用。 */
public final class IronsSpellbooksRegistrations {
    public static final String MOD_ID = "irons_spellbooks";

    private IronsSpellbooksRegistrations() {
    }

    public static void init(IEventBus eventBus) {
        StarWitchArmorMaterial.register(eventBus);
        IronsSpellbooksCompatItems.register(eventBus);
        IronsSpellbooksCompatEntities.register(eventBus);
        IronsSpellbooksCompatEffects.register(eventBus);
        IronsSpellbooksCompatSpells.register(eventBus);
        eventBus.register(PalmBlackHoleScrollVisibility.class);
        NeoForge.EVENT_BUS.register(VoidPhaseDamageHandler.class);
        NeoForge.EVENT_BUS.register(StaranchorStunSpellInterrupt.class);
        NeoForge.EVENT_BUS.register(WinefoxNonLethalGuard.class);
        // 以下监听器都引用星之魔女实体，其父类来自铁魔法，只在铁魔法已加载时注册。
        NeoForge.EVENT_BUS.register(WinefoxKnockbackGuard.class);
        NeoForge.EVENT_BUS.register(WinefoxCounterspellGuard.class);
        NeoForge.EVENT_BUS.register(WinefoxSpellPowerBonus.class);
        // 移动判定要在实体加入世界的第一时间武装。
        NeoForge.EVENT_BUS.register(WinefoxMovementGuardEvents.class);
    }

    public static void initClientSetup() {
        IronsSpellbooksCompatClient.onClientSetup();
    }

    public static void initClient(EntityRenderersEvent.RegisterRenderers event) {
        IronsSpellbooksCompatClient.onRegisterEntityRenderers(event);
    }

    /** 登记星影长剑、星影法杖与星之魔女法帽在物品栏中使用的独立平面模型。 */
    public static void initClientModels(ModelEvent.RegisterAdditional event) {
        event.register(ModelResourceLocation.standalone(StarShadowLongswordItem.GUI_MODEL));
        event.register(ModelResourceLocation.standalone(StarShadowStaffItem.GUI_MODEL));
        event.register(ModelResourceLocation.standalone(StarWitchHatItem.GUI_MODEL));
    }

    public static void initClientExtensions(RegisterClientExtensionsEvent event) {
        IronsSpellbooksCompatClient.onRegisterClientExtensions(event);
    }
}
