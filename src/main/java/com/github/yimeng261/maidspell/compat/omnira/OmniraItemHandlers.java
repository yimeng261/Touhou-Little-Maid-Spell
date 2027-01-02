package com.github.yimeng261.maidspell.compat.omnira;

import com.mcmagic.omnira.item.bottle.BottleStorageHandler;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * 万象把所有物品与方块的物品处理器能力都包了一层存储限制；按具体类型取处理器的地方要先拆掉这层。
 * 调用方须先确认万象已加载
 */
public final class OmniraItemHandlers {
    private OmniraItemHandlers() {
    }

    public static IItemHandler unwrap(IItemHandler handler) {
        return BottleStorageHandler.unwrap(handler);
    }
}
