package com.bsoft.cdcconfig.largescreen.stats.service;

import java.util.function.Supplier;

/**
 * 在同一个 Oracle 事务级只读快照内执行大屏查询。
 * 实现须保证回调内的所有查询复用同一事务连接，并在首个业务查询前建立快照。
 */
public interface DashboardReadOnlySnapshot {

    <T> T execute(Supplier<T> work);
}
