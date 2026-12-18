package com.cae.clean_use_cases.ports;

import com.cae.clean_mapped_exceptions.specifics.InternalMappedException;

/**
 * Tracks a dependency call as one outbound step within the caller's inner flow.
 * Register each adapter as a singleton for the lifetime of the process.
 * Keep invocation state in local variables and the caller's execution context.
 */
public abstract class Port {
    /** Contract identity and policies shared by this adapter's invocations. */
    protected final PortMetadata metadata;

    /** Resolves the annotated dependency contract implemented by this adapter. */
    protected Port() {
        this.metadata = new PortMetadata(this.getClass());
    }

    /** {@return the dependency contract and its execution policies} */
    public final PortMetadata getMetadata() {
        return this.metadata;
    }

    /**
     * Identifies the failed dependency operation while preserving the original cause.
     * @param failure the unexpected adapter exception
     * @return the mapped failure to record on the step
     */
    protected final InternalMappedException handleUnmappedException(Exception failure) {
        return new InternalMappedException(
                "Port '" + this.metadata.getName() + "' failed",
                failure.getClass().getSimpleName() + ": " + failure.getMessage(),
                failure);
    }
}
