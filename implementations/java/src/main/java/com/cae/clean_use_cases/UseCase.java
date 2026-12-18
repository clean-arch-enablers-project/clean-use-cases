package com.cae.clean_use_cases;

import com.cae.clean_autofeatures.autoauth.AutoauthEngine;
import com.cae.clean_execution_context.ExecutionContext;
import com.cae.clean_mapped_exceptions.MappedException;
import com.cae.clean_mapped_exceptions.specifics.InternalMappedException;
import com.cae.clean_setup.ExecutionContextBasedAutofeaturesRepository;
import com.cae.clean_use_cases.exceptions.PostExecAutofeatureException;

import java.util.ArrayList;

/**
 * Common execution services for use cases declared with {@link com.cae.clean_ontology.UseCase}.
 * Register each use case as a process-wide singleton and pass a fresh context to each invocation.
 * Each invocation owns an inbound inner flow. Dependency calls contribute steps to that flow.
 * @see com.cae.clean_use_cases.specifics.FunctionUseCase
 * @see com.cae.clean_use_cases.ports.Port
 */
public abstract class UseCase {

    /** Contract and execution policies resolved for the concrete use case. */
    protected final Metadata metadata;
    /** Application-wide pre-execution and post-execution hooks. */
    protected final ExecutionContextBasedAutofeaturesRepository autofeatures;

    /**
     * Resolves the use-case declaration and connects to the configured hooks.
     * @throws InternalMappedException if the class hierarchy lacks a use-case declaration
     */
    protected UseCase() {
        this.metadata = Metadata.ofType(this.getClass());
        this.autofeatures = ExecutionContextBasedAutofeaturesRepository.SINGLETON;
    }

    /** {@return the metadata shared by invocations of this use case} */
    public Metadata getMetadata() {
        return this.metadata;
    }

    /**
     * Runs enabled hooks in registration order until one fails or all have run.
     * @param context the execution with a started inner flow
     */
    protected void runGlobalPreExecAutofeaturesOn(ExecutionContext context) {
        this.autofeatures.getEnabledPreExecAutofeatures()
                .forEach(preExecAutofeature -> preExecAutofeature.run(context));
    }

    /**
     * Checks the actor against the required authorization mode on the declaring class.
     * @param context the execution containing the actor and any business input
     */
    protected void validateAuthBasedOn(ExecutionContext context) {
        AutoauthEngine.SINGLETON.run(context, Metadata.useCaseDeclarationOf(this.getClass()));
    }

    /**
     * Translates an unexpected business failure while preserving the original cause.
     * @param unmappedException the failure reported by the business operation
     * @return a mapped failure identifying this use case
     */
    protected MappedException handleUnmappedException(Exception unmappedException){
        return new InternalMappedException(
            "Some unmapped exception was thrown during the " + this.getMetadata().getName() + " execution",
            unmappedException.getClass().getSimpleName() + ": " + unmappedException.getMessage(),
            unmappedException
        );
    }

    /**
     * Runs every enabled post-execution hook once, preserving the recorded outcome.
     * If the workflow failed, the combined hook failure is suppressed on that exception.
     * @param context the completed execution
     * @throws PostExecAutofeatureException if the workflow succeeded and any hook failed
     */
    protected void runGlobalPostExecAutofeaturesOn(ExecutionContext context) {
        var failuresDueToAutofeaturesExecution = new ArrayList<Exception>();
        for (var postExecAutofeature : this.autofeatures.getEnabledPostExecAutofeatures()){
            try {
                postExecAutofeature.run(context);
            } catch (Exception failure) {
                failuresDueToAutofeaturesExecution.add(failure);
            }
        }
        if (!failuresDueToAutofeaturesExecution.isEmpty()){
            var autofeaturesFailureOverallException = new PostExecAutofeatureException(
                    this.metadata.getName(),
                    failuresDueToAutofeaturesExecution
            );
            var originalException = context.getInnerFlow()
                    .getException();
            originalException.ifPresent(original -> original.addSuppressed(autofeaturesFailureOverallException));
            if (originalException.isEmpty())
                throw autofeaturesFailureOverallException;
        }

    }


}
