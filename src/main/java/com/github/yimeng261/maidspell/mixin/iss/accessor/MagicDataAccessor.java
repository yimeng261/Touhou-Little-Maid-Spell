package com.github.yimeng261.maidspell.mixin.iss.accessor;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = MagicData.class, remap = false)
public interface MagicDataAccessor {
    // 3.x returns a fresh PlayerRecasts on every query for mobs. Only the server-side
    // Winefox opts into the same persistent storage used by the maid's MagicData.
    @Accessor("isMob")
    void maidspell$setMob(boolean mob);
}
