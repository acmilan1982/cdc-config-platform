package com.bsoft.cdcconfig.serverconfig.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * 40212 响应 data，仅含非空 errors 数组（API.md §12.2）。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ServerConfigLoadErrorDataVO {

    private List<ServerConfigLoadErrorVO> errors;

    public ServerConfigLoadErrorDataVO() {
    }

    public ServerConfigLoadErrorDataVO(List<ServerConfigLoadErrorVO> errors) {
        this.errors = errors;
    }

    public List<ServerConfigLoadErrorVO> getErrors() {
        return errors;
    }

    public void setErrors(List<ServerConfigLoadErrorVO> errors) {
        this.errors = errors;
    }
}
