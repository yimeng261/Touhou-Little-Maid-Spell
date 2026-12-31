package com.github.yimeng261.maidspell.spell.providers;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.api.ISpellBookProvider;
import com.github.yimeng261.maidspell.compat.goety.VirtualGoetyWandItem;
import com.github.yimeng261.maidspell.compat.goety.VirtualWandManager;
import com.github.yimeng261.maidspell.item.bauble.springBloomReturn.SpringBloomReturnBauble;
import com.github.yimeng261.maidspell.spell.data.MaidGoetySpellData;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import com.Polarice3.Goety.api.items.magic.IFocus;
import com.Polarice3.Goety.api.items.magic.IWand;
import com.Polarice3.Goety.api.magic.IChargingSpell;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.common.items.handler.FocusBagItemHandler;
import com.github.yimeng261.maidspell.compat.goety.FocusBagHandlers;
import com.Polarice3.Goety.common.items.magic.FocusBag;
import com.Polarice3.Goety.common.magic.SpellStat;
import com.Polarice3.Goety.utils.WandUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Goety模组法术书提供者
 * 支持诡恶巫法的聚晶袋(FocusBag)系统
 * 将FocusBag视为法术书,直接从袋中读取聚晶法术
 * 全局只有一个实例，通过MaidGoetySpellData管理各女仆的数据
 */
