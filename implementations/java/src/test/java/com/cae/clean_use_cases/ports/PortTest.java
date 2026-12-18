package com.cae.clean_use_cases.ports;

import com.cae.clean_autofeatures.autocache.AutocacheEvictionTypes;
import com.cae.clean_autofeatures.autocache.annotations.Autocache;
import com.cae.clean_autofeatures.autoretry.annotations.Autoretry;
import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_mapped_exceptions.specifics.InputMappedException;
import com.cae.clean_mapped_exceptions.specifics.InternalMappedException;
import com.cae.clean_ontology.Port;
import com.cae.clean_trier.retry.NoRetriesLeftException;
import com.cae.clean_use_cases.ports.specifics.ConsumerPort;
import com.cae.clean_use_cases.ports.specifics.FunctionPort;
import com.cae.clean_use_cases.ports.specifics.RunnablePort;
import com.cae.clean_use_cases.ports.specifics.SupplierPort;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class PortTest {
    private final ExecutionContext context = ExecutionContext.of("test");
    private final Adapter lookup = new Adapter();

    @Test
    void retriesWithinOneStepAndCachesByStepInputAcrossInvocations() {
        var flow = this.context.startInnerFlowAsInbound("checkout", "cart");
        assertEquals(Port.NecessityType.EXTERNAL_SERVICE, this.lookup.getMetadata().getNecessityType());
        this.lookup.failuresRemaining = 1;
        assertEquals("found A", this.lookup.execute("A", this.context));
        assertEquals("found B", this.lookup.execute("B", this.context));
        assertEquals("found A", this.lookup.execute("A", this.context));

        assertEquals(3, this.lookup.attempts);
        assertEquals(3, flow.getSteps().size());
        var miss = flow.getSteps().getFirst();
        assertEquals("Lookup", miss.getId());
        assertTrue(miss.wasSuccessful());
        assertEquals(List.of("autocache: miss", "autocache: write completed"), miss.getAnnotations());
        var hit = flow.getSteps().getLast();
        assertEquals(List.of("autocache: hit"), hit.getAnnotations());
        assertEquals("found A", hit.getOutput().orElseThrow());
        assertTrue(flow.getAnnotations().isEmpty());
        assertNull(flow.getEndTime());
    }

    @Test
    void reusesTheAdapterCacheAcrossFlowsWhileKeepingStepsSeparate() {
        var first = this.context.startInnerFlowAsInbound("checkout");
        assertEquals("found A", this.lookup.execute("A", this.context));
        first.complete();

        var next = ExecutionContext.of("next");
        var second = next.startInnerFlowAsInbound("checkout");
        assertEquals("found A", this.lookup.execute("A", next));

        assertEquals(1, this.lookup.attempts);
        assertEquals(1, first.getSteps().size());
        assertEquals(1, second.getSteps().size());
        assertNotSame(first.getSteps().getFirst(), second.getSteps().getFirst());
        assertEquals(List.of("autocache: hit"), second.getSteps().getFirst().getAnnotations());
    }

    @Test
    void failedAttemptsAndNullResultsLeaveTheCacheEmpty() {
        var flow = this.context.startInnerFlowAsInbound("checkout");
        this.lookup.failuresRemaining = 2;
        var failure = assertThrows(NoRetriesLeftException.class, () -> this.lookup.execute("A", this.context));
        assertSame(failure, flow.getSteps().getFirst().getException().orElseThrow());
        assertEquals(1, flow.getSteps().size());
        this.lookup.empty = true;
        assertNull(this.lookup.execute("A", this.context));
        assertTrue(flow.getSteps().getLast().getAnnotations().contains("autocache: write skipped"));
        this.lookup.empty = false;
        assertEquals("found A", this.lookup.execute("A", this.context));
        assertEquals(4, this.lookup.attempts);
    }

    @Test
    void nullInputFailsTheStepBeforeCacheOrAdapterExecution() {
        var flow = this.context.startInnerFlowAsInbound("checkout");
        var failure = assertThrows(InputMappedException.class, () -> this.lookup.execute(null, this.context));
        assertEquals("FunctionPort types require non-null input objects", failure.getBriefPublicMessage());
        var details = failure.getDetails().orElseThrow();
        assertTrue(details.contains("SupplierPort"));
        assertTrue(details.contains("RunnablePort"));
        var step = flow.getSteps().getFirst();
        assertSame(failure, step.getException().orElseThrow());
        assertNotNull(step.getEndTime());
        assertTrue(step.getAnnotations().isEmpty());
        assertEquals(0, this.lookup.attempts);
        var consumerFailure = assertThrows(InputMappedException.class, () -> new Writer().execute(null, this.context));
        assertEquals("ConsumerPort types require non-null input objects", consumerFailure.getBriefPublicMessage());
        assertEquals(details, consumerFailure.getDetails().orElseThrow());
        assertEquals(2, flow.getSteps().size());
        assertTrue(flow.getException().isEmpty());
    }

    @Test
    void unexpectedFunctionFailureIsMappedBeforeTheStepCompletes() {
        var flow = this.context.startInnerFlowAsInbound("checkout");
        var original = new UnsupportedOperationException("lookup unavailable");
        var lookup = new Lookup() {
            @Override
            protected String runStep(String input, ExecutionContext current) {
                throw original;
            }
        };

        var failure = assertThrows(InternalMappedException.class, () -> lookup.execute("A", this.context));

        assertSame(original, failure.getCause());
        var step = flow.getSteps().getFirst();
        assertSame(failure, step.getException().orElseThrow());
        assertEquals(List.of("autocache: miss"), step.getAnnotations());
        assertTrue(step.getOutput().isEmpty());
    }

    @Test
    void unexpectedConsumerFailureIsMappedOnTheStep() {
        var flow = this.context.startInnerFlowAsInbound("checkout");
        var original = new IllegalStateException("write failed");
        var writer = new Writer(original);

        var failure = assertThrows(InternalMappedException.class, () -> writer.execute("A", this.context));

        assertSame(original, failure.getCause());
        var step = flow.getSteps().getFirst();
        assertSame(failure, step.getException().orElseThrow());
        assertEquals("A", step.getInput().orElseThrow());
        assertTrue(step.getOutput().isEmpty());
    }

    @Test
    void preservesMappedAdapterFailureAndInterfaceContract() {
        var flow = this.context.startInnerFlowAsInbound("checkout");
        var writer = new Writer();
        var failure = assertThrows(InternalMappedException.class, () -> writer.execute("A", this.context));
        assertSame(writer.failure, failure);
        assertSame(failure, flow.getSteps().getFirst().getException().orElseThrow());
        assertEquals("Store", flow.getSteps().getFirst().getId());
    }

    @Test
    void supplierFailureCompletesOnlyTheOutboundStep() {
        var flow = this.context.startInnerFlowAsInbound("checkout", "cart");
        var supplier = new UnavailableSupplier();

        var failure = assertThrows(InternalMappedException.class, () -> supplier.execute(this.context));

        assertSame(supplier.failure, failure.getCause());
        assertEquals(1, flow.getSteps().size());
        var step = flow.getSteps().getFirst();
        assertSame(failure, step.getException().orElseThrow());
        assertNotNull(step.getEndTime());
        assertTrue(step.getInput().isEmpty());
        assertTrue(step.getOutput().isEmpty());
        assertTrue(flow.getException().isEmpty());
        assertNull(flow.getEndTime());
    }

    @Test
    void requiresAPortDeclaration() {
        assertThrows(InternalMappedException.class, () -> new RunnablePort() {
            @Override protected void runStep(ExecutionContext current) {}
        });
    }

    @Port(necessityType = Port.NecessityType.EXTERNAL_SERVICE)
    @Autocache(ttl = 1, ttlTimeUnit = TimeUnit.MINUTES, evictionType = AutocacheEvictionTypes.LRU)
    @Autoretry(@Autoretry.Policy(exceptionType = IllegalStateException.class, maxRetries = 1,
            baseTime = 0, timeUnit = TimeUnit.MILLISECONDS))
    private abstract static class Lookup extends FunctionPort<String, String> {}

    private static final class Adapter extends Lookup {
        private int attempts;
        private int failuresRemaining;
        private boolean empty;

        @Override
        protected String runStep(String input, ExecutionContext current) {
            this.attempts++;
            if (this.failuresRemaining > 0) {
                this.failuresRemaining--;
                throw new IllegalStateException("offline");
            }
            return this.empty ? null : "found " + input;
        }
    }

    @Port(necessityType = Port.NecessityType.EXTERNAL_SERVICE)
    private static final class UnavailableSupplier extends SupplierPort<String> {
        private final IllegalStateException failure = new IllegalStateException("offline");

        @Override
        protected String runStep(ExecutionContext current) {
            throw this.failure;
        }
    }

    @Port(necessityType = Port.NecessityType.PERSISTENCE_LAYER)
    private interface Store {
        void execute(String value, ExecutionContext current);
    }

    private static final class Writer extends ConsumerPort<String> implements Store {
        private final RuntimeException failure;

        Writer() {
            this(new InternalMappedException("write failed"));
        }

        Writer(RuntimeException failure) {
            this.failure = failure;
        }

        @Override
        protected void runStep(String value, ExecutionContext current) {
            throw this.failure;
        }
    }
}
