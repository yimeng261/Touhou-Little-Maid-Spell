package com.github.yimeng261.maidspell.mixin.iss.accessor;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = MagicData.class, remap = false)
public interface MagicDataAccessor {
    // 3.x 对生物每次查询都返回新的 PlayerRecasts，服务端星之魔女借此复用持久重施表。
    @Accessor("isMob")
    void maidspell$setMob(boolean mob);
}
