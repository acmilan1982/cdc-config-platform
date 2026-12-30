package com.bsoft.cdcconfig.monitor.zookeeper.service.impl;

import com.bsoft.cdcconfig.monitor.zookeeper.client.ZooKeeperReadOnlyClient;
import com.bsoft.cdcconfig.monitor.zookeeper.config.MonitorConfig;
import com.bsoft.cdcconfig.monitor.zookeeper.parser.NodeDataParser;
import com.bsoft.cdcconfig.monitor.zookeeper.service.ZooKeeperMonitorService;
import com.bsoft.cdcconfig.monitor.zookeeper.snapshot.ConfigSnapshot;
import com.bsoft.cdcconfig.monitor.zookeeper.snapshot.ConfigSnapshotReader;
import com.bsoft.cdcconfig.monitor.zookeeper.source.SourceModificationResult;
import com.bsoft.cdcconfig.monitor.zookeeper.source.SourceModificationScheduler;
import com.bsoft.cdcconfig.monitor.zookeeper.source.SourceTaskInput;
import com.bsoft.cdcconfig.monitor.zookeeper.support.MonitorTextMasker;
import com.bsoft.cdcconfig.monitor.zookeeper.support.MonitorTime;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationVO;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.ZooKeeperClientMonitorResponse;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.ZooKeeperClientVO;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.ZooKeeperJobVO;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.zookeeper.KeeperException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class ZooKeeperMonitorServiceImpl implements ZooKeeperMonitorService {

    private static final Logger log = LoggerFactory.getLogger(ZooKeeperMonitorServiceImpl.class);

    private static final String PLACEHOLDER = "--";
    private static final String STATUS_NOT_RUNNING = "未运行";
    private static final String STATUS_UNKNOWN = "状态未知";

    private final ZooKeeperReadOnlyClient zkClient;
    private final NodeDataParser parser;
    private final MonitorConfig monitorConfig;
    private final ConfigSnapshotReader snapshotReader;
    private final SourceModificationScheduler scheduler;
    private final Supplier<LocalDateTime> nowProvider;

    @Autowired
    public ZooKeeperMonitorServiceImpl(ZooKeeperReadOnlyClient zkClient, NodeDataParser parser,
                                       MonitorConfig monitorConfig, ConfigSnapshotReader snapshotReader,
                                       SourceModificationScheduler scheduler) {
        this(zkClient, parser, monitorConfig, snapshotReader, scheduler, MonitorTime::now);
    }

    public ZooKeeperMonitorServiceImpl(ZooKeeperReadOnlyClient zkClient, NodeDataParser parser,
                                       MonitorConfig monitorConfig, ConfigSnapshotReader snapshotReader,
                                       SourceModificationScheduler scheduler, Supplier<LocalDateTime> nowProvider) {
        this.zkClient = zkClient;
        this.parser = parser;
        this.monitorConfig = monitorConfig;
        this.snapshotReader = snapshotReader;
        this.scheduler = scheduler;
        this.nowProvider = nowProvider;
    }

    @Override
    public ZooKeeperClientMonitorResponse getClients() {
        return getClients(null);
    }

    @Override
    public ZooKeeperClientMonitorResponse getClients(List<String> clientIds) {
        long start = System.currentTimeMillis();
        String requestId = UUID.randomUUID().toString().substring(0, 8);
        ConfigSnapshot snapshot = snapshotReader.read();
        LocalDateTime now = nowProvider.get();

        ZooKeeperClientMonitorResponse response = new ZooKeeperClientMonitorResponse();
        response.setRefreshedAt(MonitorTime.format(now));
        response.setSource(zkClient.getClientsPath());
        response.setPartialFailure(false);
        response.setZkUnavailable(false);
        response.setSelectionReset(false);
        response.setWarnings(new ArrayList<>());
        response.setClientOptions(new ArrayList<>());
        response.setAppliedClientIds(new ArrayList<>());
        response.setClients(new ArrayList<>());

        Map<String, ConfigSnapshot.DataSourceRow> enabledSources = new HashMap<>();
        Set<String> enabledTargets = new HashSet<>();
        for (ConfigSnapshot.DataSourceRow dataSource : snapshot.getDataSources()) {
            if (dataSource == null) {
                continue;
            }
            String id = dataSource.getId();
            if (id == null || id.trim().isEmpty() || !"1".equals(dataSource.getFgActive())) {
                continue;
            }
            String category = dataSource.getCategory() == null ? "" : dataSource.getCategory().trim();
            if ("SOURCE".equalsIgnoreCase(category)) {
                if (!enabledSources.containsKey(id)) {
                    enabledSources.put(id, dataSource);
                }
            } else if ("TARGET".equalsIgnoreCase(category)) {
                enabledTargets.add(id);
            }
        }

        Map<String, String> clientRawSources = new TreeMap<>();
        for (ConfigSnapshot.ClientRow row : snapshot.getClients()) {
            if (row == null) {
                continue;
            }
            String clientId = row.getClientId();
            if (clientId == null || clientId.trim().isEmpty() || !"1".equals(row.getFgActive())) {
                continue;
            }
            if (!clientRawSources.containsKey(clientId)) {
                clientRawSources.put(clientId, row.getDataSourceId());
            }
        }

        List<String> candidates = new ArrayList<>(clientRawSources.keySet());
        List<String> applied = new ArrayList<>();
        List<String> effectiveClientIds = new ArrayList<>();
        if (clientIds == null || clientIds.isEmpty()) {
            effectiveClientIds.addAll(candidates);
        } else {
            TreeSet<String> valid = new TreeSet<>();
            for (String requested : clientIds) {
                if (requested != null && clientRawSources.containsKey(requested)) {
                    valid.add(requested);
                }
            }
            if (valid.isEmpty()) {
                response.setSelectionReset(true);
                effectiveClientIds.addAll(candidates);
            } else {
                applied.addAll(valid);
                effectiveClientIds.addAll(valid);
            }
        }
        response.setClientOptions(candidates);
        response.setAppliedClientIds(applied);

        if (effectiveClientIds.isEmpty()) {
            log.info("ZK monitor request={} completed: clients=0 {}ms", requestId, System.currentTimeMillis() - start);
            return response;
        }

        Map<String, SourceTaskInput> sourceInputs = new LinkedHashMap<>();
        Map<String, List<String>> clientJobIds = new LinkedHashMap<>();
        for (String clientId : effectiveClientIds) {
            TreeSet<String> jobIds = new TreeSet<>();
            for (String ref : splitTrimDropEmpty(clientRawSources.get(clientId))) {
                if (enabledSources.containsKey(ref)) {
                    jobIds.add(ref);
                }
            }
            List<String> orderedJobIds = new ArrayList<>(jobIds);
            clientJobIds.put(clientId, orderedJobIds);
            for (String sourceId : orderedJobIds) {
                if (!sourceInputs.containsKey(sourceId)) {
                    sourceInputs.put(sourceId, buildSourceTaskInput(
                            sourceId, enabledSources.get(sourceId), snapshot, enabledTargets));
                }
            }
        }

        QueryContext ctx = new QueryContext(response, now, enabledSources);
        boolean connected;
        try {
            connected = zkClient.isConnected();
        } catch (Exception e) {
            connected = false;
        }
        if (!connected) {
            ctx.globalDown = true;
            response.setZkUnavailable(true);
            response.addWarning("ZooKeeper 不可用");
        }

        List<ZooKeeperClientVO> clientVOs = new ArrayList<>();
        for (String clientId : effectiveClientIds) {
            ZooKeeperClientVO clientVO = buildClientVO(ctx, clientId, clientJobIds.get(clientId));
            if (!"OK".equals(clientVO.getReadStatus())
                    || (clientVO.getWarnings() != null && !clientVO.getWarnings().isEmpty())
                    || hasJobReadError(clientVO.getJobs())) {
                response.addWarning("客户端 " + clientId + " 存在读取异常");
            }
            clientVOs.add(clientVO);
        }

        Map<String, SourceModificationVO> sourceResults = new LinkedHashMap<>();
        for (Map.Entry<String, SourceTaskInput> entry : sourceInputs.entrySet()) {
            SourceModificationResult result = scheduler.getOrSchedule(entry.getValue());
            if (result == null) {
                result = SourceModificationResult.pending();
            }
            sourceResults.put(entry.getKey(), result.toVO());
        }
        for (ZooKeeperClientVO clientVO : clientVOs) {
            for (ZooKeeperJobVO jobVO : clientVO.getJobs()) {
                SourceModificationVO resultVO = sourceResults.get(jobVO.getJobName());
                jobVO.setSourceModification(resultVO != null
                        ? resultVO : SourceModificationResult.pending().toVO());
            }
        }
        response.setClients(clientVOs);

        log.info("ZK monitor request={} completed: clients={} sources={} zkUnavailable={} partialFailure={} {}ms",
                requestId, clientVOs.size(), sourceInputs.size(), response.getZkUnavailable(),
                response.getPartialFailure(), System.currentTimeMillis() - start);
        return response;
    }

    @Override
    public boolean isZooKeeperConnected() {
        return zkClient.isConnected();
    }

    private static boolean hasJobReadError(List<ZooKeeperJobVO> jobs) {
        if (jobs == null) {
            return false;
        }
        for (ZooKeeperJobVO job : jobs) {
            if (!"OK".equals(job.getReadStatus())
                    || (job.getWarnings() != null && !job.getWarnings().isEmpty())) {
                return true;
            }
        }
        return false;
    }

    private SourceTaskInput buildSourceTaskInput(String sourceId, ConfigSnapshot.DataSourceRow dataSource,
                                                 ConfigSnapshot snapshot, Set<String> enabledTargets) {
        List<SourceTaskInput.SubscriptionInput> subscriptions = new ArrayList<>();
        for (ConfigSnapshot.SubscribeRow subscription : snapshot.getSubscriptions()) {
            if (subscription == null || !"1".equals(subscription.getFgActive())) {
                continue;
            }
            if (subscription.getDataFromSourceId() == null
                    || subscription.getDataFromSourceId().trim().isEmpty()) {
                continue;
            }
            List<String> fromTokens = splitTrimDropEmpty(subscription.getDataFromSourceId());
            if (fromTokens.size() != 1 || !fromTokens.get(0).equals(sourceId)) {
                continue;
            }
            List<String> toTokens = splitTrimDropEmpty(subscription.getDataToSourceId());
            if (toTokens.isEmpty()) {
                continue;
            }
            boolean hasEnabledTarget = false;
            for (String targetId : toTokens) {
                if (enabledTargets.contains(targetId)) {
                    hasEnabledTarget = true;
                    break;
                }
            }
            if (!hasEnabledTarget) {
                continue;
            }
            subscriptions.add(new SourceTaskInput.SubscriptionInput(
                    subscription.getDataSubId(), subscription.getDataSourceTable()));
        }
        if (dataSource == null) {
            return new SourceTaskInput(sourceId, null, null, null, null, null, null, subscriptions);
        }
        return new SourceTaskInput(sourceId, dataSource.getType(), dataSource.getHost(), dataSource.getPort(),
                dataSource.getServiceName(), dataSource.getUserName(), dataSource.getPassword(), subscriptions);
    }

    private ZooKeeperClientVO buildClientVO(QueryContext ctx, String clientId, List<String> jobIds) {
        ZooKeeperClientVO vo = new ZooKeeperClientVO();
        String clientPath = zkClient.getClientsPath() + "/" + clientId;
        vo.setClientName(clientId);
        vo.setClientPath(clientPath);
        vo.setOnline(null);
        vo.setPid(PLACEHOLDER);
        vo.setInstanceId(PLACEHOLDER);
        vo.setStartTime(PLACEHOLDER);
        vo.setWarnings(new ArrayList<>());
        vo.setJobs(new ArrayList<>());

        if (!isValidPathSegment(clientId)) {
            vo.addWarning("客户端路径无效");
            vo.setStatusCode(PLACEHOLDER);
            vo.setStatusMessage(STATUS_UNKNOWN);
            buildJobs(ctx, vo, jobIds);
            vo.setReadStatus("ERROR");
            return vo;
        }

        if (!ctx.globalDown) {
            try {
                boolean exists = zkClient.nodeExists(clientPath + "/alive");
                vo.setOnline(exists);
            } catch (Exception e) {
                log.warn("Failed to check client alive for client={} error={}",
                        MonitorTime.maskId(clientId), e.getClass().getSimpleName());
                vo.addWarning("client alive 检查失败");
                handleGlobalFailure(ctx, e);
            }
            if (!ctx.globalDown) {
                readClientIp(ctx, vo, clientPath + "/ip");
            }
            if (!ctx.globalDown) {
                readClientStatus(ctx, vo, clientPath + "/status");
            }
            if (!ctx.globalDown && Boolean.TRUE.equals(vo.getOnline())) {
                readClientAliveData(ctx, vo, clientPath + "/alive");
            }
        } else {
            vo.addWarning("client alive 检查失败");
        }

        if (Boolean.FALSE.equals(vo.getOnline())) {
            vo.setStatusCode(PLACEHOLDER);
            vo.setStatusMessage(STATUS_NOT_RUNNING);
            vo.setPid(PLACEHOLDER);
            vo.setInstanceId(PLACEHOLDER);
            vo.setStartTime(PLACEHOLDER);
        } else if (vo.getOnline() == null) {
            vo.setStatusCode(PLACEHOLDER);
            vo.setStatusMessage(STATUS_UNKNOWN);
            vo.setPid(PLACEHOLDER);
            vo.setInstanceId(PLACEHOLDER);
            vo.setStartTime(PLACEHOLDER);
        } else {
            vo.setPid(placeholder(vo.getPid()));
            vo.setInstanceId(placeholder(vo.getInstanceId()));
            vo.setStartTime(placeholder(vo.getStartTime()));
        }

        buildJobs(ctx, vo, jobIds);

        String readStatus;
        if (vo.getOnline() == null) {
            readStatus = "ERROR";
        } else if (vo.getWarnings() != null && !vo.getWarnings().isEmpty()) {
            readStatus = "PARTIAL";
        } else {
            readStatus = "OK";
        }
        vo.setReadStatus(readStatus);
        return vo;
    }

    private void readClientIp(QueryContext ctx, ZooKeeperClientVO vo, String path) {
        try {
            String data = zkClient.getNodeDataAsString(path);
            if (data == null) {
                vo.addWarning("IP 节点不存在");
                return;
            }
            JsonNode json = parser.parseJson(data);
            if (json != null) {
                vo.setIp(parser.getTextField(json, "ip"));
            } else {
                vo.addWarning("IP 数据解析失败");
            }
        } catch (Exception e) {
            log.warn("Failed to read IP for client={} error={}",
                    MonitorTime.maskId(vo.getClientName()), e.getClass().getSimpleName());
            vo.addWarning("IP 读取失败");
            handleGlobalFailure(ctx, e);
        }
    }

    private void readClientStatus(QueryContext ctx, ZooKeeperClientVO vo, String path) {
        try {
            String data = zkClient.getNodeDataAsString(path);
            if (data == null) {
                vo.addWarning("status 节点不存在");
                return;
            }
            JsonNode json = parser.parseJson(data);
            if (json != null) {
                vo.setStatusCode(MonitorTextMasker.sanitize(parser.getTextField(json, "code")));
                vo.setStatusMessage(MonitorTextMasker.sanitize(parser.getTextField(json, "description")));
                vo.setDetailInfo(MonitorTextMasker.sanitize(parser.getTextField(json, "detailInfo")));
                vo.setUpdateTime(parser.getTextField(json, "updateTime"));
            } else {
                vo.addWarning("status 数据解析失败");
            }
        } catch (Exception e) {
            log.warn("Failed to read status for client={} error={}",
                    MonitorTime.maskId(vo.getClientName()), e.getClass().getSimpleName());
            vo.addWarning("状态读取失败");
            handleGlobalFailure(ctx, e);
        }
    }

    private void readClientAliveData(QueryContext ctx, ZooKeeperClientVO vo, String path) {
        try {
            String data = zkClient.getNodeDataAsString(path);
            if (!parser.hasContent(data)) {
                return;
            }
            JsonNode json = parser.parseJson(data);
            if (json != null) {
                vo.setPid(placeholder(parser.getTextField(json, "pid")));
                vo.setInstanceId(placeholder(parser.getTextField(json, "instanceId")));
                vo.setStartTime(placeholder(parser.getTextField(json, "startTime")));
            } else {
                vo.addWarning("alive 数据解析失败");
            }
        } catch (Exception e) {
            log.warn("Failed to read alive data for client={} error={}",
                    MonitorTime.maskId(vo.getClientName()), e.getClass().getSimpleName());
            vo.addWarning("alive 数据读取失败");
            handleGlobalFailure(ctx, e);
        }
    }

    private void buildJobs(QueryContext ctx, ZooKeeperClientVO clientVO, List<String> jobIds) {
        List<ZooKeeperJobVO> jobs = new ArrayList<>();
        boolean clientSegmentValid = isValidPathSegment(clientVO.getClientName());
        for (String jobId : jobIds) {
            ZooKeeperJobVO job = new ZooKeeperJobVO();
            String jobPath = clientVO.getClientPath() + "/jobs/" + jobId;
            job.setJobName(jobId);
            job.setJobPath(jobPath);
            job.setRunning(null);
            job.setWarnings(new ArrayList<>());
            job.setScnStaleThresholdHours(monitorConfig.getScnStaleThresholdHours());
            ConfigSnapshot.DataSourceRow dataSource = ctx.enabledSources.get(jobId);
            job.setDisplayName(fallbackDisplayName(jobId, dataSource));

            if (!isValidPathSegment(jobId)) {
                job.addWarning("任务路径无效");
            } else if (!clientSegmentValid || ctx.globalDown) {
                job.addWarning("job alive 检查失败");
            } else {
                readJobZk(ctx, job, jobId, dataSource);
            }
            if (job.getRunning() == null) {
                job.setStatusCode(PLACEHOLDER);
                job.setStatusMessage(STATUS_UNKNOWN);
            }

            String readStatus;
            if (job.getRunning() == null) {
                readStatus = "ERROR";
            } else if (job.getWarnings() != null && !job.getWarnings().isEmpty()) {
                readStatus = "PARTIAL";
            } else {
                readStatus = "OK";
            }
            job.setReadStatus(readStatus);
            jobs.add(job);
        }
        clientVO.setJobs(jobs);
    }

    private void readJobZk(QueryContext ctx, ZooKeeperJobVO job, String jobId,
                           ConfigSnapshot.DataSourceRow dataSource) {
        String jobPath = job.getJobPath();
        boolean aliveCheckFailed = false;
        try {
            boolean exists = zkClient.nodeExists(jobPath + "/alive");
            if (exists) {
                job.setRunning(true);
            } else {
                job.setRunning(false);
                job.setStatusCode(PLACEHOLDER);
                job.setStatusMessage(STATUS_NOT_RUNNING);
            }
        } catch (Exception e) {
            aliveCheckFailed = true;
            log.warn("Failed to check job alive for job={} error={}",
                    MonitorTime.maskId(jobId), e.getClass().getSimpleName());
            job.addWarning("job alive 检查失败");
            handleGlobalFailure(ctx, e);
        }
        if (aliveCheckFailed) {
            job.setRunning(null);
            job.setStatusCode(PLACEHOLDER);
            job.setStatusMessage(STATUS_UNKNOWN);
        }

        if (!ctx.globalDown) {
            try {
                String statusData = zkClient.getNodeDataAsString(jobPath + "/status");
                if (parser.hasContent(statusData)) {
                    JsonNode statusJson = parser.parseJson(statusData);
                    if (statusJson != null) {
                        if (Boolean.TRUE.equals(job.getRunning())) {
                            job.setStatusCode(MonitorTextMasker.sanitize(parser.getTextField(statusJson, "code")));
                            job.setStatusMessage(
                                    MonitorTextMasker.sanitize(parser.getTextField(statusJson, "description")));
                        }
                        job.setDetailInfo(
                                MonitorTextMasker.sanitize(parser.getTextField(statusJson, "detailInfo")));
                    } else {
                        job.addWarning("job status 数据解析失败");
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to read job status for job={} error={}",
                        MonitorTime.maskId(jobId), e.getClass().getSimpleName());
                job.addWarning("job status 读取失败");
                handleGlobalFailure(ctx, e);
            }
        }

        if (!ctx.globalDown) {
            try {
                String jobNodeData = zkClient.getNodeDataAsString(jobPath);
                if (parser.hasContent(jobNodeData)) {
                    JsonNode jobNodeJson = parser.parseJson(jobNodeData);
                    if (jobNodeJson == null) {
                        job.addWarning("job 元数据解析失败");
                        job.setDisplayName(fallbackDisplayName(jobId, dataSource));
                    } else {
                        String dataSourceOrg = parser.getTextField(jobNodeJson, "dataSourceOrg");
                        if (dataSourceOrg != null && !dataSourceOrg.trim().isEmpty()) {
                            job.setDisplayName(MonitorTextMasker.sanitize(dataSourceOrg.trim()));
                        } else {
                            job.setDisplayName(fallbackDisplayName(jobId, dataSource));
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to read job metadata for job={} error={}",
                        MonitorTime.maskId(jobId), e.getClass().getSimpleName());
                job.addWarning("job 元数据读取失败");
                handleGlobalFailure(ctx, e);
                job.setDisplayName(fallbackDisplayName(jobId, dataSource));
            }
        }

        if (!ctx.globalDown) {
            try {
                String scnData = zkClient.getNodeDataAsString(jobPath + "/scn");
                if (parser.hasContent(scnData)) {
                    JsonNode scnJson = parser.parseJson(scnData);
                    if (scnJson != null) {
                        String scnValue = parser.getTextField(scnJson, "scn");
                        if (scnValue != null && !scnValue.isEmpty()) {
                            job.setScn(scnValue);
                            job.setScnUpdateTime(parser.getTextField(scnJson, "updateTime"));
                        }
                    } else {
                        job.addWarning("SCN 数据解析失败");
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to read SCN for job={} error={}",
                        MonitorTime.maskId(jobId), e.getClass().getSimpleName());
                job.addWarning("SCN 读取失败");
                handleGlobalFailure(ctx, e);
            }
        }

        evaluateScnStale(ctx, job);
    }

    private void evaluateScnStale(QueryContext ctx, ZooKeeperJobVO job) {
        long thresholdHours = monitorConfig.getScnStaleThresholdHours();
        job.setScnStaleThresholdHours(thresholdHours);
        if (!Boolean.TRUE.equals(job.getRunning())) {
            return;
        }
        if (job.getScn() == null || job.getScn().isEmpty()) {
            return;
        }
        String scnUpdateTime = job.getScnUpdateTime();
        if (scnUpdateTime == null || scnUpdateTime.isEmpty()) {
            return;
        }
        LocalDateTime scnTime;
        try {
            scnTime = LocalDateTime.parse(scnUpdateTime, MonitorTime.STRICT_FORMATTER);
        } catch (DateTimeParseException e) {
            log.debug("SCN update time parse failed for job={}", MonitorTime.maskId(job.getJobName()));
            return;
        }
        long elapsedSeconds = Duration.between(scnTime, ctx.now).getSeconds();
        job.setScnStaleDurationSeconds(elapsedSeconds);
        if (elapsedSeconds < 0) {
            return;
        }
        long thresholdSeconds = thresholdHours * 3600;
        if (elapsedSeconds > thresholdSeconds) {
            job.setScnStale(true);
        }
    }

    private void handleGlobalFailure(QueryContext ctx, Exception error) {
        if (ctx.globalDown) {
            return;
        }
        if (isGlobalZkFailure(error)) {
            ctx.globalDown = true;
            ctx.response.setZkUnavailable(true);
            ctx.response.addWarning("ZooKeeper 不可用");
        }
    }

    private static boolean isGlobalZkFailure(Throwable error) {
        int depth = 0;
        for (Throwable t = error; t != null && depth < 15; t = t.getCause(), depth++) {
            if (t instanceof KeeperException) {
                KeeperException.Code code = ((KeeperException) t).code();
                if (code == KeeperException.Code.CONNECTIONLOSS
                        || code == KeeperException.Code.SESSIONEXPIRED
                        || code == KeeperException.Code.OPERATIONTIMEOUT) {
                    return true;
                }
            }
            String name = t.getClass().getSimpleName();
            if (name.contains("ConnectionLoss") || name.contains("SessionExpired")
                    || name.equals("OperationTimeoutException")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isValidPathSegment(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        if (".".equals(value) || "..".equals(value)) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '/' || c == '\0') {
                return false;
            }
        }
        return true;
    }

    private static String placeholder(String value) {
        return value == null || value.trim().isEmpty() ? PLACEHOLDER : value;
    }

    private static String fallbackDisplayName(String jobId, ConfigSnapshot.DataSourceRow dataSource) {
        if (dataSource != null) {
            if (dataSource.getOrg() != null && !dataSource.getOrg().trim().isEmpty()) {
                return dataSource.getOrg().trim();
            }
            if (dataSource.getName() != null && !dataSource.getName().trim().isEmpty()) {
                return dataSource.getName().trim();
            }
        }
        return jobId;
    }

    private static List<String> splitTrimDropEmpty(String csv) {
        List<String> tokens = new ArrayList<>();
        if (csv == null) {
            return tokens;
        }
        String[] parts = csv.split(",", -1);
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                tokens.add(trimmed);
            }
        }
        return tokens;
    }

    private static final class QueryContext {
        final ZooKeeperClientMonitorResponse response;
        final LocalDateTime now;
        final Map<String, ConfigSnapshot.DataSourceRow> enabledSources;
        boolean globalDown;

        QueryContext(ZooKeeperClientMonitorResponse response, LocalDateTime now,
                     Map<String, ConfigSnapshot.DataSourceRow> enabledSources) {
            this.response = response;
            this.now = now;
            this.enabledSources = enabledSources;
        }
    }
}
