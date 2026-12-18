package com.cae.clean_use_cases.specifics;

import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_mapped_exceptions.specifics.InputMappedException;
import com.cae.clean_trier.Trier;
import com.cae.clean_use_cases.UseCase;

/**
 * A use case that accepts input and completes without a result.
 * @param <I> the input type
 */
public abstract class ConsumerUseCase<I> extends UseCase {

    /** Uses the application-wide hooks enabled through Clean Setup. */
    protected ConsumerUseCase() {}

    /**
     * Runs the business flow after input validation and authorization.
     * Retry policies apply only to the business flow. Post-execution hooks
     * run once after the final outcome is recorded.
     * @param input the non-null workflow input
     * @param context the execution context for this invocation
     */
    public void execute(I input, ExecutionContext context) {
        var flow = context.startInnerFlowAsInbound(this.metadata.getName(), input);
        try {
            this.requireInput(input);
            this.runGlobalPreExecAutofeaturesOn(context);
            this.validateAuthBasedOn(context);
            Trier.of(() -> this.runInternalFlow(input, context))
                    .retryOn(this.metadata.getAutoretryPoliciesPerExceptionType().orElse(null))
                    .onUnexpectedExceptions(this::handleUnmappedException)
                    .execute();
        }
        catch (Exception failure) {
            flow.complete(failure);
            this.runGlobalPostExecAutofeaturesOn(context);
            throw failure;
        }
        flow.complete();
        this.runGlobalPostExecAutofeaturesOn(context);
    }

    private void requireInput(I input) {
        if (input == null)
            throw new InputMappedException(
                    "ConsumerUseCase types require non-null input objects",
                    "If you want to have use cases with no input, try using SupplierUseCase (if it is supposed to have output) or RunnableUseCase (if no output is expected) instead."
            );
    }

    /**
     * Performs the business operation inside the started flow.
     * @param input the workflow input
     * @param context the current execution context
     */
    protected abstract void runInternalFlow(I input, ExecutionContext context);
}
