package com.cae.clean_use_cases.ports.specifics;

import com.cae.clean_autofeatures.autocache.AutocacheEngine;
import com.cae.clean_autofeatures.autocache.Cache;
import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_execution_context.StepUnit;
import com.cae.clean_mapped_exceptions.specifics.InputMappedException;
import com.cae.clean_trier.Trier;
import com.cae.clean_use_cases.ports.Port;

import java.util.Map;
import java.util.Optional;

/**
 * A dependency operation with input that returns a result.
 * A cached adapter shares its local cache across calls for the lifetime of the process.
 * @param <I> the input type
 * @param <O> the result type
 */
public abstract class FunctionPort<I, O> extends Port {
    private final Optional<Cache<O>> cache;

    /** Resolves the port's execution policies. */
    protected FunctionPort() {
        this.cache = this.metadata.getAutocacheDefinition()
                .map(AutocacheEngine.SINGLETON::createLocalCache);
    }

    /**
     * Records one outbound step for this invocation, including any retries.
     * @param input the dependency input
     * @param context the caller's execution context
     * @throws InputMappedException if the input is null
     * @return the dependency result
     */
    public final O execute(I input, ExecutionContext context) {
        var step = context.getInnerFlow().addOutboundStepOf(this.metadata.getName(), input);
        O output;
        try {
            this.requireInput(input);
            output = this.cache.flatMap(cache -> AutocacheEngine.SINGLETON.get(step, cache))
                    .orElseGet(() -> this.produceOutputFor(input, context, step));
        }
        catch (Exception failure) {
            step.complete(failure);
            throw failure;
        }
        step.complete(output);
        return output;
    }

    private void requireInput(I input) {
        if (input == null) {
            throw new InputMappedException(
                    "FunctionPort types require non-null input objects",
                    "If you want to have ports with no input, try using SupplierPort (if it is supposed to have output) or RunnablePort (if no output is expected) instead."
            );
        }
    }

    private O produceOutputFor(I input, ExecutionContext context, StepUnit step) {
        var output = Trier.of(() -> this.runStep(input, context))
                .retryOn(this.metadata.getAutoretryPoliciesPerExceptionType().orElse(Map.of()))
                .onUnexpectedExceptions(this::handleUnmappedException)
                .execute();
        this.cache.ifPresent(cache -> AutocacheEngine.SINGLETON.put(step, cache, output));
        return output;
    }

    /**
     * Performs the adapter operation.
     * @param input the dependency input
     * @param context the caller's execution context
     * @return the dependency result
     */
    protected abstract O runStep(I input, ExecutionContext context);
}
