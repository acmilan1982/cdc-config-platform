package com.bsoft.cdcconfig.largescreen.stats.kafka;

import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestWatcher;
import org.opentest4j.TestAbortedException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 同一轮内的跨用例停止守卫：任一用例或前后置校验失败后保留首错，
 * 并在后续每个用例的执行/外部操作前中止，确保不再产生真实外部调用。
 * 不依赖用例排序或单个 @BeforeEach 的执行顺序。
 */
public class A03RunFailureGuard implements BeforeEachCallback, TestWatcher {

    private static final AtomicReference<Throwable> FIRST_FAILURE = new AtomicReference<>();
    private static final AtomicInteger BLOCKED_EXAMPLE_COUNT = new AtomicInteger();
    private static final AtomicInteger BLOCKED_OPERATION_COUNT = new AtomicInteger();
    private static final List<String> BLOCKED_EXAMPLE_NAMES =
            Collections.synchronizedList(new ArrayList<String>());

    public static void reset() {
        FIRST_FAILURE.set(null);
        BLOCKED_EXAMPLE_COUNT.set(0);
        BLOCKED_OPERATION_COUNT.set(0);
        BLOCKED_EXAMPLE_NAMES.clear();
    }

    public static void trip(Throwable failure) {
        if (failure == null) {
            return;
        }
        FIRST_FAILURE.compareAndSet(null, failure);
    }

    public static boolean hasFailed() {
        return FIRST_FAILURE.get() != null;
    }

    public static Throwable getFirstFailure() {
        return FIRST_FAILURE.get();
    }

    public static int getBlockedExampleCount() {
        return BLOCKED_EXAMPLE_COUNT.get();
    }

    public static int getBlockedOperationCount() {
        return BLOCKED_OPERATION_COUNT.get();
    }

    public static List<String> getBlockedExampleNames() {
        synchronized (BLOCKED_EXAMPLE_NAMES) {
            return Collections.unmodifiableList(new ArrayList<>(BLOCKED_EXAMPLE_NAMES));
        }
    }

    /**
     * 在任何可能产生真实外部调用或数据库/Kafka 访问的操作前调用。
     */
    public static void assertHealthy(String checkpoint) {
        Throwable first = FIRST_FAILURE.get();
        if (first != null) {
            BLOCKED_OPERATION_COUNT.incrementAndGet();
            throw new TestAbortedException("Blocked " + checkpoint
                    + " after earlier failure in this run: "
                    + first.getClass().getSimpleName());
        }
    }

    @Override
    public void beforeEach(ExtensionContext context) {
        Throwable first = FIRST_FAILURE.get();
        if (first != null) {
            BLOCKED_EXAMPLE_COUNT.incrementAndGet();
            BLOCKED_EXAMPLE_NAMES.add(displayName(context));
            throw new TestAbortedException("Skipped example after earlier failure in this run: "
                    + first.getClass().getSimpleName());
        }
    }

    @Override
    public void testFailed(ExtensionContext context, Throwable cause) {
        trip(cause);
    }

    @Override
    public void testAborted(ExtensionContext context, Throwable cause) {
        // 由本守卫触发的跳过不是新的失败
    }

    private static String displayName(ExtensionContext context) {
        if (context == null) {
            return "<unknown>";
        }
        String name = context.getDisplayName();
        return name == null || name.trim().isEmpty() ? "<unknown>" : name;
    }
}
