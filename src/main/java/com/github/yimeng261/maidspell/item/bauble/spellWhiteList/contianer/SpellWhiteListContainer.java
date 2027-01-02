package com.github.yimeng261.maidspell.item.bauble.spellWhiteList.contianer;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

public class SpellWhiteListContainer extends AbstractContainerMenu {
    public static final MenuType<SpellWhiteListContainer> TYPE = IMenuTypeExtension.create(SpellWhiteListContainer::createContainerClientSide);

    private final ItemStackHandler spellScrolls;
    private final ItemStack spellWhiteListStack;
    private final int spellWhiteListSlot;

    // 客户端构造函数
    public static SpellWhiteListContainer createContainerClientSide(int id, Inventory playerInventory, RegistryFriendlyByteBuf data) {
        int slot = data.readInt();
        ItemStack spellWhiteListStack = ItemStack.OPTIONAL_STREAM_CODEC.decode(data);
        ItemStackHandler scrollHandler = new ItemStackHandler(27);
        // 客户端从NBT加载数据
        SpellWhiteListSpellManager.loadScrollsFromItem(spellWhiteListStack, scrollHandler, data.registryAccess());
        return new SpellWhiteListContainer(id, playerInventory, scrollHandler, spellWhiteListStack, slot);
    }

    // 通用构造函数
    public SpellWhiteListContainer(int id, Inventory playerInventory, ItemStackHandler spellScrolls, ItemStack spellWhiteListStack, int spellWhiteListSlot) {
        super(TYPE, id);
        this.spellScrolls = spellScrolls;
        this.spellWhiteListStack = spellWhiteListStack;
        this.spellWhiteListSlot = spellWhiteListSlot;

        // 添加法术卷轴槽位（3x9布局）
        for (int row = 0; row < 3; ++row) {
            for (int col = 0; col < 9; ++col) {
                this.addSlot(new ScrollSlot(spellScrolls, col + row * 9, 8 + col * 18, 18 + row * 18));
            }
        }

        // 添加玩家背包槽位
        for (int row = 0; row < 3; ++row) {
            for (int col = 0; col < 9; ++col) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }

        // 添加玩家快捷栏槽位
        for (int col = 0; col < 9; ++col) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, 142));
        }
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        // 处理法术卷轴槽位的特殊点击逻辑
        if (slotId >= 0 && slotId < 27) {
            Slot slot = this.slots.get(slotId);
            ItemStack carriedItem = this.getCarried();

            if (clickType == ClickType.PICKUP || clickType == ClickType.QUICK_MOVE) {
                if (button == 0) { // 左键点击
                    if (!carriedItem.isEmpty() && SpellWhiteListSpellManager.isSpellContainer(carriedItem)) {
                        // 放入法术卷轴（不消耗原物品）
                        if (!slot.hasItem()) {
                            ItemStack copy = carriedItem.copy();
                            copy.setCount(1);
                            slot.set(copy);
                            slot.setChanged();
                            // 不修改carriedItem，保持原物品不变
                            return;
                        }
                    } else if (carriedItem.isEmpty()) {
                        // 点击已放入的物品使其消失
                        if (slot.hasItem()) {
                            slot.set(ItemStack.EMPTY);
                            slot.setChanged();
                            return;
                        }
                    }
                }
            }

            // 禁止其他所有操作（如右键、拖拽等）
            return;
        }

        // 禁止与法术白名单物品本身的交互，防止刷物品bug（按玩家背包真实槽位索引匹配）
        if (isLockedWhiteListSlot(slotId)) {
            return;
        }

        // 禁止交换操作
        if (clickType == ClickType.SWAP) {
            return;
        }

        // 对于其他槽位，使用默认处理
        super.clicked(slotId, button, clickType, player);
    }

    private boolean isLockedWhiteListSlot(int slotId) {
        if (spellWhiteListSlot < 0 || slotId < 27 || slotId >= this.slots.size()) {
            return false;
        }
        Slot slot = this.slots.get(slotId);
        return slot.container instanceof Inventory && slot.getSlotIndex() == spellWhiteListSlot;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (isLockedWhiteListSlot(index) || index < 0 || index >= this.slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);

        if (slot.hasItem()) {
            ItemStack itemstack = slot.getItem();
            if (index < 27) {
                // 从法术卷轴槽位移动到玩家背包 - 禁止移出
                return ItemStack.EMPTY;
            } else {
                // 从玩家背包移动到法术卷轴槽位
                if (SpellWhiteListSpellManager.isSpellContainer(itemstack)) {
                    // 找到第一个空槽位
                    for (int i = 0; i < 27; i++) {
                        Slot targetSlot = this.slots.get(i);
                        if (!targetSlot.hasItem()) {
                            // 创建副本放入槽位，原物品不消耗
                            ItemStack copy = itemstack.copy();
                            copy.setCount(1);
                            targetSlot.set(copy);
                            targetSlot.setChanged();
                            return ItemStack.EMPTY; // 返回空表示原物品不消耗
                        }
                    }
                }
            }
        }

        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        if (spellWhiteListSlot < 0 || spellWhiteListSlot >= player.getInventory().getContainerSize()) {
            return false;
        }
        ItemStack stack = player.getInventory().getItem(spellWhiteListSlot);
        return !stack.isEmpty() && ItemStack.isSameItem(stack, spellWhiteListStack);
    }

    public ItemStackHandler getSpellScrolls() {
        return spellScrolls;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        // 保存卷轴到 spellWhiteList 的 NBT，包括法术列表
        ItemStack targetStack = spellWhiteListStack;
        if (spellWhiteListSlot >= 0 && spellWhiteListSlot < player.getInventory().getContainerSize()) {
            ItemStack liveStack = player.getInventory().getItem(spellWhiteListSlot);
            if (!liveStack.isEmpty() && ItemStack.isSameItem(liveStack, spellWhiteListStack)) {
                targetStack = liveStack;
            }
        }
        if (!targetStack.isEmpty()) {
            SpellWhiteListSpellManager.saveScrollsToItem(targetStack, spellScrolls, player.level().registryAccess());
        }
    }

    // 自定义槽位类，只允许放入铁魔法卷轴
    private static class ScrollSlot extends SlotItemHandler {
        public ScrollSlot(ItemStackHandler itemHandler, int index, int xPosition, int yPosition) {
            super(itemHandler, index, xPosition, yPosition);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            // 只允许放入铁魔法法术容器（卷轴）
            return SpellWhiteListSpellManager.isSpellContainer(stack);
        }

        @Override
        public int getMaxStackSize() {
            return 1; // 每个槽位只能放一个卷轴
        }
    }

}
