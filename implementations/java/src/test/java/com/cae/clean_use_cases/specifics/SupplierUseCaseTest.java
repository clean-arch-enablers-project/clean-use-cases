package com.cae.clean_use_cases.specifics;

import com.cae.clean_autofeatures.autoretry.annotations.Autoretry;
import com.cae.clean_execution_context.Direction;
import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_mapped_exceptions.specifics.InternalMappedException;
import com.cae.clean_mapped_exceptions.specifics.NotAuthorizedMappedException;
import com.cae.clean_ontology.UseCase;
import com.cae.clean_use_cases.exceptions.PostExecAutofeatureException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class SupplierUseCaseTest extends UseCaseTestSupport {
    private final ExecutionContext context = contextWithScopes("read");
    private final Lookup lookup = new Lookup();

    @Test
    void returnsAndRecordsTheResultWithoutInput() {
        assertEquals("ready", this.lookup.execute(this.context));

        var flow = this.context.getInnerFlow();
        assertEquals("Lookup", flow.getId());
        assertEquals(Direction.INBOUND, flow.getDirection());
        assertTrue(flow.getInput().isEmpty());
        assertEquals("ready", flow.getOutput().orElseThrow());
        assertTrue(flow.wasSuccessful());
        assertTrue(writers.metric.successful());
        assertEquals(List.of("business", "log", "metric"), writers.events);
    }

    @Test
    void deniedAccessSkipsBusinessFlowAndReportsFailure() {
        var denied = contextWithScopes();
        var failure = assertThrows(NotAuthorizedMappedException.class, () -> this.lookup.execute(denied));

        assertSame(failure, denied.getInnerFlow().getException().orElseThrow());
        assertSame(failure, writers.metric.exception());
        assertEquals(List.of("log", "metric"), writers.events);
    }

    @Test
    void retriesOnlyTheBusinessFlow() {
        this.lookup.failure = new IllegalStateException("transient");
        assertEquals("ready", this.lookup.execute(this.context));

        assertEquals(List.of("autoauth: allowed"), this.context.getInnerFlow().getAnnotations());
        assertEquals(List.of("business", "business", "log", "metric"), writers.events);
        assertTrue(writers.metric.successful());
    }

    @Test
    void preservesBusinessFailureWhenLoggingAlsoFails() {
        var original = new UnsupportedOperationException("business");
        this.lookup.failure = original;
        writers.logFailure = new IllegalStateException("log");

        var failure = assertThrows(InternalMappedException.class, () -> this.lookup.execute(this.context));

        assertSame(original, failure.getCause());
        assertSame(failure, this.context.getInnerFlow().getException().orElseThrow());
        assertSame(failure, writers.metric.exception());
        assertEquals(1, failure.getSuppressed().length);
        assertInstanceOf(PostExecAutofeatureException.class, failure.getSuppressed()[0]);
        assertEquals(List.of("business", "log", "metric"), writers.events);
    }

    @Test
    void postHookFailureLeavesTheRecordedOutputIntact() {
        writers.logFailure = new IllegalStateException("log");
        assertThrows(PostExecAutofeatureException.class, () -> this.lookup.execute(this.context));

        assertEquals("ready", this.context.getInnerFlow().getOutput().orElseThrow());
        assertTrue(writers.metric.successful());
        assertEquals(List.of("business", "log", "metric"), writers.events);
    }

    @UseCase(boundary = UseCase.Boundary.INTERNAL, authorization = UseCase.Authorization.SCOPES, requirement = "read")
    @Autoretry(@Autoretry.Policy(exceptionType = IllegalStateException.class, maxRetries = 1,
            baseTime = 0, timeUnit = TimeUnit.MILLISECONDS))
    private static class Lookup extends SupplierUseCase<String> {
        RuntimeException failure;
        String result = "ready";

        @Override
        protected String runInternalFlow(ExecutionContext context) {
            writers.events.add("business");
            if (this.failure != null) {
                var firstFailure = this.failure;
                this.failure = null;
                throw firstFailure;
            }
            return this.result;
        }
    }
}
