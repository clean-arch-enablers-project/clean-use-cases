package com.cae.clean_use_cases.ports.specifics;

import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_mapped_exceptions.specifics.InputMappedException;
import com.cae.clean_trier.Trier;
import com.cae.clean_use_cases.ports.Port;

import java.util.Map;

/**
 * A dependency operation with input that completes without a result.
 * @param <I> the input type
 */
public abstract class ConsumerPort<I> extends Port {
    /** Resolves the port's execution policies. */
    protected ConsumerPort() {}

    /**
     * Records one outbound step for this invocation, including any retries.
     * @param input the dependency input
     * @param context the caller's execution context
     * @throws InputMappedException if the input is null
     */
    public final void execute(I input, ExecutionContext context) {
        var step = context.getInnerFlow().addOutboundStepOf(this.metadata.getName(), input);
        try {
            this.requireInput(input);
            Trier.of(() -> this.runStep(input, context))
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

    private void requireInput(I input) {
        if (input == null) {
            throw new InputMappedException(
                    "ConsumerPort types require non-null input objects",
                    "If you want to have ports with no input, try using SupplierPort (if it is supposed to have output) or RunnablePort (if no output is expected) instead."
            );
        }
    }

    /**
     * Performs the adapter operation.
     * @param input the dependency input
     * @param context the caller's execution context
     */
    protected abstract void runStep(I input, ExecutionContext context);
}
