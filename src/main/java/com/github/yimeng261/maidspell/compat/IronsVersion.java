package com.github.yimeng261.maidspell.compat;

/** Also used by the early Mixin plugin, before the mod containers are constructed. */
public final class IronsVersion {
    private IronsVersion() {}

    public static boolean usesSkillcasting(String version) {
        return version.startsWith("1.21.1-4.") || version.startsWith("4.");
    }
}
