package com.github.yimeng261.maidspell.spell.data;

import com.github.yimeng261.maidspell.api.IMaidSpellData;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 女仆万象施法数据：一次施法按法杖的连发数依次释放晶格里的水晶
 */
public class MaidOmniraSpellData extends IMaidSpellData {
    private static final Map<UUID, MaidOmniraSpellData> MAID_DATA = new ConcurrentHashMap<>();

    private ItemStack castingStaff = ItemStack.EMPTY;
    private ItemStack castingGrid = ItemStack.EMPTY;
    private int remainingShots = 0;
    private int ticksUntilNextShot = 0;

    private MaidOmniraSpellData() {
    }

    public static MaidOmniraSpellData getOrCreate(UUID maidUUID) {
        return MAID_DATA.computeIfAbsent(maidUUID, ignored -> new MaidOmniraSpellData());
    }

    public static MaidOmniraSpellData get(UUID maidUUID) {
        return MAID_DATA.get(maidUUID);
    }

    public static void remove(UUID maidUUID) {
        MAID_DATA.remove(maidUUID);
    }

    public static void clearAll() {
        MAID_DATA.clear();
    }

    public void beginSequence(ItemStack staff, ItemStack grid, int shots) {
        castingStaff = staff;
        castingGrid = grid;
        remainingShots = shots;
        ticksUntilNextShot = 0;
        setCasting(true);
    }

    public ItemStack getCastingStaff() {
        return castingStaff;
    }

    public ItemStack getCastingGrid() {
        return castingGrid;
    }

    public int getRemainingShots() {
        return remainingShots;
    }

    /**
     * 本 tick 是否轮到下一发；轮到时由调用方发射并调用 {@link #shotFired}
     */
    public boolean shotDue() {
        if (ticksUntilNextShot > 0) {
            ticksUntilNextShot--;
            return false;
        }
        return remainingShots > 0;
    }

    public void shotFired(int intervalTicks) {
        remainingShots--;
        ticksUntilNextShot = intervalTicks;
    }

    @Override
    public void resetCastingState() {
        super.resetCastingState();
        castingStaff = ItemStack.EMPTY;
        castingGrid = ItemStack.EMPTY;
        remainingShots = 0;
        ticksUntilNextShot = 0;
    }
}
