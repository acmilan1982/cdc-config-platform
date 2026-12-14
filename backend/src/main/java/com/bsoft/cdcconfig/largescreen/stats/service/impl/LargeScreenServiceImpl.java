package com.bsoft.cdcconfig.largescreen.stats.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bsoft.cdcconfig.datasource.entity.DataSource;
import com.bsoft.cdcconfig.datasource.mapper.DataSourceMapper;
import com.bsoft.cdcconfig.largescreen.stats.entity.CumulativeOverviewEntity;
import com.bsoft.cdcconfig.largescreen.stats.entity.DailyOverviewEntity;
import com.bsoft.cdcconfig.largescreen.stats.entity.DataSubscribeEntity;
import com.bsoft.cdcconfig.largescreen.stats.mapper.DataSubscribeMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.LargeScreenMapper;
import com.bsoft.cdcconfig.largescreen.stats.service.DashboardReadOnlySnapshot;
import com.bsoft.cdcconfig.largescreen.stats.service.LargeScreenService;
import com.bsoft.cdcconfig.largescreen.stats.vo.CoreMetricsVO;
import com.bsoft.cdcconfig.largescreen.stats.vo.CoverageStatsVO;
import com.bsoft.cdcconfig.largescreen.stats.vo.DailyTrendVO;
import com.bsoft.cdcconfig.largescreen.stats.vo.DashboardVO;
import com.bsoft.cdcconfig.largescreen.stats.vo.DataFlowVO;
import com.bsoft.cdcconfig.largescreen.stats.vo.DataRatioVO;
import com.bsoft.cdcconfig.largescreen.stats.vo.HourlyTrendVO;
import com.bsoft.cdcconfig.largescreen.stats.vo.OrgRankVO;
import com.bsoft.cdcconfig.largescreen.stats.vo.Top10VO;
import com.bsoft.cdcconfig.largescreen.stats.vo.TopItemVO;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 大屏仪表盘查询服务实现。
 *
 * <p>每个请求只确定一次上海业务时间，全部数据库查询在同一个 Oracle 事务级只读快照内执行，
 * 避免跨查询读到新旧两批。统计读侧统一使用 {@code LARGE_SCREEN_KAFKA_STATS}，不依赖旧任务或消费进度。
 * 今日源库 / 目标库清单先按配置组装，再关联当日维度计数；缺失统计行补 0。</p>
 */
@Service
public class LargeScreenServiceImpl implements LargeScreenService {

    private static final String TASK_CODE = "LARGE_SCREEN_KAFKA_STATS";
    private static final ZoneId ZONE_SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final String DIM_SOURCE = "SOURCE_DATA_SOURCE";
    private static final String DIM_TARGET = "TARGET_DB";
    private static final String TITLE = "镜像数据采集统计";
    private static final String SUBTITLE = "CDC Data Sync Statistics";
    private static final String[] WEEKDAY_CN = {"", "周日", "周一", "周二", "周三", "周四", "周五", "周六"};

    private final LargeScreenMapper largeScreenMapper;
    private final DataSubscribeMapper dataSubscribeMapper;
    private final DataSourceMapper dataSourceMapper;
    private final DashboardReadOnlySnapshot snapshot;

    public LargeScreenServiceImpl(LargeScreenMapper largeScreenMapper,
                                  DataSubscribeMapper dataSubscribeMapper,
                                  DataSourceMapper dataSourceMapper,
                                  DashboardReadOnlySnapshot snapshot) {
        this.largeScreenMapper = largeScreenMapper;
        this.dataSubscribeMapper = dataSubscribeMapper;
        this.dataSourceMapper = dataSourceMapper;
        this.snapshot = snapshot;
    }

    @Override
    public DashboardVO getDashboard() {
        // 每个请求只确定一次上海业务时间
        LocalDateTime now = LocalDateTime.now(ZONE_SHANGHAI);
        return snapshot.execute(() -> assemble(now));
    }

