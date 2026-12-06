package com.github.yimeng261.maidspell.spell.providers;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.ISpellBookProvider;
import com.github.yimeng261.maidspell.compat.omnira.OmniraMaidSpellDispatcher;
import com.github.yimeng261.maidspell.spell.data.MaidOmniraSpellData;
import com.mcmagic.omnira.item.CrystalGridItem;
import com.mcmagic.omnira.item.StaffItem;
import com.mcmagic.omnira.item.staff.StaffAssembly;
import com.mcmagic.omnira.item.staff.StaffEnhancements;
import com.mcmagic.omnira.item.staff.StaffEvents;
import com.mcmagic.omnira.item.staff.StaffPart;
import com.mcmagic.omnira.menu.CrystalGridMenu;
import com.mcmagic.omnira.registry.ModAttributes;
import com.mcmagic.omnira.registry.ModDataComponents;
import com.mcmagic.omnira.spell.SpellCooldowns;
import com.mcmagic.omnira.spell.SpellPayload;
import com.mojang.logging.LogUtils;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import org.slf4j.Logger;

import java.util.List;

/**
 * 万象（Omnira）法杖提供者：女仆背包里同时有法杖和装了水晶的晶格时，按法杖的连发数依次施放晶格里的水晶。
 * 不消耗法力，冷却按法杖属性与晶格轮转规则计算
 */
