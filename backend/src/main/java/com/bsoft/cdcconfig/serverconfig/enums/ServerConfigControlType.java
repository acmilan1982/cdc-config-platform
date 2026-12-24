package com.bsoft.cdcconfig.serverconfig.enums;

/**
 * 中心端配置控件类型（API.md §12.1、需求 SC-RD-08/11）。
 * 精确匹配数据库存储文本，未知或缺失类型按只读处理。
 */
public enum ServerConfigControlType {

    TEXT("TEXT"),
    INTEGER("INTEGER"),
    SWITCH("SWITCH"),
    RADIO("RADIO"),
    CHECKBOX("CHECKBOX");

    private final String value;

    ServerConfigControlType(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public boolean isCard() {
        return this == RADIO || this == CHECKBOX;
    }

    public static ServerConfigControlType fromValue(String value) {
        if (value == null) {
            return null;
        }
        for (ServerConfigControlType type : values()) {
            if (type.value.equals(value)) {
                return type;
            }
        }
        return null;
    }

    public static boolean isCardValue(String value) {
        ServerConfigControlType type = fromValue(value);
        return type != null && type.isCard();
    }
}
