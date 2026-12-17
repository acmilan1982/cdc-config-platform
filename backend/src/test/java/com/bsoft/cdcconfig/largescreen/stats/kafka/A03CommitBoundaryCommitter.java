package com.bsoft.cdcconfig.largescreen.stats.kafka;

import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregationResult;
import com.bsoft.cdcconfig.largescreen.stats.kafka.progress.KafkaStatsBatchCommitter;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 实现 KafkaStatsBatchCommitter 并委托给 Spring 代理的 KafkaStatsBatchService；
 * 记录 read/init/commit 调用顺序、次数、入参与返回；实现 T05 提交后一次性抛错与
 * T07 恢复读有限失败注入；断言自身调用不在测试方法级事务内。
 */
public class A03CommitBoundaryCommitter implements KafkaStatsBatchCommitter {

    public static final String KIND_READ = "READ";
    public static final String KIND_INIT = "INIT";
    public static final String KIND_COMMIT = "COMMIT";

    public static final class PostCommitInjectedException extends RuntimeException {
        public PostCommitInjectedException(String message) {
            super(message);
        }
    }

    public static final class InjectedRecoveryReadException extends RuntimeException {
        public InjectedRecoveryReadException(String message) {
            super(message);
        }
    }

    public static final class CallRecord {
        private final int sequence;
        private final String kind;
        private final String taskCode;
        private final String topic;
        private final int partition;
        private Long oldOffset;
        private Long newOffset;
        private Long returnedOffset;
        private Long initializedOffset;
        private Boolean hasIncrements;
        private long totalSuccess;
        private long totalError;
        private boolean succeeded;
        private boolean failed;
        private boolean injected;
        private String exceptionClass;
        private String postCommitHookExceptionClass;

        private CallRecord(int sequence, String kind, String taskCode, String topic, int partition) {
            this.sequence = sequence;
            this.kind = kind;
            this.taskCode = taskCode;
            this.topic = topic;
            this.partition = partition;
        }

        public int getSequence() { return sequence; }

        public String getKind() { return kind; }

        public String getTaskCode() { return taskCode; }

        public String getTopic() { return topic; }

        public int getPartition() { return partition; }

        public Long getOldOffset() { return oldOffset; }

        public Long getNewOffset() { return newOffset; }

        public Long getReturnedOffset() { return returnedOffset; }

        public Long getInitializedOffset() { return initializedOffset; }

        public Boolean getHasIncrements() { return hasIncrements; }

        public long getTotalSuccess() { return totalSuccess; }

        public long getTotalError() { return totalError; }

        public boolean isSucceeded() { return succeeded; }

        public boolean isFailed() { return failed; }

        public boolean isInjected() { return injected; }

        public String getExceptionClass() { return exceptionClass; }

        public String getPostCommitHookExceptionClass() {
            return postCommitHookExceptionClass;
        }

        @Override
        public String toString() {
            return "CallRecord{#" + sequence + ", " + kind + ", taskCode=" + taskCode
                    + ", topic=" + topic + ", partition=" + partition
                    + ", oldOffset=" + oldOffset + ", newOffset=" + newOffset
                    + ", returnedOffset=" + returnedOffset
                    + ", initializedOffset=" + initializedOffset
                    + ", hasIncrements=" + hasIncrements
                    + ", totalSuccess=" + totalSuccess + ", totalError=" + totalError
                    + ", succeeded=" + succeeded + ", failed=" + failed
                    + ", injected=" + injected + ", exceptionClass=" + exceptionClass
                    + ", postCommitHookExceptionClass=" + postCommitHookExceptionClass + "}";
        }
    }

    private final KafkaStatsBatchCommitter delegate;
    private final List<CallRecord> calls = new ArrayList<>();
    private int sequence;
    private int readCallCount;
    private int initializeCallCount;
    private int commitCallCount;
    private int injectedReadFailuresRemaining;
    private int injectedReadFailureCount;
    private int postCommitHookInvocationCount;
    private Runnable postCommitHook;
    private CallRecord lastRead;
    private CallRecord lastInitialize;
    private CallRecord lastCommit;

    public A03CommitBoundaryCommitter(KafkaStatsBatchCommitter delegate) {
        if (delegate == null) {
            throw new IllegalArgumentException("delegate is null");
        }
        this.delegate = delegate;
    }