public class OmniraProvider extends ISpellBookProvider<MaidOmniraSpellData, ItemStack> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String STAFF_COOLDOWN_KEY = "omnira:staff";

    /**
     * 本模组调用的是万象的内部实现，万象改版后可能对不上；出错后整个提供者停用，免得每次施法都抛错
     */
    private volatile boolean disabled = false;

    public OmniraProvider() {
        super(MaidOmniraSpellData::getOrCreate, MaidOmniraSpellData::get,
                MaidOmniraSpellData::remove, MaidOmniraSpellData::clearAll, ItemStack.class);
    }

    @Override
    protected List<ItemStack> collectSpellFromSingleSpellBook(ItemStack spellBook, EntityMaid maid) {
        if (!(spellBook.getItem() instanceof CrystalGridItem grid)) {
            return List.of();
        }
        return gridContents(spellBook, grid.capacity).stream().filter(CrystalGridMenu::isCrystal).toList();
    }

    @Override
    public boolean isSpellBook(ItemStack itemStack) {
        if (disabled || itemStack == null || itemStack.isEmpty()) {
            return false;
        }
        return itemStack.getItem() instanceof StaffItem || itemStack.getItem() instanceof CrystalGridItem;
    }

    @Override
    protected void initiateCasting(EntityMaid maid) {
        if (disabled) {
            return;
        }
        MaidOmniraSpellData data = getData(maid);
        LivingEntity target = data.getTarget();
        if (target == null || data.isSpellOnCooldown(STAFF_COOLDOWN_KEY)) {
            return;
        }
        ItemStack staff = ItemStack.EMPTY;
        ItemStack grid = ItemStack.EMPTY;
        for (ItemStack stack : data.getSpellBooks()) {
            if (staff.isEmpty() && stack.getItem() instanceof StaffItem) {
                staff = stack;
            } else if (grid.isEmpty() && stack.getItem() instanceof CrystalGridItem item
                    && CrystalGridMenu.next(stack, item.capacity) >= 0) {
                grid = stack;
            }
        }
        if (staff.isEmpty() || grid.isEmpty()) {
            return;
        }
        try {
            StaffAssembly.Stats stats = StaffAssembly.of(staff).stats();
            applySpellCooldown(maid, STAFF_COOLDOWN_KEY, sequenceCooldown(staff, grid, stats));
            data.beginSequence(staff, grid, stats.shots());
            fireNextShot(maid, data);
        } catch (LinkageError e) {
            disable(maid, data, e);
        } catch (RuntimeException e) {
            abortCast(maid, data, e);
        }
    }

    @Override
    public void processContinuousCasting(EntityMaid maid) {
        MaidOmniraSpellData data = getExistingData(maid);
        if (data == null || !data.isCasting() || disabled) {
            return;
        }
        try {
            if (data.shotDue()) {
                fireNextShot(maid, data);
            }
            if (data.getRemainingShots() <= 0) {
                data.resetCastingState();
            }
        } catch (LinkageError e) {
            disable(maid, data, e);
        } catch (RuntimeException e) {
            abortCast(maid, data, e);
        }
    }

    @Override
    public void stopCasting(EntityMaid maid) {
        MaidOmniraSpellData data = getExistingData(maid);
        if (data != null && data.isCasting()) {
            data.resetCastingState();
        }
    }

    /**
     * 与玩家一致：一轮连发里晶格转完一圈时冷却至少为链式冷却，独立冷却的杖尖不受此限
     */
    private static int sequenceCooldown(ItemStack staff, ItemStack grid, StaffAssembly.Stats stats) {
        boolean independent = StaffPart.of(StaffAssembly.of(staff).tip()).independentCooldown();
        int base = independent ? stats.cooldownTicks() : StaffItem.sequenceCooldown(grid, stats.shots(), stats.cooldownTicks());
        int cooldown = SpellCooldowns.ticks(base, stats.cooldownReduction(), 1);
        return cooldown + (stats.shots() - 1) * StaffEvents.SHOT_INTERVAL;
    }

    /**
     * 施放晶格游标处的下一颗水晶并推进游标。施放失败（形态不支持或目标不可及）也推进，
     * 否则一颗女仆用不了的水晶会永远卡住整个晶格
     */
    private void fireNextShot(EntityMaid maid, MaidOmniraSpellData data) {
        ItemStack staff = data.getCastingStaff();
        ItemStack grid = data.getCastingGrid();
        if (!(grid.getItem() instanceof CrystalGridItem gridItem) || !(staff.getItem() instanceof StaffItem)) {
            data.resetCastingState();
            return;
        }
        int slot = CrystalGridMenu.next(grid, gridItem.capacity);
        if (slot < 0) {
            data.resetCastingState();
            return;
        }
        ItemStack crystal = gridContents(grid, gridItem.capacity).get(slot);
        StaffAssembly.Stats stats = StaffAssembly.of(staff).stats();
        SpellPayload payload = StaffEnhancements.apply(SpellPayload.of(crystal), StaffEnhancements.keywords(staff));
        LivingEntity target = data.getTarget();
        if (target != null) {
            updatePreciseOrientation(maid, target);
        }
        boolean cast = OmniraMaidSpellDispatcher.cast(maid, target, crystal.get(ModDataComponents.SPELL_PATTERN),
                payload, spellPower(stats), stats);
        grid.set(ModDataComponents.GRID_CURSOR, (slot + 1) % gridItem.capacity);
        data.shotFired(StaffEvents.SHOT_INTERVAL);
        if (cast) {
            maid.swing(InteractionHand.MAIN_HAND);
        }
    }

    /**
     * 法强属性只注册给玩家，女仆按属性默认值加法杖的倍率加成计算，与玩家不穿装备时一致
     */
    private static double spellPower(StaffAssembly.Stats stats) {
        return ModAttributes.SPELL_POWER.get().getDefaultValue() * (1 + stats.power());
    }

    private static NonNullList<ItemStack> gridContents(ItemStack grid, int capacity) {
        NonNullList<ItemStack> contents = NonNullList.withSize(capacity, ItemStack.EMPTY);
        grid.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(contents);
        return contents;
    }

    private void disable(EntityMaid maid, MaidOmniraSpellData data, LinkageError error) {
        disabled = true;
        data.resetCastingState();
        LOGGER.error("Omnira compatibility disabled: the installed Omnira does not match the version this mod was built against "
                + "(maid {})", maid.getUUID(), error);
    }

    private static void abortCast(EntityMaid maid, MaidOmniraSpellData data, RuntimeException error) {
        data.resetCastingState();
        LOGGER.warn("Omnira cast aborted for maid {}", maid.getUUID(), error);
    }
}
