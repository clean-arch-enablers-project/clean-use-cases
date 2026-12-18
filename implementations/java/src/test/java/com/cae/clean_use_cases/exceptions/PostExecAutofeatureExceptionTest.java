package com.cae.clean_use_cases.exceptions;

import com.cae.clean_mapped_exceptions.specifics.InternalMappedException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PostExecAutofeatureExceptionTest {

    @Test
    void detailsListEveryFailureInExecutionOrder() {
        var logFailure = new IllegalStateException("log failed");
        var metricFailure = new IllegalArgumentException("invalid metric");
        var exception = new PostExecAutofeatureException("Greeting", List.of(logFailure, metricFailure));

        assertNull(exception.getCause());
        assertEquals(0, exception.getSuppressed().length);
        assertEquals("More details:\nIllegalStateException: log failed\nIllegalArgumentException: invalid metric",
                exception.getDetails().orElseThrow());
    }

    @Test
    void includesMappedFailureInDetailsWithoutSettingACause() {
        var failure = new InternalMappedException("log failed");
        var exception = new PostExecAutofeatureException("Greeting", List.of(failure));

        assertNull(exception.getCause());
        assertEquals("More details:\nInternalMappedException: log failed", exception.getDetails().orElseThrow());
    }

    @Test
    void emptyFailureListHasNoCause() {
        assertNull(new PostExecAutofeatureException("Greeting", List.of()).getCause());
    }
}
