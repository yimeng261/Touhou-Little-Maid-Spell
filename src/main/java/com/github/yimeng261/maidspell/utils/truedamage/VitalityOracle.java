package com.github.yimeng261.maidspell.utils.truedamage;

import net.minecraft.nbt.Tag;

import java.util.OptionalDouble;

/**
 * Black-box decoding oracle for a single candidate NBT leaf.
 * <p>
 * Implementations temporarily write {@code candidateLeaf} into the entity's target storage
 * and return the resulting {@code entity.getHealth()} reading, or {@link OptionalDouble#empty()}
 * if the write failed or produced a non-finite reading.
 */
@FunctionalInterface
public interface VitalityOracle {
    OptionalDouble evaluate(Tag candidateLeaf);
}
