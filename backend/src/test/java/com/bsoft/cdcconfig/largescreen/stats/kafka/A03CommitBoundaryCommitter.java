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

        public PostCommitInjectedException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static final class InjectedRecoveryReadException extends RuntimeException {
        public InjectedRecoveryReadException(String message) {
            super(message);
        }

        public InjectedRecoveryReadException(String message, Throwable cause) {
            super(message, cause);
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
        private String exceptionChain;
        private String rootCauseClass;
        private int injectedFaultHits;
        private boolean verificationFailure;
        private String postCommitHookExceptionClass;
        private String postCommitHookExceptionChain;
        private String postCommitHookRootCauseClass;
        private int postCommitHookInjectedFaultHits;
        private boolean postCommitHookVerificationFailure;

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

        public String getExceptionChain() { return exceptionChain; }

        public String getRootCauseClass() { return rootCauseClass; }

        public int getInjectedFaultHits() { return injectedFaultHits; }

        public boolean hasInjectedFaultCause() { return injectedFaultHits > 0; }

        public boolean isVerificationFailure() { return verificationFailure; }

        public String getPostCommitHookExceptionClass() {
            return postCommitHookExceptionClass;
        }

        public String getPostCommitHookExceptionChain() {
            return postCommitHookExceptionChain;
        }

        public String getPostCommitHookRootCauseClass() {
            return postCommitHookRootCauseClass;
        }

        public int getPostCommitHookInjectedFaultHits() {
            return postCommitHookInjectedFaultHits;
        }

        public boolean hasPostCommitHookInjectedFaultCause() {
            return postCommitHookInjectedFaultHits > 0;
        }

        public boolean isPostCommitHookVerificationFailure() {
            return postCommitHookVerificationFailure;
        }

        public boolean exceptionChainContains(Class<? extends Throwable> type) {
            return A03ExceptionChain.containsType(currentFailure(), type);
        }

        public boolean hasFailureDetail() {
            return failureDetail != null;
        }

        public int countExceptionType(Class<? extends Throwable> type) {
            return A03ExceptionChain.countType(failureDetail, type);
        }

        public boolean exceptionRootCauseIs(Class<? extends Throwable> type) {
            Throwable root = A03ExceptionChain.rootCause(failureDetail);
            return root != null && type != null && type.isInstance(root);
        }

        public boolean exceptionChainComplete() {
            List<Throwable> chain = A03ExceptionChain.chain(failureDetail);
            if (chain.isEmpty()) {
                return false;
            }
            Throwable last = chain.get(chain.size() - 1);
            try {
                return last.getCause() == null;
            } catch (RuntimeException e) {
                return false;
            }
        }

        public boolean exceptionChainHasVerificationFailure() {
            return A03ExceptionChain.isVerificationFailure(failureDetail);
        }

        public boolean exceptionChainIsInjectedFaultOnly(int expectedHits) {
            return A03ExceptionChain.isInjectedFaultOnly(failureDetail, expectedHits);
        }

        public String exceptionTypeChain() {
            return A03ExceptionChain.describe(failureDetail);
        }

        private Throwable currentFailure() {
            return failureDetail == null ? null : failureDetail;
        }

        private transient Throwable failureDetail;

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
                    + ", exceptionChain=" + exceptionChain
                    + ", rootCauseClass=" + rootCauseClass
                    + ", injectedFaultHits=" + injectedFaultHits
                    + ", verificationFailure=" + verificationFailure
                    + ", postCommitHookExceptionClass=" + postCommitHookExceptionClass
                    + ", postCommitHookExceptionChain=" + postCommitHookExceptionChain
                    + ", postCommitHookInjectedFaultHits=" + postCommitHookInjectedFaultHits
                    + ", postCommitHookVerificationFailure="
                    + postCommitHookVerificationFailure + "}";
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
            InjectedRecoveryReadException injected = new InjectedRecoveryReadException(
                    "Injected recovery read failure #" + injectedReadFailureCount);
            recordException(record, injected, false);
            calls.add(record);
            lastRead = record;
            throw injected;
        }
        try {
            Long value = delegate.readNextOffset(taskCode, topic, partition);
            assertNoOuterTransaction("readNextOffset after delegate");
            record.returnedOffset = value;
            record.succeeded = true;
            calls.add(record);
            lastRead = record;
            return value;
        } catch (RuntimeException | Error e) {
            record.failed = true;
            recordException(record, e, false);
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
        } catch (RuntimeException | Error e) {
            record.failed = true;
            recordException(record, e, false);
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
        } catch (RuntimeException | Error e) {
            record.failed = true;
            recordException(record, e, false);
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
            } catch (RuntimeException | Error e) {
                recordException(record, e, true);
                throw e;
            }
        }
    }

    private static void recordException(CallRecord record, Throwable error, boolean postCommitHook) {
        String chain = A03ExceptionChain.describe(error);
        Throwable root = A03ExceptionChain.rootCause(error);
        String rootClass = root == null ? null : root.getClass().getSimpleName();
        int injectedHits = A03ExceptionChain.injectedFaultHits(error);
        boolean verification = A03ExceptionChain.isVerificationFailure(error);
        if (postCommitHook) {
            record.postCommitHookExceptionClass = error.getClass().getSimpleName();
            record.postCommitHookExceptionChain = chain;
            record.postCommitHookRootCauseClass = rootClass;
            record.postCommitHookInjectedFaultHits = injectedHits;
            record.postCommitHookVerificationFailure = verification;
        } else {
            record.exceptionClass = error.getClass().getSimpleName();
            record.exceptionChain = chain;
            record.rootCauseClass = rootClass;
            record.injectedFaultHits = injectedHits;
            record.verificationFailure = verification;
            record.failureDetail = error;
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
