package com.cae.clean_use_cases.specifics;

import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_trier.Trier;
import com.cae.clean_use_cases.UseCase;

/**
 * A use case that returns a result without requiring business input.
 * @param <O> the result type
 */
public abstract class SupplierUseCase<O> extends UseCase {

    /** Uses the application-wide hooks enabled through Clean Setup. */
    protected SupplierUseCase() {}

    /**
     * Runs the business flow after pre-execution hooks and authorization.
     * Retry policies apply only to the business flow. Post-execution hooks
     * run once after the final outcome is recorded.
     * @param context the execution context for this invocation
     * @return the result of the business flow
     */
    public O execute(ExecutionContext context) {
        var flow = context.startInnerFlowAsInbound(this.metadata.getName());
        O output;
        try {
            this.runGlobalPreExecAutofeaturesOn(context);
            this.validateAuthBasedOn(context);
            output = Trier.of(() -> this.runInternalFlow(context))
                    .retryOn(this.metadata.getAutoretryPoliciesPerExceptionType().orElse(null))
                    .onUnexpectedExceptions(this::handleUnmappedException)
                    .execute();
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

    /**
     * Performs the business operation inside the started flow.
     * @param context the current execution context
     * @return the workflow result
     */
    protected abstract O runInternalFlow(ExecutionContext context);
}
