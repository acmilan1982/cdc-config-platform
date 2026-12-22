package com.bsoft.cdcconfig.largescreen.stats.kafka;

import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregationResult;
import com.bsoft.cdcconfig.largescreen.stats.kafka.progress.KafkaStatsBatchCommitter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * O2-A 第 2 项异常链离线正反例：框架包装、循环 cause、错误原因与验证代码失败。
 */
class A03ExceptionChainTest {

    @Test
    void handlesWrappedInjectedFaultAndWrongCause() {
        Throwable wrapped = new RuntimeException("framework wrapper",
                new A03MyBatisFaultInterceptor.InjectedFaultException("injected"));
        assertTrue(A03ExceptionChain.containsType(wrapped,
                A03MyBatisFaultInterceptor.InjectedFaultException.class));
        assertEquals(1, A03ExceptionChain.injectedFaultHits(wrapped));
        assertTrue(A03ExceptionChain.isInjectedFaultOnly(wrapped, 1));
        assertFalse(A03ExceptionChain.isVerificationFailure(wrapped));
        assertEquals("InjectedFaultException",
                A03ExceptionChain.rootCause(wrapped).getClass().getSimpleName());
        assertTrue(A03ExceptionChain.describe(wrapped).contains("RuntimeException"));
        assertTrue(A03ExceptionChain.describe(wrapped).contains("InjectedFaultException"));

        Throwable wrongCause = new RuntimeException("wrapper",
                new IllegalStateException("different cause"));
        assertEquals(0, A03ExceptionChain.injectedFaultHits(wrongCause));
        assertFalse(A03ExceptionChain.isInjectedFaultOnly(wrongCause, 1));

        Throwable twoHits = new RuntimeException("outer",
                new A03MyBatisFaultInterceptor.InjectedFaultException("first",
                        new A03MyBatisFaultInterceptor.InjectedFaultException("second")));
        assertEquals(2, A03ExceptionChain.injectedFaultHits(twoHits));
        assertFalse(A03ExceptionChain.isInjectedFaultOnly(twoHits, 1));
        assertTrue(A03ExceptionChain.isInjectedFaultOnly(twoHits, 2));
    }

    @Test
    void terminatesOnCyclicCauseChain() {
        RuntimeException first = new RuntimeException("first");
        RuntimeException second = new RuntimeException("second");
        first.initCause(second);
        second.initCause(first);

        List<Throwable> chain = A03ExceptionChain.chain(first);
        assertEquals(2, chain.size());
        assertTrue(A03ExceptionChain.describe(first).contains("RuntimeException"));
        assertEquals(0, A03ExceptionChain.injectedFaultHits(first));
        assertNull(A03ExceptionChain.rootCause(null));
        assertTrue(A03ExceptionChain.chain(null).isEmpty());
        assertEquals("<none>", A03ExceptionChain.describe(null));
    }

    @Test
    void distinguishesVerificationFailureFromInjection() {
        AssertionError assertion = new AssertionError("verification failed");
        assertTrue(A03ExceptionChain.isVerificationFailure(assertion));
        assertFalse(A03ExceptionChain.isInjectedFaultOnly(assertion, 1));

        AssertionError withInjectedCause = new AssertionError("verification failed",
                new A03MyBatisFaultInterceptor.InjectedFaultException("injected"));
        assertEquals(1, A03ExceptionChain.injectedFaultHits(withInjectedCause));
        assertTrue(A03ExceptionChain.isVerificationFailure(withInjectedCause));
        assertFalse(A03ExceptionChain.isInjectedFaultOnly(withInjectedCause, 1));

        Throwable named = new RuntimeException("wrapper",
                new A03CommitBoundaryCommitter.PostCommitInjectedException("post"));
        assertTrue(A03ExceptionChain.containsClassName(named, "PostCommitInjectedException"));
        assertEquals(1, A03ExceptionChain.countClassName(named,
                "PostCommitInjectedException"));
        assertFalse(A03ExceptionChain.containsType(named,
                A03MyBatisFaultInterceptor.InjectedFaultException.class));
        assertNotNull(A03ExceptionChain.rootCause(named));
    }

