package com.github.yimeng261.maidspell.stagewright.support;

import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会被锚定 coremod 选中改写的样例类：方法引用实体并调用客户端移除，于是同一方法里的集合视图与修改调用也一并改写。
 * {@code CoremodRewriteFixtureMixin} 按原调用定位注入，模仿别的模组对这类方法的 mixin。
 */
public final class CoremodRewriteFixture {
    /** 探针 mixin 在各注入点留下的记号。 */
    public static final Set<String> REACHED = ConcurrentHashMap.newKeySet();

    private CoremodRewriteFixture() {}

    public static int drain(Map<String, Integer> values, Entity removed) {
        if (removed != null) removed.onClientRemoval();
        int sum = 0;
        for (Map.Entry<String, Integer> entry : values.entrySet()) sum += entry.getValue();
        values.remove("drained");
        return sum;
    }
}
