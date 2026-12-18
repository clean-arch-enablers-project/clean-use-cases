package com.cae.clean_use_cases.specifics;

import com.cae.clean_autofeatures.autoauth.annotations.ResourceOwnerId;
import com.cae.clean_autofeatures.autoverify.annotations.NotBlank;
import com.cae.clean_execution_context.Direction;
import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_mapped_exceptions.specifics.InputMappedException;
import com.cae.clean_mapped_exceptions.specifics.InternalMappedException;
import com.cae.clean_mapped_exceptions.specifics.NotAuthorizedMappedException;
import com.cae.clean_ontology.UseCase;
import com.cae.clean_use_cases.exceptions.PostExecAutofeatureException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FunctionUseCaseTest extends UseCaseTestSupport {
    private final Greeting greeting = new Greeting();
    private final ExecutionContext context = contextWithScopes("sync");

    @Test
    void runsEnabledHooksAroundBusinessFlowInRepositoryOrder() {
        var input = new Input("Ada");
        assertEquals("Hello Ada", this.greeting.execute(input, this.context));
        assertEquals(List.of("autoverify: passed", "autoauth: allowed", "business", "log", "metric"), writers.events);
        var flow = this.context.getInnerFlow();
        assertTrue(flow.wasSuccessful());
        assertEquals("Greeting", flow.getId());
        assertEquals(Direction.INBOUND, flow.getDirection());
        assertSame(input, flow.getInput().orElseThrow());
        assertEquals("Hello Ada", flow.getOutput().orElseThrow());
        assertTrue(writers.metric.successful());
        assertEquals(flow.getEndTime(), writers.metric.endedAt());
    }

    @Test
    void aFunctionWithoutAutoretryHasNoPolicyForAnException() {
        assertTrue(this.greeting.getMetadata().getPolicyByException(new IllegalStateException()).isEmpty());
    }

    @Test
    void nullInputIsRejectedBeforeVerificationAndReportedOnce() {
        var failure = assertThrows(InputMappedException.class, () -> this.greeting.execute(null, this.context));
        assertEquals("FunctionUseCase types require non-null input objects", failure.getBriefPublicMessage());
        var details = failure.getDetails().orElseThrow();
        assertTrue(details.contains("SupplierUseCase"));
        assertTrue(details.contains("RunnableUseCase"));
        assertTrue(this.context.getInnerFlow().getAnnotations().isEmpty());
        assertSame(failure, writers.metric.exception());
        assertEquals(List.of("log", "metric"), writers.events);
    }

    @Test
    void anInheritedDeclarationStillRequiresAuthorization() {
        var denied = contextWithScopes();
        var failure = assertThrows(NotAuthorizedMappedException.class,
                () -> new DerivedFunction().execute(new Input("Ada"), denied));
        assertSame(failure, writers.metric.exception());
        assertEquals(List.of("autoverify: passed", "autoauth: denied"), denied.getInnerFlow().getAnnotations());
    }

    @Test
    void failedVerificationSkipsBusinessFlowAndReachesPostHooks() {
        var failure = assertThrows(InputMappedException.class, () -> this.greeting.execute(new Input(" "), this.context));
        assertSame(failure, this.context.getInnerFlow().getException().orElseThrow());
        assertFalse(writers.metric.successful());
        assertSame(failure, writers.metric.exception());
        assertEquals(List.of("log", "metric"), writers.events);
    }

    @Test
    void preservesBusinessFailureAndStillRunsEveryPostHook() {
        this.greeting.failure = new IllegalStateException("business");
        writers.logFailure = new IllegalStateException("log");

        var failure = assertThrows(InternalMappedException.class, () -> this.greeting.execute(new Input("Ada"), this.context));
        assertSame(this.greeting.failure, failure.getCause());
        assertEquals(1, failure.getSuppressed().length);
        var postFailure = assertInstanceOf(PostExecAutofeatureException.class, failure.getSuppressed()[0]);
        assertNull(postFailure.getCause());
        assertTrue(postFailure.getDetails().orElseThrow().contains("IllegalStateException: log"));
        assertSame(failure, writers.metric.exception());
        assertEquals(List.of("autoverify: passed", "autoauth: allowed", "business", "log", "metric"), writers.events);
    }

    @Test
    void postHookFailurePropagatesWithoutChangingTheRecordedOutcome() {
        var completions = new ArrayList<Boolean>();
        this.context.getInnerFlow().addSharedResource("transaction", new Object(), completions::add);
        writers.logFailure = new IllegalStateException("log");
        var failure = assertThrows(PostExecAutofeatureException.class, () -> this.greeting.execute(new Input("Ada"), this.context));
        assertNull(failure.getCause());
        assertTrue(failure.getDetails().orElseThrow().contains("IllegalStateException: log"));
        assertTrue(this.context.getInnerFlow().wasSuccessful());
        assertTrue(writers.metric.successful());
        assertEquals(List.of(true), completions);
        assertEquals(List.of("autoverify: passed", "autoauth: allowed", "business", "log", "metric"), writers.events);
    }

    @Test
    void internalUseCasesAlsoStartInboundFlows() {
        assertEquals("Ada", new InternalFunction().execute(new Input("Ada"), this.context));
        assertEquals(Direction.INBOUND, this.context.getInnerFlow().getDirection());
        assertTrue(this.context.getInnerFlow().wasSuccessful());
    }

    private record Input(@NotBlank String name, @ResourceOwnerId String ownerId) {
        Input(String name) {
            this(name, "test");
        }
    }

    @UseCase(boundary = UseCase.Boundary.INTERNAL, authorization = UseCase.Authorization.SCOPES, requirement = "sync")
    private static class InternalFunction extends FunctionUseCase<Input, String> {
        @Override
        protected String runInternalFlow(Input input, ExecutionContext context) {
            return input.name();
        }
    }

    private static final class DerivedFunction extends InternalFunction {}

    @UseCase(boundary = UseCase.Boundary.EDGE, authorization = UseCase.Authorization.RBAC, requirement = "greet")
    private final class Greeting extends FunctionUseCase<Input, String> {
        private RuntimeException failure;

        @Override
        protected String runInternalFlow(Input input, ExecutionContext current) {
            assertSame(FunctionUseCaseTest.this.context, current);
            assertNotNull(current.getInnerFlow().getStartTime());
            assertNull(current.getInnerFlow().getEndTime());
            writers.events.addAll(current.getInnerFlow().getAnnotations());
            writers.events.add("business");
            if (this.failure != null) {
                throw this.failure;
            }
            return "Hello " + input.name();
        }
    }
}
