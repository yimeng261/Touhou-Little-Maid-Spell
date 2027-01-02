package com.github.yimeng261.maidspell.compat.goety;

import com.Polarice3.Goety.common.items.handler.FocusBagItemHandler;
import com.github.yimeng261.maidspell.compat.omnira.OmniraItemHandlers;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * 取聚晶包的物品处理器。不用 {@link FocusBagItemHandler#get}：它把能力直接强转成聚晶包处理器，
 * 装了万象时能力被包过一层，强转必然失败
 */
public final class FocusBagHandlers {
    private static final String OMNIRA_MOD_ID = "omnira";

    private FocusBagHandlers() {
    }

    @Nullable
    public static FocusBagItemHandler get(ItemStack bag) {
        IItemHandler handler = bag.getCapability(Capabilities.ItemHandler.ITEM);
        if (handler != null && ModList.get().isLoaded(OMNIRA_MOD_ID)) {
            handler = OmniraItemHandlers.unwrap(handler);
        }
        return handler instanceof FocusBagItemHandler focusBag ? focusBag : null;
    }
}
