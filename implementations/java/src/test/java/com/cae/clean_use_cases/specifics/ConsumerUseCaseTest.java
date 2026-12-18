package com.cae.clean_use_cases.specifics;

import com.cae.clean_autofeatures.autoretry.annotations.Autoretry;
import com.cae.clean_autofeatures.autoverify.annotations.NotBlank;
import com.cae.clean_execution_context.Direction;
import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_mapped_exceptions.specifics.InputMappedException;
import com.cae.clean_mapped_exceptions.specifics.InternalMappedException;
import com.cae.clean_mapped_exceptions.specifics.NotAuthorizedMappedException;
import com.cae.clean_ontology.UseCase;
import com.cae.clean_use_cases.exceptions.PostExecAutofeatureException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ConsumerUseCaseTest extends UseCaseTestSupport {
    private final Input input = new Input("Ada");
    private final ExecutionContext context = contextWithScopes("write");
    private final Save save = new Save();

    @Test
    void executesRepeatedInputsAndCompletesWithoutOutput() {
        this.save.execute(this.input, this.context);

        var flow = this.context.getInnerFlow();
        assertEquals("Save", flow.getId());
        assertEquals(Direction.INBOUND, flow.getDirection());
        assertSame(this.input, flow.getInput().orElseThrow());
        assertTrue(flow.wasSuccessful());
        assertTrue(flow.getOutput().isEmpty());
        assertTrue(writers.metric.successful());

        this.save.execute(this.input, contextWithScopes("write"));
        assertEquals(List.of("Ada", "log", "metric", "Ada", "log", "metric"), writers.events);
    }

    @Test
    void rejectsNullBeforeVerification() {
        var failure = assertThrows(InputMappedException.class, () -> this.save.execute(null, this.context));
        assertEquals("ConsumerUseCase types require non-null input objects", failure.getBriefPublicMessage());
        var details = failure.getDetails().orElseThrow();
        assertTrue(details.contains("SupplierUseCase"));
        assertTrue(details.contains("RunnableUseCase"));
        assertTrue(this.context.getInnerFlow().getAnnotations().isEmpty());
        assertSame(failure, writers.metric.exception());
        assertEquals(List.of("log", "metric"), writers.events);
    }

    @Test
    void invalidInputStopsBeforeAuthorization() {
        assertThrows(InputMappedException.class, () -> this.save.execute(new Input(" "), this.context));
        assertEquals(List.of("autoverify: rejected"), this.context.getInnerFlow().getAnnotations());
        assertEquals(List.of("log", "metric"), writers.events);
    }

    @Test
    void deniedAccessSkipsBusinessFlowAndReportsFailure() {
        var denied = contextWithScopes();
        var failure = assertThrows(NotAuthorizedMappedException.class, () -> this.save.execute(this.input, denied));
        assertSame(failure, denied.getInnerFlow().getException().orElseThrow());
        assertSame(failure, writers.metric.exception());
        assertEquals(List.of("log", "metric"), writers.events);
    }

    @Test
    void retriesOnlyTheBusinessFlow() {
        var retrying = new RetryingSave();
        retrying.failure = new IllegalStateException("transient");
        retrying.execute(this.input, this.context);

        assertEquals(List.of("autoverify: passed", "autoauth: allowed"), this.context.getInnerFlow().getAnnotations());
        assertEquals(List.of("Ada", "Ada", "log", "metric"), writers.events);
        assertTrue(writers.metric.successful());
    }

    @Test
    void preservesBusinessFailureWhenLoggingAlsoFails() {
        var original = new IllegalStateException("business");
        this.save.failure = original;
        writers.logFailure = new IllegalStateException("log");

        var failure = assertThrows(InternalMappedException.class, () -> this.save.execute(this.input, this.context));

        assertSame(original, failure.getCause());
        assertSame(failure, this.context.getInnerFlow().getException().orElseThrow());
        assertSame(failure, writers.metric.exception());
        assertEquals(1, failure.getSuppressed().length);
        assertInstanceOf(PostExecAutofeatureException.class, failure.getSuppressed()[0]);
        assertEquals(List.of("Ada", "log", "metric"), writers.events);
    }

    @Test
    void postHookFailureLeavesTheRecordedSuccessIntact() {
        writers.logFailure = new IllegalStateException("log");
        assertThrows(PostExecAutofeatureException.class, () -> this.save.execute(this.input, this.context));
        assertTrue(this.context.getInnerFlow().wasSuccessful());
        assertTrue(writers.metric.successful());
        assertEquals(List.of("Ada", "log", "metric"), writers.events);
    }

    private record Input(@NotBlank String name) {}

    @UseCase(boundary = UseCase.Boundary.INTERNAL, authorization = UseCase.Authorization.SCOPES, requirement = "write")
    private static class Save extends ConsumerUseCase<Input> {
        RuntimeException failure;

        @Override
        protected void runInternalFlow(Input input, ExecutionContext context) {
            writers.events.add(input.name());
            if (this.failure != null) {
                var current = this.failure;
                this.failure = null;
                throw current;
            }
        }
    }

    @Autoretry(@Autoretry.Policy(exceptionType = IllegalStateException.class, maxRetries = 1,
            baseTime = 0, timeUnit = TimeUnit.MILLISECONDS))
    private static final class RetryingSave extends Save {}
}
