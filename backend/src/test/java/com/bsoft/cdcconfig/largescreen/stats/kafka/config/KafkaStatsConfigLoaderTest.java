package com.bsoft.cdcconfig.largescreen.stats.kafka.config;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.bsoft.cdcconfig.largescreen.stats.entity.StatsTaskConfigEntity;
import com.bsoft.cdcconfig.largescreen.stats.mapper.StatsTaskConfigMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KafkaStatsConfigLoaderTest {

    private final StatsTaskConfigMapper mapper = mock(StatsTaskConfigMapper.class);
    private final KafkaStatsConfigLoader loader = new KafkaStatsConfigLoader(mapper);

    private Logger loaderLogger;
    private ListAppender<ILoggingEvent> appender;
    private Level originalLevel;

    @BeforeEach
    void setUp() {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        loaderLogger = context.getLogger(KafkaStatsConfigLoader.class);
        originalLevel = loaderLogger.getLevel();
        appender = new ListAppender<>();
        appender.setContext(context);
        appender.start();
        loaderLogger.addAppender(appender);
        loaderLogger.setLevel(Level.INFO);
    }

    @AfterEach
    void tearDown() {
        loaderLogger.detachAppender(appender);
        appender.stop();
        loaderLogger.setLevel(originalLevel);
    }

    private StatsTaskConfigEntity row(Integer enabled, Integer batchSize,
                                      Integer flushIntervalSeconds) {
        StatsTaskConfigEntity e = new StatsTaskConfigEntity();
        e.setTaskCode(KafkaStatsConfigLoader.TASK_CODE);
        e.setEnabled(enabled);
        e.setBatchSize(batchSize);
        e.setFlushIntervalSeconds(flushIntervalSeconds);
        return e;
    }

    private List<ILoggingEvent> events(Level level) {
        List<ILoggingEvent> out = new ArrayList<>();
        for (ILoggingEvent event : appender.list) {
            if (event.getLevel() == level) {
                out.add(event);
            }
        }
        return out;
    }

    private List<String> formatted(List<ILoggingEvent> events) {
        List<String> messages = new ArrayList<>();
        for (ILoggingEvent event : events) {
            messages.add(event.getFormattedMessage());
        }
        return messages;
    }

    @Test
    void loadsEnabledTaskWithEffectiveValuesAndLogsInfo() {
        StatsTaskConfigEntity source = row(1, 500, 120);
        when(mapper.selectList(any())).thenReturn(Collections.singletonList(source));

        KafkaStatsTaskConfig config = loader.load();

        assertEquals(KafkaStatsConfigLoader.TASK_CODE, config.getTaskCode());
        assertTrue(config.isEnabled());
        assertEquals(500, config.getBatchSize());
        assertEquals(120, config.getFlushIntervalSeconds());
        assertTrue(events(Level.WARN).isEmpty(), formatted(events(Level.WARN)).toString());
        List<String> info = formatted(events(Level.INFO));
        assertTrue(info.stream().anyMatch(message -> message.contains(KafkaStatsConfigLoader.TASK_CODE)
                && message.contains("enabled=1")
                && message.contains("batchSize=500")
                && message.contains("flushIntervalSeconds=120")), info.toString());

        verify(mapper, never()).insert(any());
        verify(mapper, never()).updateById(any());
        assertEquals(500, source.getBatchSize());
        assertEquals(120, source.getFlushIntervalSeconds());
    }

    @Test
    void acceptsDisabledTask() {
        when(mapper.selectList(any())).thenReturn(
                Collections.singletonList(row(0, 500, 60)));
        KafkaStatsTaskConfig config = loader.load();
        assertFalse(config.isEnabled());
        assertEquals(500, config.getBatchSize());
        assertEquals(60, config.getFlushIntervalSeconds());
    }

    @Test
    void batchSizeFallbacksMatchApprovedBounds() {
        int[][] below = {{-1, 100}, {0, 100}, {1, 100}, {99, 100}};
        for (int[] item : below) {
            appender.list.clear();
            when(mapper.selectList(any())).thenReturn(Collections.singletonList(
                    row(1, item[0], 60)));
            KafkaStatsTaskConfig config = loader.load();
            assertEquals(100, config.getBatchSize(), "raw=" + item[0]);
            List<String> warns = formatted(events(Level.WARN));
            assertEquals(1, warns.size(), warns.toString());
            String warn = warns.get(0);
            assertTrue(warn.contains("BATCH_SIZE"), warn);
            assertTrue(warn.contains("original=" + item[0]), warn);
            assertTrue(warn.contains("100-10000"), warn);
            assertTrue(warn.contains("effective=100"), warn);
        }

        clearAndStub(row(1, null, 60));
        assertEquals(100, loader.load().getBatchSize());
        List<String> nullWarns = formatted(events(Level.WARN));
        assertEquals(1, nullWarns.size(), nullWarns.toString());
        assertTrue(nullWarns.get(0).contains("original=null"), nullWarns.get(0));
        assertTrue(nullWarns.get(0).contains("effective=100"), nullWarns.get(0));

        for (int unchanged : new int[]{100, 1000, 10000}) {
            clearAndStub(row(1, unchanged, 60));
            assertEquals(unchanged, loader.load().getBatchSize());
            assertTrue(events(Level.WARN).isEmpty(), formatted(events(Level.WARN)).toString());
        }

        int[][] above = {{10001, 10000}, {999999999, 10000}};
        for (int[] item : above) {
            clearAndStub(row(1, item[0], 60));
            assertEquals(10000, loader.load().getBatchSize(), "raw=" + item[0]);
            List<String> warns = formatted(events(Level.WARN));
            assertEquals(1, warns.size(), warns.toString());
            assertTrue(warns.get(0).contains("original=" + item[0]), warns.get(0));
            assertTrue(warns.get(0).contains("100-10000"), warns.get(0));
            assertTrue(warns.get(0).contains("effective=10000"), warns.get(0));
        }
    }

    @Test
    void flushIntervalFallbacksMatchApprovedBounds() {
        int[][] below = {{-1, 60}, {0, 60}, {9, 60}};
        for (int[] item : below) {
            clearAndStub(row(1, 500, item[0]));
            KafkaStatsTaskConfig config = loader.load();
            assertEquals(60, config.getFlushIntervalSeconds(), "raw=" + item[0]);
            List<String> warns = formatted(events(Level.WARN));
            assertEquals(1, warns.size(), warns.toString());
            String warn = warns.get(0);
            assertTrue(warn.contains("FLUSH_INTERVAL_SECONDS"), warn);
            assertTrue(warn.contains("original=" + item[0]), warn);
            assertTrue(warn.contains("10-3600"), warn);
            assertTrue(warn.contains("effective=60"), warn);
        }

        clearAndStub(row(1, 500, null));
        assertEquals(60, loader.load().getFlushIntervalSeconds());
        List<String> nullWarns = formatted(events(Level.WARN));
        assertEquals(1, nullWarns.size(), nullWarns.toString());
        assertTrue(nullWarns.get(0).contains("original=null"), nullWarns.get(0));
        assertTrue(nullWarns.get(0).contains("effective=60"), nullWarns.get(0));

        for (int unchanged : new int[]{10, 60, 3600}) {
            clearAndStub(row(1, 500, unchanged));
            assertEquals(unchanged, loader.load().getFlushIntervalSeconds());
            assertTrue(events(Level.WARN).isEmpty(), formatted(events(Level.WARN)).toString());
        }

        int[][] above = {{3601, 3600}, {999999999, 3600}};
        for (int[] item : above) {
            clearAndStub(row(1, 500, item[0]));
            assertEquals(3600, loader.load().getFlushIntervalSeconds(), "raw=" + item[0]);
            List<String> warns = formatted(events(Level.WARN));
            assertEquals(1, warns.size(), warns.toString());
            assertTrue(warns.get(0).contains("FLUSH_INTERVAL_SECONDS"), warns.get(0));
            assertTrue(warns.get(0).contains("original=" + item[0]), warns.get(0));
            assertTrue(warns.get(0).contains("10-3600"), warns.get(0));
            assertTrue(warns.get(0).contains("effective=3600"), warns.get(0));
        }
    }

    @Test
    void bothAdjustedFieldsWarnOnceEach() {
        clearAndStub(row(1, 999999999, null));
        KafkaStatsTaskConfig config = loader.load();
        assertEquals(10000, config.getBatchSize());
        assertEquals(60, config.getFlushIntervalSeconds());
        List<ILoggingEvent> warns = events(Level.WARN);
        assertEquals(2, warns.size(), formatted(warns).toString());
        String joined = String.join("\n", formatted(warns));
        assertTrue(joined.contains("BATCH_SIZE"), joined);
        assertTrue(joined.contains("FLUSH_INTERVAL_SECONDS"), joined);
    }

    @Test
    void missingRowFails() {
        when(mapper.selectList(any())).thenReturn(Collections.emptyList());
        KafkaStatsStartupException e = assertThrows(KafkaStatsStartupException.class, loader::load);
        assertTrue(e.getMessage().contains("缺少"));
    }

    @Test
    void duplicateRowsFail() {
        when(mapper.selectList(any())).thenReturn(
                Arrays.asList(row(1, 500, 60), row(1, 500, 60)));
        KafkaStatsStartupException e = assertThrows(KafkaStatsStartupException.class, loader::load);
        assertTrue(e.getMessage().contains("存在 2 条"));
    }

    @Test
    void nullEnabledFails() {
        when(mapper.selectList(any())).thenReturn(Collections.singletonList(row(null, 500, 60)));
        KafkaStatsStartupException e = assertThrows(KafkaStatsStartupException.class, loader::load);
        assertTrue(e.getMessage().contains("ENABLED 为空"));
    }

    @Test
    void invalidEnabledFails() {
        when(mapper.selectList(any())).thenReturn(Collections.singletonList(row(2, 500, 60)));
        KafkaStatsStartupException e = assertThrows(KafkaStatsStartupException.class, loader::load);
        assertTrue(e.getMessage().contains("ENABLED 非法"));
    }

    @Test
    void entityMapsEightTargetColumnsAndGeneratesSqlWithoutLegacyColumns() throws Exception {
        MapperBuilderAssistant assistant =
                new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, StatsTaskConfigEntity.class);
        TableInfo tableInfo = TableInfoHelper.getTableInfo(StatsTaskConfigEntity.class);
        assertEquals("CDC_STATS_TASK_CONFIG", tableInfo.getTableName());

        Set<String> columns = new HashSet<>();
        List<String> typeNames = new ArrayList<>();
        for (Field field : StatsTaskConfigEntity.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            columns.add(field.getName());
            typeNames.add(field.getName() + ":" + field.getType().getSimpleName());
        }
        Set<String> expected = new HashSet<>(Arrays.asList(
                "taskCode", "taskName", "enabled", "batchSize", "flushIntervalSeconds",
                "createTime", "updateTime", "updatedBy"));
        assertEquals(expected, columns);
        assertTrue(typeNames.contains("batchSize:Integer"), typeNames.toString());
        assertTrue(typeNames.contains("flushIntervalSeconds:Integer"), typeNames.toString());

        String sqlSelect = tableInfo.getAllSqlSelect();
        for (String column : Arrays.asList("TASK_CODE", "TASK_NAME", "ENABLED", "BATCH_SIZE",
                "FLUSH_INTERVAL_SECONDS", "CREATE_TIME", "UPDATE_TIME", "UPDATED_BY")) {
            assertTrue(sqlSelect.toUpperCase().contains(column), sqlSelect);
        }
        for (String legacy : Arrays.asList("STARTUP_DELAY_MINUTES", "SCHEDULE_INTERVAL_MINUTES",
                "SAFETY_DELAY_MINUTES", "MAX_BATCHES_PER_RUN", "MAX_RUN_DURATION_SECONDS")) {
            assertFalse(sqlSelect.toUpperCase().contains(legacy), sqlSelect);
            assertFalse(columns.contains(legacy));
        }
    }

    private void clearAndStub(StatsTaskConfigEntity entity) {
        appender.list.clear();
        when(mapper.selectList(any())).thenReturn(Collections.singletonList(entity));
    }
}
