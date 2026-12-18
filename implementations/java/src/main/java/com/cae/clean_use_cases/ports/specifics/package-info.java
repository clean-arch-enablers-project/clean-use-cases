/**
 * Provides function, consumer, supplier and runnable dependency ports.
 * Declare a contract with {@link com.cae.clean_ontology.Port} and implement {@code runStep}
 * in the adapter. Call {@code execute} with the current workflow's execution context.
 * Only function ports use the step input for optional result caching.
 */
package com.cae.clean_use_cases.ports.specifics;
