package com.github.yimeng261.maidspell.compat.irons_spellbooks;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** 铁魔法联动入口：按运行时检测到的铁魔法主版本分发到 3.x 或 4.x 注册实现。 */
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
        if (Iss4Access.enabled()) {
            Iss4Access.get().init(eventBus);
            return;
        }
        IronsSpellbooksRegistrations.init(eventBus);
    }

    public static void initClientSetup() {
        if (!isLoaded()) {
            return;
        }
        if (Iss4Access.enabled()) {
            Iss4Access.get().client().setup();
            return;
        }
        IronsSpellbooksRegistrations.initClientSetup();
    }

    public static void initClient(EntityRenderersEvent.RegisterRenderers event) {
        if (!isLoaded()) {
            return;
        }
        if (Iss4Access.enabled()) {
            Iss4Access.get().client().renderers(event);
            return;
        }
        IronsSpellbooksRegistrations.initClient(event);
    }

    public static void initClientModels(ModelEvent.RegisterAdditional event) {
        if (!isLoaded()) {
            return;
        }
        if (Iss4Access.enabled()) {
            Iss4Access.get().client().models(event);
            return;
        }
        IronsSpellbooksRegistrations.initClientModels(event);
    }

    public static void initClientExtensions(RegisterClientExtensionsEvent event) {
        if (!isLoaded()) {
            return;
        }
        if (Iss4Access.enabled()) {
            Iss4Access.get().client().extensions(event);
            return;
        }
        IronsSpellbooksRegistrations.initClientExtensions(event);
    }
}
