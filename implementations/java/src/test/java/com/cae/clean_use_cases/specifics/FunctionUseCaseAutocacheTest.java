package com.cae.clean_use_cases.specifics;

import com.cae.clean_autofeatures.autocache.AutocacheEvictionTypes;
import com.cae.clean_autofeatures.autocache.annotations.Autocache;
import com.cae.clean_autofeatures.autocache.annotations.AutocacheKey;
import com.cae.clean_autofeatures.autoretry.annotations.Autoretry;
import com.cae.clean_autofeatures.autoverify.annotations.NotBlank;
import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_mapped_exceptions.specifics.InputMappedException;
import com.cae.clean_mapped_exceptions.specifics.NotAuthorizedMappedException;
import com.cae.clean_ontology.UseCase;
import com.cae.clean_trier.retry.NoRetriesLeftException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class FunctionUseCaseAutocacheTest extends UseCaseTestSupport {
    private final Lookup lookup = new Lookup();
    private final Input input = new Input("one", "Ada");

    @Test
    void cachesTheSuccessfulRetryAndStillRunsHooksOnHits() {
        this.lookup.failuresRemaining = 1;
        var miss = contextWithScopes("read");
        var hit = contextWithScopes("read");

        assertEquals("Ada", this.lookup.execute(this.input, miss));
        assertEquals("Ada", this.lookup.execute(this.input, hit));

        assertEquals(2, this.lookup.attempts);
        assertEquals(List.of("autoverify: passed", "autoauth: allowed", "autocache: miss",
                "autocache: write completed"), miss.getInnerFlow().getAnnotations());
        assertEquals(List.of("autoverify: passed", "autoauth: allowed", "autocache: hit"),
                hit.getInnerFlow().getAnnotations());
        assertEquals(List.of("log", "metric", "log", "metric"), writers.events);
        assertEquals("Ada", hit.getInnerFlow().getOutput().orElseThrow());
    }

    @Test
    void verifiesAndAuthorizesBeforeReadingAPopulatedCache() {
        this.lookup.execute(this.input, contextWithScopes("read"));
        var invalid = new Input(this.input.key(), " ");
        assertThrows(InputMappedException.class, () -> this.lookup.execute(invalid, contextWithScopes("read")));
        assertThrows(NotAuthorizedMappedException.class, () -> this.lookup.execute(this.input, contextWithScopes()));
        assertEquals(1, this.lookup.attempts);
    }

    @Test
    void failuresAndNullResultsLeaveTheKeyAvailable() {
        this.lookup.failuresRemaining = 2;
        assertThrows(NoRetriesLeftException.class, () -> this.lookup.execute(this.input, contextWithScopes("read")));
        var empty = contextWithScopes("read");
        this.lookup.returnNull = true;
        assertNull(this.lookup.execute(this.input, empty));
        assertTrue(empty.getInnerFlow().getAnnotations().contains("autocache: write skipped"));

        this.lookup.returnNull = false;
        assertEquals("Ada", this.lookup.execute(this.input, contextWithScopes("read")));
        assertEquals("Grace", this.lookup.execute(new Input("two", "Grace"), contextWithScopes("read")));
        assertEquals(5, this.lookup.attempts);
    }

    private record Input(@AutocacheKey String key, @NotBlank String name) {}

    @UseCase(boundary = UseCase.Boundary.INTERNAL, authorization = UseCase.Authorization.SCOPES, requirement = "read")
    @Autocache(ttl = 1, ttlTimeUnit = TimeUnit.MINUTES, evictionType = AutocacheEvictionTypes.LRU)
    @Autoretry(@Autoretry.Policy(exceptionType = IllegalStateException.class, maxRetries = 1,
            baseTime = 0, timeUnit = TimeUnit.MILLISECONDS))
    private static final class Lookup extends FunctionUseCase<Input, String> {
        private int attempts;
        private int failuresRemaining;
        private boolean returnNull;

        @Override
        protected String runInternalFlow(Input input, ExecutionContext context) {
            this.attempts++;
            if (this.failuresRemaining > 0) {
                this.failuresRemaining--;
                throw new IllegalStateException("Lookup unavailable");
            }
            return this.returnNull ? null : input.name();
        }
    }
}
