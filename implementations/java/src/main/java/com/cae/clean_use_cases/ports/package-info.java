/**
 * Resolves dependency contracts and tracks adapter calls in the caller's inner flow.
 * Each invocation adds a separate outbound step. A caller may recover from a failed step
 * and still complete its own workflow successfully.
 */
package com.cae.clean_use_cases.ports;
