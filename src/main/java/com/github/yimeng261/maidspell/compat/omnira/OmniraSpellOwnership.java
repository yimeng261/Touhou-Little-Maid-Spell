package com.github.yimeng261.maidspell.compat.omnira;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import org.jetbrains.annotations.Nullable;

/**
 * 由 mixin 实现到万象的法术实体上，供防误伤判定读取所有者与载荷性质
 */
public interface OmniraSpellOwnership {
    /**
     * 法术所有者是女仆时返回该女仆，否则返回 null
     */
    @Nullable
    EntityMaid maidspell$maidOwner();

    /**
     * 载荷是否含伤害或负面效果；纯治疗与增益的法术对友军仍然生效
     */
    boolean maidspell$harmfulPayload();
}