    @Override
    public synchronized Long readNextOffset(String taskCode, String topic, int partition) {
        assertNoOuterTransaction("readNextOffset before delegate");
        readCallCount++;
        CallRecord record = new CallRecord(++sequence, KIND_READ, taskCode, topic, partition);
        if (injectedReadFailuresRemaining > 0) {
            injectedReadFailuresRemaining--;
            injectedReadFailureCount++;
            record.injected = true;
            record.failed = true;
            record.exceptionClass = InjectedRecoveryReadException.class.getSimpleName();
            calls.add(record);
            lastRead = record;
            throw new InjectedRecoveryReadException(
                    "Injected recovery read failure #" + injectedReadFailureCount);
        }
        try {
            Long value = delegate.readNextOffset(taskCode, topic, partition);
            assertNoOuterTransaction("readNextOffset after delegate");
            record.returnedOffset = value;
            record.succeeded = true;
            calls.add(record);
            lastRead = record;
            return value;
        } catch (RuntimeException e) {
            record.failed = true;
            record.exceptionClass = e.getClass().getSimpleName();
            calls.add(record);
            lastRead = record;
            throw e;
        }
    }

    @Override
    public synchronized long initializeOffset(String taskCode, String topic, int partition,
                                              long beginningOffset) {
        assertNoOuterTransaction("initializeOffset before delegate");
        initializeCallCount++;
        CallRecord record = new CallRecord(++sequence, KIND_INIT, taskCode, topic, partition);
        record.oldOffset = beginningOffset;
        try {
            long value = delegate.initializeOffset(taskCode, topic, partition, beginningOffset);
            assertNoOuterTransaction("initializeOffset after delegate");
            record.initializedOffset = value;
            record.returnedOffset = value;
            record.succeeded = true;
            calls.add(record);
            lastInitialize = record;
            return value;
        } catch (RuntimeException e) {
            record.failed = true;
            record.exceptionClass = e.getClass().getSimpleName();
            calls.add(record);
            lastInitialize = record;
            throw e;
        }
    }

    @Override
    public synchronized void commitBatch(String taskCode, String topic, int partition,
                                         long expectedOldOffset, long newOffset,
                                         KafkaBatchAggregationResult result) {
        assertNoOuterTransaction("commitBatch before delegate");
        commitCallCount++;
        CallRecord record = new CallRecord(++sequence, KIND_COMMIT, taskCode, topic, partition);
        record.oldOffset = expectedOldOffset;
        record.newOffset = newOffset;
        if (result != null) {
            record.hasIncrements = result.hasIncrements();
            record.totalSuccess = result.getTotalSuccessIncrement();
            record.totalError = result.getTotalErrorIncrement();
        }
        try {
            delegate.commitBatch(taskCode, topic, partition, expectedOldOffset, newOffset, result);
            assertNoOuterTransaction("commitBatch after delegate");
            record.succeeded = true;
            calls.add(record);
            lastCommit = record;
        } catch (RuntimeException e) {
            record.failed = true;
            record.exceptionClass = e.getClass().getSimpleName();
            calls.add(record);
            lastCommit = record;
            throw e;
        }
        Runnable hook = postCommitHook;
        if (hook != null) {
            postCommitHook = null;
            postCommitHookInvocationCount++;
            try {
                hook.run();
            } catch (RuntimeException e) {
                record.postCommitHookExceptionClass = e.getClass().getSimpleName();
                throw e;
            }
        }
    }

    private void assertNoOuterTransaction(String action) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new AssertionError(action + ": outer Spring transaction must not be active");
        }
    }

    public synchronized void setPostCommitHook(Runnable hook) {
        this.postCommitHook = hook;
    }

    public synchronized void armRecoveryReadFailures(int failures) {
        if (failures <= 0) {
            throw new IllegalArgumentException("failures must be positive");
        }
        this.injectedReadFailuresRemaining = failures;
    }

    public synchronized int getReadCallCount() { return readCallCount; }

    public synchronized int getInitializeCallCount() { return initializeCallCount; }

    public synchronized int getCommitCallCount() { return commitCallCount; }

    public synchronized int getInjectedReadFailureCount() { return injectedReadFailureCount; }

    public synchronized int getPostCommitHookInvocationCount() {
        return postCommitHookInvocationCount;
    }

    public synchronized CallRecord getLastRead() { return lastRead; }

    public synchronized CallRecord getLastInitialize() { return lastInitialize; }

    public synchronized CallRecord getLastCommit() { return lastCommit; }

    public synchronized List<CallRecord> getCalls() {
        return Collections.unmodifiableList(new ArrayList<>(calls));
    }
}
