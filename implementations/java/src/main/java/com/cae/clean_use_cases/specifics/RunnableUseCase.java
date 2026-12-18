package com.cae.clean_use_cases.specifics;

import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_trier.Trier;
import com.cae.clean_use_cases.UseCase;

/** A use case that requires no business input and completes without a result. */
public abstract class RunnableUseCase extends UseCase {

    /** Uses the application-wide hooks enabled through Clean Setup. */
    protected RunnableUseCase() {}

    /**
     * Runs the business flow after pre-execution hooks and authorization.
     * Retry policies apply only to the business flow. Post-execution hooks
     * run once after the final outcome is recorded.
     * @param context the execution context for this invocation
     */
    public void execute(ExecutionContext context) {
        var flow = context.startInnerFlowAsInbound(this.metadata.getName());
        try {
            this.runGlobalPreExecAutofeaturesOn(context);
            this.validateAuthBasedOn(context);
            Trier.of(() -> this.runInternalFlow(context))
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

    /**
     * Performs the business operation inside the started flow.
     * @param context the current execution context
     */
    protected abstract void runInternalFlow(ExecutionContext context);
}
