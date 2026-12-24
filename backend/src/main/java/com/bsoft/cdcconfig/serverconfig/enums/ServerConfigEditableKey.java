package com.bsoft.cdcconfig.serverconfig.enums;

import java.util.Arrays;

/**
 * 已支持可编辑 Key 白名单及期望控件类型（SC-EDIT-01、SC-EDIT-03、需求 §21.2）。
 * 新增可编辑 Key 必须前后端同步扩展。
 */
public enum ServerConfigEditableKey {

    AUTO_CREATE_TABLE("auto-create-table", ServerConfigControlType.SWITCH),
    AUTO_EXPAND_COLUMN_LENGTH("auto-expand-column-length", ServerConfigControlType.SWITCH),
    RAW_MESSAGE_STORAGE_STRATEGY("raw-message-storage-strategy", ServerConfigControlType.RADIO),
    REALTIME_BATCH_ENABLED_DATABASE_TYPES("realtime-batch-enabled-database-types", ServerConfigControlType.CHECKBOX),
    SNAPSHOT_BATCH_SIZE("snapshotBatchSize", ServerConfigControlType.INTEGER),
    TABLE_ROW_DELETE_STRATEGY("tableRowDeleteStrategy", ServerConfigControlType.RADIO);

    private final String key;
    private final ServerConfigControlType controlType;

    ServerConfigEditableKey(String key, ServerConfigControlType controlType) {
        this.key = key;
        this.controlType = controlType;
    }

    public String getKey() {
        return key;
    }

    public ServerConfigControlType getControlType() {
        return controlType;
    }

    /** 控件类型必须与 Key 期望类型精确一致；缺失或未知类型均不兼容。 */
    public boolean isControlCompatible(String actualControlType) {
        return controlType.getValue().equals(actualControlType);
    }

    /** 精确匹配 CONFIG_KEY 字符串；不在白名单或为 null 时返回 null。 */
    public static ServerConfigEditableKey fromValue(String configKey) {
        if (configKey == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(e -> e.key.equals(configKey))
                .findFirst()
                .orElse(null);
    }
}
