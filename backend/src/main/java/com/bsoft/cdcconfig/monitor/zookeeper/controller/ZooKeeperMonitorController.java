package com.bsoft.cdcconfig.monitor.zookeeper.controller;

import com.bsoft.cdcconfig.common.api.ApiResponse;
import com.bsoft.cdcconfig.monitor.zookeeper.config.ZooKeeperConfig;
import com.bsoft.cdcconfig.monitor.zookeeper.exception.ConfigDataLoadException;
import com.bsoft.cdcconfig.monitor.zookeeper.service.ZooKeeperMonitorService;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.ZooKeeperClientMonitorResponse;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.ZooKeeperHealthResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/monitor/zookeeper")
@Tag(name = "ZooKeeper 客户端监控", description = "CDC 客户端节点只读监控接口")
public class ZooKeeperMonitorController {

    private static final Logger log = LoggerFactory.getLogger(ZooKeeperMonitorController.class);

    private final ZooKeeperMonitorService monitorService;
    private final ZooKeeperConfig zkConfig;

    public ZooKeeperMonitorController(ZooKeeperMonitorService monitorService, ZooKeeperConfig zkConfig) {
        this.monitorService = monitorService;
        this.zkConfig = zkConfig;
    }

    @GetMapping("/clients")
    @Operation(
            summary = "查询 CDC 客户端节点及订阅表最近修改时间",
            description = "可选重复参数 clientId 指定探针范围。读取配置库三表一致快照后按启用配置组装卡片与任务，"
                    + "读取 /bsoft-cdc/clients 下对应 ZK 状态并按 DATA_SOURCE_ID 合并调度源库修改时间查询。"
    )
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "成功返回候选、生效范围、客户端监控数据及告警",
            content = @Content(schema = @Schema(implementation = ZooKeeperClientMonitorResponse.class))
    )
    public ResponseEntity<ApiResponse<ZooKeeperClientMonitorResponse>> getClients(HttpServletRequest request) {
        String[] rawValues = request.getParameterValues("clientId");
        List<String> clientIds = null;
        if (rawValues != null) {
            clientIds = new ArrayList<>();
            for (String value : rawValues) {
                if (value == null || value.trim().isEmpty()) {
                    log.warn("ZK monitor clients request rejected: blank clientId parameter");
                    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                            .cacheControl(CacheControl.noStore())
                            .body(ApiResponse.fail(400, "探针端参数无效"));
                }
                clientIds.add(value);
            }
        }
        ZooKeeperClientMonitorResponse data = clientIds == null
                ? monitorService.getClients()
                : monitorService.getClients(clientIds);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(data));
    }

    @ExceptionHandler(ConfigDataLoadException.class)
    public ResponseEntity<ApiResponse<Void>> handleConfigDataLoadException(ConfigDataLoadException e) {
        log.warn("ZK monitor config data load failed: {}", e.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.fail(50301, "配置数据加载失败"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpectedException(Exception e) {
        log.error("ZK monitor unexpected error: {}", e.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.fail(500, "服务器内部错误"));
    }

    @GetMapping("/health")
    @Operation(
            summary = "ZooKeeper 连接健康检查",
            description = "检查本平台到 ZooKeeper 的连接状态，不读取业务节点数据。"
    )
    public ApiResponse<ZooKeeperHealthResponse> health() {
        ZooKeeperHealthResponse health = new ZooKeeperHealthResponse();
        health.setConnectString(zkConfig.getConnectString());
        health.setRootPath(zkConfig.getRootPath());

        try {
            boolean connected = monitorService.isZooKeeperConnected();
            health.setConnected(connected);
            if (!connected) {
                health.setErrorMessage("ZooKeeper 未连接");
            }
        } catch (Exception e) {
            log.warn("ZK health check failed: {}", e.getClass().getSimpleName());
            health.setConnected(false);
            health.setErrorMessage(e.getMessage());
        }

        return ApiResponse.success(health);
    }
}
