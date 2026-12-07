package com.github.yimeng261.maidspell.mixin;

import com.github.yimeng261.maidspell.utils.SettledCombatEntryHolder;
import net.minecraft.world.damagesource.CombatEntry;
import net.minecraft.world.damagesource.CombatTracker;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** 战斗记录器记下已放行过生命写入的那一笔记录，让每笔正常受伤只能扣一次血；该记录随战斗记录清空一起释放。 */
@Mixin(CombatTracker.class)
public abstract class CombatTrackerSettledEntryMixin implements SettledCombatEntryHolder {
    @Shadow @Final private List<CombatEntry> entries;

    @Unique private CombatEntry maidspell$settledEntry;

    @Override
    public CombatEntry maidspell$settledEntry() {
        return maidspell$settledEntry;
    }

    @Override
    public void maidspell$markSettled(CombatEntry entry) {
        maidspell$settledEntry = entry;
    }

    @Inject(method = "recheckStatus", at = @At("TAIL"))
    private void maidspell$releaseSettledEntry(CallbackInfo ci) {
        if (entries.isEmpty()) {
            maidspell$settledEntry = null;
        }
    }
}
