package com.cae.clean_use_cases.specifics;

import com.cae.clean_autofeatures.autoretry.annotations.Autoretry;
import com.cae.clean_autofeatures.autoverify.annotations.NotBlank;
import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_mapped_exceptions.specifics.InputMappedException;
import com.cae.clean_mapped_exceptions.specifics.InternalMappedException;
import com.cae.clean_ontology.UseCase;
import com.cae.clean_trier.retry.NoRetriesLeftException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class FunctionUseCaseAutoretryTest extends UseCaseTestSupport {
    private final Input input = new Input("Ada");
    private final ExecutionContext context = contextWithScopes("retry");

    @Test
    void retriesOnlyTheBusinessFlowWithTheSameInputAndContext() {
        var function = new RetryingFunction(new NumberFormatException(), new IllegalStateException());

        assertEquals("Ada", function.execute(this.input, this.context));

        assertEquals(List.of("attempt", "attempt", "attempt", "log", "metric"), writers.events);
        assertEquals(List.of("autoverify: passed", "autoauth: allowed"), this.context.getInnerFlow().getAnnotations());
        assertEquals("Ada", this.context.getInnerFlow().getOutput().orElseThrow());
        assertTrue(writers.metric.successful());
    }

    @Test
    void recordsExhaustionWithTheLastCauseAndRenewsTheBudgetOnTheNextInvocation() {
        var last = new IllegalStateException("last");
        var function = new RetryingFunction(new IllegalStateException(), new IllegalStateException(),
                last, new IllegalStateException());

        var failure = assertThrows(NoRetriesLeftException.class, () -> function.execute(this.input, this.context));

        assertSame(last, failure.getCause());
        assertEquals(2, failure.getFailureStatus().totalOfRetries());
        assertSame(failure, this.context.getInnerFlow().getException().orElseThrow());
        assertSame(failure, writers.metric.exception());
        assertEquals(List.of("attempt", "attempt", "attempt", "log", "metric"), writers.events);

        var next = contextWithScopes("retry");
        function.expectedContext = next;
        assertEquals("Ada", function.execute(this.input, next));
        assertEquals(5, function.attempts);
    }

    @Test
    void mapsAnUnmatchedUnexpectedFailureWithoutRetrying() {
        var original = new UnsupportedOperationException();
        var function = new RetryingFunction(original);

        var failure = assertThrows(InternalMappedException.class, () -> function.execute(this.input, this.context));

        assertSame(original, failure.getCause());
        assertSame(failure, writers.metric.exception());
        assertEquals(1, function.attempts);
    }

    @Test
    void preservesAnUnmatchedMappedFailure() {
        var original = new InternalMappedException("failed");
        var function = new RetryingFunction(original);

        assertSame(original, assertThrows(InternalMappedException.class, () -> function.execute(this.input, this.context)));
        assertEquals(1, function.attempts);
    }

    @Test
    void verificationFailureNeverEntersTheRetryLoop() {
        var function = new RetryingFunction();
        assertThrows(InputMappedException.class, () -> function.execute(new Input(" "), this.context));
        assertEquals(List.of("log", "metric"), writers.events);
        assertEquals(List.of("autoverify: rejected"), this.context.getInnerFlow().getAnnotations());
    }

    private record Input(@NotBlank String name) {}

    @UseCase(boundary = UseCase.Boundary.INTERNAL, authorization = UseCase.Authorization.SCOPES, requirement = "retry")
    @Autoretry({
            @Autoretry.Policy(exceptionType = IllegalArgumentException.class, maxRetries = 1,
                    baseTime = 0, timeUnit = TimeUnit.MILLISECONDS),
            @Autoretry.Policy(exceptionType = IllegalStateException.class, maxRetries = 2,
                    baseTime = 0, timeUnit = TimeUnit.MILLISECONDS),
            @Autoretry.Policy(exceptionType = InputMappedException.class, maxRetries = 1,
                    baseTime = 0, timeUnit = TimeUnit.MILLISECONDS)
    })
    private final class RetryingFunction extends FunctionUseCase<Input, String> {
        private final RuntimeException[] failures;
        private ExecutionContext expectedContext = FunctionUseCaseAutoretryTest.this.context;
        private int attempts;

        RetryingFunction(RuntimeException... failures) {
            this.failures = failures;
        }

        @Override
        protected String runInternalFlow(Input value, ExecutionContext current) {
            assertSame(FunctionUseCaseAutoretryTest.this.input, value);
            assertSame(this.expectedContext, current);
            writers.events.add("attempt");
            int attempt = this.attempts++;
            if (attempt < this.failures.length) {
                throw this.failures[attempt];
            }
            return value.name();
        }
    }
}
