package com.github.yimeng261.maidspell.mixin.stagewright;

import com.github.yimeng261.maidspell.stagewright.support.CoremodRewriteFixture;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/** 按原调用定位到 coremod 改写过的方法里；require = 1 让注入点一旦被改写掉，样例类加载即失败。 */
@Mixin(CoremodRewriteFixture.class)
abstract class CoremodRewriteFixtureMixin {
    @Inject(method = "drain", at = @At(value = "INVOKE", target = "Ljava/util/Map;entrySet()Ljava/util/Set;"), require = 1)
    private static void maidspell$beforeEntrySet(Map<String, Integer> values, Entity removed, CallbackInfoReturnable<Integer> callback) {
        CoremodRewriteFixture.REACHED.add("entrySet");
    }

    @Inject(method = "drain", at = @At(value = "INVOKE", target = "Ljava/util/Map;remove(Ljava/lang/Object;)Ljava/lang/Object;"), require = 1)
    private static void maidspell$beforeRemove(Map<String, Integer> values, Entity removed, CallbackInfoReturnable<Integer> callback) {
        CoremodRewriteFixture.REACHED.add("remove");
    }

    @Inject(method = "drain", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;onClientRemoval()V"), require = 1)
    private static void maidspell$beforeClientRemoval(Map<String, Integer> values, Entity removed, CallbackInfoReturnable<Integer> callback) {
        CoremodRewriteFixture.REACHED.add("onClientRemoval");
    }
}
