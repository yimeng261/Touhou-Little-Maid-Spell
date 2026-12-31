package com.github.yimeng261.maidspell.compat.iss4;

import io.redspace.ironsspellbooks.item.spell_containers.SpellbookContainer;
import io.redspace.ironsspellbooks.spells.AbstractSpell;
import io.redspace.skillcasting.container.ISkillContainer;
import io.redspace.skillcasting.container.SkillSlot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.function.BiConsumer;

public final class SpellItems {
    private SpellItems() {}

    public static boolean hasSpells(ItemStack stack) {
        return visit(stack, null);
    }

    public static boolean visit(ItemStack stack, BiConsumer<String, SkillSlot> consumer) {
        if (stack == null || stack.isEmpty()) return false;
        // Resolve 3.x item data before iterating the component map.
        SpellbookContainer.has(stack);
        boolean found = false;
        for (var component : stack.getComponents()) {
            if (!(component.value() instanceof ISkillContainer container)) continue;
            var id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(component.type());
            if (id == null) continue;
            for (var slot : container.getActiveSkills()) {
                if (!(slot.getSkill() instanceof AbstractSpell)) continue;
                if (consumer == null) return true;
                consumer.accept(id.toString(), slot);
                found = true;
            }
        }
        return found;
    }
}
