package com.github.yimeng261.maidspell.compat;

import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.utils.IdMatcher;

import java.util.List;

/** 铁魔法法术黑名单匹配器缓存，供女仆施法（3.x 与 4.x）及星之魔女模仿共用。 */
public final class IronsSpellBlacklist {
    private static List<String> cachedSource;
    private static IdMatcher cachedMatcher = IdMatcher.empty();

    private IronsSpellBlacklist() {
    }

    public static synchronized IdMatcher matcher() {
        List<String> source = Config.ironsSpellBlacklist;
        if (source != cachedSource) {
            cachedMatcher = IdMatcher.from(source);
            cachedSource = source;
        }
        return cachedMatcher;
    }
}
