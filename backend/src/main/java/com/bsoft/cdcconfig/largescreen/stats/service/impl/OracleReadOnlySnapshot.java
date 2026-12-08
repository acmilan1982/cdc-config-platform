package com.bsoft.cdcconfig.largescreen.stats.service.impl;

import com.bsoft.cdcconfig.largescreen.stats.service.DashboardReadOnlySnapshot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * 以 {@code SET TRANSACTION READ ONLY} 建立 Oracle 事务级只读快照。
 *
 * <p>Oracle 要求 {@code SET TRANSACTION} 是该事务的首条语句，因此先执行它，再运行回调。
 * 事务由 Spring 绑定到当前线程；回调内的 JdbcTemplate 与 MyBatis 查询通过
 * {@code DataSourceUtils} 复用同一连接，从而读到同一快照。回调抛异常时事务模板回滚
 * 并将异常向上传播，由平台异常处理返回失败响应。</p>
 */
@Component
public class OracleReadOnlySnapshot implements DashboardReadOnlySnapshot {

    static final String SET_READ_ONLY = "SET TRANSACTION READ ONLY";

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;

    public OracleReadOnlySnapshot(JdbcTemplate jdbcTemplate,
                                  PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public <T> T execute(Supplier<T> work) {
        return transactionTemplate.execute(status -> {
            jdbcTemplate.execute(SET_READ_ONLY);
            return work.get();
        });
    }
}
