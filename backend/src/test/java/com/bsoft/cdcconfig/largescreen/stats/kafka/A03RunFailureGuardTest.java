package com.bsoft.cdcconfig.largescreen.stats.kafka;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.opentest4j.TestAbortedException;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * O2-A 第 3 项跨用例停止离线正反例：首错保留、失败后下一例外部调用为零、重置后恢复。
 */
class A03RunFailureGuardTest {

    private A03RunFailureGuard guard;

    @BeforeEach
    void setUp() {
        A03RunFailureGuard.reset();
        guard = new A03RunFailureGuard();
    }

    @AfterEach
    void tearDown() {
        A03RunFailureGuard.reset();
    }

    @Test
    void firstExampleRunsNormallyThenSecondIsBlockedWithZeroExternalCalls() {
        ExtensionContext firstContext = context("first-example");
        ExtensionContext secondContext = context("second-example");
        AtomicInteger externalCalls = new AtomicInteger();

        guard.beforeEach(firstContext);
        A03RunFailureGuard.assertHealthy("first");
        externalCalls.incrementAndGet();
        assertEquals(1, externalCalls.get());
        assertFalse(A03RunFailureGuard.hasFailed());

        AssertionError firstError = new AssertionError("first verification failed");
        guard.testFailed(firstContext, firstError);
        assertTrue(A03RunFailureGuard.hasFailed());
        assertSame(firstError, A03RunFailureGuard.getFirstFailure());

        guard.testFailed(firstContext, new RuntimeException("later wrapper"));
        assertSame(firstError, A03RunFailureGuard.getFirstFailure(),
                "first failure must be preserved");

        assertThrows(TestAbortedException.class, () -> guard.beforeEach(secondContext));
        guard.testAborted(secondContext, new TestAbortedException("blocked"));
        assertEquals(1, externalCalls.get(),
                "blocked example must perform zero external calls");
        assertEquals(1, A03RunFailureGuard.getBlockedExampleCount());
        assertEquals("second-example", A03RunFailureGuard.getBlockedExampleNames().get(0));
        assertSame(firstError, A03RunFailureGuard.getFirstFailure());
    }

    @Test
    void directCheckpointBlocksExternalOperationBeforeItRuns() {
        AtomicInteger externalCalls = new AtomicInteger();
        A03RunFailureGuard.trip(new IllegalStateException("earlier cleanup failure"));

        assertThrows(TestAbortedException.class, () -> {
            A03RunFailureGuard.assertHealthy("before-external-call");
            externalCalls.incrementAndGet();
        });
        assertEquals(0, externalCalls.get());
        assertEquals(1, A03RunFailureGuard.getBlockedOperationCount());

        assertThrows(TestAbortedException.class,
                () -> A03RunFailureGuard.assertHealthy("second-checkpoint"));
        assertEquals(0, externalCalls.get());
        assertEquals(2, A03RunFailureGuard.getBlockedOperationCount());
    }

    @Test
    void resetRestoresHealthyRunAndClearsCounters() {
        A03RunFailureGuard.trip(new AssertionError("old failure"));
        assertTrue(A03RunFailureGuard.hasFailed());
        A03RunFailureGuard.reset();
        assertFalse(A03RunFailureGuard.hasFailed());
        assertEquals(0, A03RunFailureGuard.getBlockedExampleCount());
        assertEquals(0, A03RunFailureGuard.getBlockedOperationCount());
        assertTrue(A03RunFailureGuard.getBlockedExampleNames().isEmpty());

        ExtensionContext context = context("fresh-example");
        guard.beforeEach(context);
        A03RunFailureGuard.assertHealthy("fresh");
        assertEquals(0, A03RunFailureGuard.getBlockedOperationCount());
    }

    private static ExtensionContext context(String displayName) {
        ExtensionContext context = mock(ExtensionContext.class);
        when(context.getDisplayName()).thenReturn(displayName);
        return context;
    }
}
