package com.github.yimeng261.maidspell.compat.iss4.client;

import com.github.yimeng261.maidspell.compat.iss4.entity.winefox.WinefoxBossSpells;
import com.github.yimeng261.maidspell.winefox.WinefoxSpellChoice;
import io.redspace.ironsspellbooks.item.spell_containers.ScrollContainer;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import io.redspace.ironsspellbooks.registries.SpellRegistry;
import io.redspace.ironsspellbooks.spells.AbstractSpell;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Client-only Iron's Spellbooks lookups for the challenge editor. */
public final class WinefoxSpellSelectionClient {
    private WinefoxSpellSelectionClient() {
    }

    public static WinefoxSpellChoice fromScroll(ItemStack stack) {
        if (stack == null || !stack.is(ItemRegistry.SCROLL.get())) return null;
        var data = ScrollContainer.getScrollData(stack);
        return data != null && data.getSkill() instanceof AbstractSpell spell
                ? WinefoxSpellChoice.valid(spell.getSkillId().toString(), data.getLevel()) : null;
    }

    public static ResourceLocation icon(WinefoxSpellChoice choice) {
        AbstractSpell spell = SpellRegistry.getSpell(ResourceLocation.parse(choice.id()));
        return spell == null ? null : spell.getIconLocation();
    }

    public static List<WinefoxSpellChoice> defaultChoices(boolean secondPhase) {
        return WinefoxBossSpells.defaultChoices(secondPhase);
    }
}