    private DashboardVO assemble(LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        Date todaySqlDate = Date.valueOf(today);
        Date startDate = Date.valueOf(today.minusDays(6));

        CumulativeOverviewEntity cumulative = largeScreenMapper.selectCumulativeOverview(TASK_CODE);
        DailyOverviewEntity todayEntity = largeScreenMapper.selectDailyOverview(TASK_CODE, todaySqlDate);
        List<DailyOverviewEntity> dailyRange =
                largeScreenMapper.selectDailyRange(TASK_CODE, startDate, todaySqlDate);
        List<Map<String, Object>> hourlyRows = largeScreenMapper.selectHourlyOverviewRange(
                TASK_CODE,
                Timestamp.valueOf(today.atStartOfDay()),
                Timestamp.valueOf(today.plusDays(1).atStartOfDay()));

        // 先组装配置清单，再关联今日计数
        SourceScope scope = loadSourceScope();
        // 接入机构清单独立取启用 SOURCE 数据源，与探针关联范围解耦（R17）
        List<Map<String, Object>> enabledSources = loadEnabledSources();
        List<Map<String, Object>> targetConfigs = largeScreenMapper.selectTargetDataSources();
        List<Map<String, Object>> todaySourceRows =
                largeScreenMapper.selectDimDailyByType(TASK_CODE, DIM_SOURCE, todaySqlDate);
        List<Map<String, Object>> todayTargetRows =
                largeScreenMapper.selectDimDailyByType(TASK_CODE, DIM_TARGET, todaySqlDate);

        List<TopItemVO> todaySourceDatabases =
                buildTodaySourceItems(enabledSources, statsMap(todaySourceRows));
        List<TopItemVO> todayTargetDatabases =
                buildTodayTargetItems(targetConfigs, statsMap(todayTargetRows));

        DashboardVO vo = new DashboardVO();
        vo.setTitle(TITLE);
        vo.setSubtitle(SUBTITLE);
        vo.setDataStatus(determineDataStatus(cumulative));
        vo.setDataUpdateTime(formatDateTime(cumulative != null ? cumulative.getUpdateTime() : null));
        vo.setCoreMetrics(buildCoreMetrics(todayEntity, cumulative));
        vo.setCumulativeRatio(buildCumulativeRatio(cumulative));
        vo.setTodayRatio(buildTodayRatio(todayEntity));
        vo.setCoverageStats(buildCoverageStats(scope, enabledSources.size(), targetConfigs.size()));
        vo.setSevenDayTrend(buildSevenDayTrend(dailyRange, today));
        vo.setTop(buildTop10());
        vo.setTodaySourceDatabases(todaySourceDatabases);
        vo.setTodayTargetDatabases(todayTargetDatabases);
        vo.setTodayErrorInstitutionCount(countErrorInstitutions(todaySourceDatabases));
        vo.setTodayHourlyTrend(buildHourlyTrend(hourlyRows, now.getHour()));
        vo.setOrgDetails(buildOrgDetails(todaySqlDate));
        vo.setDataFlows(buildDataFlows());
        return vo;
    }

    // ---- 核心指标 ----

    private CoreMetricsVO buildCoreMetrics(DailyOverviewEntity today,
                                           CumulativeOverviewEntity cumulative) {
        CoreMetricsVO vo = new CoreMetricsVO();
        if (today != null) {
            vo.setTodaySync(today.getTotalCount());
            vo.setTodaySuccess(today.getSuccessCount());
            vo.setTodayError(today.getErrorCount());
            vo.setTodaySuccessRate(calcRate(today.getSuccessCount(), today.getTotalCount()));
        } else {
            vo.setTodaySync(0L);
            vo.setTodaySuccess(0L);
            vo.setTodayError(0L);
            vo.setTodaySuccessRate(BigDecimal.ZERO.setScale(2));
        }
        vo.setCumulativeSync(cumulative != null ? cumulative.getTotalCount() : 0L);
        return vo;
    }

    // ---- 比率 ----

    private DataRatioVO buildCumulativeRatio(CumulativeOverviewEntity cumulative) {
        DataRatioVO vo = new DataRatioVO();
        vo.setSuccessCount(cumulative != null ? cumulative.getSuccessCount() : 0L);
        vo.setErrorCount(cumulative != null ? cumulative.getErrorCount() : 0L);
        return vo;
    }

