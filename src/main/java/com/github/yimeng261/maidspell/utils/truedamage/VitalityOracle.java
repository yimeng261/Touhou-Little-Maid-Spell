package com.github.yimeng261.maidspell.utils.truedamage;

import net.minecraft.nbt.Tag;

import java.util.OptionalDouble;

/**
 * 单个候选 NBT 叶子的黑盒解码预言机。
 * <p>
 * 实现方把 {@code candidateLeaf} 临时写进实体的目标存储，返回随后读到的 {@code entity.getHealth()}；
 * 写入失败或读数非有限值时返回 {@link OptionalDouble#empty()}。
 */
@FunctionalInterface
public interface VitalityOracle {
    OptionalDouble evaluate(Tag candidateLeaf);
}
