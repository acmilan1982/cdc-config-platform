package com.bsoft.cdcconfig.monitor.zookeeper.exception;

/**
 * 配置快照读取失败（三表任一读取/CLOB 流读取/事务失败），对照 API 返回 HTTP 503 / 50301。
 * 对外只暴露安全摘要，原始异常仅作为 cause 供服务端诊断，不得返回前端或写入日志消息。
 */
public class ConfigDataLoadException extends RuntimeException {

    public ConfigDataLoadException(String message, Throwable cause) {
        super(message, cause);
    }
}
