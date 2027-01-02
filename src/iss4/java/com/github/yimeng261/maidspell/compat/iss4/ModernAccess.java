package com.github.yimeng261.maidspell.compat.iss4;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.Iss4Access;
import com.github.yimeng261.maidspell.compat.iss4.event.PalmBlackHoleScrollVisibility;
import com.github.yimeng261.maidspell.compat.iss4.event.StaranchorStunSpellInterrupt;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.redspace.ironsspellbooks.registries.SpellRegistry;
import io.redspace.ironsspellbooks.spells.AbstractSpell;
import io.redspace.skillcasting.registry.SkillcastingRegistries;
import io.redspace.skillcasting.summon.SummonHelper;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;

public final class ModernAccess implements Iss4Access {
    @Override public void init(IEventBus bus) {
        IronsSpellbooksRegistrations.init(bus);
        NeoForge.EVENT_BUS.register(MaidCasting.class);
    }

    @Override public void commands(CommandDispatcher<CommandSourceStack> dispatcher, LiteralArgumentBuilder<CommandSourceStack> root) {
        WinefoxLifecycleCommand.register(dispatcher);
        root.then(Commands.literal("iron_cast")
                .then(Commands.argument("targets", EntityArgument.entities())
                        .then(Commands.argument("spell", ResourceLocationArgument.id())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                        SkillcastingRegistries.SKILL_REGISTRY.stream().filter(AbstractSpell.class::isInstance)
                                                .map(skill -> skill.getSkillId().toString()), builder))
                                .executes(context -> cast(context, 1))
                                .then(Commands.argument("level", IntegerArgumentType.integer(1, 10))
                                        .executes(context -> cast(context, IntegerArgumentType.getInteger(context, "level")))))));
    }

    private static int cast(CommandContext<CommandSourceStack> context, int level) throws CommandSyntaxException {
        var id = ResourceLocationArgument.getId(context, "spell");
        var spell = SpellRegistry.getSpell(id);
        if (spell == null) {
            context.getSource().sendFailure(Component.literal("未找到法术 " + id));
            return 0;
        }
        int count = 0;
        for (var entity : EntityArgument.getEntities(context, "targets")) {
            if (entity instanceof EntityMaid maid && MaidCasting.command(maid, spell, level)) count++;
        }
        var result = Component.literal("成功开始施法的女仆数量 " + count);
        context.getSource().sendSuccess(() -> result, true);
        return count;
    }

    @Override public boolean hasSpells(ItemStack stack) { return SpellItems.hasSpells(stack); }
    @Override public void collectIds(ItemStack stack, List<String> ids) {
        SpellItems.visit(stack, (type, slot) -> ids.add(slot.getSkill().getSkillId().toString()));
    }
    @Override public boolean hiddenScroll(ItemStack stack) { return PalmBlackHoleScrollVisibility.isHiddenScroll(stack); }
    @Override public LivingEntity originalTarget(EntityMaid maid) { return MaidCasting.originalTarget(maid); }
    @Override public Entity summonOwner(Entity entity) { return SummonHelper.getOwner(entity); }
    @Override public boolean isSummon(Entity entity) { return SummonHelper.isSummon(entity); }
    @Override public void interrupt(LivingEntity entity) { StaranchorStunSpellInterrupt.interrupt(entity); }
    @Override public Client client() { return com.github.yimeng261.maidspell.compat.iss4.client.ModernClient.INSTANCE; }
}
