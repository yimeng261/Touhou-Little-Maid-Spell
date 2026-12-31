package com.github.yimeng261.maidspell.compat.irons_spellbooks;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.compat.IronsVersion;
import com.github.yimeng261.maidspell.winefox.WinefoxSpellChoice;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;

import java.util.List;

/** The boundary must not link either generation of Iron's classes. */
public interface Iss4Access {
    static boolean enabled() {
        return Holder.INSTANCE != null;
    }

    static Iss4Access get() {
        return Holder.INSTANCE;
    }

    final class Holder {
        private static final Iss4Access INSTANCE = load();

        private static Iss4Access load() {
            var mod = ModList.get().getModContainerById("irons_spellbooks");
            if (mod.isEmpty() || !IronsVersion.usesSkillcasting(mod.get().getModInfo().getVersion().toString())) return null;
            try {
                return (Iss4Access) Class.forName("com.github.yimeng261.maidspell.compat.iss4.ModernAccess")
                        .getConstructor().newInstance();
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Could not load the Skillcasting integration", exception);
            }
        }
    }

    void init(IEventBus bus);
    void commands(CommandDispatcher<CommandSourceStack> dispatcher, LiteralArgumentBuilder<CommandSourceStack> root);
    boolean hasSpells(ItemStack stack);
    void collectIds(ItemStack stack, List<String> ids);
    boolean hiddenScroll(ItemStack stack);
    LivingEntity originalTarget(EntityMaid maid);
    Entity summonOwner(Entity entity);
    boolean isSummon(Entity entity);
    void interrupt(LivingEntity entity);
    Client client();

    interface Client {
        void setup();
        void renderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event);
        void models(net.neoforged.neoforge.client.event.ModelEvent.RegisterAdditional event);
        void extensions(net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent event);
        void animations(com.github.tartaricacid.touhoulittlemaid.client.animation.gecko.magic.MagicCastingAnimationManager manager);
        void layer(com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.GeckoEntityMaidRenderer<? extends net.minecraft.world.entity.Mob> renderer,
                   net.minecraft.client.renderer.entity.EntityRendererProvider.Context context);
        void ambience(boolean inside);
        WinefoxSpellChoice fromScroll(ItemStack stack);
        ResourceLocation icon(WinefoxSpellChoice choice);
        List<WinefoxSpellChoice> choices(boolean secondPhase);
    }
}
