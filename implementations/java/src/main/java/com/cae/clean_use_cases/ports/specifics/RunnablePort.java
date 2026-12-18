package com.cae.clean_use_cases.ports.specifics;

import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_trier.Trier;
import com.cae.clean_use_cases.ports.Port;

import java.util.Map;

/**
 * A dependency operation without input that completes without a result.
 */
public abstract class RunnablePort extends Port {
    /** Resolves the port's execution policies. */
    protected RunnablePort() {}

    /**
     * Records one outbound step for this invocation, including any retries.
     * @param context the caller's execution context
     */
    public final void execute(ExecutionContext context) {
        var step = context.getInnerFlow().addOutboundStepOf(this.metadata.getName());
        try {
            Trier.of(() -> this.runStep(context))
                    .retryOn(this.metadata.getAutoretryPoliciesPerExceptionType().orElse(Map.of()))
                    .onUnexpectedExceptions(this::handleUnmappedException)
                    .execute();
        }
        catch (Exception failure) {
            step.complete(failure);
            throw failure;
        }
        step.complete();
    }

    /**
     * Performs the adapter operation.
     * @param context the caller's execution context
     */
    protected abstract void runStep(ExecutionContext context);
}
