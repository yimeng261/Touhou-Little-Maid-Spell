package com.github.yimeng261.maidspell.api;

import net.minecraft.world.level.entity.EntitySectionStorage;

/** Reconciles a still-live entity with its own persistence section. */
public interface AnchorSectionMembership {
    boolean maidspell$restoreSectionMembership(EntitySectionStorage<?> storage);
}