public class GoetyProvider extends ISpellBookProvider<MaidGoetySpellData, ItemStack> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_INFINITE_CASTING_TIME = 45;

    /**
     * 构造函数，绑定 MaidGoetySpellData 数据类型
     */
    public GoetyProvider() {
        super(MaidGoetySpellData::getOrCreate, MaidGoetySpellData::get,
                MaidGoetySpellData::remove, MaidGoetySpellData::clearAll, ItemStack.class);
    }

    @Override
    protected List<ItemStack> collectSpellFromSingleSpellBook(ItemStack spellBook, EntityMaid maid) {
        List<ItemStack> availableFoci = new ArrayList<>();
        MaidGoetySpellData data = getData(maid);
        FocusBagItemHandler bagHandler = FocusBagHandlers.get(spellBook);
        if (bagHandler == null) {
            return availableFoci;
        }
        // 遍历FocusBag中所有槽位的聚晶
        for (int i = 0; i < bagHandler.getSlots(); i++) {
            ItemStack focusStack = bagHandler.getStackInSlot(i);
            if (!focusStack.isEmpty() && focusStack.getItem() instanceof IFocus focus) {
                ISpell spell = focus.getSpell();
                if (spell != null && !data.isSpellOnCooldown(getSpellId(spell))) {
                    availableFoci.add(focusStack);
                    data.addFocusSource(spellBook, i, focusStack);
                }
            }
        }

        return availableFoci;
    }

    /**
     * 检查物品是否为法术书
     */
    @Override
    public boolean isSpellBook(ItemStack itemStack) {
        return itemStack != null && !itemStack.isEmpty() && itemStack.getItem() instanceof FocusBag;
    }

    /**
     * 开始施法
     */
    @Override
    public void initiateCasting(EntityMaid maid) {
        MaidGoetySpellData data = getData(maid);


        // 检查目标（只在开始施法时检查一次）
        LivingEntity target = data.getTarget();
        if (!IAuthoritativeHealth.combatAlive(target)) {
            return;
        }

        ISpell spell = selectSpell(maid);
        if (spell == null) {
            return;
        }

        updateMaidOrientation(maid, data);
        startSpellCasting(maid, spell);
    }

    /**
     * 处理持续施法
     */
    @Override
    public void processContinuousCasting(EntityMaid maid) {
        MaidGoetySpellData data = getExistingData(maid);
        if (data == null || !data.isCasting() || data.getCurrentSpell() == null || !isSpellBook(data.getSpellBook())) {
            return;
        }

        data.incrementCastingTime();

        // 更新朝向（如果目标仍然存在）
        updateMaidOrientation(maid, data);
        processSpellCasting(maid);
    }

    /**
     * 停止施法
     */
    @Override
    public void stopCasting(EntityMaid maid) {
        MaidGoetySpellData data = getExistingData(maid);
        if (data == null || !data.isCasting() || data.getCurrentSpell() == null) {
            return;
        }

        if (maid.level() instanceof ServerLevel serverLevel) {
            ISpell spell = data.getCurrentSpell();
            ItemStack focus = getCurrentFocus(data);
            ItemStack staff = getCurrentStaff(data);
            if (!requireStaffOrCooldown(maid, data, staff)) {
                return;
            }
            // Goety 的 stopSpell 需要已施法时间，而不是剩余时间。
            spell.stopSpell(serverLevel, maid, staff, focus, data.getCastingTime(), getSpellStats(maid, spell));
            flushFocus(staff);
        }

        // 设置部分冷却
        setCooldown(maid, data.getCurrentSpell());
        resetCastingState(maid, data);

    }


    private ISpell selectSpell(EntityMaid maid) {
        MaidGoetySpellData data = getData(maid);

        // 调试：检查 spellBook
        if (data.getSpellBook() == null || data.getSpellBook().isEmpty()) {
            data.clearFocusSources();
            return null;
        }

        // 上一轮如果异常中断，旧上下文不能继续存活到下一次施法。
        if (data.getVirtualWandId() != null) {
            VirtualWandManager.release(data.getVirtualWandId());
            data.setVirtualWandId(null);
        }

        data.beginFocusCollection();
        List<ItemStack> availableFoci = collectSpellFromAvailableSpellBooks(maid);

        if (availableFoci.isEmpty()) {
            data.clearFocusSources();
            return null;
        }

        // 随机选择一个可用的聚晶
        int randomIndex = (int) (Math.random() * availableFoci.size());
        ItemStack focusStack = availableFoci.get(randomIndex);
        if (focusStack.getItem() instanceof IFocus focus) {
            ISpell spell = focus.getSpell();
            data.setCurrentFocus(focusStack);
            MaidGoetySpellData.FocusSource source = data.getFocusSource(randomIndex);
            if (source == null) {
                data.setCurrentFocus(ItemStack.EMPTY);
                data.clearFocusSources();
                return null;
            }
            ItemStack staff = findHeldStaff(maid);
            if (!isUsableStaff(staff)) {
                // 双手都没有真实法杖：用一根隐藏的 IWand，它的聚晶读取代理到所选的聚晶包槽位。
                VirtualWandManager.Handle virtualWand = VirtualWandManager.create(
                        maid, source.bag(), source.slot(), focusStack);
                if (virtualWand == null) {
                    data.setCurrentFocus(ItemStack.EMPTY);
                    data.clearFocusSources();
                    return null;
                }
                staff = virtualWand.stack();
                data.setVirtualWandId(virtualWand.id());
            } else {
                data.setVirtualWandId(null);
            }
            data.setCurrentStaff(staff);
            data.clearFocusSources();
            return spell;
        }
        data.clearFocusSources();
        return null;
    }


    private void startSpellCasting(EntityMaid maid, ISpell spell) {
        MaidGoetySpellData data = getData(maid);
        ItemStack staff = getCurrentStaff(data);
        // 施法开始前再确认一次法杖仍然存在，避免把空栈传给 Goety 的法术实现。
        if (!requireStaff(maid, data, staff)) {
            return;
        }

        if (spell.CastingSound() != null) {
            maid.level().playSound(null, maid.getX(), maid.getY(), maid.getZ(),
                    Objects.requireNonNull(spell.CastingSound()), SoundSource.HOSTILE,
                    spell.castingVolume(), spell.castingPitch());
        }

        int castDuration = spell.castDuration(maid, staff);

        // 即时法术特殊处理（只有非蓄力法术才可能是即时的）
        if (castDuration <= 0 && !(spell instanceof IChargingSpell)) {
            try {
                executeInstantSpell(maid, spell);
                SpringBloomReturnBauble.onSpellCast(
                        maid,
                        "goety",
                        getSpellId(spell),
                        data.getTarget()
                );
                setCooldown(maid, spell);
            } finally {
                resetCastingState(maid, data);
            }
            return;
        }

        // 蓄力法术的特殊处理
        if (spell instanceof IChargingSpell chargingSpell) {
            // 无限蓄力时间限制
            if (chargingSpell.everCharge()) {
                castDuration = MAX_INFINITE_CASTING_TIME;
            }
            // 重置蓄力计数器
            resetChargingCounters(maid);
        }

        // 通用逻辑
        initiateCastingState(maid, spell, castDuration);
        try {
            startSpellExecution(maid, spell);
        } catch (RuntimeException e) {
            resetCastingState(maid, data);
            throw e;
        }
    }


    private void executeInstantSpell(EntityMaid maid, ISpell spell) {
        if (maid.level() instanceof ServerLevel serverLevel) {
            ItemStack staff = getCurrentStaff(getData(maid));
            if (!isUsableStaff(staff)) {
                return;
            }
            SpellStat spellStat = getSpellStats(maid, spell);
            spell.startSpell(serverLevel, maid, staff, spellStat);
            flushFocus(staff);
            spell.SpellResult(serverLevel, maid, staff, spellStat);
            flushFocus(staff);
        }
    }

    private void initiateCastingState(EntityMaid maid, ISpell spell, int duration) {
        MaidGoetySpellData data = getData(maid);
        if (data != null) {
            data.initiateCastingState(spell, duration);
        }
    }

    private void resetChargingCounters(EntityMaid maid) {
        MaidGoetySpellData data = getData(maid);
        if (data != null) {
            data.resetChargingCounters();
        }
    }

    private void startSpellExecution(EntityMaid maid, ISpell spell) {
        if (maid.level() instanceof ServerLevel serverLevel) {
            ItemStack staff = getCurrentStaff(getData(maid));
            if (!requireStaff(maid, getData(maid), staff)) {
                return;
            }
            spell.startSpell(serverLevel, maid, staff, getSpellStats(maid, spell));
            flushFocus(staff);
        }
    }

    private void updateMaidOrientation(EntityMaid maid, MaidGoetySpellData data) {
        LivingEntity target = data.getTarget();

        // 只有当目标存在且存活时才更新朝向
        if (IAuthoritativeHealth.combatAlive(target)) {
            BehaviorUtils.lookAtEntity(maid, target);
            // Goety 的投射物会立即读取 caster.getViewVector；非蓄力瞬发法术也必须同步精确朝向。
            updatePreciseOrientation(maid, target);
        }
        // 如果目标不存在，保持当前朝向继续施法
    }

    private void processSpellCasting(EntityMaid maid) {
        MaidGoetySpellData data = getData(maid);
        if (data == null) return;

        ISpell spell = data.getCurrentSpell();
        if (spell == null) return;

        ItemStack staff = getCurrentStaff(data);
        // 施法中途法杖可能被卸下，Goety 的法术回调默认手里是真实 IWand。
        if (!requireStaff(maid, data, staff)) {
            return;
        }

        // Goety 原版 DarkWand 会在每个使用 tick 驱动 useSpell，持续类法术依赖这个节奏。
        if (maid.level() instanceof ServerLevel serverLevel) {
            spell.useSpell(serverLevel, maid, staff,
                    data.getCastingTime(), getSpellStats(maid, spell));
            flushFocus(staff);
        }

        // 通用部分：检查时间限制
        if (data.getCastingTime() >= data.getMaxCastingTime()) {
            completeCasting(maid);
            return;
        }

        // 差异化处理：仅对 chargingSpell 执行额外逻辑
        if (spell instanceof IChargingSpell chargingSpell) {
            handleChargingLogic(maid, chargingSpell);
        }
    }


    private void handleChargingLogic(EntityMaid maid, IChargingSpell chargingSpell) {
        MaidGoetySpellData data = getData(maid);
        if (data == null) return;

        ItemStack staff = getCurrentStaff(data);
        if (!requireStaff(maid, data, staff)) {
            return;
        }
        int castUp = chargingSpell.castUp(maid, staff);
        if (castUp > 0 && data.getCastingTime() < castUp) {
            return;
        }

        data.incrementCoolCounter();
        int requiredCooldown = chargingSpell.Cooldown(maid, staff, data.getShotsFired());

        // 蓄力完成后按 Goety 的 Cooldown 节奏触发每一段 SpellResult。
        if (data.getCoolCounter() >= requiredCooldown) {
            data.setCoolCounter(0);
            executeChargingShot(maid, chargingSpell);
            int shootCount = chargingSpell.shotsNumber(maid, staff);
            if (shootCount > 0 && data.getShotsFired() >= shootCount) {
                completeCasting(maid);
            }
        }
    }

    private void executeChargingShot(EntityMaid maid, IChargingSpell chargingSpell) {
        MaidGoetySpellData data = getData(maid);
        if (data == null) return;

        LOGGER.debug("执行蓄力法术射击: {}, 女仆: {}", chargingSpell.getClass().getSimpleName(), maid.getName().getString());
        ItemStack staff = getCurrentStaff(data);
        if (!requireStaff(maid, data, staff)) {
            return;
        }
        // 与 DarkWand.increaseShots 保持一致，多段法术需要递增后才能按 shotsNumber 收束。
        if (chargingSpell.shotsNumber(maid, staff) > 0) {
            data.incrementShotsFired();
        }
        if (maid.level() instanceof ServerLevel serverLevel) {
            chargingSpell.SpellResult(serverLevel, maid, staff, getSpellStats(maid, chargingSpell));
            flushFocus(staff);
        }

    }


    private void completeCasting(EntityMaid maid) {
        MaidGoetySpellData data = getData(maid);
        if (data == null || data.getCurrentSpell() == null) {
            return;
        }

        if (maid.level() instanceof ServerLevel serverLevel) {
            ISpell spell = data.getCurrentSpell();
            ItemStack focus = getCurrentFocus(data);
            ItemStack staff = getCurrentStaff(data);
            if (!requireStaffOrCooldown(maid, data, staff)) {
                return;
            }
            // castTime 对齐 DarkWand.releaseUsing 的语义：从开始施法到停止时已经经过的 tick。
            spell.stopSpell(serverLevel, maid, staff, focus, data.getCastingTime(), getSpellStats(maid, spell));
            flushFocus(staff);
            // 蓄力法术已在 Cooldown 节奏中触发 SpellResult，完成时不再额外补打一发。
            if (!(spell instanceof IChargingSpell)) {
                spell.SpellResult(serverLevel, maid, staff, getSpellStats(maid, spell));
                flushFocus(staff);
            }
            SpringBloomReturnBauble.onSpellCast(
                    maid,
                    "goety",
                    getSpellId(data.getCurrentSpell()),
                    data.getTarget()
            );
        }

        setCooldown(maid, data.getCurrentSpell());
        resetCastingState(maid, data);
    }


    private void resetCastingState(EntityMaid maid, MaidGoetySpellData data) {
        if (data != null) {
            data.resetCastingState();
        }
        maid.stopUsingItem();
    }

    private String getSpellId(ISpell spell) {
        return spell.getClass().getSimpleName();
    }

    private void setCooldown(EntityMaid maid, ISpell spell) {
        MaidGoetySpellData data = getData(maid);
        if (data != null && spell != null) {
            String spellId = getSpellId(spell);
            int cooldown = spell.spellCooldown(maid);
            if (spell instanceof IChargingSpell chargingSpell) {
                cooldown = getChargingCooldown(maid, data, chargingSpell, cooldown);
            }
            data.setSpellCooldown(spellId, cooldown, maid);
        }
    }

    private int getChargingCooldown(EntityMaid maid, MaidGoetySpellData data, IChargingSpell spell, int fullCooldown) {
        ItemStack staff = getCurrentStaff(data);
        if (!isUsableStaff(staff)) {
            return fullCooldown;
        }
        int shotCount = spell.shotsNumber(maid, staff);
        if (shotCount <= 0) {
            return fullCooldown;
        }
        float coolPercent = Math.min(1.0F, (float) data.getShotsFired() / (float) shotCount);
        // Goety 原版多段蓄力按已发射段数折算冷却，未发射时至少保持 0。
        return Math.max(0, Math.round(fullCooldown * coolPercent));
    }

    private SpellStat getSpellStats(EntityMaid maid, ISpell spell) {
        // 使用 Goety 的属性汇总入口，保留施法者属性、饰品和附魔等加成。
        return WandUtil.getStats(maid, spell);
    }

    @Override
    public void removeData(UUID maidId) {
        VirtualWandManager.releaseMaid(maidId);
        super.removeData(maidId);
    }

    @Override
    public void clearAllData() {
        VirtualWandManager.clearAll();
        super.clearAllData();
    }

    @Override
    protected void releaseProviderRuntimeReferences(EntityMaid maid, MaidGoetySpellData data) {
        // super 里会走 stopCasting，要先让它面对完整的虚拟法杖，再释放上下文
        try {
            super.releaseProviderRuntimeReferences(maid, data);
        } finally {
            if (data != null) {
                VirtualWandManager.release(data.getVirtualWandId());
                data.setVirtualWandId(null);
            }
        }
    }


    private ItemStack getCurrentFocus(MaidGoetySpellData data) {
        return data != null && data.getCurrentFocus() != null ? data.getCurrentFocus() : ItemStack.EMPTY;
    }

    /**
     * 只有虚拟法杖需要写回；真实法杖这里什么也不做。
     * 让法术对聚晶数据的直接改动留在聚晶包槽位里。
     */
    private void flushFocus(ItemStack staff) {
        VirtualWandManager.flush(staff);
    }

    /**
     * 本次施法的法杖；聚晶包不是法杖，没有可用法杖时返回空栈，不能把聚晶包传给 Goety。
     */
    private ItemStack getCurrentStaff(MaidGoetySpellData data) {
        if (data != null && isUsableStaff(data.getCurrentStaff())) {
            return data.getCurrentStaff();
        }
        return ItemStack.EMPTY;
    }

    /**
     * 女仆手上的真实法杖，主手优先于副手。
     * 即使法杖镶的聚晶与本次选中的不同也使用它，让法杖提供自己的学派加成；
     * 背包里的法杖不参与选择，双手都没有时返回空栈，由虚拟法杖代替。
     */
    private ItemStack findHeldStaff(EntityMaid maid) {
        ItemStack mainHand = maid.getMainHandItem();
        if (isRealWand(mainHand)) {
            return mainHand;
        }
        ItemStack offHand = maid.getOffhandItem();
        if (isRealWand(offHand)) {
            return offHand;
        }
        return ItemStack.EMPTY;
    }

    private boolean isRealWand(ItemStack stack) {
        return isUsableStaff(stack) && !(stack.getItem() instanceof VirtualGoetyWandItem);
    }

    /** 法杖不可用时中止本次施法并返回 false。 */
    private boolean requireStaff(EntityMaid maid, MaidGoetySpellData data, ItemStack staff) {
        if (isUsableStaff(staff)) {
            return true;
        }
        resetCastingState(maid, data);
        return false;
    }

    /** 停止或完成施法时法杖已失效：施法其实已经发生过，仍按已发射段数补上冷却再复位。 */
    private boolean requireStaffOrCooldown(EntityMaid maid, MaidGoetySpellData data, ItemStack staff) {
        if (isUsableStaff(staff)) {
            return true;
        }
        setCooldown(maid, data.getCurrentSpell());
        resetCastingState(maid, data);
        return false;
    }

    /** 虚拟法杖的上下文失效（女仆死亡、被移除、已释放）后不再算可用法杖。 */
    private boolean isUsableStaff(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof IWand)) {
            return false;
        }
        return !(stack.getItem() instanceof VirtualGoetyWandItem) || VirtualWandManager.isActive(stack);
    }
}