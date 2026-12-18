/**
 * Defines the workflow boundary and resolves declarations for authorization, retries and caching.
 * Use a fresh execution context per invocation. The use case owns the inbound inner flow
 * and runs the configured post-execution hooks after recording the outcome.
 */
package com.cae.clean_use_cases;
