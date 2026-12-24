package com.bsoft.cdcconfig.serverconfig.converter;

import com.bsoft.cdcconfig.serverconfig.entity.CdcServerConfig;
import com.bsoft.cdcconfig.serverconfig.entity.CdcServerConfigCategory;
import com.bsoft.cdcconfig.serverconfig.enums.ServerConfigEditableKey;
import com.bsoft.cdcconfig.serverconfig.util.ServerConfigBlank;
import com.bsoft.cdcconfig.serverconfig.vo.ServerConfigCategoryVO;
import com.bsoft.cdcconfig.serverconfig.vo.ServerConfigItemVO;

import java.util.Map;

/**
 * Entity → VO 映射（同 DataSourceConverter 风格，不含业务校验）。
 */
public final class ServerConfigConverter {

    public static final String UNDEFINED_DISPLAY_NAME = "未定义配置项";

    private ServerConfigConverter() {
    }

    public static ServerConfigItemVO toItemVO(CdcServerConfig record) {
        return toItemVO(record, null);
    }

    public static ServerConfigItemVO toItemVO(CdcServerConfig record, Map<String, Object> controlConfig) {
        if (record == null) {
            return null;
        }
        ServerConfigItemVO vo = new ServerConfigItemVO();
        vo.setIdServerConfig(record.getIdServerConfig());
        vo.setConfigKey(record.getConfigKey());
        vo.setConfigDesc(record.getConfigDesc());
        vo.setConfigValue(record.getConfigValue());
        vo.setEditable(isEditable(record));
        vo.setCategoryId(record.getCategoryId());
        vo.setConfigName(record.getConfigName());
        vo.setSortNo(record.getSortNo());
        vo.setControlType(record.getControlType());
        vo.setControlConfig(controlConfig);
        return vo;
    }

    public static ServerConfigCategoryVO toCategoryVO(CdcServerConfigCategory category) {
        if (category == null) {
            return null;
        }
        ServerConfigCategoryVO vo = new ServerConfigCategoryVO();
        vo.setCategoryId(category.getCategoryId());
        vo.setCategoryName(category.getCategoryName());
        vo.setSortNo(category.getSortNo());
        return vo;
    }

    /**
     * 显示名称回退顺序：非空白 CONFIG_NAME → CONFIG_DESC → CONFIG_KEY → 未定义配置项（需求 SC-RD-04）。
     */
    public static String resolveDisplayName(CdcServerConfig record) {
        if (record != null) {
            if (isNonBlank(record.getConfigName())) {
                return record.getConfigName();
            }
            if (isNonBlank(record.getConfigDesc())) {
                return record.getConfigDesc();
            }
            if (isNonBlank(record.getConfigKey())) {
                return record.getConfigKey();
            }
        }
        return UNDEFINED_DISPLAY_NAME;
    }

    /**
     * 三重可编辑判定（SC-RD-08）：IS_EDITABLE 规范值为 '1'、CONFIG_KEY ∈ 白名单、控件类型与 Key 兼容。
     */
    public static boolean isEditable(CdcServerConfig record) {
        if (record == null) {
            return false;
        }
        String isEditable = record.getIsEditable();
        boolean flagOne = isEditable != null && "1".equals(isEditable.trim());
        ServerConfigEditableKey key = ServerConfigEditableKey.fromValue(record.getConfigKey());
        boolean controlCompatible = key != null && key.isControlCompatible(record.getControlType());
        return flagOne && controlCompatible;
    }

    private static boolean isNonBlank(String value) {
        return ServerConfigBlank.isNotBlank(value);
    }
}
