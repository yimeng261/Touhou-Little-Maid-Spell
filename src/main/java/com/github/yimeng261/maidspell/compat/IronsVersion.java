package com.github.yimeng261.maidspell.compat;

/** 铁魔法版本判定，供早期 Mixin 插件与运行期边界共用。 */
public final class IronsVersion {
    private IronsVersion() {
    }

    /** 解析铁魔法版本号的主版本号（兼容带游戏版本前缀如 1.21.1-4.0.0 或纯 4.0.0）。 */
    public static boolean usesSkillcasting(String version) {
        if (version == null || version.isEmpty()) {
            return false;
        }
        String modPart = version;
        int dash = version.indexOf('-');
        if (dash >= 0 && dash + 1 < version.length()) {
            String afterDash = version.substring(dash + 1);
            if (!afterDash.isEmpty() && Character.isDigit(afterDash.charAt(0))) {
                modPart = afterDash;
            }
        }
        int dot = modPart.indexOf('.');
        String majorText = dot > 0 ? modPart.substring(0, dot) : modPart;
        try {
            return Integer.parseInt(majorText) >= 4;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }
}
