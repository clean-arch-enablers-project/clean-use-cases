package com.cae.clean_use_cases.exceptions;

import com.cae.clean_mapped_exceptions.specifics.InternalMappedException;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Reports failures from post-execution hooks in execution order.
 * The diagnostic details contain each exception's simple type name and message.
 * Individual failures are recorded as text only.
 */
public class PostExecAutofeatureException extends InternalMappedException {

    /**
     * Builds a single report for the completed workflow.
     * @param useCaseName the name of the completed use case
     * @param postExecAutofeatureFailures the exceptions collected while running its hooks
     */
    public PostExecAutofeatureException(String useCaseName, List<Exception> postExecAutofeatureFailures) {
        super(
                "'" + useCaseName + "' had at least one exception thrown during the execution of post-exec autofeatures",
                postExecAutofeatureFailures.stream()
                        .map(failure -> failure.getClass().getSimpleName() + ": " + failure.getMessage())
                        .collect(Collectors.joining("\n", "More details:\n", ""))
        );
    }

}
