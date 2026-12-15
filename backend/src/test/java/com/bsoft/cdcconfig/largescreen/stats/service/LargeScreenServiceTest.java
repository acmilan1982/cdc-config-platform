package com.bsoft.cdcconfig.largescreen.stats.service;

import com.bsoft.cdcconfig.datasource.entity.DataSource;
import com.bsoft.cdcconfig.datasource.mapper.DataSourceMapper;
import com.bsoft.cdcconfig.largescreen.stats.entity.CumulativeOverviewEntity;
import com.bsoft.cdcconfig.largescreen.stats.entity.DailyOverviewEntity;
import com.bsoft.cdcconfig.largescreen.stats.entity.DataSubscribeEntity;
import com.bsoft.cdcconfig.largescreen.stats.mapper.DataSubscribeMapper;
import com.bsoft.cdcconfig.largescreen.stats.mapper.LargeScreenMapper;
import com.bsoft.cdcconfig.largescreen.stats.service.impl.LargeScreenServiceImpl;
import com.bsoft.cdcconfig.largescreen.stats.vo.DailyTrendVO;
import com.bsoft.cdcconfig.largescreen.stats.vo.DashboardVO;
import com.bsoft.cdcconfig.largescreen.stats.vo.HourlyTrendVO;
import com.bsoft.cdcconfig.largescreen.stats.vo.TopItemVO;
import com.bsoft.cdcconfig.largescreen.stats.vo.Top10VO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LargeScreenServiceTest {

    @Mock
    private LargeScreenMapper largeScreenMapper;
    @Mock
    private DataSubscribeMapper dataSubscribeMapper;
    @Mock
    private DataSourceMapper dataSourceMapper;

    private LargeScreenService service;
    private static final String TC = "LARGE_SCREEN_KAFKA_STATS";
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private static final DashboardReadOnlySnapshot PASSTHROUGH = new DashboardReadOnlySnapshot() {
        @Override
        public <T> T execute(java.util.function.Supplier<T> work) {
            return work.get();
        }
    };

    @BeforeEach
    void setUp() {
        service = new LargeScreenServiceImpl(largeScreenMapper, dataSubscribeMapper, dataSourceMapper,
                PASSTHROUGH);
    }

    private void mockBase() {
        lenient().when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(null);
        lenient().when(largeScreenMapper.selectDailyOverview(eq(TC), any(Date.class))).thenReturn(null);
        lenient().when(largeScreenMapper.selectDailyRange(eq(TC), any(Date.class), any(Date.class)))
                .thenReturn(Collections.emptyList());
        lenient().when(largeScreenMapper.selectHourlyOverviewRange(eq(TC), any(java.util.Date.class),
                any(java.util.Date.class))).thenReturn(Collections.emptyList());
        lenient().when(largeScreenMapper.selectActiveClientDataSources()).thenReturn(Collections.emptyList());
        lenient().when(largeScreenMapper.selectEnabledSourceDataSources()).thenReturn(Collections.emptyList());
        lenient().when(largeScreenMapper.selectTargetDataSources()).thenReturn(Collections.emptyList());
        lenient().when(largeScreenMapper.selectDimCumulativeByType(anyString(), anyString()))
                .thenReturn(Collections.emptyList());
        lenient().when(largeScreenMapper.selectDimDailyByType(anyString(), anyString(), any(Date.class)))
                .thenReturn(Collections.emptyList());
        lenient().when(largeScreenMapper.selectTop10SourceDatabases(TC)).thenReturn(Collections.emptyList());
        lenient().when(largeScreenMapper.selectTop10TargetDatabases(TC)).thenReturn(Collections.emptyList());
        lenient().when(dataSubscribeMapper.selectList(any())).thenReturn(Collections.emptyList());
    }

    // ============================================================
    // 任务编码与空快照
    // ============================================================

    @Test
    void usesKafkaTaskCodeAndTitle() {
        mockBase();
        service.getDashboard();
        // 所有统计查询以 LARGE_SCREEN_KAFKA_STATS 读取，不读旧任务
        verify(largeScreenMapper).selectCumulativeOverview(TC);
        assertEquals("镜像数据采集统计", service.getDashboard().getTitle());
    }

    @Test
    void emptySnapshotReturnsZerosAndEmptyLists() {
        mockBase();
        DashboardVO vo = service.getDashboard();

        assertEquals("EMPTY", vo.getDataStatus());
        assertNull(vo.getDataUpdateTime());
        assertEquals(0L, vo.getCoreMetrics().getTodaySync());
        assertEquals(0L, vo.getCoreMetrics().getCumulativeSync());
        assertEquals(BigDecimal.ZERO.setScale(2), vo.getCoreMetrics().getTodaySuccessRate());
        assertEquals(0, vo.getTodayErrorInstitutionCount().intValue());
        assertNotNull(vo.getTodaySourceDatabases());
        assertTrue(vo.getTodaySourceDatabases().isEmpty());
        assertNotNull(vo.getTodayTargetDatabases());
        assertTrue(vo.getTodayTargetDatabases().isEmpty());
        assertEquals(7, vo.getSevenDayTrend().size());
        assertEquals(24, vo.getTodayHourlyTrend().size());
        assertNotNull(vo.getTop());
        assertTrue(vo.getTop().getSourceDatabases().isEmpty());
        assertTrue(vo.getTop().getTargetDatabases().isEmpty());
        assertNotNull(vo.getOrgDetails());
        assertNotNull(vo.getDataFlows());
    }

    @Test
    void reservesNoTablesRanking() {
        // 响应契约不再包含 top.tables：Top10VO 无 tables 字段/访问器
        Set<String> methodNames = new HashSet<>();
        for (Method m : Top10VO.class.getDeclaredMethods()) {
            methodNames.add(m.getName());
        }
        assertFalse(methodNames.contains("getTables"));
        assertFalse(methodNames.contains("setTables"));
        assertFalse(Arrays.stream(Top10VO.class.getDeclaredFields())
                .anyMatch(f -> f.getName().equals("tables")));
    }

    // ============================================================
    // 统计更新时间 = 最近一批成功写入汇总结果的时间（累计概览 UPDATE_TIME）
    // ============================================================

    @Test
    void dataUpdateTimeFromCumulativeOnly() {
        mockBase();
        java.util.Date t = new java.util.Date(1700000000000L);
        CumulativeOverviewEntity cum = entity(100L, 99L, 1L);
        cum.setUpdateTime(t);
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(cum);

        String expected = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(t);
        assertEquals(expected, service.getDashboard().getDataUpdateTime());
    }

    @Test
    void dataUpdateTimeNullWhenCumulativeMissingEvenIfDailyHasTime() {
        mockBase();
        DailyOverviewEntity today = daily(10L, 9L, 1L);
        today.setUpdateTime(new java.util.Date(1700000000000L));
        when(largeScreenMapper.selectDailyOverview(eq(TC), any(Date.class))).thenReturn(today);

        assertNull(service.getDashboard().getDataUpdateTime());
    }

    // ============================================================
    // dataStatus（EMPTY / PARTIAL，READY 保留不返回）
    // ============================================================

    @Test
    void dataStatusPartialWhenCumulativeHasData() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1000L, 990L, 10L));
        assertEquals("PARTIAL", service.getDashboard().getDataStatus());
    }

    @Test
    void dataStatusEmptyWhenTotalCountZero() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(0L, 0L, 0L));
        assertEquals("EMPTY", service.getDashboard().getDataStatus());
    }

    @Test
    void dataStatusNeverReady() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(10000L, 9990L, 10L));
        assertNotEquals("READY", service.getDashboard().getDataStatus());
    }

    // ============================================================
    // 核心指标与成功率
    // ============================================================

    @Test
    void coreMetricsFromDailyAndCumulative() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(500L, 500L, 0L));
        when(largeScreenMapper.selectDailyOverview(eq(TC), any(Date.class)))
                .thenReturn(daily(100L, 80L, 20L));

        DashboardVO vo = service.getDashboard();
        assertEquals(100L, vo.getCoreMetrics().getTodaySync());
        assertEquals(80L, vo.getCoreMetrics().getTodaySuccess());
        assertEquals(20L, vo.getCoreMetrics().getTodayError());
        assertEquals(new BigDecimal("80.00"), vo.getCoreMetrics().getTodaySuccessRate());
        assertEquals(500L, vo.getCoreMetrics().getCumulativeSync());
        assertEquals(80L, vo.getTodayRatio().getSuccessCount());
        assertEquals(20L, vo.getTodayRatio().getErrorCount());
        assertEquals(500L, vo.getCumulativeRatio().getSuccessCount());
    }

    @Test
    void successRateRoundingToTwoDecimals() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(997L, 997L, 0L));
        when(largeScreenMapper.selectDailyOverview(eq(TC), any(Date.class)))
                .thenReturn(daily(199L, 197L, 2L));
        assertEquals(new BigDecimal("98.99"),
                service.getDashboard().getCoreMetrics().getTodaySuccessRate());
    }

    // ============================================================
    // 今日源库全量列表（配置清单 + 当日计数，缺行补 0）
    // ============================================================

    @Test
    void todaySourceDatabasesBuiltFromConfigWithZeroFillAndRanking() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(900L, 880L, 20L));
        when(largeScreenMapper.selectEnabledSourceDataSources()).thenReturn(Arrays.asList(
                enabledSource("S1", "Org-A"),
                enabledSource("S2", "Org-B"),
                enabledSource("S3", "Org-C")));
        when(largeScreenMapper.selectDimDailyByType(eq(TC), eq("SOURCE_DATA_SOURCE"), any(Date.class)))
                .thenReturn(Arrays.asList(
                        dimRow("S1", 50L, 5L),
                        dimRow("S2", 50L, 0L)));

        DashboardVO vo = service.getDashboard();
        List<TopItemVO> list = vo.getTodaySourceDatabases();
        assertEquals(3, list.size());
        // 总量降序，同量按 ID 升序：S1=55, S2=50, S3=0
        assertEquals("S1", list.get(0).getKey());
        assertEquals(1, list.get(0).getRank().intValue());
        assertEquals("Org-A", list.get(0).getName());
        assertEquals(55L, list.get(0).getTotalCount());
        assertEquals("S2", list.get(1).getKey());
        assertEquals(50L, list.get(1).getTotalCount());
        // S3 无统计行补齐 0
        assertEquals("S3", list.get(2).getKey());
        assertEquals(0L, list.get(2).getSuccessCount());
        assertEquals(0L, list.get(2).getErrorCount());
        assertEquals(0L, list.get(2).getTotalCount());
        // 附带：接入机构数与目标数量口径（S1/S2/S3 三家源机构）
        assertEquals(3, vo.getCoverageStats().getInstitutionCount().intValue());
        assertEquals(0, vo.getCoverageStats().getTargetDbCount().intValue());
    }

    @Test
    void todaySourceNameFallsBackToIdWhenOrgMissing() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1L, 1L, 0L));
        when(largeScreenMapper.selectEnabledSourceDataSources())
                .thenReturn(Collections.singletonList(enabledSource("S1", null)));

        List<TopItemVO> list = service.getDashboard().getTodaySourceDatabases();
        assertEquals(1, list.size());
        assertEquals("S1", list.get(0).getName());
    }

    @Test
    void todayErrorInstitutionCountCountsRowsWithError() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(900L, 880L, 20L));
        when(largeScreenMapper.selectEnabledSourceDataSources()).thenReturn(Arrays.asList(
                enabledSource("S1", "Org-A"),
                enabledSource("S2", "Org-B"),
                enabledSource("S3", "Org-C")));
        when(largeScreenMapper.selectDimDailyByType(eq(TC), eq("SOURCE_DATA_SOURCE"), any(Date.class)))
                .thenReturn(Arrays.asList(
                        dimRow("S1", 10L, 2L),
                        dimRow("S2", 5L, 0L),
                        dimRow("S3", 1L, 1L)));

        // S1 与 S3 出错 → 2 家
        assertEquals(2, service.getDashboard().getTodayErrorInstitutionCount().intValue());
    }

    @Test
    void configRemovedSourceStillCountsGlobally() {
        // 已移出启用配置的源库日志仍计入全局今日总量，但不进入接入清单
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(500L, 490L, 10L));
        when(largeScreenMapper.selectDailyOverview(eq(TC), any(Date.class)))
                .thenReturn(daily(30L, 28L, 2L));
        when(largeScreenMapper.selectEnabledSourceDataSources())
                .thenReturn(Collections.singletonList(enabledSource("S1", "Org-A")));
        when(largeScreenMapper.selectDimDailyByType(eq(TC), eq("SOURCE_DATA_SOURCE"), any(Date.class)))
                .thenReturn(Arrays.asList(
                        dimRow("S1", 20L, 0L),
                        dimRow("S-REMOVED", 8L, 2L)));

        DashboardVO vo = service.getDashboard();
        assertEquals(30L, vo.getCoreMetrics().getTodaySync());
        assertEquals(1, vo.getTodaySourceDatabases().size());
        assertEquals("S1", vo.getTodaySourceDatabases().get(0).getKey());
        // 被移除的 S-REMOVED 虽在今日维度里，但不计入接入机构与出错机构
        assertEquals(1, vo.getCoverageStats().getInstitutionCount().intValue());
        assertEquals(0, vo.getTodayErrorInstitutionCount().intValue());
    }

    @Test
    void enabledSourceWithoutBoundProbeStillListed() {
        // 活跃启用源库即使没有绑定任何启用探针，也进入接入机构清单
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1L, 1L, 0L));
        when(largeScreenMapper.selectEnabledSourceDataSources()).thenReturn(Arrays.asList(
                enabledSource("S1", "Org-A"),
                enabledSource("S9", "Org-NoProbe")));
        when(largeScreenMapper.selectActiveClientDataSources())
                .thenReturn(Collections.singletonList(client("C1", "S1")));
        when(dataSourceMapper.selectBatchIds(anyCollection()))
                .thenReturn(Collections.singletonList(source("S1", "Org-A")));

        DashboardVO vo = service.getDashboard();
        // 接入清单按启用 SOURCE 行驶，与探针绑定无关
        assertEquals(2, vo.getTodaySourceDatabases().size());
        assertEquals(2, vo.getCoverageStats().getInstitutionCount().intValue());
        // 探针数、兼容字段 sourceDbCount 仍按旧探针关联口径
        assertEquals(1, vo.getCoverageStats().getClientCount().intValue());
        assertEquals(1, vo.getCoverageStats().getSourceDbCount().intValue());
    }

    @Test
    void disabledAndNonSourceExcludedFromInstitutionList() {
        // 停用源库/非 SOURCE 由 SQL 过滤，不在启用清单返回；即便今日维度有记录也不计入机构
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1L, 1L, 0L));
        when(largeScreenMapper.selectEnabledSourceDataSources())
                .thenReturn(Collections.singletonList(enabledSource("S1", "Org-A")));
        when(largeScreenMapper.selectDimDailyByType(eq(TC), eq("SOURCE_DATA_SOURCE"), any(Date.class)))
                .thenReturn(Arrays.asList(
                        dimRow("S1", 5L, 0L),
                        dimRow("S-DISABLED", 3L, 1L),
                        dimRow("T-NONSOURCE", 2L, 0L)));

        DashboardVO vo = service.getDashboard();
        assertEquals(1, vo.getTodaySourceDatabases().size());
        assertEquals("S1", vo.getTodaySourceDatabases().get(0).getKey());
        assertEquals(1, vo.getCoverageStats().getInstitutionCount().intValue());
        assertEquals(0, vo.getTodayErrorInstitutionCount().intValue());
    }

    @Test
    void enabledSourceQueryFiltersActiveSourceCaseInsensitive() {
        // 回归保护：启用 SOURCE 查询必须按 FG_ACTIVE='1' + UPPER(category)='SOURCE' 过滤
        String sql;
        try {
            sql = LargeScreenMapper.class
                    .getMethod("selectEnabledSourceDataSources")
                    .getAnnotation(org.apache.ibatis.annotations.Select.class).value()[0];
        } catch (NoSuchMethodException e) {
            throw new AssertionError("selectEnabledSourceDataSources 缺失", e);
        }
        String upper = sql.toUpperCase().replaceAll("\\s+", " ");
        assertTrue(upper.contains("FG_ACTIVE = '1'"), sql);
        assertTrue(upper.contains("UPPER(DATA_SOURCE_CATEGORY) = 'SOURCE'"), sql);
        assertTrue(upper.contains("CDC_DATA_SOURCE"), sql);
    }

    // ============================================================
    // 今日目标库全量列表（独立读取 target，含停用/未订阅/零流量）
    // ============================================================

    @Test
    void todayTargetDatabasesIndependentEvenWithoutActiveProbes() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(0L, 0L, 0L));
        // 无启用探针
        when(largeScreenMapper.selectActiveClientDataSources()).thenReturn(Collections.emptyList());
        List<Map<String, Object>> targets = new ArrayList<>();
        targets.add(targetRow("T1", "Target-1"));
        targets.add(targetRow("T2", "Target-2"));
        targets.add(targetRow("T3", "Target-3"));
        targets.add(targetRow("T4", "Target-4"));
        targets.add(targetRow("T5", "Target-5"));
        when(largeScreenMapper.selectTargetDataSources()).thenReturn(targets);
        when(largeScreenMapper.selectDimDailyByType(eq(TC), eq("TARGET_DB"), any(Date.class)))
                .thenReturn(Arrays.asList(dimRow("T1", 9L, 1L)));

        DashboardVO vo = service.getDashboard();
        assertEquals(5, vo.getTodayTargetDatabases().size());
        assertEquals(5, vo.getCoverageStats().getTargetDbCount().intValue());
        assertEquals(0, vo.getCoverageStats().getInstitutionCount().intValue());
        assertTrue(vo.getTodaySourceDatabases().isEmpty());
        // 有统计行的 T1 计入，其余补 0
        TopItemVO t1 = findByKey(vo.getTodayTargetDatabases(), "T1");
        assertEquals(10L, t1.getTotalCount());
        TopItemVO t2 = findByKey(vo.getTodayTargetDatabases(), "T2");
        assertEquals(0L, t2.getSuccessCount());
        assertEquals(0L, t2.getErrorCount());
        assertEquals(0L, t2.getTotalCount());
        assertEquals("Target-1", t1.getName());
    }

    @Test
    void todayTargetNameUsesOrgInsteadOfName() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1L, 1L, 0L));
        Map<String, Object> row = targetRow("T1", "ORG-1");
        row.put("DATA_SOURCE_NAME", "NAME-1");
        when(largeScreenMapper.selectTargetDataSources())
                .thenReturn(Collections.singletonList(row));

        TopItemVO item = service.getDashboard().getTodayTargetDatabases().get(0);
        assertEquals("T1", item.getKey());
        assertEquals("ORG-1", item.getName());
    }

    @Test
    void todayTargetNameFallsBackToIdWhenOrgMissingOrBlank() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1L, 1L, 0L));
        List<Map<String, Object>> targets = new ArrayList<>();
        Map<String, Object> nullOrg = targetRow("T-null", null);
        nullOrg.put("DATA_SOURCE_NAME", "Name-null");
        Map<String, Object> emptyOrg = targetRow("T-empty", "");
        emptyOrg.put("DATA_SOURCE_NAME", "Name-empty");
        Map<String, Object> blankOrg = targetRow("T-blank", "   ");
        blankOrg.put("DATA_SOURCE_NAME", "Name-blank");
        targets.add(nullOrg);
        targets.add(emptyOrg);
        targets.add(blankOrg);
        when(largeScreenMapper.selectTargetDataSources()).thenReturn(targets);

        DashboardVO vo = service.getDashboard();
        assertEquals(3, vo.getTodayTargetDatabases().size());
        assertEquals("T-null", findByKey(vo.getTodayTargetDatabases(), "T-null").getName());
        assertEquals("T-empty", findByKey(vo.getTodayTargetDatabases(), "T-empty").getName());
        assertEquals("T-blank", findByKey(vo.getTodayTargetDatabases(), "T-blank").getName());
    }

    @Test
    void todayTargetSameOrgDifferentIdsStaySeparateWithStableOrderAndStats() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1L, 1L, 0L));
        List<Map<String, Object>> targets = new ArrayList<>();
        targets.add(targetRow("T-B", "共享ORG"));
        targets.add(targetRow("T-A", "共享ORG"));
        targets.add(targetRow("T-C", "零值库"));
        when(largeScreenMapper.selectTargetDataSources()).thenReturn(targets);
        when(largeScreenMapper.selectDimDailyByType(eq(TC), eq("TARGET_DB"), any(Date.class)))
                .thenReturn(Arrays.asList(
                        dimRow("T-B", 4L, 0L),
                        dimRow("T-A", 3L, 1L),
                        dimRow("T-C", 0L, 0L)));

        DashboardVO vo = service.getDashboard();
        List<TopItemVO> items = vo.getTodayTargetDatabases();
        assertEquals(3, items.size());
        assertEquals(3, vo.getCoverageStats().getTargetDbCount().intValue());
        // 同总量 4：T-A 与 T-B 按 ID 升序排列，排名连续；同名 ORG 不合并
        assertEquals("T-A", items.get(0).getKey());
        assertEquals(1, items.get(0).getRank().intValue());
        assertEquals("共享ORG", items.get(0).getName());
        assertEquals(3L, items.get(0).getSuccessCount());
        assertEquals(1L, items.get(0).getErrorCount());
        assertEquals(4L, items.get(0).getTotalCount());

        assertEquals("T-B", items.get(1).getKey());
        assertEquals(2, items.get(1).getRank().intValue());
        assertEquals("共享ORG", items.get(1).getName());
        assertEquals(4L, items.get(1).getSuccessCount());
        assertEquals(0L, items.get(1).getErrorCount());
        assertEquals(4L, items.get(1).getTotalCount());

        assertEquals("T-C", items.get(2).getKey());
        assertEquals(3, items.get(2).getRank().intValue());
        assertEquals("零值库", items.get(2).getName());
        assertEquals(0L, items.get(2).getTotalCount());
    }

    // ============================================================
    // 累计 Top 10：保留源库/目标库累计排名
    // ============================================================

    @Test
    void cumulativeTopKeepsSourceAndTargetOnly() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1000L, 990L, 10L));
        when(largeScreenMapper.selectTop10SourceDatabases(TC))
                .thenReturn(Collections.singletonList(dimRow("S1", 500L, 5L)));
        when(largeScreenMapper.selectTop10TargetDatabases(TC))
                .thenReturn(Collections.singletonList(dimRow("T1", 300L, 3L)));
        when(dataSourceMapper.selectBatchIds(anyCollection())).thenReturn(Arrays.asList(
                sourceWithName("S1", "src-db"),
                sourceWithName("T1", "tgt-db")));

        Top10VO top = service.getDashboard().getTop();
        assertEquals(1, top.getSourceDatabases().size());
        assertEquals("src-db", top.getSourceDatabases().get(0).getName());
        assertEquals(505L, top.getSourceDatabases().get(0).getTotalCount());
        assertEquals(1, top.getTargetDatabases().size());
        assertEquals("tgt-db", top.getTargetDatabases().get(0).getName());
    }

    @Test
    void cumulativeTopNameStillUsesDataSourceNameNotOrg() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1000L, 990L, 10L));
        when(largeScreenMapper.selectTop10TargetDatabases(TC))
                .thenReturn(Collections.singletonList(dimRow("T1", 300L, 3L)));
        DataSource d = sourceWithName("T1", "name-db");
        d.setDataSourceOrg("org-db");
        when(dataSourceMapper.selectBatchIds(anyCollection()))
                .thenReturn(Collections.singletonList(d));

        Top10VO top = service.getDashboard().getTop();
        assertEquals("name-db", top.getTargetDatabases().get(0).getName());
    }

    @Test
    void cumulativeTopNameFallsBackToDimValueWhenConfigMissing() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1000L, 990L, 10L));
        when(largeScreenMapper.selectTop10SourceDatabases(TC))
                .thenReturn(Collections.singletonList(dimRow("S1", 500L, 5L)));
        when(largeScreenMapper.selectTop10TargetDatabases(TC))
                .thenReturn(Collections.singletonList(dimRow("T1", 300L, 3L)));
        // S1 配置存在但名称空；T1 配置缺失 → 均回退维度 ID
        when(dataSourceMapper.selectBatchIds(anyCollection()))
                .thenReturn(Collections.singletonList(sourceWithName("S1", "")));

        Top10VO top = service.getDashboard().getTop();
        assertEquals("S1", top.getSourceDatabases().get(0).getName());
        assertEquals("T1", top.getTargetDatabases().get(0).getName());
    }

    // ============================================================
    // 7 日趋势
    // ============================================================

    @Test
    void sevenDayTrendSevenPointsAscendingEndingToday() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1L, 1L, 0L));

        List<DailyTrendVO> trend = service.getDashboard().getSevenDayTrend();
        assertEquals(7, trend.size());
        for (int i = 1; i < 7; i++) {
            assertTrue(trend.get(i).getDate().compareTo(trend.get(i - 1).getDate()) > 0);
        }
        assertEquals(LocalDate.now(ZONE).toString(), trend.get(6).getDate());
    }

    @Test
    void sevenDayTrendMissingDaysFillZero() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(100L, 99L, 1L));
        LocalDate today = LocalDate.now(ZONE);
        when(largeScreenMapper.selectDailyRange(eq(TC), any(Date.class), any(Date.class)))
                .thenReturn(Collections.singletonList(
                        dailyForDate(Date.valueOf(today.minusDays(3)), 50L, 50L, 0L)));

        long nonZero = service.getDashboard().getSevenDayTrend().stream()
                .filter(d -> d.getCount() > 0).count();
        assertEquals(1, nonZero);
    }

    // ============================================================
    // 今日分时趋势
    // ============================================================

    @Test
    void hourlyTrendHas24PointsWithSingleCurrentAndFutureNull() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1L, 1L, 0L));

        List<HourlyTrendVO> trend = service.getDashboard().getTodayHourlyTrend();
        assertEquals(24, trend.size());
        int currentCount = 0;
        int currentIdx = -1;
        for (int i = 0; i < 24; i++) {
            assertEquals(i, trend.get(i).getHour().intValue());
            if (Boolean.TRUE.equals(trend.get(i).getCurrent())) {
                currentCount++;
                currentIdx = i;
            }
        }
        assertEquals(1, currentCount);
        for (int i = 0; i < 24; i++) {
            if (i <= currentIdx) {
                assertNotNull(trend.get(i).getCount(), "过去/当前小时应补 0，不返回 null");
                assertEquals(0L, trend.get(i).getCount());
            } else {
                assertNull(trend.get(i).getCount(), "未来小时应为 null");
                assertFalse(trend.get(i).getCurrent());
            }
        }
    }

    @Test
    void hourlyTrendMapsCountsByHour() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1L, 1L, 0L));
        Map<String, Object> hourZero = new HashMap<>();
        hourZero.put("STAT_HOUR_TEXT", "00");
        hourZero.put("TOTAL_COUNT", 5L);
        when(largeScreenMapper.selectHourlyOverviewRange(eq(TC),
                any(java.util.Date.class), any(java.util.Date.class)))
                .thenReturn(Collections.singletonList(hourZero));

        List<HourlyTrendVO> trend = service.getDashboard().getTodayHourlyTrend();
        // hour 0 一定不晚于当前小时，应映射为 5
        assertEquals(5L, trend.get(0).getCount());
    }

    // ============================================================
    // 快照调用与异常传播
    // ============================================================

    @Test
    void snapshotInvokedExactlyOncePerRequest() {
        AtomicInteger calls = new AtomicInteger();
        DashboardReadOnlySnapshot counting = new DashboardReadOnlySnapshot() {
            @Override
            public <T> T execute(java.util.function.Supplier<T> work) {
                calls.incrementAndGet();
                return work.get();
            }
        };
        LargeScreenService countingService = new LargeScreenServiceImpl(largeScreenMapper,
                dataSubscribeMapper, dataSourceMapper, counting);
        mockBase();

        countingService.getDashboard();
        assertEquals(1, calls.get());
    }

    @Test
    void queryExceptionPropagates() {
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenThrow(new RuntimeException("db down"));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.getDashboard());
        assertEquals("db down", ex.getMessage());
    }

    // ============================================================
    // 覆盖规模口径（源库按 ID 去重，订阅表在源库范围内去重）
    // ============================================================

    @Test
    void coverageCountsDedupByDataSourceId() {
        mockBase();
        when(largeScreenMapper.selectCumulativeOverview(TC)).thenReturn(entity(1L, 1L, 0L));
        // 启用探针同时引用 source 与非 source 数据源（T9 为 target）
        when(largeScreenMapper.selectActiveClientDataSources())
                .thenReturn(Arrays.asList(client("C1", "S1,S2,T9"), client("C2", "S1")));
        when(largeScreenMapper.selectEnabledSourceDataSources()).thenReturn(Arrays.asList(
                enabledSource("S1", "Org-A"),
                enabledSource("S2", "Org-A")));
        when(dataSourceMapper.selectBatchIds(anyCollection())).thenReturn(Arrays.asList(
                source("S1", "Org-A"),
                source("S2", "Org-A"),
                nonSource("T9", "target")));
        when(dataSubscribeMapper.selectList(any())).thenReturn(Arrays.asList(
                sub("S1", "table_a"),
                sub("S1", "table_a"),
                sub("S2", "table_b")));

        DashboardVO vo = service.getDashboard();
        // 同名不同 ID（S1/S2 同为 Org-A）仍按 ID 去重为 2 家/2 库；订阅表去重为 2
        assertEquals(2, vo.getCoverageStats().getClientCount().intValue());
        assertEquals(2, vo.getCoverageStats().getInstitutionCount().intValue());
        assertEquals(2, vo.getCoverageStats().getSourceDbCount().intValue());
        assertEquals(2, vo.getCoverageStats().getSubscribeTableCount().intValue());
        // 非 source 类 T9 不得进入今日源库清单
        assertFalse(vo.getTodaySourceDatabases().stream()
                        .anyMatch(i -> "T9".equals(i.getKey())),
                "非 source 类数据源不得进入今日源库清单");
        assertEquals(2, vo.getTodaySourceDatabases().size());
    }

    // ============================================================
    // helpers
    // ============================================================

    private CumulativeOverviewEntity entity(long total, long success, long error) {
        CumulativeOverviewEntity e = new CumulativeOverviewEntity();
        e.setTotalCount(total);
        e.setSuccessCount(success);
        e.setErrorCount(error);
        return e;
    }

    private DailyOverviewEntity daily(long total, long success, long error) {
        DailyOverviewEntity e = new DailyOverviewEntity();
        e.setTotalCount(total);
        e.setSuccessCount(success);
        e.setErrorCount(error);
        e.setStatDate(new java.util.Date());
        return e;
    }

    private DailyOverviewEntity dailyForDate(Date d, long total, long success, long error) {
        DailyOverviewEntity e = new DailyOverviewEntity();
        e.setTotalCount(total);
        e.setSuccessCount(success);
        e.setErrorCount(error);
        e.setStatDate(d);
        return e;
    }

    private Map<String, Object> dimRow(String dv, long success, long error) {
        Map<String, Object> row = new HashMap<>();
        row.put("DIM_VALUE", dv);
        row.put("SUCCESS_COUNT", success);
        row.put("ERROR_COUNT", error);
        row.put("TOTAL_COUNT", success + error);
        return row;
    }

    private Map<String, Object> client(String clientId, String dataSourceIds) {
        Map<String, Object> c = new HashMap<>();
        c.put("CLIENT_ID", clientId);
        c.put("DATA_SOURCE_ID", dataSourceIds);
        return c;
    }

    private Map<String, Object> targetRow(String id, String org) {
        Map<String, Object> t = new HashMap<>();
        t.put("DATA_SOURCE_ID", id);
        t.put("DATA_SOURCE_ORG", org);
        return t;
    }

    private Map<String, Object> enabledSource(String id, String org) {
        Map<String, Object> s = new HashMap<>();
        s.put("DATA_SOURCE_ID", id);
        s.put("DATA_SOURCE_ORG", org);
        return s;
    }

    private DataSource source(String id, String org) {
        DataSource d = new DataSource();
        d.setDataSourceId(id);
        d.setDataSourceCategory("source");
        d.setDataSourceOrg(org);
        return d;
    }

    private DataSource nonSource(String id, String category) {
        DataSource d = new DataSource();
        d.setDataSourceId(id);
        d.setDataSourceCategory(category);
        return d;
    }

    private DataSource sourceWithName(String id, String name) {
        DataSource d = new DataSource();
        d.setDataSourceId(id);
        d.setDataSourceName(name);
        return d;
    }

    private DataSubscribeEntity sub(String fromIds, String tableClob) {
        DataSubscribeEntity s = new DataSubscribeEntity();
        s.setFgActive("1");
        s.setDataFromSourceId(fromIds);
        s.setDataSourceTable(tableClob);
        return s;
    }

    private TopItemVO findByKey(List<TopItemVO> items, String key) {
        return items.stream().filter(i -> key.equals(i.getKey())).findFirst()
                .orElseThrow(() -> new AssertionError("missing key " + key));
    }
}
