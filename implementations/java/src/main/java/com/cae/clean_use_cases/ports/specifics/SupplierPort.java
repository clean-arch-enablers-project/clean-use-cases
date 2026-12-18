package com.cae.clean_use_cases.ports.specifics;

import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_trier.Trier;
import com.cae.clean_use_cases.ports.Port;

import java.util.Map;

/**
 * A dependency operation without input that returns a result.
 * @param <O> the result type
 */
public abstract class SupplierPort<O> extends Port {
    /** Resolves the port's execution policies. */
    protected SupplierPort() {}

    /**
     * Records one outbound step for this invocation, including any retries.
     * @param context the caller's execution context
     * @return the dependency result
     */
    public final O execute(ExecutionContext context) {
        var step = context.getInnerFlow().addOutboundStepOf(this.metadata.getName());
        O output;
        try {
            output = Trier.of(() -> this.runStep(context))
                    .retryOn(this.metadata.getAutoretryPoliciesPerExceptionType().orElse(Map.of()))
                    .onUnexpectedExceptions(this::handleUnmappedException)
                    .execute();
        }
        catch (Exception failure) {
            step.complete(failure);
            throw failure;
        }
        step.complete(output);
        return output;
    }

    /**
     * Performs the adapter operation.
     * @param context the caller's execution context
     * @return the dependency result
     */
    protected abstract O runStep(ExecutionContext context);
}
