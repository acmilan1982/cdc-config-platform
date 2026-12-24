package com.bsoft.cdcconfig.serverconfig.util;

/**
 * 统一空白判断（JDK 8）：识别 null、空串与纯空白串，覆盖 U+3000、U+00A0 等 Unicode 空白。
 */
public final class ServerConfigBlank {

    private ServerConfigBlank() {
    }

    public static boolean isBlank(String value) {
        if (value == null || value.isEmpty()) {
            return true;
        }
        return value.codePoints().allMatch(
                c -> c <= 0x20 || Character.isWhitespace(c) || Character.isSpaceChar(c));
    }

    public static boolean isNotBlank(String value) {
        return !isBlank(value);
    }
}
