package com.github.yimeng261.maidspell.compat.irons_spellbooks;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.spell.data.MaidIronsSpellData;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 按已加载的铁魔法版本查询法术容器和施法目标，隔离两代 API。
 * <p>
 * 这里只查询不建档：铁魔法数据只能在女仆拿到法术书时创建，才会触发 onDataCreated 绑定施法同步数据。
 */
public final class IronsSpellbooksDataBridge {

    private IronsSpellbooksDataBridge() {
    }

    public static boolean isContainer(ItemStack stack) {
        if (stack.isEmpty() || !IronsSpellbooksCompat.isLoaded()) return false;
        return Iss4Access.enabled() ? Iss4Access.get().hasSpells(stack) : Legacy.isContainer(stack);
    }

    public static void collectSpellIds(ItemStack stack, List<String> ids) {
        if (stack.isEmpty() || !IronsSpellbooksCompat.isLoaded()) return;
        if (Iss4Access.enabled()) Iss4Access.get().collectIds(stack, ids);
        else Legacy.collectSpellIds(stack, ids);
    }

    private static final class Legacy {
        static boolean isContainer(ItemStack stack) {
            return ISpellContainer.isSpellContainer(stack);
        }

        static void collectSpellIds(ItemStack stack, List<String> ids) {
            if (!isContainer(stack)) return;
            var container = ISpellContainer.get(stack);
            if (container == null || container.isEmpty()) return;
            for (var slot : container.getAllSpells()) {
                if (slot != null && slot.getSpell() != null) ids.add(slot.getSpell().getSpellId());
            }
        }

        static LivingEntity originalTarget(EntityMaid maid) {
            MaidIronsSpellData data = MaidIronsSpellData.get(maid.getUUID());
            return data == null ? null : data.getOriginTarget();
        }

        static boolean isOwnerCast(EntityMaid maid) {
            MaidIronsSpellData data = MaidIronsSpellData.get(maid.getUUID());
            if (data == null) return false;
            LivingEntity originTarget = data.getOriginTarget();
            return data.isCastingAtOwner() && originTarget != null && originTarget != maid.getOwner();
        }
    }

    public static LivingEntity getOriginTarget(EntityMaid maid) {
        return Iss4Access.enabled() ? Iss4Access.get().originalTarget(maid) : Legacy.originalTarget(maid);
    }

    public static boolean isSpecialOwnerCastCase(EntityMaid maid) {
        if (Iss4Access.enabled()) {
            var original = getOriginTarget(maid);
            return original != null && original != maid.getOwner();
        }
        return Legacy.isOwnerCast(maid);
    }
}
