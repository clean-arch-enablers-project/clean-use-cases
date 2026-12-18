package com.cae.clean_use_cases.specifics;

import com.cae.clean_autofeatures.autocache.AutocacheEngine;
import com.cae.clean_autofeatures.autocache.Cache;
import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_mapped_exceptions.specifics.InputMappedException;
import com.cae.clean_trier.Trier;
import com.cae.clean_use_cases.UseCase;

import java.util.Optional;

/**
 * A use case that accepts input and returns a result.
 * Reuse the same instance for the lifetime of the application.
 * @param <I> the input type
 * @param <O> the result type
 */
public abstract class FunctionUseCase<I, O> extends UseCase {

    private final Cache<O> cache;

    /** Uses the application-wide hooks enabled through Clean Setup. */
    protected FunctionUseCase() {
        this.cache = this.metadata
                .getAutocacheDefinition()
                .<Cache<O>>map(AutocacheEngine.SINGLETON::createLocalCache)
                .orElse(null);
    }

    /**
     * Runs pre-execution hooks before the business flow and post-execution hooks
     * after recording its outcome, including failures during pre-execution.
     * Declared retry policies apply only to the business flow. Post-execution
     * hooks see the final outcome. Their failures are reported together in one
     * exception, which is suppressed on the workflow failure if one exists.
     * @param input the non-null workflow input
     * @param context the execution context for this invocation
     * @return the result of the business flow
     */
    public O execute(I input, ExecutionContext context) {
        var flow = context.startInnerFlowAsInbound(this.metadata.getName(), input);
        O output;
        try {
            this.requireInput(input);
            this.runGlobalPreExecAutofeaturesOn(context);
            this.validateAuthBasedOn(context);
            output = this.getOutputFor(input, context);
        }
        catch (Exception failure) {
            flow.complete(failure);
            this.runGlobalPostExecAutofeaturesOn(context);
            throw failure;
        }
        flow.complete(output);
        this.runGlobalPostExecAutofeaturesOn(context);
        return output;
    }

    private void requireInput(I input) {
        if (input == null)
            throw new InputMappedException(
                    "FunctionUseCase types require non-null input objects",
                    "If you want to have use cases with no input, try using SupplierUseCase (if it is supposed to have output) or RunnableUseCase (if no output is expected) instead."
            );
    }

    private O getOutputFor(I input, ExecutionContext context) {
        return Optional.ofNullable(this.cache)
                .flatMap(cache -> AutocacheEngine.SINGLETON.get(context.getInnerFlow(), cache))
                .orElseGet(() -> this.produceOutputFor(input, context));
    }

    private O produceOutputFor(I input, ExecutionContext context) {
        var output = Trier.of(() -> this.runInternalFlow(input, context))
                .retryOn(this.metadata.getAutoretryPoliciesPerExceptionType().orElse(null))
                .onUnexpectedExceptions(this::handleUnmappedException)
                .execute();
        if (this.metadata.autocacheIsEnabled())
                AutocacheEngine.SINGLETON.put(context.getInnerFlow(), this.cache, output);
        return output;
    }

    /**
     * Performs the business operation inside the started flow.
     * @param input the workflow input
     * @param context the current execution context
     * @return the workflow result
     */
    protected abstract O runInternalFlow(I input, ExecutionContext context);

}
