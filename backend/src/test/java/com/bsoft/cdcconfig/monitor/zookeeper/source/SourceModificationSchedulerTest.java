package com.bsoft.cdcconfig.monitor.zookeeper.source;

import com.bsoft.cdcconfig.monitor.zookeeper.config.SourceModificationProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SourceModificationSchedulerTest {

    private static final LocalDateTime FIXED_NOW = LocalDateTime.of(2026, 12, 29, 10, 0, 0);
    private static final String FIXED_TIME = "2026-12-29 10:00:00";

    private final List<SourceModificationScheduler> createdSchedulers = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (SourceModificationScheduler scheduler : createdSchedulers) {
            scheduler.shutdown();
        }
    }

    private static SourceTaskInput input(String sourceId, String tableCsv) {
        return new SourceTaskInput(sourceId, "ORACLE", "10.0.0.1", "1521", "orcl", "user1", "pwd1",
                Collections.singletonList(new SourceTaskInput.SubscriptionInput("SUB1", tableCsv)));
    }

    private SourceModificationScheduler newScheduler(SourceModificationTask task, int poolSize, int queueCapacity,
                                                     long shutdownAwaitMs) {
        SourceModificationProperties properties = new SourceModificationProperties();
        properties.setPoolSize(poolSize);
        properties.setQueueCapacity(queueCapacity);
        SourceModificationScheduler scheduler = new SourceModificationScheduler(
                task, properties, () -> FIXED_NOW, shutdownAwaitMs);
        createdSchedulers.add(scheduler);
        return scheduler;
    }

    private SourceModificationScheduler newSinglePoolScheduler(SourceModificationTask task) {
        return newScheduler(task, 1, 1, 100L);
    }

    private static void awaitTrue(String message, Condition condition) {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if (condition.check()) {
                return;
            }
            try {
                Thread.sleep(5L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("interrupted", e);
            }
        }
        throw new AssertionError("Condition not met within timeout: " + message);
    }

    private interface Condition {
        boolean check();
    }

    private static SourceModificationResult awaitResult(SourceModificationScheduler scheduler, String sourceId) {
        awaitTrue("result for " + sourceId, () -> scheduler.peekResult(sourceId) != null);
        return scheduler.peekResult(sourceId);
    }

    @Test
    void shouldReturnPendingOnColdStartAndDedupeConcurrentRequests() throws Exception {
        SourceModificationTask task = mock(SourceModificationTask.class);
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        when(task.execute(any(SourceTaskInput.class))).thenAnswer(invocation -> {
            started.countDown();
            release.await();
            return SourceModificationResult.success("2026-12-28 10:00:00", "E1");
        });
        SourceModificationScheduler scheduler = newSinglePoolScheduler(task);
        SourceTaskInput input = input("S1", "S1.HIS.T");

        SourceModificationResult first = scheduler.getOrSchedule(input);
        assertEquals(SourceModificationResult.STATUS_PENDING, first.getStatus());
        assertTrue(started.await(5, TimeUnit.SECONDS));

        SourceModificationResult second = scheduler.getOrSchedule(input);
        assertEquals(SourceModificationResult.STATUS_PENDING, second.getStatus());
        assertEquals(1L, scheduler.getDedupCount());
        assertTrue(scheduler.isOccupied("S1"));

        release.countDown();
        SourceModificationResult completed = awaitResult(scheduler, "S1");
        assertEquals(SourceModificationResult.STATUS_SUCCESS, completed.getStatus());
        assertEquals("2026-12-28 10:00:00", completed.getLatestModifiedTime());
        verify(task, times(1)).execute(any(SourceTaskInput.class));
    }

    @Test
    void shouldReturnPendingImmediatelyEvenWhenTaskCompletesFast() {
        SourceModificationTask task = mock(SourceModificationTask.class);
        when(task.execute(any(SourceTaskInput.class)))
                .thenReturn(SourceModificationResult.success("2026-12-28 10:00:00", "E1"));
        SourceModificationScheduler scheduler = newSinglePoolScheduler(task);

        SourceModificationResult result = scheduler.getOrSchedule(input("S1", "S1.HIS.T"));

        assertEquals(SourceModificationResult.STATUS_PENDING, result.getStatus());
        SourceModificationResult completed = awaitResult(scheduler, "S1");
        assertEquals(SourceModificationResult.STATUS_SUCCESS, completed.getStatus());
    }

    @Test
    void shouldReturnPreviousResultWhileNewTaskRunsAndDedupeReturnsSamePrevious() throws Exception {
        SourceModificationTask task = mock(SourceModificationTask.class);
        final CountDownLatch secondStarted = new CountDownLatch(1);
        final CountDownLatch releaseSecond = new CountDownLatch(1);
        final AtomicInteger calls = new AtomicInteger();
        when(task.execute(any(SourceTaskInput.class))).thenAnswer(invocation -> {
            int call = calls.incrementAndGet();
            if (call == 1) {
                return SourceModificationResult.success("2026-12-28 10:00:00", "E1");
            }
            secondStarted.countDown();
            releaseSecond.await();
            return SourceModificationResult.success("2026-12-28 11:00:00", "E2");
        });
        SourceModificationScheduler scheduler = newSinglePoolScheduler(task);
        SourceTaskInput input = input("S1", "S1.HIS.T");

        scheduler.getOrSchedule(input);
        SourceModificationResult firstCompleted = awaitResult(scheduler, "S1");
        assertEquals(SourceModificationResult.STATUS_SUCCESS, firstCompleted.getStatus());
        assertFalse(scheduler.isOccupied("S1"));

        SourceModificationResult duringNewRun = scheduler.getOrSchedule(input);
        assertSame(firstCompleted, duringNewRun);
        assertTrue(secondStarted.await(5, TimeUnit.SECONDS));

        SourceModificationResult dedupDuringNewRun = scheduler.getOrSchedule(input);
        assertSame(firstCompleted, dedupDuringNewRun);
        assertEquals(1L, scheduler.getDedupCount());

        releaseSecond.countDown();
        awaitTrue("second result", () -> {
            SourceModificationResult current = scheduler.peekResult("S1");
            return current != null && "2026-12-28 11:00:00".equals(current.getLatestModifiedTime());
        });
        assertEquals(2, calls.get());
    }

    @Test
    void shouldExecuteOnceForConcurrentRequestsOnSameSource() throws Exception {
        SourceModificationTask task = mock(SourceModificationTask.class);
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger calls = new AtomicInteger();
        when(task.execute(any(SourceTaskInput.class))).thenAnswer(invocation -> {
            calls.incrementAndGet();
            started.countDown();
            release.await();
            return SourceModificationResult.success("2026-12-28 10:00:00", "E1");
        });
        SourceModificationScheduler scheduler = newScheduler(task, 4, 10, 100L);
        final SourceTaskInput input = input("S1", "S1.HIS.T");

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        final CountDownLatch gate = new CountDownLatch(1);
        List<Future<SourceModificationResult>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit((Callable<SourceModificationResult>) () -> {
                    gate.await();
                    return scheduler.getOrSchedule(input);
                }));
            }
            gate.countDown();
            for (Future<SourceModificationResult> future : futures) {
                SourceModificationResult result = future.get(5, TimeUnit.SECONDS);
                assertEquals(SourceModificationResult.STATUS_PENDING, result.getStatus());
            }
        } finally {
            pool.shutdownNow();
        }

        assertTrue(started.await(5, TimeUnit.SECONDS));
        assertEquals(7L, scheduler.getDedupCount());
        assertEquals(1, calls.get());
        assertTrue(scheduler.isOccupied("S1"));

        release.countDown();
        SourceModificationResult completed = awaitResult(scheduler, "S1");
        assertEquals(SourceModificationResult.STATUS_SUCCESS, completed.getStatus());
        assertEquals(1, calls.get());
    }

    @Test
    void shouldRejectWhenQueueFullThenReleaseSlotAndAllowReschedule() throws Exception {
        SourceModificationTask task = mock(SourceModificationTask.class);
        final CountDownLatch aStarted = new CountDownLatch(1);
        final CountDownLatch releaseA = new CountDownLatch(1);
        final List<String> threadNames = Collections.synchronizedList(new ArrayList<String>());
        final AtomicInteger callsForC = new AtomicInteger();
        when(task.execute(any(SourceTaskInput.class))).thenAnswer(invocation -> {
            SourceTaskInput input = invocation.getArgument(0);
            threadNames.add(Thread.currentThread().getName());
            if ("S1".equals(input.getDataSourceId())) {
                aStarted.countDown();
                releaseA.await();
                return SourceModificationResult.success("2026-12-28 10:00:00", "E1");
            }
            if ("S2".equals(input.getDataSourceId())) {
                return SourceModificationResult.success("2026-12-28 11:00:00", "E2");
            }
            int call = callsForC.incrementAndGet();
            if (call == 1) {
                return SourceModificationResult.success("2026-12-28 12:00:00", "E3");
            }
            return SourceModificationResult.success("2026-12-28 12:00:00", "E3");
        });
        SourceModificationScheduler scheduler = newSinglePoolScheduler(task);
        SourceTaskInput inputA = input("S1", "S1.HIS.A");
        SourceTaskInput inputB = input("S2", "S2.HIS.B");
        SourceTaskInput inputC = input("S3", "S3.HIS.C");

        scheduler.getOrSchedule(inputA);
        assertTrue(aStarted.await(5, TimeUnit.SECONDS));
        assertEquals(1, scheduler.getPoolSize());
        assertEquals(1, scheduler.getActiveCount());

        scheduler.getOrSchedule(inputB);
        awaitTrue("B queued", () -> scheduler.getQueuedTaskCount() == 1);
        assertEquals(1, scheduler.getLargestPoolSize());

        SourceModificationResult rejected = scheduler.getOrSchedule(inputC);

        assertEquals(SourceModificationResult.STATUS_FAILED, rejected.getStatus());
        assertNull(rejected.getLatestModifiedTime());
        assertNull(rejected.getQueryEndedAt());
        assertEquals(FIXED_TIME, rejected.getFailedAt());
        assertEquals(SourceModificationResult.FAILURE_STAGE_SUBMIT, rejected.getFailureStage());
        assertEquals("后台查询任务队列已满", rejected.getReason());
        assertEquals("java.util.concurrent.RejectedExecutionException", rejected.getExceptionType());
        assertNotNull(rejected.getStackTrace());
        assertTrue(rejected.getStackTrace().contains("RejectedExecutionException"));
        assertEquals(1L, scheduler.getRejectCount());
        assertFalse(scheduler.isOccupied("S3"));
        assertEquals(rejected, scheduler.peekResult("S3"));
        assertEquals(0, callsForC.get());

        releaseA.countDown();
        awaitTrue("B done", () -> scheduler.peekResult("S2") != null);
        awaitTrue("A done", () -> scheduler.peekResult("S1") != null);

        SourceModificationResult rescheduled = scheduler.getOrSchedule(inputC);
        assertSame(rejected, rescheduled);
        awaitTrue("C completed", () -> {
            SourceModificationResult current = scheduler.peekResult("S3");
            return current != null && SourceModificationResult.STATUS_SUCCESS.equals(current.getStatus());
        });
        SourceModificationResult cCompleted = scheduler.peekResult("S3");
        assertEquals(SourceModificationResult.STATUS_SUCCESS, cCompleted.getStatus());
        assertEquals(1, callsForC.get());
        assertFalse(threadNames.isEmpty());
        for (String name : threadNames) {
            assertTrue(name.startsWith("cdc-source-modification-"), name);
        }
    }

    @Test
    void shouldRecordFailedAtAtRejectionTime() {
        SourceModificationTask task = mock(SourceModificationTask.class);
        final CountDownLatch release = new CountDownLatch(1);
        when(task.execute(any(SourceTaskInput.class))).thenAnswer(invocation -> {
            release.await();
            return SourceModificationResult.success("2026-12-28 10:00:00", "E1");
        });
        SourceModificationScheduler scheduler = newSinglePoolScheduler(task);
        scheduler.getOrSchedule(input("S1", "S1.HIS.A"));
        awaitTrue("S1 running", () -> scheduler.getActiveCount() == 1);
        scheduler.getOrSchedule(input("S2", "S2.HIS.B"));
        awaitTrue("S2 queued", () -> scheduler.getQueuedTaskCount() == 1);

        SourceModificationResult rejected = scheduler.getOrSchedule(input("S3", "S3.HIS.C"));

        assertEquals(FIXED_TIME, rejected.getFailedAt());
        assertNull(rejected.getQueryEndedAt());
        assertEquals(SourceModificationResult.STATUS_FAILED, rejected.getStatus());
        assertEquals(SourceModificationResult.FAILURE_STAGE_SUBMIT, rejected.getFailureStage());
        assertEquals("java.util.concurrent.RejectedExecutionException", rejected.getExceptionType());
        release.countDown();
    }

    @Test
    void shouldConvertTaskExceptionToFailedAttemptedAndReleaseToken() {
        SourceModificationTask task = mock(SourceModificationTask.class);
        when(task.execute(any(SourceTaskInput.class)))
                .thenThrow(new RuntimeException("boom SECRET password"));
        SourceModificationScheduler scheduler = newSinglePoolScheduler(task);
        SourceTaskInput input = input("S1", "S1.HIS.T");

        scheduler.getOrSchedule(input);
        SourceModificationResult failed = awaitResult(scheduler, "S1");

        assertEquals(SourceModificationResult.STATUS_FAILED, failed.getStatus());
        assertNull(failed.getLatestModifiedTime());
        assertEquals(FIXED_TIME, failed.getQueryEndedAt());
        assertNull(failed.getFailedAt());
        assertEquals(SourceModificationResult.FAILURE_STAGE_QUERY, failed.getFailureStage());
        assertEquals("查询执行失败", failed.getReason());
        assertFalse(failed.getReason().contains("SECRET"));
        assertEquals("java.lang.RuntimeException", failed.getExceptionType());
        assertEquals("boom SECRET password", failed.getExceptionMessage());
        assertTrue(failed.getStackTrace().contains("java.lang.RuntimeException: boom SECRET password"));
        assertFalse(scheduler.isOccupied("S1"));

        when(task.execute(any(SourceTaskInput.class)))
                .thenReturn(SourceModificationResult.success("2026-12-28 14:00:00", "E2"));
        SourceModificationResult returned = scheduler.getOrSchedule(input);
        assertSame(failed, returned);
        awaitTrue("recovered", () -> {
            SourceModificationResult current = scheduler.peekResult("S1");
            return current != null && SourceModificationResult.STATUS_SUCCESS.equals(current.getStatus());
        });
        assertFalse(scheduler.isOccupied("S1"));
    }

    @Test
    void shouldConvertNullTaskResultToFailedAttempted() {
        SourceModificationTask task = mock(SourceModificationTask.class);
        when(task.execute(any(SourceTaskInput.class))).thenReturn(null);
        SourceModificationScheduler scheduler = newSinglePoolScheduler(task);

        scheduler.getOrSchedule(input("S1", "S1.HIS.T"));
        SourceModificationResult failed = awaitResult(scheduler, "S1");

        assertEquals(SourceModificationResult.STATUS_FAILED, failed.getStatus());
        assertNull(failed.getLatestModifiedTime());
        assertEquals(FIXED_TIME, failed.getQueryEndedAt());
        assertNull(failed.getFailedAt());
        assertEquals(SourceModificationResult.FAILURE_STAGE_QUERY, failed.getFailureStage());
        assertEquals("查询执行失败", failed.getReason());
        assertNull(failed.getExceptionType());
        assertNull(failed.getExceptionMessage());
        assertNull(failed.getStackTrace());
        assertFalse(scheduler.isOccupied("S1"));
    }

    @Test
    void shouldUseNewInputWhileReturningPreviousOldResult() throws Exception {
        SourceModificationTask task = mock(SourceModificationTask.class);
        final List<String> capturedTables = Collections.synchronizedList(new ArrayList<String>());
        final CountDownLatch secondStarted = new CountDownLatch(1);
        final CountDownLatch releaseSecond = new CountDownLatch(1);
        when(task.execute(any(SourceTaskInput.class))).thenAnswer(invocation -> {
            SourceTaskInput input = invocation.getArgument(0);
            capturedTables.add(input.getSubscriptions().get(0).getDataSourceTable());
            if (capturedTables.size() == 1) {
                return SourceModificationResult.success("2026-12-28 10:00:00", "E1");
            }
            secondStarted.countDown();
            releaseSecond.await();
            return SourceModificationResult.success("2026-12-28 13:00:00", "E2");
        });
        SourceModificationScheduler scheduler = newSinglePoolScheduler(task);

        scheduler.getOrSchedule(input("S1", "S1.HIS.OLD"));
        SourceModificationResult oldResult = awaitResult(scheduler, "S1");
        assertEquals("2026-12-28 10:00:00", oldResult.getLatestModifiedTime());

        SourceModificationResult returned = scheduler.getOrSchedule(input("S1", "S1.HIS.NEW"));
        assertSame(oldResult, returned);
        assertTrue(secondStarted.await(5, TimeUnit.SECONDS));
        releaseSecond.countDown();

        awaitTrue("new result", () -> {
            SourceModificationResult current = scheduler.peekResult("S1");
            return current != null && "2026-12-28 13:00:00".equals(current.getLatestModifiedTime());
        });
        assertEquals(2, capturedTables.size());
        assertEquals("S1.HIS.OLD", capturedTables.get(0));
        assertEquals("S1.HIS.NEW", capturedTables.get(1));
    }

    @Test
    void shouldOverwriteTerminalResultWithLatestOnly() {
        SourceModificationTask task = mock(SourceModificationTask.class);
        final AtomicInteger calls = new AtomicInteger();
        when(task.execute(any(SourceTaskInput.class))).thenAnswer(new Answer<SourceModificationResult>() {
            @Override
            public SourceModificationResult answer(InvocationOnMock invocation) {
                int call = calls.incrementAndGet();
                switch (call) {
                    case 1:
                        return SourceModificationResult.success("T1", "E1");
                    case 2:
                        return SourceModificationResult.success(null, "E2");
                    case 3:
                        return SourceModificationResult.failedAttempted(
                                SourceModificationResult.FAILURE_STAGE_QUERY, "查询执行失败", "E3", null);
                    default:
                        return SourceModificationResult.success("T4", "E4");
                }
            }
        });
        SourceModificationScheduler scheduler = newSinglePoolScheduler(task);
        SourceTaskInput input = input("S1", "S1.HIS.T");

        scheduler.getOrSchedule(input);
        SourceModificationResult r1 = awaitResult(scheduler, "S1");
        assertEquals("T1", r1.getLatestModifiedTime());

        assertSame(r1, scheduler.getOrSchedule(input));
        awaitTrue("r2", () -> {
            SourceModificationResult current = scheduler.peekResult("S1");
            return current != null && "E2".equals(current.getQueryEndedAt());
        });
        SourceModificationResult r2 = scheduler.peekResult("S1");

        assertSame(r2, scheduler.getOrSchedule(input));
        awaitTrue("r3", () -> {
            SourceModificationResult current = scheduler.peekResult("S1");
            return current != null && SourceModificationResult.STATUS_FAILED.equals(current.getStatus());
        });
        SourceModificationResult r3 = scheduler.peekResult("S1");

        assertSame(r3, scheduler.getOrSchedule(input));
        awaitTrue("r4", () -> {
            SourceModificationResult current = scheduler.peekResult("S1");
            return current != null && "T4".equals(current.getLatestModifiedTime());
        });
        assertEquals(4, calls.get());
    }

    @Test
    void shouldReturnSubmitFailedWhenExecutorThrowsRuntimeException() throws Exception {
        SourceModificationTask task = mock(SourceModificationTask.class);
        when(task.execute(any(SourceTaskInput.class)))
                .thenReturn(SourceModificationResult.success("T", "E"));
        SourceModificationScheduler scheduler = newSinglePoolScheduler(task);
        ThreadPoolExecutor throwingExecutor = new ThreadPoolExecutor(
                1, 1, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<Runnable>(1)) {
            @Override
            public void execute(Runnable command) {
                throw new IllegalStateException("executor unavailable SECRET");
            }
        };
        try {
            Field executorField = SourceModificationScheduler.class.getDeclaredField("executor");
            executorField.setAccessible(true);
            executorField.set(scheduler, throwingExecutor);

            SourceModificationResult result = scheduler.getOrSchedule(input("S1", "S1.HIS.T"));

            assertEquals(SourceModificationResult.STATUS_FAILED, result.getStatus());
            assertNull(result.getLatestModifiedTime());
            assertNull(result.getQueryEndedAt());
            assertEquals(FIXED_TIME, result.getFailedAt());
            assertEquals(SourceModificationResult.FAILURE_STAGE_SUBMIT, result.getFailureStage());
            assertEquals("后台查询任务提交失败", result.getReason());
            assertFalse(result.getReason().contains("SECRET"));
            assertEquals("java.lang.IllegalStateException", result.getExceptionType());
            assertEquals("executor unavailable SECRET", result.getExceptionMessage());
            assertTrue(result.getStackTrace().contains("java.lang.IllegalStateException: executor unavailable SECRET"));
            assertEquals(1L, scheduler.getRejectCount());
            assertFalse(scheduler.isOccupied("S1"));
            assertSame(result, scheduler.peekResult("S1"));
            verify(task, times(0)).execute(any(SourceTaskInput.class));
        } finally {
            throwingExecutor.shutdownNow();
        }
    }

    @Test
    void shouldCacheRawParseFailedResultWithoutMasking() {
        SourceModificationTask task = mock(SourceModificationTask.class);
        when(task.execute(any(SourceTaskInput.class))).thenReturn(
                SourceModificationResult.parseFailed("2026-12-29 10:00:00", Collections.singletonList(
                        buildError("S2.SECRET_SCHEMA.SECRET_TABLE", "E28", "表项前缀与源库 ID 不匹配"))));
        SourceModificationScheduler scheduler = newSinglePoolScheduler(task);
        SourceTaskInput input = input("S1", "S2.SECRET_SCHEMA.SECRET_TABLE");

        scheduler.getOrSchedule(input);
        SourceModificationResult cached = awaitResult(scheduler, "S1");

        assertEquals(SourceModificationResult.STATUS_PARSE_FAILED, cached.getStatus());
        assertNull(cached.getLatestModifiedTime());
        assertNull(cached.getQueryEndedAt());
        assertEquals("2026-12-29 10:00:00", cached.getFailedAt());
        assertNull(cached.getFailureStage());
        assertNull(cached.getExceptionType());
        assertNull(cached.getExceptionMessage());
        assertNull(cached.getStackTrace());
        assertEquals(1, cached.getErrors().size());
        assertEquals("S2.SECRET_SCHEMA.SECRET_TABLE", cached.getErrors().get(0).getExcerpt());
        assertTrue(cached.getErrors().get(0).getExcerpt().contains("SECRET"));
        assertSame(cached, scheduler.getOrSchedule(input));
    }

    private static com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationErrorVO buildError(
            String excerpt, String code, String reason) {
        com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationErrorVO error =
                new com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationErrorVO();
        error.setSourceId("S1");
        error.setSubscriptionId("SUB1");
        error.setField("DATA_SOURCE_TABLE");
        error.setPosition(1);
        error.setCode(code);
        error.setExcerpt(excerpt);
        error.setReason(reason);
        return error;
    }

    @Test
    void shouldPreservePreviousResultAndReleaseQueuedTokenOnShutdown() throws Exception {
        SourceModificationTask task = mock(SourceModificationTask.class);
        final CountDownLatch aStarted = new CountDownLatch(1);
        final CountDownLatch releaseA = new CountDownLatch(1);
        final AtomicInteger callsB = new AtomicInteger();
        when(task.execute(any(SourceTaskInput.class))).thenAnswer(invocation -> {
            SourceTaskInput input = invocation.getArgument(0);
            if ("S1".equals(input.getDataSourceId())) {
                aStarted.countDown();
                boolean interrupted = false;
                while (releaseA.getCount() > 0) {
                    try {
                        releaseA.await();
                    } catch (InterruptedException e) {
                        interrupted = true;
                    }
                }
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
                return SourceModificationResult.success("2026-12-28 10:00:00", "E1");
            }
            callsB.incrementAndGet();
            return SourceModificationResult.success("2026-12-28 11:00:00", "E2");
        });
        SourceModificationScheduler scheduler = newScheduler(task, 1, 1, 50L);
        SourceTaskInput inputA = input("S1", "S1.HIS.A");
        SourceTaskInput inputB = input("S2", "S2.HIS.B");

        scheduler.getOrSchedule(inputB);
        SourceModificationResult previousB = awaitResult(scheduler, "S2");
        assertEquals(SourceModificationResult.STATUS_SUCCESS, previousB.getStatus());
        assertEquals(1, callsB.get());

        scheduler.getOrSchedule(inputA);
        assertTrue(aStarted.await(5, TimeUnit.SECONDS));

        scheduler.getOrSchedule(inputB);
        awaitTrue("B queued", () -> scheduler.getQueuedTaskCount() == 1);
        assertTrue(scheduler.isOccupied("S2"));
        assertTrue(scheduler.isOccupied("S1"));

        scheduler.shutdown();

        assertFalse(scheduler.isOccupied("S2"));
        assertSame(previousB, scheduler.peekResult("S2"));
        assertTrue(scheduler.isOccupied("S1"));

        releaseA.countDown();
        awaitTrue("A completes", () -> {
            SourceModificationResult current = scheduler.peekResult("S1");
            return current != null && SourceModificationResult.STATUS_SUCCESS.equals(current.getStatus());
        });
        awaitTrue("A token released", () -> !scheduler.isOccupied("S1"));
        assertEquals(1, callsB.get());
        assertEquals("2026-12-28 10:00:00", scheduler.peekResult("S1").getLatestModifiedTime());
        assertFalse(scheduler.isOccupied("S1"));
        assertNotNull(scheduler.peekResult("S2"));
    }
}