    private DataRatioVO buildTodayRatio(DailyOverviewEntity today) {
        DataRatioVO vo = new DataRatioVO();
        vo.setSuccessCount(today != null ? today.getSuccessCount() : 0L);
        vo.setErrorCount(today != null ? today.getErrorCount() : 0L);
        return vo;
    }

    // ---- 覆盖规模（冻结链：启用客户端→source 数据源→订阅表） ----

    private CoverageStatsVO buildCoverageStats(SourceScope scope, int institutionCount, int targetDbCount) {
        CoverageStatsVO vo = new CoverageStatsVO();
        // clientCount / sourceDbCount / subscribeTableCount 继续使用既有探针关联口径
        vo.setClientCount(scope.clientCount);
        vo.setInstitutionCount(institutionCount);
        vo.setSourceDbCount(scope.sources.size());
        vo.setSubscribeTableCount(countDistinctSubscribeTables(scope.sourceIds));
        vo.setTargetDbCount(targetDbCount);
        return vo;
    }

    /**
     * 接入机构清单：启用且类别为 SOURCE 的数据源，按 DATA_SOURCE_ID 一家一行。
     * 与启用探针关联范围无关，停用/移除/非 SOURCE 数据源不进入清单。
     */
    private List<Map<String, Object>> loadEnabledSources() {
        List<Map<String, Object>> rows = largeScreenMapper.selectEnabledSourceDataSources();
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, Map<String, Object>> byId = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String id = str(row.get("DATA_SOURCE_ID"));
            if (id != null) {
                byId.putIfAbsent(id, row);
            }
        }
        return new ArrayList<>(byId.values());
    }

    private SourceScope loadSourceScope() {
        SourceScope scope = new SourceScope();

        List<Map<String, Object>> activeClients = largeScreenMapper.selectActiveClientDataSources();
        if (activeClients == null || activeClients.isEmpty()) {
            return scope;
        }
        scope.clientCount = activeClients.size();

        Set<String> clientSourceIds = new HashSet<>();
        for (Map<String, Object> client : activeClients) {
            addCommaSplitIds(clientSourceIds, (String) client.get("DATA_SOURCE_ID"));
        }
        if (clientSourceIds.isEmpty()) {
            return scope;
        }

        List<DataSource> dsList = dataSourceMapper.selectBatchIds(clientSourceIds);
        if (dsList == null || dsList.isEmpty()) {
            return scope;
        }
        // 源库按 DATA_SOURCE_ID 去重，只保留 source 类
        Map<String, DataSource> sourceById = new LinkedHashMap<>();
        for (DataSource ds : dsList) {
            if (ds.getDataSourceCategory() != null
                    && "source".equalsIgnoreCase(ds.getDataSourceCategory())) {
                sourceById.put(ds.getDataSourceId(), ds);
            }
        }
        scope.sources = new ArrayList<>(sourceById.values());
        scope.sourceIds = sourceById.keySet();
        return scope;
    }

    /**
     * 在启用 source 数据源范围内统计去重订阅表数。
     * 去重键：source数据源ID + 表名（newline-separated CLOB 中的每一行）。
     */
    private int countDistinctSubscribeTables(Set<String> activeSourceIds) {
        if (activeSourceIds == null || activeSourceIds.isEmpty()) {
            return 0;
        }
        List<DataSubscribeEntity> subscriptions = dataSubscribeMapper.selectList(
                new LambdaQueryWrapper<DataSubscribeEntity>()
                        .eq(DataSubscribeEntity::getFgActive, "1"));
        if (subscriptions == null || subscriptions.isEmpty()) {
            return 0;
        }
        Set<String> dedupSet = new HashSet<>();
        for (DataSubscribeEntity sub : subscriptions) {
            List<String> fromIds = parseCommaSeparated(sub.getDataFromSourceId());
            for (String fromId : fromIds) {
                if (!activeSourceIds.contains(fromId)) {
                    continue;
                }
                String tableClob = sub.getDataSourceTable();
                if (tableClob != null && !tableClob.isEmpty()) {
                    for (String tableName : tableClob.split("\n")) {
                        String trimmed = tableName.trim();
                        if (!trimmed.isEmpty()) {
                            dedupSet.add(fromId + "\n" + trimmed);
                        }
                    }
                }
            }
        }
        return dedupSet.size();
    }

    // ---- 今日全量列表（配置清单 + 当日维度计数，缺行补 0） ----

    private List<TopItemVO> buildTodaySourceItems(List<Map<String, Object>> sources,
                                                  Map<String, long[]> stats) {
        List<TopItemVO> items = new ArrayList<>(sources.size());
        for (Map<String, Object> row : sources) {
            String id = str(row.get("DATA_SOURCE_ID"));
            if (id == null) {
                continue;
            }
            String org = str(row.get("DATA_SOURCE_ORG"));
            long[] inc = stats.get(id);
            long success = inc != null ? inc[0] : 0L;
            long error = inc != null ? inc[1] : 0L;
            TopItemVO item = new TopItemVO();
            item.setKey(id);
            item.setName(nonEmpty(org) ? org : id);
            item.setSuccessCount(success);
            item.setErrorCount(error);
            item.setTotalCount(success + error);
            items.add(item);
        }
        return sortAndRank(items);
    }

    private List<TopItemVO> buildTodayTargetItems(List<Map<String, Object>> targetConfigs,
                                                  Map<String, long[]> stats) {
        List<TopItemVO> items = new ArrayList<>(targetConfigs.size());
        for (Map<String, Object> row : targetConfigs) {
            String id = str(row.get("DATA_SOURCE_ID"));
            String name = str(row.get("DATA_SOURCE_NAME"));
            if (id == null) {
                continue;
            }
            long[] inc = stats.get(id);
            long success = inc != null ? inc[0] : 0L;
            long error = inc != null ? inc[1] : 0L;
            TopItemVO item = new TopItemVO();
            item.setKey(id);
            item.setName(nonEmpty(name) ? name : id);
            item.setSuccessCount(success);
            item.setErrorCount(error);
            item.setTotalCount(success + error);
            items.add(item);
        }
        return sortAndRank(items);
    }

    private List<TopItemVO> sortAndRank(List<TopItemVO> items) {
        items.sort(Comparator.comparingLong(TopItemVO::getTotalCount).reversed()
                .thenComparing(TopItemVO::getKey));
        int rank = 0;
        for (TopItemVO item : items) {
            item.setRank(++rank);
        }
        return items;
    }

    private int countErrorInstitutions(List<TopItemVO> items) {
        int count = 0;
        for (TopItemVO item : items) {
            if (item.getErrorCount() != null && item.getErrorCount() > 0) {
                count++;
            }
        }
        return count;
    }

    private Map<String, long[]> statsMap(List<Map<String, Object>> rows) {
        Map<String, long[]> map = new HashMap<>();
        if (rows == null) {
            return map;
        }
        for (Map<String, Object> row : rows) {
            Object dimValue = row.get("DIM_VALUE");
            if (dimValue == null) {
                continue;
            }
            String key = dimValue.toString();
            long success = toLong(row.get("SUCCESS_COUNT"));
            long error = toLong(row.get("ERROR_COUNT"));
            long[] inc = map.get(key);
            if (inc == null) {
                map.put(key, new long[]{success, error});
            } else {
                inc[0] += success;
                inc[1] += error;
            }
        }
        return map;
    }

    // ---- 7 日趋势（固定 7 点、补零、升序、Asia/Shanghai） ----

    private List<DailyTrendVO> buildSevenDayTrend(List<DailyOverviewEntity> dbRows, LocalDate today) {
        SimpleDateFormat dbDateFmt = new SimpleDateFormat("yyyy-MM-dd");
        Map<String, DailyOverviewEntity> index = new HashMap<>();
        if (dbRows != null) {
            for (DailyOverviewEntity row : dbRows) {
                if (row.getStatDate() != null) {
                    index.put(dbDateFmt.format(row.getStatDate()), row);
                }
            }
        }

        SimpleDateFormat outDateFmt = new SimpleDateFormat("yyyy-MM-dd");
        List<DailyTrendVO> result = new ArrayList<>(7);
        for (int i = 6; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            java.util.Date dayDate = Date.valueOf(day);
            String key = outDateFmt.format(dayDate);

            DailyTrendVO vo = new DailyTrendVO();
            vo.setDate(key);
            vo.setWeekday(getWeekdayCn(dayDate));
            DailyOverviewEntity entity = index.get(key);
            vo.setCount(entity != null && entity.getTotalCount() != null ? entity.getTotalCount() : 0L);
            result.add(vo);
        }
        return result;
    }

    // ---- 今日分时趋势（固定 24 点，当前小时唯一标记，过去/当前缺数补 0，未来为 null） ----

    private List<HourlyTrendVO> buildHourlyTrend(List<Map<String, Object>> rows, int currentHour) {
        Map<Integer, Long> counts = new HashMap<>();
        if (rows != null) {
            for (Map<String, Object> row : rows) {
                Integer hour = parseHour(row.get("STAT_HOUR_TEXT"));
                if (hour == null) {
                    continue;
                }
                counts.merge(hour, toLong(row.get("TOTAL_COUNT")), Long::sum);
            }
        }

        List<HourlyTrendVO> result = new ArrayList<>(24);
        for (int hour = 0; hour < 24; hour++) {
            HourlyTrendVO vo = new HourlyTrendVO();
            vo.setHour(hour);
            vo.setCurrent(hour == currentHour);
            vo.setCount(hour > currentHour ? null : counts.getOrDefault(hour, 0L));
            result.add(vo);
        }
        return result;
    }

    private Integer parseHour(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---- 源库 / 目标库累计 Top 10 ----

    private Top10VO buildTop10() {
        Top10VO top = new Top10VO();
        top.setSourceDatabases(buildRankedItems(largeScreenMapper.selectTop10SourceDatabases(TASK_CODE)));
        top.setTargetDatabases(buildRankedItems(largeScreenMapper.selectTop10TargetDatabases(TASK_CODE)));
        return top;
    }

    private List<TopItemVO> buildRankedItems(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> dimValues = new HashSet<>();
        for (Map<String, Object> row : rows) {
            String dv = str(row.get("DIM_VALUE"));
            if (dv != null) {
                dimValues.add(dv);
            }
        }
        Map<String, DataSource> dsMap = loadDataSourceMap(dimValues);

        List<TopItemVO> result = new ArrayList<>(rows.size());
        int rank = 0;
        for (Map<String, Object> row : rows) {
            rank++;
            String dimValue = str(row.get("DIM_VALUE"));
            long success = toLong(row.get("SUCCESS_COUNT"));
            long error = toLong(row.get("ERROR_COUNT"));

            TopItemVO item = new TopItemVO();
            item.setRank(rank);
            item.setKey(dimValue);
            item.setName(resolveDataSourceName(dimValue, dsMap));
            item.setSuccessCount(success);
            item.setErrorCount(error);
            item.setTotalCount(success + error);
            result.add(item);
        }
        return result;
    }

    /** 目标名 / 源库展示名优先 DATA_SOURCE_NAME，缺失回退 DATA_SOURCE_ID。 */
    private String resolveDataSourceName(String dimValue, Map<String, DataSource> dsMap) {
        DataSource ds = dsMap.get(dimValue);
        if (ds != null && nonEmpty(ds.getDataSourceName())) {
            return ds.getDataSourceName();
        }
        return dimValue;
    }

    // ---- 机构排名（按 ORG 聚合 SOURCE_DATA_SOURCE 维度） ----

    private List<OrgRankVO> buildOrgDetails(Date todaySqlDate) {
        List<Map<String, Object>> cumulativeRows =
                largeScreenMapper.selectDimCumulativeByType(TASK_CODE, DIM_SOURCE);
        List<Map<String, Object>> dailyRows =
                largeScreenMapper.selectDimDailyByType(TASK_CODE, DIM_SOURCE, todaySqlDate);

        Set<String> sourceIds = new HashSet<>();
        if (cumulativeRows != null) {
            for (Map<String, Object> row : cumulativeRows) {
                String dv = str(row.get("DIM_VALUE"));
                if (dv != null) {
                    sourceIds.add(dv);
                }
            }
        }
        if (dailyRows != null) {
            for (Map<String, Object> row : dailyRows) {
                String dv = str(row.get("DIM_VALUE"));
                if (dv != null) {
                    sourceIds.add(dv);
                }
            }
        }
        Map<String, DataSource> dsMap = loadDataSourceMap(sourceIds);

        Map<String, OrgAgg> orgAggMap = new LinkedHashMap<>();
        if (cumulativeRows != null) {
            for (Map<String, Object> row : cumulativeRows) {
                String dimValue = str(row.get("DIM_VALUE"));
                String orgName = resolveOrgName(dimValue, dsMap);
                long success = toLong(row.get("SUCCESS_COUNT"));
                long error = toLong(row.get("ERROR_COUNT"));

                OrgAgg agg = orgAggMap.computeIfAbsent(orgName, k -> new OrgAgg(orgName));
                agg.cumulativeSuccess += success;
                agg.cumulativeError += error;
                agg.cumulativeTotal += success + error;
                java.util.Date updateTime = (java.util.Date) row.get("UPDATE_TIME");
                if (updateTime != null && (agg.lastDataTime == null || updateTime.after(agg.lastDataTime))) {
                    agg.lastDataTime = updateTime;
                }
            }
        }

        if (dailyRows != null) {
            for (Map<String, Object> row : dailyRows) {
                String dimValue = str(row.get("DIM_VALUE"));
                String orgName = resolveOrgName(dimValue, dsMap);
                long success = toLong(row.get("SUCCESS_COUNT"));
                long error = toLong(row.get("ERROR_COUNT"));
                OrgAgg agg = orgAggMap.get(orgName);
                if (agg != null) {
                    agg.todaySuccess += success;
                    agg.todayError += error;
                    agg.todayTotal += success + error;
                }
            }
        }

        List<OrgAgg> sorted = new ArrayList<>(orgAggMap.values());
        sorted.sort(Comparator.comparingLong((OrgAgg a) -> a.cumulativeTotal).reversed());

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        List<OrgRankVO> result = new ArrayList<>(sorted.size());
        int rank = 0;
        for (OrgAgg agg : sorted) {
            rank++;
            OrgRankVO vo = new OrgRankVO();
            vo.setRank(rank);
            vo.setOrgName(agg.orgName);
            vo.setTodaySync(agg.todayTotal);
            vo.setTodaySuccess(agg.todaySuccess);
            vo.setTodayError(agg.todayError);
            vo.setTodaySuccessRate(calcRate(agg.todaySuccess, agg.todayTotal));
            vo.setCumulativeSync(agg.cumulativeTotal);
            vo.setLastDataTime(agg.lastDataTime != null ? sdf.format(agg.lastDataTime) : null);
            result.add(vo);
        }
        return result;
    }

    private String resolveOrgName(String dimValue, Map<String, DataSource> dsMap) {
        DataSource ds = dsMap.get(dimValue);
        if (ds != null && nonEmpty(ds.getDataSourceOrg())) {
            return ds.getDataSourceOrg();
        }
        return dimValue;
    }

    // ---- 数据流向（订阅配置驱动，映射名称后输出） ----

    private List<DataFlowVO> buildDataFlows() {
        List<DataSubscribeEntity> subscriptions = dataSubscribeMapper.selectList(
                new LambdaQueryWrapper<DataSubscribeEntity>()
                        .eq(DataSubscribeEntity::getFgActive, "1"));
        if (subscriptions == null || subscriptions.isEmpty()) {
            return Collections.emptyList();
        }

        Set<String> allIds = new HashSet<>();
        for (DataSubscribeEntity sub : subscriptions) {
            addCommaSplitIds(allIds, sub.getDataFromSourceId());
            addCommaSplitIds(allIds, sub.getDataToSourceId());
        }
        Map<String, DataSource> dsMap = loadDataSourceMap(allIds);

        Map<String, DataFlowVO> flowMap = new LinkedHashMap<>();
        for (DataSubscribeEntity sub : subscriptions) {
            List<String> fromIds = parseCommaSeparated(sub.getDataFromSourceId());
            List<String> toIds = parseCommaSeparated(sub.getDataToSourceId());
            int tableCount = countSubscribedTables(sub.getDataSourceTable());

            for (String fromId : fromIds) {
                DataSource sourceDs = dsMap.get(fromId);
                String sourceDbName = sourceDs != null && sourceDs.getDataSourceName() != null
                        ? sourceDs.getDataSourceName() : fromId;
                String sourceOrg = sourceDs != null ? sourceDs.getDataSourceOrg() : null;

                for (String toId : toIds) {
                    DataSource targetDs = dsMap.get(toId);
                    String targetDbName = targetDs != null && targetDs.getDataSourceName() != null
                            ? targetDs.getDataSourceName() : toId;

                    String key = fromId + "|" + toId;
                    DataFlowVO vo = flowMap.get(key);
                    if (vo == null) {
                        vo = new DataFlowVO();
                        vo.setSourceDb(sourceDbName);
                        vo.setSourceOrg(sourceOrg);
                        vo.setTargetDb(targetDbName);
                        vo.setTableCount(0);
                        flowMap.put(key, vo);
                    }
                    vo.setTableCount(vo.getTableCount() + tableCount);
                }
            }
        }

        List<DataFlowVO> result = new ArrayList<>(flowMap.values());
        result.sort(Comparator.comparingInt(DataFlowVO::getTableCount).reversed());
        return result;
    }

    // ---- 数据状态 ----

    /**
     * 成功快照依据累计结果判断：无累计结果或总量为 0 为 EMPTY，否则 PARTIAL。
     * READY 为保留值，当前无可靠追平判据，不返回。
     */
    String determineDataStatus(CumulativeOverviewEntity cumulative) {
        if (cumulative == null || cumulative.getTotalCount() == null || cumulative.getTotalCount() == 0) {
            return "EMPTY";
        }
        return "PARTIAL";
    }

    // ---- 通用工具 ----

    private String formatDateTime(java.util.Date date) {
        if (date == null) {
            return null;
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(date);
    }

    private BigDecimal calcRate(long success, long total) {
        if (total == 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        }
        return BigDecimal.valueOf(success)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }

    private long toLong(Object val) {
        if (val instanceof Number) {
            return ((Number) val).longValue();
        }
        return 0L;
    }

    private String str(Object val) {
        return val == null ? null : val.toString();
    }

    private boolean nonEmpty(String val) {
        return val != null && !val.trim().isEmpty();
    }

    private String getWeekdayCn(java.util.Date date) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        return WEEKDAY_CN[cal.get(Calendar.DAY_OF_WEEK)];
    }

    private Map<String, DataSource> loadDataSourceMap(Set<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyMap();
        }
        List<DataSource> dsList = dataSourceMapper.selectBatchIds(ids);
        Map<String, DataSource> map = new HashMap<>();
        if (dsList != null) {
            for (DataSource ds : dsList) {
                map.put(ds.getDataSourceId(), ds);
            }
        }
        return map;
    }

    private void addCommaSplitIds(Set<String> set, String val) {
        if (val != null && !val.isEmpty()) {
            for (String id : val.split(",")) {
                String trimmed = id.trim();
                if (!trimmed.isEmpty()) {
                    set.add(trimmed);
                }
            }
        }
    }

    private List<String> parseCommaSeparated(String val) {
        if (val == null || val.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>();
        for (String id : val.split(",")) {
            String trimmed = id.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    private int countSubscribedTables(String tableClob) {
        if (tableClob == null || tableClob.isEmpty()) {
            return 0;
        }
        return tableClob.split("\n").length;
    }

    // 内部聚合辅助类
    private static class SourceScope {
        int clientCount;
        List<DataSource> sources = Collections.emptyList();
        Set<String> sourceIds = Collections.emptySet();
    }

    private static class OrgAgg {
        final String orgName;
        long cumulativeSuccess;
        long cumulativeError;
        long cumulativeTotal;
        long todaySuccess;
        long todayError;
        long todayTotal;
        java.util.Date lastDataTime;

        OrgAgg(String orgName) {
            this.orgName = orgName;
        }
    }
}
