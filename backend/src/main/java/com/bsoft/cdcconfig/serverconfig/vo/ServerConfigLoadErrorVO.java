package com.bsoft.cdcconfig.serverconfig.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * 控件定义异常单条记录（API.md §12.2）。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ServerConfigLoadErrorVO {

    private String idServerConfig;

    private String displayName;

    private List<String> reasons;

    public ServerConfigLoadErrorVO() {
    }

    public ServerConfigLoadErrorVO(String idServerConfig, String displayName, List<String> reasons) {
        this.idServerConfig = idServerConfig;
        this.displayName = displayName;
        this.reasons = reasons;
    }

    public String getIdServerConfig() {
        return idServerConfig;
    }

    public void setIdServerConfig(String idServerConfig) {
        this.idServerConfig = idServerConfig;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public List<String> getReasons() {
        return reasons;
    }

    public void setReasons(List<String> reasons) {
        this.reasons = reasons;
    }
}
