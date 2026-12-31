package com.github.yimeng261.maidspell.compat.iss4.client;

import com.github.tartaricacid.touhoulittlemaid.client.animation.gecko.magic.MagicCastingAnimationManager;
import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.GeckoEntityMaidRenderer;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.Iss4Access;
import com.github.yimeng261.maidspell.compat.iss4.IronsSpellbooksRegistrations;
import com.github.yimeng261.maidspell.compat.iss4.client.animation.WinefoxActionAnimationProvider;
import com.github.yimeng261.maidspell.compat.iss4.client.renderer.entity.PalmBlackHoleLocatorLayer;
import com.github.yimeng261.maidspell.winefox.WinefoxSpellChoice;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

import java.util.List;

public enum ModernClient implements Iss4Access.Client {
    INSTANCE;

    public void setup() { IronsSpellbooksRegistrations.initClientSetup(); }
    public void renderers(EntityRenderersEvent.RegisterRenderers event) { IronsSpellbooksRegistrations.initClient(event); }
    public void models(ModelEvent.RegisterAdditional event) { IronsSpellbooksRegistrations.initClientModels(event); }
    public void extensions(RegisterClientExtensionsEvent event) { IronsSpellbooksRegistrations.initClientExtensions(event); }
    public void animations(MagicCastingAnimationManager manager) {
        manager.register(new CastingAnimations());
        manager.register(new WinefoxActionAnimationProvider());
    }
    public void layer(GeckoEntityMaidRenderer<? extends Mob> renderer, EntityRendererProvider.Context context) {
        renderer.addGeoLayerRenderer(new PalmBlackHoleLocatorLayer<>(renderer, context));
    }
    public void ambience(boolean inside) { WinefoxSeatedAmbienceController.setInsideStellarEndshore(inside); }
    public WinefoxSpellChoice fromScroll(ItemStack stack) { return WinefoxSpellSelectionClient.fromScroll(stack); }
    public ResourceLocation icon(WinefoxSpellChoice choice) { return WinefoxSpellSelectionClient.icon(choice); }
    public List<WinefoxSpellChoice> choices(boolean secondPhase) { return WinefoxSpellSelectionClient.defaultChoices(secondPhase); }
}
