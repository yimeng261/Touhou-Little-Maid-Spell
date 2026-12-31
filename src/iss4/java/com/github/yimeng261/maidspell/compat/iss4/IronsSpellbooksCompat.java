package com.github.yimeng261.maidspell.compat.iss4;

import com.github.yimeng261.maidspell.compat.iss4.client.IronsSpellbooksCompatClient;
import com.github.yimeng261.maidspell.compat.iss4.entity.winefox.WinefoxNonLethalGuard;
import com.github.yimeng261.maidspell.compat.iss4.event.PalmBlackHoleScrollVisibility;
import com.github.yimeng261.maidspell.compat.iss4.event.StaranchorStunSpellInterrupt;
import com.github.yimeng261.maidspell.compat.iss4.event.VoidPhaseDamageHandler;
import com.github.yimeng261.maidspell.compat.iss4.event.WinefoxCounterspellGuard;
import com.github.yimeng261.maidspell.compat.iss4.event.WinefoxKnockbackGuard;
import com.github.yimeng261.maidspell.compat.iss4.event.WinefoxMovementGuardEvents;
import com.github.yimeng261.maidspell.compat.iss4.event.WinefoxSpellPowerBonus;
import com.github.yimeng261.maidspell.compat.iss4.item.StarShadowLongswordItem;
import com.github.yimeng261.maidspell.compat.iss4.item.StarShadowStaffItem;
import com.github.yimeng261.maidspell.compat.iss4.item.StarWitchArmorMaterial;
import com.github.yimeng261.maidspell.compat.iss4.item.StarWitchHatItem;
import com.github.yimeng261.maidspell.compat.iss4.registry.IronsSpellbooksCompatEffects;
import com.github.yimeng261.maidspell.compat.iss4.registry.IronsSpellbooksCompatEntities;
import com.github.yimeng261.maidspell.compat.iss4.registry.IronsSpellbooksCompatItems;
import com.github.yimeng261.maidspell.compat.iss4.registry.IronsSpellbooksCompatSpells;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;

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
        StarWitchArmorMaterial.register(eventBus);
        IronsSpellbooksCompatItems.register(eventBus);
        IronsSpellbooksCompatEntities.register(eventBus);
        IronsSpellbooksCompatEffects.register(eventBus);
        IronsSpellbooksCompatSpells.register(eventBus);
        eventBus.register(PalmBlackHoleScrollVisibility.class);
        NeoForge.EVENT_BUS.register(VoidPhaseDamageHandler.class);
        NeoForge.EVENT_BUS.register(StaranchorStunSpellInterrupt.class);
        NeoForge.EVENT_BUS.register(WinefoxNonLethalGuard.class);
        // 以下监听器都引用酒狐实体，其父类来自铁魔法，所以只在这里按需注册。
        NeoForge.EVENT_BUS.register(WinefoxKnockbackGuard.class);
        NeoForge.EVENT_BUS.register(WinefoxCounterspellGuard.class);
        NeoForge.EVENT_BUS.register(WinefoxSpellPowerBonus.class);
        // 移动判定要在实体加入世界的第一时间武装。
        NeoForge.EVENT_BUS.register(WinefoxMovementGuardEvents.class);
    }

    public static void initClientSetup() {
        if (!isLoaded()) {
            return;
        }
        IronsSpellbooksCompatClient.onClientSetup();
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
     * <p>没有物品直接引用这几份模型，不登记就不会被烘焙。放在这里是因为读 {@code GUI_MODEL} 会加载这几个类，
     * 而它们的父类来自铁魔法。
     */
    public static void initClientModels(ModelEvent.RegisterAdditional event) {
        if (!isLoaded()) {
            return;
        }
        event.register(ModelResourceLocation.standalone(StarShadowLongswordItem.GUI_MODEL));
        event.register(ModelResourceLocation.standalone(StarShadowStaffItem.GUI_MODEL));
        event.register(ModelResourceLocation.standalone(StarWitchHatItem.GUI_MODEL));
    }

    public static void initClientExtensions(RegisterClientExtensionsEvent event) {
        if (!isLoaded()) {
            return;
        }
        IronsSpellbooksCompatClient.onRegisterClientExtensions(event);
    }
}
