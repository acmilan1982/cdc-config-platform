package com.bsoft.cdcconfig.monitor.zookeeper.source;

import com.bsoft.cdcconfig.monitor.zookeeper.config.SourceModificationProperties;
import com.bsoft.cdcconfig.monitor.zookeeper.support.MonitorTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * 源库修改时间查询的单例调度器。按 DATA_SOURCE_ID 原子占用与去重，
 * 仅保留最近终态与可空占用令牌；配置与解析结果不进入共享缓存。
 */
@Component
public class SourceModificationScheduler {

    private static final Logger log = LoggerFactory.getLogger(SourceModificationScheduler.class);

    static final String QUEUE_FULL_REASON = "后台查询任务队列已满";
    static final String SUBMIT_FAILED_REASON = "后台查询任务提交失败";

    private final SourceModificationTask task;
    private final SourceModificationProperties properties;
    private final Supplier<LocalDateTime> nowProvider;
    private final long shutdownAwaitMs;
    private final ConcurrentHashMap<String, Slot> slots = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor executor;
    private final AtomicLong dedupCount = new AtomicLong();
    private final AtomicLong rejectCount = new AtomicLong();

    @Autowired
    public SourceModificationScheduler(SourceModificationTask task, SourceModificationProperties properties) {
        this(task, properties, MonitorTime::now, 5000L);
    }

    public SourceModificationScheduler(SourceModificationTask task, SourceModificationProperties properties,
                                       Supplier<LocalDateTime> nowProvider, long shutdownAwaitMs) {
        this.task = task;
        this.properties = properties;
        this.nowProvider = nowProvider;
        this.shutdownAwaitMs = shutdownAwaitMs;
        int poolSize = Math.max(1, properties.getPoolSize());
        int queueCapacity = Math.max(1, properties.getQueueCapacity());
        this.executor = new ThreadPoolExecutor(
                poolSize, poolSize,
                0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<Runnable>(queueCapacity),
                new NamedThreadFactory(),
                new ThreadPoolExecutor.AbortPolicy());
    }

    public SourceModificationResult getOrSchedule(SourceTaskInput input) {
        String sourceId = input.getDataSourceId();
        final Object[] tokenHolder = new Object[1];
        final SourceModificationResult[] previousHolder = new SourceModificationResult[1];
        final boolean[] occupiedHolder = new boolean[1];

        slots.compute(sourceId, (key, existing) -> {
            if (existing != null && existing.token != null) {
                occupiedHolder[0] = true;
                previousHolder[0] = existing.result;
                return existing;
            }
            SourceModificationResult previous = existing == null ? null : existing.result;
            Object token = new Object();
            tokenHolder[0] = token;
            previousHolder[0] = previous;
            return new Slot(previous, token);
        });

        if (occupiedHolder[0]) {
            dedupCount.incrementAndGet();
            log.debug("source-modification dedup source={} queueDepth={}",
                    sourceId, executor.getQueue().size());
            return previousHolder[0] != null ? previousHolder[0] : SourceModificationResult.pending();
        }

        Object token = tokenHolder[0];
        SourceModificationResult previous = previousHolder[0];
        SourceTaskExecution execution = new SourceTaskExecution(sourceId, token, input);
        try {
            executor.execute(execution);
        } catch (RejectedExecutionException e) {
            rejectCount.incrementAndGet();
            SourceModificationResult failure = SourceModificationResult.failedPreAttempt(
                    SourceModificationResult.FAILURE_STAGE_SUBMIT, QUEUE_FULL_REASON, currentTime(), e);
            finishSlot(sourceId, token, failure);
            log.warn("source-modification submit rejected source={} queueDepth={}",
                    sourceId, executor.getQueue().size(), e);
            return failure;
        } catch (RuntimeException e) {
            rejectCount.incrementAndGet();
            SourceModificationResult failure = SourceModificationResult.failedPreAttempt(
                    SourceModificationResult.FAILURE_STAGE_SUBMIT, SUBMIT_FAILED_REASON, currentTime(), e);
            finishSlot(sourceId, token, failure);
            log.warn("source-modification submit failed source={}", sourceId, e);
            return failure;
        }

        log.debug("source-modification scheduled source={} queueDepth={}",
                sourceId, executor.getQueue().size());
        return previous != null ? previous : SourceModificationResult.pending();
    }

    private void finishSlot(String sourceId, Object token, SourceModificationResult result) {
        slots.computeIfPresent(sourceId, (key, current) -> {
            if (current.token != token) {
                return current;
            }
            return new Slot(result, null);
        });
    }

    private void releaseUnstarted(String sourceId, Object token) {
        slots.computeIfPresent(sourceId, (key, current) -> {
            if (current.token != token) {
                return current;
            }
            return current.result == null ? null : new Slot(current.result, null);
        });
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
        boolean terminated = false;
        try {
            terminated = executor.awaitTermination(shutdownAwaitMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!terminated) {
            List<Runnable> neverStarted = executor.shutdownNow();
            for (Runnable runnable : neverStarted) {
                if (runnable instanceof SourceTaskExecution) {
                    SourceTaskExecution execution = (SourceTaskExecution) runnable;
                    releaseUnstarted(execution.sourceId, execution.token);
                }
            }
        }
    }

    public int getPoolSize() {
        return executor.getPoolSize();
    }

    public int getActiveCount() {
        return executor.getActiveCount();
    }

    public int getQueueSize() {
        return executor.getQueue().size();
    }

    public int getLargestPoolSize() {
        return executor.getLargestPoolSize();
    }

    public long getDedupCount() {
        return dedupCount.get();
    }

    public long getRejectCount() {
        return rejectCount.get();
    }

    public int getQueuedTaskCount() {
        int count = 0;
        for (Runnable runnable : executor.getQueue()) {
            if (runnable instanceof SourceTaskExecution) {
                count++;
            }
        }
        return count;
    }

    SourceModificationResult peekResult(String sourceId) {
        Slot slot = slots.get(sourceId);
        return slot == null ? null : slot.result;
    }

    boolean isOccupied(String sourceId) {
        Slot slot = slots.get(sourceId);
        return slot != null && slot.token != null;
    }

    private String currentTime() {
        return MonitorTime.format(nowProvider.get());
    }

    private static final class Slot {
        final SourceModificationResult result;
        final Object token;

        Slot(SourceModificationResult result, Object token) {
            this.result = result;
            this.token = token;
        }
    }

    private final class SourceTaskExecution implements Runnable {
        final String sourceId;
        final Object token;
        final SourceTaskInput input;

        SourceTaskExecution(String sourceId, Object token, SourceTaskInput input) {
            this.sourceId = sourceId;
            this.token = token;
            this.input = input;
        }

        @Override
        public void run() {
            SourceModificationResult result = null;
            Throwable failure = null;
            try {
                result = task.execute(input);
            } catch (Throwable t) {
                failure = t;
                log.warn("source-modification task failed source={}", sourceId, t);
            } finally {
                if (result == null) {
                    try {
                        result = SourceModificationResult.failedAttempted(
                                SourceModificationResult.FAILURE_STAGE_QUERY, "查询执行失败",
                                currentTime(), failure);
                    } catch (Throwable ignored) {
                        result = SourceModificationResult.failedAttempted(
                                SourceModificationResult.FAILURE_STAGE_QUERY, "查询执行失败", null, failure);
                    }
                }
                finishSlot(sourceId, token, result);
            }
        }
    }

    private static final class NamedThreadFactory implements ThreadFactory {
        private final AtomicInteger sequence = new AtomicInteger();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "cdc-source-modification-" + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }
}
