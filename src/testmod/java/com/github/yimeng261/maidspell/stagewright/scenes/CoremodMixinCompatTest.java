package com.github.yimeng261.maidspell.stagewright.scenes;

import com.github.yimeng261.maidspell.stagewright.support.CoremodRewriteFixture;
import net.magicterra.stagewright.test.Scene;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 锚定 coremod 改写过的类仍能被别的模组按原调用 mixin：样例类先经 coremod 改写，再应用按集合调用定位的探针 mixin。
 * <p>注入点被改写掉时 mixin 在样例类加载时就报错，这里调用失败；字节码层面的同一性质由离线测试逐类检查。
 */
@Scene("tlms.minimal")
@DisplayName("锚定 coremod：被改写的类仍能被其他模组 mixin")
class CoremodMixinCompatTest {
    @DisplayName("按集合视图、集合修改与客户端移除调用定位的注入都找到目标，集合调用照常执行")
    @Test
    void probeMixinFindsOriginalCalls() {
        Map<String, Integer> values = new HashMap<>(Map.of("kept", 2, "drained", 3));
        assertEquals(5, CoremodRewriteFixture.drain(values, null), "改写后集合视图照常遍历");
        assertEquals(Map.of("kept", 2), values, "改写后集合修改照常执行");
        // 客户端移除那一支没有走到，只靠 require = 1 保证注入点还在
        assertEquals(Set.of("entrySet", "remove"), CoremodRewriteFixture.REACHED, "注入的回调在原调用处执行");
    }
}
