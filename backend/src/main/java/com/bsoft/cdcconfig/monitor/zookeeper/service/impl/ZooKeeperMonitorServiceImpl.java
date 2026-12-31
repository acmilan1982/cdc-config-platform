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
    private static final String STATUS_GET_FAILED = "状态获取失败";
    private static final String ZK_UNAVAILABLE_WARNING = "ZooKeeper 不可用";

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
        response.setRefreshedAt(null);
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
        Map<String, String> clientDescriptions = new TreeMap<>();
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
                clientDescriptions.put(clientId, row.getClientDesc());
            }
        }
        response.setClientDescriptions(clientDescriptions);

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
            response.setRefreshedAt(MonitorTime.format(now));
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
        try {
            if (!zkClient.isConnected()) {
                ctx.globalDown = true;
            }
        } catch (Exception e) {
            log.warn("ZK monitor connection check failed request={}", requestId, e);
            ctx.globalDown = true;
        }
        if (ctx.globalDown) {
            applyGlobalUnavailable(response);
            log.info("ZK monitor request={} completed: zkUnavailable=true {}ms",
                    requestId, System.currentTimeMillis() - start);
            return response;
        }

        List<ZooKeeperClientVO> clientVOs = new ArrayList<>();
        for (String clientId : effectiveClientIds) {
            if (ctx.globalDown) {
                break;
            }
            ZooKeeperClientVO clientVO = buildClientVO(ctx, clientId, clientJobIds.get(clientId));
            if (ctx.globalDown) {
                break;
            }
            if (!"OK".equals(clientVO.getReadStatus())
                    || (clientVO.getWarnings() != null && !clientVO.getWarnings().isEmpty())
                    || hasJobReadError(clientVO.getJobs())) {
                response.addWarning("客户端 " + clientId + " 存在读取异常");
            }
            clientVOs.add(clientVO);
        }

        if (ctx.globalDown) {
            applyGlobalUnavailable(response);
            log.info("ZK monitor request={} completed: zkUnavailable=true {}ms",
                    requestId, System.currentTimeMillis() - start);
            return response;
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
        response.setRefreshedAt(MonitorTime.format(now));

        log.info("ZK monitor request={} completed: clients={} sources={} zkUnavailable={} partialFailure={} {}ms",
                requestId, clientVOs.size(), sourceInputs.size(), response.getZkUnavailable(),
                response.getPartialFailure(), System.currentTimeMillis() - start);
        return response;
    }

    @Override
    public boolean isZooKeeperConnected() {
        return zkClient.isConnected();
    }

    private static void applyGlobalUnavailable(ZooKeeperClientMonitorResponse response) {
        response.setZkUnavailable(true);
        response.setPartialFailure(true);
        List<String> warnings = new ArrayList<>();
        warnings.add(ZK_UNAVAILABLE_WARNING);
        response.setWarnings(warnings);
        response.setClients(new ArrayList<>());
        response.setRefreshedAt(null);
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
            vo.addWarning(invalidPathWarning("客户端", clientPath));
            vo.setStatusCode(PLACEHOLDER);
            vo.setStatusMessage(STATUS_UNKNOWN);
            buildJobs(ctx, vo, jobIds, false, false);
            vo.setReadStatus("ERROR");
            return vo;
        }

        boolean rootChecked = false;
        boolean rootExists = false;
        try {
            rootExists = zkClient.nodeExists(clientPath);
            rootChecked = true;
        } catch (Exception e) {
            log.warn("Failed to check client root for client={}", clientId, e);
            handleGlobalFailure(ctx, e);
            if (ctx.globalDown) {
                return vo;
            }
            vo.addWarning(describeLocalFailure("检查探针根节点存在性", clientPath, e));
        }

        if (rootChecked && !rootExists) {
            vo.setOnline(false);
            vo.setStatusCode(PLACEHOLDER);
            vo.setStatusMessage(STATUS_NOT_RUNNING);
            vo.setPid(PLACEHOLDER);
            vo.setInstanceId(PLACEHOLDER);
            vo.setStartTime(PLACEHOLDER);
            buildJobs(ctx, vo, jobIds, true, true);
            vo.setReadStatus("OK");
            return vo;
        }

        boolean rootAccessible = rootChecked && rootExists;
        if (rootAccessible) {
            try {
                boolean alive = zkClient.nodeExists(clientPath + "/alive");
                vo.setOnline(alive);
            } catch (Exception e) {
                log.warn("Failed to check client alive for client={}", clientId, e);
                handleGlobalFailure(ctx, e);
                if (ctx.globalDown) {
                    return vo;
                }
                vo.addWarning(describeLocalFailure(
                        "检查探针 alive 节点存在性", clientPath + "/alive", e));
            }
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
        if (ctx.globalDown) {
            return vo;
        }

        if (Boolean.FALSE.equals(vo.getOnline()) || vo.getOnline() == null) {
            vo.setStatusCode(PLACEHOLDER);
            vo.setStatusMessage(vo.getOnline() == null ? STATUS_UNKNOWN : STATUS_NOT_RUNNING);
            vo.setPid(PLACEHOLDER);
            vo.setInstanceId(PLACEHOLDER);
            vo.setStartTime(PLACEHOLDER);
        } else {
            vo.setPid(placeholder(vo.getPid()));
            vo.setInstanceId(placeholder(vo.getInstanceId()));
            vo.setStartTime(placeholder(vo.getStartTime()));
        }

        buildJobs(ctx, vo, jobIds, false, true);
        if (ctx.globalDown) {
            return vo;
        }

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
            if (!parser.hasContent(data)) {
                return;
            }
            JsonNode json = parser.parseJson(data);
            if (json != null && json.isObject()) {
                vo.setIp(parser.getTextField(json, "ip"));
            }
        } catch (Exception e) {
            log.warn("Failed to read IP for client={}", vo.getClientName(), e);
            handleGlobalFailure(ctx, e);
        }
    }

    private void readClientStatus(QueryContext ctx, ZooKeeperClientVO vo, String path) {
        try {
            String data = zkClient.getNodeDataAsString(path);
            if (!parser.hasContent(data)) {
                return;
            }
            JsonNode json = parser.parseJson(data);
            if (json != null && json.isObject()) {
                vo.setStatusCode(parser.getTextField(json, "code"));
                vo.setStatusMessage(parser.getTextField(json, "description"));
                vo.setDetailInfo(parser.getTextField(json, "detailInfo"));
                vo.setUpdateTime(parser.getTextField(json, "updateTime"));
            }
        } catch (Exception e) {
            log.warn("Failed to read status for client={}", vo.getClientName(), e);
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
            if (json != null && json.isObject()) {
                vo.setPid(placeholder(parser.getTextField(json, "pid")));
                vo.setInstanceId(placeholder(parser.getTextField(json, "instanceId")));
                vo.setStartTime(placeholder(parser.getTextField(json, "startTime")));
            }
        } catch (Exception e) {
            log.warn("Failed to read alive data for client={}", vo.getClientName(), e);
            handleGlobalFailure(ctx, e);
        }
    }

    private void buildJobs(QueryContext ctx, ZooKeeperClientVO clientVO, List<String> jobIds,
                           boolean probeRootAbsent, boolean clientSegmentValid) {
        List<ZooKeeperJobVO> jobs = new ArrayList<>();
        for (String jobId : jobIds) {
            ZooKeeperJobVO job = new ZooKeeperJobVO();
            String jobPath = clientVO.getClientPath() + "/jobs/" + jobId;
            job.setJobName(jobId);
            job.setJobPath(jobPath);
            job.setRunning(null);
            job.setWarnings(new ArrayList<>());
            job.setScnStaleThresholdHours(monitorConfig.getScnStaleThresholdHours());
            job.setDisplayName(configDisplayName(ctx.enabledSources.get(jobId)));

            if (probeRootAbsent) {
                job.setRunning(false);
                job.setStatusCode(PLACEHOLDER);
                job.setStatusMessage(STATUS_NOT_RUNNING);
                job.setReadStatus("OK");
                jobs.add(job);
                continue;
            }
            if (!clientSegmentValid) {
                job.addWarning(invalidPathWarning("任务", jobPath));
                job.setStatusCode(PLACEHOLDER);
                job.setStatusMessage(STATUS_GET_FAILED);
                job.setReadStatus("ERROR");
                jobs.add(job);
                continue;
            }
            if (!isValidPathSegment(jobId)) {
                job.addWarning(invalidPathWarning("任务", jobPath));
                job.setStatusCode(PLACEHOLDER);
                job.setStatusMessage(STATUS_GET_FAILED);
                job.setReadStatus("ERROR");
                jobs.add(job);
                continue;
            }
            readJobZk(ctx, job, jobId);
            if (ctx.globalDown) {
                return;
            }
            if (job.getRunning() == null) {
                job.setStatusCode(PLACEHOLDER);
                job.setStatusMessage(STATUS_GET_FAILED);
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

    private void readJobZk(QueryContext ctx, ZooKeeperJobVO job, String jobId) {
        String jobPath = job.getJobPath();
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
            log.warn("Failed to check job alive for job={}", jobId, e);
            handleGlobalFailure(ctx, e);
            if (ctx.globalDown) {
                return;
            }
            job.setRunning(null);
            job.addWarning(describeLocalFailure(
                    "检查任务 alive 节点存在性", jobPath + "/alive", e));
        }
        if (ctx.globalDown) {
            return;
        }
        readJobStatus(ctx, job, jobId);
        if (ctx.globalDown) {
            return;
        }
        readJobScn(ctx, job, jobId);
        if (ctx.globalDown) {
            return;
        }
        evaluateScnStale(ctx, job);
    }

    private void readJobStatus(QueryContext ctx, ZooKeeperJobVO job, String jobId) {
        String path = job.getJobPath() + "/status";
        String data;
        try {
            data = zkClient.getNodeDataAsString(path);
        } catch (Exception e) {
            log.warn("Failed to read job status for job={}", jobId, e);
            handleGlobalFailure(ctx, e);
            if (!ctx.globalDown && Boolean.TRUE.equals(job.getRunning())) {
                job.setStatusCode(PLACEHOLDER);
                job.setStatusMessage(STATUS_GET_FAILED);
                job.addWarning(describeLocalFailure("读取任务 status 节点", path, e));
            }
            return;
        }
        if (!parser.hasContent(data)) {
            if (Boolean.TRUE.equals(job.getRunning())) {
                job.setStatusCode(PLACEHOLDER);
                job.setStatusMessage(STATUS_GET_FAILED);
                job.addWarning(describeLocalFact("读取任务 status 节点", path,
                        "节点不存在或内容为空（读取接口无法区分缺失与空内容）"));
            }
            return;
        }
        JsonNode statusJson = parser.parseJson(data);
        if (statusJson == null) {
            if (Boolean.TRUE.equals(job.getRunning())) {
                job.setStatusCode(PLACEHOLDER);
                job.setStatusMessage(STATUS_GET_FAILED);
                job.addWarning(describeLocalFact("读取任务 status 节点", path,
                        "节点内容不是合法 JSON"));
            }
            return;
        }
        if (!statusJson.isObject()) {
            if (Boolean.TRUE.equals(job.getRunning())) {
                job.setStatusCode(PLACEHOLDER);
                job.setStatusMessage(STATUS_GET_FAILED);
                job.addWarning(describeLocalFact("读取任务 status 节点", path,
                        "节点内容不是 JSON 对象"));
            }
            return;
        }
        job.setDetailInfo(parser.getTextField(statusJson, "detailInfo"));
        if (!Boolean.TRUE.equals(job.getRunning())) {
            return;
        }
        String code = parser.getTextField(statusJson, "code");
        String description = parser.getTextField(statusJson, "description");
        job.setStatusCode(code != null ? code : PLACEHOLDER);
        if (description != null) {
            job.setStatusMessage(description);
        } else {
            job.setStatusMessage(STATUS_GET_FAILED);
            job.addWarning(describeLocalFact("读取任务 status 节点", path,
                    describeDescriptionUnavailable(statusJson)));
        }
    }

    private void readJobScn(QueryContext ctx, ZooKeeperJobVO job, String jobId) {
        try {
            String scnData = zkClient.getNodeDataAsString(job.getJobPath() + "/scn");
            if (!parser.hasContent(scnData)) {
                return;
            }
            JsonNode scnJson = parser.parseJson(scnData);
            if (scnJson == null || !scnJson.isObject()) {
                return;
            }
            String scnValue = parser.getTextField(scnJson, "scn");
            if (scnValue == null || scnValue.trim().isEmpty()) {
                return;
            }
            String validTime = null;
            String rawTime = parser.getTextField(scnJson, "updateTime");
            if (rawTime != null) {
                try {
                    LocalDateTime.parse(rawTime, MonitorTime.STRICT_FORMATTER);
                    validTime = rawTime;
                } catch (DateTimeParseException e) {
                    log.debug("SCN update time parse failed for job={}", jobId, e);
                }
            }
            job.setScn(scnValue);
            job.setScnUpdateTime(validTime);
        } catch (Exception e) {
            log.warn("Failed to read SCN for job={}", jobId, e);
            handleGlobalFailure(ctx, e);
        }
    }

    private void evaluateScnStale(QueryContext ctx, ZooKeeperJobVO job) {
        long thresholdHours = monitorConfig.getScnStaleThresholdHours();
        job.setScnStaleThresholdHours(thresholdHours);
        if (job.getScn() == null || job.getScn().trim().isEmpty()) {
            return;
        }
        String scnUpdateTime = job.getScnUpdateTime();
        if (scnUpdateTime == null || scnUpdateTime.trim().isEmpty()) {
            return;
        }
        LocalDateTime scnTime;
        try {
            scnTime = LocalDateTime.parse(scnUpdateTime, MonitorTime.STRICT_FORMATTER);
        } catch (DateTimeParseException e) {
            log.debug("SCN update time parse failed for job={}", job.getJobName(), e);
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
        }
    }

    private boolean isGlobalZkFailure(Throwable error) {
        boolean operationTimeout = false;
        int depth = 0;
        for (Throwable t = error; t != null && depth < 15; t = t.getCause(), depth++) {
            if (t instanceof KeeperException) {
                KeeperException.Code code = ((KeeperException) t).code();
                if (code == KeeperException.Code.CONNECTIONLOSS
                        || code == KeeperException.Code.SESSIONEXPIRED) {
                    return true;
                }
                if (code == KeeperException.Code.OPERATIONTIMEOUT) {
                    operationTimeout = true;
                }
            }
            String name = t.getClass().getSimpleName();
            if (name.contains("ConnectionLoss") || name.contains("SessionExpired")) {
                return true;
            }
            if (name.equals("OperationTimeoutException") || name.contains("OperationTimeout")) {
                operationTimeout = true;
            }
        }
        if (operationTimeout) {
            try {
                return !zkClient.isConnected();
            } catch (Exception e) {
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

    private static String invalidPathWarning(String target, String path) {
        return target + "路径无效，未访问节点：节点路径=" + path;
    }

    private static String describeLocalFailure(String operation, String path, Throwable error) {
        StringBuilder sb = new StringBuilder();
        sb.append(operation).append("失败：节点路径=").append(path);
        if (error == null) {
            sb.append("；异常类型=未知");
            return sb.toString();
        }
        sb.append("；异常类型=").append(error.getClass().getName())
                .append("；异常消息=").append(formatExceptionMessage(error.getMessage()));
        List<String> causes = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        seen.add(throwableKey(error));
        Throwable cause = error.getCause();
        int depth = 0;
        while (cause != null && depth < 10) {
            if (seen.add(throwableKey(cause))) {
                causes.add(cause.getClass().getName() + "：" + formatExceptionMessage(cause.getMessage()));
            }
            Throwable next = cause.getCause();
            if (next == cause) {
                break;
            }
            cause = next;
            depth++;
        }
        if (!causes.isEmpty()) {
            sb.append("；底层原因=").append(String.join(" <- ", causes));
        }
        return sb.toString();
    }

    private static String describeLocalFact(String operation, String path, String fact) {
        return operation + "失败：节点路径=" + path + "；原因=" + fact;
    }

    private static String describeDescriptionUnavailable(JsonNode statusJson) {
        JsonNode value = statusJson == null ? null : statusJson.get("description");
        if (value == null || value.isMissingNode()) {
            return "description 字段缺失";
        }
        if (value.isNull()) {
            return "description 为 null";
        }
        if (!value.isValueNode()) {
            return "description 不是有效文本";
        }
        return "description 为空";
    }

    private static String throwableKey(Throwable error) {
        return error.getClass().getName() + "|" + normalizeExceptionMessage(error.getMessage());
    }

    private static String formatExceptionMessage(String message) {
        String normalized = normalizeExceptionMessage(message);
        return normalized.isEmpty() ? "为空" : normalized;
    }

    private static String normalizeExceptionMessage(String message) {
        if (message == null) {
            return "";
        }
        String normalized = message.replaceAll("\\s+", " ").trim();
        if (normalized.length() > 300) {
            return normalized.substring(0, 300) + "...";
        }
        return normalized;
    }

    private static String placeholder(String value) {
        return value == null || value.trim().isEmpty() ? PLACEHOLDER : value;
    }

    private static String configDisplayName(ConfigSnapshot.DataSourceRow dataSource) {
        if (dataSource != null && dataSource.getOrg() != null && !dataSource.getOrg().trim().isEmpty()) {
            return dataSource.getOrg().trim();
        }
        return null;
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
