package com.cae.clean_use_cases.specifics;

import com.cae.clean_autofeatures.autoauth.models.Action;
import com.cae.clean_autofeatures.autoauth.models.Role;
import com.cae.clean_autofeatures.autoauth.retrievers.RoleRetriever;
import com.cae.clean_autofeatures.autolog.LogWriter;
import com.cae.clean_autofeatures.autometrics.Metric;
import com.cae.clean_autofeatures.autometrics.MetricWriter;
import com.cae.clean_execution_context.Actor;
import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_setup.CleanSetup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Registers the default test writers once for all use-case tests. */
@ResourceLock("CleanSetup.SINGLETON")
abstract class UseCaseTestSupport {
    static final TestWriters writers = new TestWriters();

    static {
        CleanSetup.SINGLETON
                .autoauth().roleRetriever(new TestRoles()).done()
                .autoverify().done()
                .autometrics().sendMetricsAsync(false).addWriter(writers).done()
                .autolog().logAsync(false).addWriter(writers).done();
    }

    static ExecutionContext contextWithScopes(String... scopes) {
        return ExecutionContext.ofRandomCorrelationId(new TestActor("test", List.of(scopes)));
    }

    private record TestActor(String id, List<String> scopes) implements Actor {
        @Override public String getId() { return this.id; }
        @Override public List<String> getScopes() { return this.scopes; }
    }

    private static final class TestRoles implements RoleRetriever {
        @Override
        public Optional<Role> findAllowingRole(Actor actor, Action action, String ownerId) {
            if (!actor.getId().equals(ownerId)) {
                return Optional.empty();
            }
            var role = new Role();
            role.setOwnerId(ownerId);
            return Optional.of(role);
        }

        @Override
        public Optional<Role> findForbiddingRole(Actor actor, Action action, String ownerId) {
            return Optional.empty();
        }
    }

    @AfterEach
    void resetWriters() {
        writers.events.clear();
        writers.metrics.clear();
        writers.metric = null;
        writers.logFailure = null;
    }

    static final class TestWriters implements LogWriter, MetricWriter {
        final List<String> events = new ArrayList<>();
        final List<Metric> metrics = new ArrayList<>();
        Metric metric;
        RuntimeException logFailure;

        @Override
        public void writeMetric(Metric value) {
            this.events.add("metric");
            this.metrics.add(value);
            this.metric = value;
        }

        @Override
        public void writeInfo(String message) {
            this.recordLog();
        }

        @Override
        public void writeWarning(String message) {
            this.recordLog();
        }

        @Override
        public void writeError(String message) {
            this.recordLog();
        }

        private void recordLog() {
            this.events.add("log");
            if (this.logFailure != null) {
                throw this.logFailure;
            }
        }
    }
}
