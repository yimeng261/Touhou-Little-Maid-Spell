package com.github.yimeng261.maidspell.utils;

import net.minecraft.world.damagesource.CombatEntry;

/** 由 Mixin 混入战斗记录器，记下已放行过一次生命写入的那一笔战斗记录。 */
public interface SettledCombatEntryHolder {
    CombatEntry maidspell$settledEntry();

    void maidspell$markSettled(CombatEntry entry);
}