    @Test
    void committerRecordsWrapperChainAndVerificationFailure() {
        A03CommitBoundaryCommitter wrapped = new A03CommitBoundaryCommitter(
                new ThrowingCommitter(new RuntimeException("framework",
                        new A03MyBatisFaultInterceptor.InjectedFaultException("injected"))));
        Throwable thrown = assertThrows(RuntimeException.class,
                () -> wrapped.commitBatch("TASK", "topic", 0, 1L, 2L,
                        new KafkaBatchAggregationResult()));
        assertTrue(thrown.getMessage().contains("framework"));
        A03CommitBoundaryCommitter.CallRecord failed = wrapped.getLastCommit();
        assertTrue(failed.isFailed());
        assertFalse(failed.isSucceeded());
        assertFalse(failed.isInjected());
        assertEquals("RuntimeException", failed.getExceptionClass());
        assertTrue(failed.hasInjectedFaultCause());
        assertEquals(1, failed.getInjectedFaultHits());
        assertEquals("InjectedFaultException", failed.getRootCauseClass());
        assertFalse(failed.isVerificationFailure());
        assertTrue(failed.exceptionChainContains(
                A03MyBatisFaultInterceptor.InjectedFaultException.class));

        A03CommitBoundaryCommitter verifier = new A03CommitBoundaryCommitter(
                new ThrowingCommitter(new AssertionError("verification failed")));
        assertThrows(AssertionError.class,
                () -> verifier.commitBatch("TASK", "topic", 0, 1L, 2L,
                        new KafkaBatchAggregationResult()));
        A03CommitBoundaryCommitter.CallRecord assertionFailure = verifier.getLastCommit();
        assertTrue(assertionFailure.isFailed());
        assertTrue(assertionFailure.isVerificationFailure());
        assertFalse(assertionFailure.hasInjectedFaultCause());
        assertEquals(0, assertionFailure.getInjectedFaultHits());
    }

    @Test
    void committerRecordsPostCommitHookChainAndVerificationFailure() {
        A03CommitBoundaryCommitter committer = new A03CommitBoundaryCommitter(
                new ThrowingCommitter(null));
        committer.setPostCommitHook(() -> {
            throw new IllegalStateException("hook wrapper",
                    new A03CommitBoundaryCommitter.PostCommitInjectedException("post"));
        });
        assertThrows(IllegalStateException.class,
                () -> committer.commitBatch("TASK", "topic", 0, 1L, 2L,
                        new KafkaBatchAggregationResult()));
        A03CommitBoundaryCommitter.CallRecord record = committer.getLastCommit();
        assertTrue(record.isSucceeded());
        assertFalse(record.isFailed());
        assertEquals("IllegalStateException", record.getPostCommitHookExceptionClass());
        assertTrue(record.getPostCommitHookExceptionChain().contains(
                "PostCommitInjectedException"));
        assertEquals("PostCommitInjectedException",
                record.getPostCommitHookRootCauseClass());
        assertFalse(record.isPostCommitHookVerificationFailure());
        assertEquals(1, committer.getPostCommitHookInvocationCount());

        A03CommitBoundaryCommitter verifyHook = new A03CommitBoundaryCommitter(
                new ThrowingCommitter(null));
        verifyHook.setPostCommitHook(() -> {
            throw new AssertionError("hook verification failed");
        });
        assertThrows(AssertionError.class,
                () -> verifyHook.commitBatch("TASK", "topic", 0, 1L, 2L,
                        new KafkaBatchAggregationResult()));
        A03CommitBoundaryCommitter.CallRecord hookFailure = verifyHook.getLastCommit();
        assertTrue(hookFailure.isSucceeded());
        assertTrue(hookFailure.isPostCommitHookVerificationFailure());
        assertEquals("AssertionError", hookFailure.getPostCommitHookExceptionClass());
        assertEquals(0, hookFailure.getPostCommitHookInjectedFaultHits());
    }

    private static final class ThrowingCommitter implements KafkaStatsBatchCommitter {
        private final Throwable failure;

        private ThrowingCommitter(Throwable failure) {
            this.failure = failure;
        }

        @Override
        public Long readNextOffset(String taskCode, String topic, int partition) {
            return 0L;
        }

        @Override
        public long initializeOffset(String taskCode, String topic, int partition,
                                     long beginningOffset) {
            return beginningOffset;
        }

        @Override
        public void commitBatch(String taskCode, String topic, int partition,
                                long expectedOldOffset, long newOffset,
                                KafkaBatchAggregationResult result) {
            if (failure instanceof RuntimeException) {
                throw (RuntimeException) failure;
            }
            if (failure instanceof Error) {
                throw (Error) failure;
            }
        }
    }
}
