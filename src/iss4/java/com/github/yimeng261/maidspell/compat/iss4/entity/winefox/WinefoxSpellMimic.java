package com.github.yimeng261.maidspell.compat.iss4.entity.winefox;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.compat.iss4.SpellItems;
import com.github.yimeng261.maidspell.winefox.WinefoxChallengeConfig;
import io.redspace.ironsspellbooks.spells.AbstractSpell;
import io.redspace.skillcasting.skill.SkillData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.ArrayList;
import java.util.List;

/** 收集挑战者与其女仆的铁魔法法术容器并触发一次瞬发模仿。 */
final class WinefoxSpellMimic {
    private static final double SEARCH_RADIUS = 48.0D;

    private WinefoxSpellMimic() {
    }

    static void afterSpell(MagicalWinefoxBossEntity boss) {
        WinefoxChallengeConfig config = boss.maidspell$challengeConfig();
        if (config == null || config.imitateChancePercent() <= 0
                || boss.getRandom().nextInt(100) >= config.imitateChancePercent()) {
            return;
        }
        Player player = boss.maidspell$challenger();
        if (player == null || !player.isAlive()) {
            return;
        }
        List<SkillData> spells = new ArrayList<>();
        if (config.imitatePlayerSpells()) {
            collectPlayerSpells(player, spells);
        }
        if (config.imitateMaidSpells()) {
            boss.level().getEntitiesOfClass(EntityMaid.class,
                    boss.getBoundingBox().inflate(SEARCH_RADIUS), maid -> maid.isAlive()
                            && player.getUUID().equals(maid.getOwnerUUID()))
                    .forEach(maid -> collectMaidSpells(maid, spells));
        }
        spells.removeIf(data -> data == null
                || !(data.getSkill() instanceof AbstractSpell spell)
                || !WinefoxBossSpells.canMimicSpell(spell));
        if (spells.isEmpty()) {
            return;
        }
        SkillData selected = spells.get(boss.getRandom().nextInt(spells.size()));
        AbstractSpell spell = (AbstractSpell) selected.getSkill();
        if (spell != null) {
            boss.spells().castInstant(boss.getTarget(), spell, selected.getLevel());
        }
    }

    private static void collectPlayerSpells(Player player, List<SkillData> result) {
        player.getInventory().items.forEach(stack -> collectStack(stack, result));
        player.getInventory().armor.forEach(stack -> collectStack(stack, result));
        player.getInventory().offhand.forEach(stack -> collectStack(stack, result));
        if (ModList.get().isLoaded("curios")) {
            CuriosApi.getCuriosInventory(player).ifPresent(handler ->
                    handler.findCurios(SpellItems::hasSpells)
                            .forEach(found -> collectStack(found.stack(), result)));
        }
    }

    private static void collectMaidSpells(EntityMaid maid, List<SkillData> result) {
        var inventory = maid.getAvailableInv(true);
        for (int i = 0; i < inventory.getSlots(); i++) collectStack(inventory.getStackInSlot(i), result);
        if (ModList.get().isLoaded("curios")) {
            CuriosApi.getCuriosInventory(maid).ifPresent(handler ->
                    handler.findCurios(SpellItems::hasSpells)
                            .forEach(found -> collectStack(found.stack(), result)));
        }
    }

    private static void collectStack(ItemStack stack, List<SkillData> result) {
        SpellItems.visit(stack, (type, slot) -> result.add(slot.skillData()));
    }
}
