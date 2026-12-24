package com.bsoft.cdcconfig.serverconfig.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * 配置项响应行（API.md SC-API-026~030、§12.1）。
 * 不返回 IS_EDITABLE 或原始 CONTROL_CONFIG 字符串。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ServerConfigItemVO {

    private String idServerConfig;

    private String configKey;

    private String configDesc;

    private String configValue;

    /** 计算可编辑布尔（编辑标志 + Key 白名单 + 控件兼容，SC-API-032）。 */
    private boolean editable;

    private String categoryId;

    private String configName;

    private Integer sortNo;

    private String controlType;

    /** 仅卡片控件返回校验后的 options 对象，其他控件不输出此属性。 */
    private Map<String, Object> controlConfig;

    public String getIdServerConfig() {
        return idServerConfig;
    }

    public void setIdServerConfig(String idServerConfig) {
        this.idServerConfig = idServerConfig;
    }

    public String getConfigKey() {
        return configKey;
    }

    public void setConfigKey(String configKey) {
        this.configKey = configKey;
    }

    public String getConfigDesc() {
        return configDesc;
    }

    public void setConfigDesc(String configDesc) {
        this.configDesc = configDesc;
    }

    public String getConfigValue() {
        return configValue;
    }

    public void setConfigValue(String configValue) {
        this.configValue = configValue;
    }

    public boolean isEditable() {
        return editable;
    }

    public void setEditable(boolean editable) {
        this.editable = editable;
    }

    public String getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(String categoryId) {
        this.categoryId = categoryId;
    }

    public String getConfigName() {
        return configName;
    }

    public void setConfigName(String configName) {
        this.configName = configName;
    }

    public Integer getSortNo() {
        return sortNo;
    }

    public void setSortNo(Integer sortNo) {
        this.sortNo = sortNo;
    }

    public String getControlType() {
        return controlType;
    }

    public void setControlType(String controlType) {
        this.controlType = controlType;
    }

    public Map<String, Object> getControlConfig() {
        return controlConfig;
    }

    public void setControlConfig(Map<String, Object> controlConfig) {
        this.controlConfig = controlConfig;
    }
}
