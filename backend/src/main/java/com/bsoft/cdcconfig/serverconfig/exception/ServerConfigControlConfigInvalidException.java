package com.bsoft.cdcconfig.serverconfig.exception;

import com.bsoft.cdcconfig.common.exception.BusinessException;
import com.bsoft.cdcconfig.serverconfig.vo.ServerConfigLoadErrorVO;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 控件定义校验失败（40212），携带按记录 ID 升序聚合的非空错误清单。
 * 由控制器局部捕获并填充结构化 data，不改全局异常处理。
 */
public class ServerConfigControlConfigInvalidException extends BusinessException {

    private final List<ServerConfigLoadErrorVO> errors;

    public ServerConfigControlConfigInvalidException(List<ServerConfigLoadErrorVO> errors) {
        super(ServerConfigErrorCode.CONTROL_CONFIG_INVALID,
                ServerConfigErrorCode.CONTROL_CONFIG_INVALID_MESSAGE);
        this.errors = errors == null
                ? Collections.<ServerConfigLoadErrorVO>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(errors));
    }

    public List<ServerConfigLoadErrorVO> getErrors() {
        return errors;
    }
}
