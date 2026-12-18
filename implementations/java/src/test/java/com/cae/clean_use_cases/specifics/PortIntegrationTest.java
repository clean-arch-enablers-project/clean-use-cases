package com.cae.clean_use_cases.specifics;

import com.cae.clean_execution_context.Direction;
import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_mapped_exceptions.specifics.InternalMappedException;
import com.cae.clean_ontology.Port;
import com.cae.clean_ontology.UseCase;
import com.cae.clean_use_cases.ports.specifics.ConsumerPort;
import com.cae.clean_use_cases.ports.specifics.FunctionPort;
import com.cae.clean_use_cases.ports.specifics.RunnablePort;
import com.cae.clean_use_cases.ports.specifics.SupplierPort;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PortIntegrationTest extends UseCaseTestSupport {
    @Test
    void allFourPortsContributeStepsToOneInboundFlow() {
        var context = contextWithScopes("sync");
        var flow = context.getInnerFlow();
        var completions = new ArrayList<Boolean>();
        flow.addSharedResource("transaction", new Object(), completions::add);

        assertEquals("saved", new Sync().execute("request", context));

        assertSame(flow, context.getInnerFlow());
        assertEquals("Sync", flow.getId());
        assertEquals(Direction.INBOUND, flow.getDirection());
        assertEquals("request", flow.getInput().orElseThrow());
        assertEquals("saved", flow.getOutput().orElseThrow());
        assertTrue(flow.wasSuccessful());
        assertEquals(List.of(true), completions);
        assertFlowAndStepMetrics();
        assertEquals(List.of("autoverify: passed", "autoauth: allowed"), flow.getAnnotations());

        var steps = flow.getSteps();
        assertEquals(4, steps.size());
        for (var step : steps) {
            assertEquals(Direction.OUTBOUND, step.getDirection());
            assertNotNull(step.getStartTime());
            assertNotNull(step.getEndTime());
            assertTrue(step.wasSuccessful());
        }
        assertEquals("Check", steps.get(0).getId());
        assertTrue(steps.get(0).getInput().isEmpty());
        assertEquals("item", steps.get(0).getOutput().orElseThrow());
        assertEquals("Load", steps.get(1).getId());
        assertEquals("item", steps.get(1).getInput().orElseThrow());
        assertEquals("record", steps.get(1).getOutput().orElseThrow());
        assertEquals("Save", steps.get(2).getId());
        assertEquals("record", steps.get(2).getInput().orElseThrow());
        assertTrue(steps.get(2).getOutput().isEmpty());
        assertEquals("Flush", steps.get(3).getId());
        assertTrue(steps.get(3).getInput().isEmpty());
        assertTrue(steps.get(3).getOutput().isEmpty());
    }

    @Test
    void recoveredPortFailureDoesNotFailTheUseCase() {
        var context = contextWithScopes("sync");
        var sync = new Sync();
        sync.flush.failure = new IllegalStateException("offline");

        assertEquals("pending", sync.execute("request", context));

        var flow = context.getInnerFlow();
        var step = flow.getSteps().getLast();
        var failure = assertInstanceOf(InternalMappedException.class, step.getException().orElseThrow());
        assertSame(sync.flush.failure, failure.getCause());
        assertTrue(failure.getMessage().contains("Flush"));
        assertFalse(step.wasSuccessful());
        assertNotNull(step.getEndTime());
        assertTrue(flow.wasSuccessful());
        assertFlowAndStepMetrics();
        assertFalse(writers.metrics.getLast().successful());
        assertSame(failure, writers.metrics.getLast().exception());
    }

    private static void assertFlowAndStepMetrics() {
        assertEquals(List.of("check", "load", "save", "flush", "log",
                "metric", "metric", "metric", "metric", "metric"), writers.events);
        var parent = writers.metrics.getFirst();
        assertEquals("Sync", parent.unitId());
        assertNull(parent.parentUnitId());
        assertTrue(parent.successful());
        var steps = writers.metrics.subList(1, writers.metrics.size());
        assertEquals(List.of("Check", "Load", "Save", "Flush"), steps.stream().map(metric -> metric.unitId()).toList());
        steps.forEach(metric -> assertEquals("Sync", metric.parentUnitId()));
    }

    @UseCase(boundary = UseCase.Boundary.INTERNAL, authorization = UseCase.Authorization.SCOPES, requirement = "sync")
    private static final class Sync extends FunctionUseCase<String, String> {
        private final Check check = new Check();
        private final Load load = new Load();
        private final Save save = new Save();
        private final Flush flush = new Flush();

        @Override
        protected String runInternalFlow(String input, ExecutionContext context) {
            var id = this.check.execute(context);
            this.save.execute(this.load.execute(id, context), context);
            try {
                this.flush.execute(context);
            } catch (InternalMappedException failure) {
                assertSame(failure, context.getInnerFlow().getSteps().getLast().getException().orElseThrow());
                return "pending";
            }
            assertNull(context.getInnerFlow().getEndTime());
            return "saved";
        }
    }

    @Port(necessityType = Port.NecessityType.EXTERNAL_SERVICE)
    private static final class Check extends SupplierPort<String> {
        @Override protected String runStep(ExecutionContext context) {
            writers.events.add("check");
            return "item";
        }
    }

    @Port(necessityType = Port.NecessityType.PERSISTENCE_LAYER)
    private static final class Load extends FunctionPort<String, String> {
        @Override protected String runStep(String input, ExecutionContext context) {
            writers.events.add("load");
            return "record";
        }
    }

    @Port(necessityType = Port.NecessityType.PERSISTENCE_LAYER)
    private static final class Save extends ConsumerPort<String> {
        @Override protected void runStep(String input, ExecutionContext context) {
            writers.events.add("save");
        }
    }

    @Port(necessityType = Port.NecessityType.PERSISTENCE_LAYER)
    private static final class Flush extends RunnablePort {
        private RuntimeException failure;

        @Override protected void runStep(ExecutionContext context) {
            writers.events.add("flush");
            if (this.failure != null) {
                throw this.failure;
            }
        }
    }
}
