package com.github.yimeng261.maidspell.client.animation;

import com.github.yimeng261.maidspell.compat.irons_spellbooks.Iss4Access;
import com.github.tartaricacid.touhoulittlemaid.api.ILittleMaid;
import com.github.tartaricacid.touhoulittlemaid.api.LittleMaidExtension;
import com.github.tartaricacid.touhoulittlemaid.client.animation.gecko.magic.MagicCastingAnimationManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.IronsSpellbooksCompat;
import com.github.yimeng261.maidspell.compat.spell_engine.client.SpellEngineCastingAnimationProvider;
import net.neoforged.fml.ModList;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.client.animation.WinefoxActionAnimationProvider;

/**
 * 动画适配
 *
 * @author Gardel &lt;gardel741@outlook.com&gt;
 * @since 2026-01-03 14:14
 */
@LittleMaidExtension
public class MagicAnimationExtension implements ILittleMaid {
    @Override
    @OnlyIn(Dist.CLIENT)
    public void addAdditionGeckoMaidLayer(
            com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.GeckoEntityMaidRenderer<? extends net.minecraft.world.entity.Mob> renderer,
            net.minecraft.client.renderer.entity.EntityRendererProvider.Context context) {
        if (Iss4Access.enabled()) {
            Iss4Access.get().client().layer(renderer, context);
        } else if (IronsSpellbooksCompat.isLoaded()) {
            renderer.addGeoLayerRenderer(new com.github.yimeng261.maidspell.compat.irons_spellbooks.client.renderer.entity.PalmBlackHoleLocatorLayer<>(renderer, context));
        }
    }
    @Override
    @OnlyIn(Dist.CLIENT)
    public void registerMagicCastingAnimation(MagicCastingAnimationManager manager) {
        if (ModList.get().isLoaded("spell_engine")) {
            manager.register(new SpellEngineCastingAnimationProvider());
        }
        if (!IronsSpellbooksCompat.isLoaded()) {
            return;
        }
        if (Iss4Access.enabled()) {
            Iss4Access.get().client().animations(manager);
            return;
        }
        manager.register(new ISSCastingAnimationProvider());
        // 万法酒狐的动作动画也走 magic_casting 通道，优先级 200 排在 ISS 那条（默认 100）前面。
        // 排在前面不等于抢通道：不是酒狐、或者酒狐没在放动作时它报 NONE 让位。
        manager.register(new WinefoxActionAnimationProvider());
    }
}
