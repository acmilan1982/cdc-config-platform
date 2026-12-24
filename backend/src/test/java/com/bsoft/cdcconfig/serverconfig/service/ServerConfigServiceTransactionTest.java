package com.bsoft.cdcconfig.serverconfig.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.bsoft.cdcconfig.common.exception.BusinessException;
import com.bsoft.cdcconfig.serverconfig.dto.ServerConfigSaveItem;
import com.bsoft.cdcconfig.serverconfig.dto.ServerConfigSaveRequest;
import com.bsoft.cdcconfig.serverconfig.entity.CdcServer;
import com.bsoft.cdcconfig.serverconfig.entity.CdcServerConfig;
import com.bsoft.cdcconfig.serverconfig.entity.CdcServerConfigCategory;
import com.bsoft.cdcconfig.serverconfig.exception.ServerConfigErrorCode;
import com.bsoft.cdcconfig.serverconfig.mapper.CdcServerConfigCategoryMapper;
import com.bsoft.cdcconfig.serverconfig.mapper.CdcServerConfigMapper;
import com.bsoft.cdcconfig.serverconfig.mapper.CdcServerMapper;
import com.bsoft.cdcconfig.serverconfig.service.impl.ServerConfigServiceImpl;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 通过 Spring 事务代理与隔离的模拟事务管理器观察 save 的提交/回滚路径。
 * 本测试不连接真实 Oracle，数据库写仅在 mock 替身上发生（属于模拟验证）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ServerConfigServiceTransactionTest {

    @Mock
    private CdcServerMapper cdcServerMapper;

    @Mock
    private CdcServerConfigMapper cdcServerConfigMapper;

    @Mock
    private CdcServerConfigCategoryMapper cdcServerConfigCategoryMapper;

    private RecordingTransactionManager txManager;
    private ServerConfigService proxy;

    @BeforeAll
    static void initMybatisPlusLambdaCache() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        GlobalConfigUtils.setGlobalConfig(configuration, GlobalConfigUtils.defaults());
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), CdcServer.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), CdcServerConfig.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), CdcServerConfigCategory.class);
    }

    @BeforeEach
    void setUp() {
        txManager = new RecordingTransactionManager();
        ServerConfigServiceImpl target = new ServerConfigServiceImpl(
                cdcServerMapper, cdcServerConfigMapper, cdcServerConfigCategoryMapper);
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(
                txManager, new AnnotationTransactionAttributeSource()));
        proxy = (ServerConfigService) factory.getProxy();

        when(cdcServerMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Collections.singletonList(server("S1")));
    }

    private static CdcServer server(String id) {
        CdcServer s = new CdcServer();
        s.setServerId(id);
        return s;
    }

    private static CdcServerConfig record(String id, String key, String value, String editable,
                                          String controlType) {
        CdcServerConfig c = new CdcServerConfig();
        c.setIdServerConfig(id);
        c.setServerId("S1");
        c.setConfigKey(key);
        c.setConfigValue(value);
        c.setIsEditable(editable);
        c.setControlType(controlType);
        return c;
    }

    private static ServerConfigSaveRequest request(ServerConfigSaveItem... items) {
        return new ServerConfigSaveRequest(Arrays.asList(items));
    }

    private void stubSequentialUpdates(Integer... rowCounts) {
        Deque<Integer> queue = new ArrayDeque<>(Arrays.asList(rowCounts));
        when(cdcServerConfigMapper.update(any(), any(LambdaUpdateWrapper.class))).thenAnswer(invocation -> {
            txManager.events.add("update");
            return queue.isEmpty() ? 1 : queue.removeFirst();
        });
    }

    @Test
    void save_batchSuccess_commitsOnceAfterAllUpdates() {
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(record("C1", "auto-create-table", "true", "1", "SWITCH"));
        when(cdcServerConfigMapper.selectById("C2"))
                .thenReturn(record("C2", "snapshotBatchSize", "150", "1", "INTEGER"));
        stubSequentialUpdates(1, 1);

        proxy.save(request(new ServerConfigSaveItem("C1", "false"),
                new ServerConfigSaveItem("C2", "100")));

        assertEquals(1, txManager.begins);
        assertEquals(1, txManager.commits);
        assertEquals(0, txManager.rollbacks);
        assertEquals(Arrays.asList("begin", "update", "update", "commit"), txManager.events);
        verify(cdcServerConfigMapper, times(2)).update(any(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void save_laterItemValidationFailure_rollsBackAfterEarlierUpdate() {
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(record("C1", "auto-create-table", "true", "1", "SWITCH"));
        when(cdcServerConfigMapper.selectById("C2"))
                .thenReturn(record("C2", "snapshotBatchSize", "150", "1", "INTEGER"));
        stubSequentialUpdates(1);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> proxy.save(request(new ServerConfigSaveItem("C1", "false"),
                        new ServerConfigSaveItem("C2", "501"))));

        assertEquals(ServerConfigErrorCode.VALUE_FORMAT_INVALID, ex.getCode());
        assertEquals(1, txManager.begins);
        assertEquals(0, txManager.commits);
        assertEquals(1, txManager.rollbacks);
        assertEquals(Arrays.asList("begin", "update", "rollback"), txManager.events);
        verify(cdcServerConfigMapper, times(1)).update(any(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void save_laterItemZeroRows_rollsBackWholeBatch() {
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(record("C1", "auto-create-table", "true", "1", "SWITCH"));
        when(cdcServerConfigMapper.selectById("C2"))
                .thenReturn(record("C2", "auto-create-table", "false", "1", "SWITCH"));
        stubSequentialUpdates(1, 0);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> proxy.save(request(new ServerConfigSaveItem("C1", "false"),
                        new ServerConfigSaveItem("C2", "true"))));

        assertEquals(ServerConfigErrorCode.SAVE_FAILED, ex.getCode());
        assertEquals(1, txManager.begins);
        assertEquals(0, txManager.commits);
        assertEquals(1, txManager.rollbacks);
        assertEquals(Arrays.asList("begin", "update", "update", "rollback"), txManager.events);
        verify(cdcServerConfigMapper, times(2)).update(any(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void save_laterItemDbException_rollsBackAndWrapsInto50030() {
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(record("C1", "auto-create-table", "true", "1", "SWITCH"));
        when(cdcServerConfigMapper.selectById("C2"))
                .thenReturn(record("C2", "auto-create-table", "false", "1", "SWITCH"));
        when(cdcServerConfigMapper.update(any(), any(LambdaUpdateWrapper.class)))
                .thenAnswer(invocation -> {
                    txManager.events.add("update");
                    if (txManager.events.size() >= 3) {
                        throw new RuntimeException("ORA-00001 simulated");
                    }
                    return 1;
                });

        BusinessException ex = assertThrows(BusinessException.class,
                () -> proxy.save(request(new ServerConfigSaveItem("C1", "false"),
                        new ServerConfigSaveItem("C2", "true"))));

        assertEquals(ServerConfigErrorCode.SAVE_FAILED, ex.getCode());
        assertEquals(1, txManager.begins);
        assertEquals(0, txManager.commits);
        assertEquals(1, txManager.rollbacks);
        assertEquals(Arrays.asList("begin", "update", "update", "rollback"), txManager.events);
    }

    @Test
    void save_readonlyFailure_rollsBackWithoutAnyUpdate() {
        when(cdcServerConfigMapper.selectById("C1"))
                .thenReturn(record("C1", "auto-create-table", "true", "0", "SWITCH"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> proxy.save(request(new ServerConfigSaveItem("C1", "false"))));

        assertEquals(ServerConfigErrorCode.CONFIG_NOT_EDITABLE, ex.getCode());
        assertEquals(1, txManager.begins);
        assertEquals(0, txManager.commits);
        assertEquals(1, txManager.rollbacks);
        assertEquals(Arrays.asList("begin", "rollback"), txManager.events);
        verify(cdcServerConfigMapper, never()).update(any(), any());
    }

    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {

        private static final long serialVersionUID = 1L;

        final List<String> events = new ArrayList<>();
        int begins;
        int commits;
        int rollbacks;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            begins++;
            events.add("begin");
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commits++;
            events.add("commit");
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
            events.add("rollback");
        }
    }
}
