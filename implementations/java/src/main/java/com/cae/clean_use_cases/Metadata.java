package com.cae.clean_use_cases;


import com.cae.clean_autofeatures.autocache.AutocacheEvictionTypes;
import com.cae.clean_autofeatures.autocache.annotations.Autocache;
import com.cae.clean_autofeatures.autoretry.RetryPolicyConverter;
import com.cae.clean_autofeatures.autoretry.annotations.Autoretry;
import com.cae.clean_mapped_exceptions.specifics.InternalMappedException;
import com.cae.clean_trier.retry.RetryPolicy;

import java.lang.annotation.Annotation;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Resolves the use case's identity, authorization requirements and execution policies.
 * Each annotation is resolved independently, starting at the concrete class.
 */
public class Metadata {

    /**
     * Builds metadata and converts any retry declarations into executable policies.
     * @param name the name used for flow tracking
     * @param useCaseRawDefinition the required use-case declaration
     * @param autocacheRawDefinition the cache settings, or null when absent
     * @param autoretryRawDefinition the retry settings, or null when absent
     */
    protected Metadata(
            String name,
            com.cae.clean_ontology.UseCase useCaseRawDefinition,
            Autocache autocacheRawDefinition,
            Autoretry autoretryRawDefinition) {
        this.name = name;
        this.useCaseRawDefinition = useCaseRawDefinition;
        this.autocacheRawDefinition = autocacheRawDefinition;
        this.autoretryPoliciesPerExceptionType = Optional.ofNullable(autoretryRawDefinition)
                .map(RetryPolicyConverter::convert)
                .orElse(null);
    }

    /** Resolves metadata for a concrete use-case class. */
    static Metadata ofType(Class<? extends UseCase> type) {
        var definition = useCaseDeclarationOf(type).getDeclaredAnnotation(com.cae.clean_ontology.UseCase.class);
        return new Metadata(
                type.getSimpleName(),
                definition,
                findAnnotation(type, Autocache.class).orElse(null),
                findAnnotation(type, Autoretry.class).orElse(null)
        );
    }

    /** Finds the class whose declaration supplies the authorization rules. */
    static Class<?> useCaseDeclarationOf(Class<? extends UseCase> type) {
        return findDeclaringType(type, com.cae.clean_ontology.UseCase.class)
                .orElseThrow(() -> new InternalMappedException("No @UseCase annotation found for " + type.getName()));
    }

    private static <A extends Annotation> Optional<A> findAnnotation(Class<?> type, Class<A> annotationType) {
        return findDeclaringType(type, annotationType)
                .map(declaringType -> declaringType.getDeclaredAnnotation(annotationType));
    }

    private static Optional<Class<?>> findDeclaringType(Class<?> type, Class<? extends Annotation> annotationType) {
        for (var current = type; current != Object.class; current = current.getSuperclass()) {
            if (current.getDeclaredAnnotation(annotationType) != null) {
                return Optional.of(current);
            }
        }
        return Optional.empty();
    }

    private final String name;
    private final com.cae.clean_ontology.UseCase useCaseRawDefinition;
    private final Autocache autocacheRawDefinition;
    private final Map<Class<? extends Exception>, RetryPolicy> autoretryPoliciesPerExceptionType;

    /** {@return the concrete class name used to identify the inner flow} */
    public String getName() {
        return this.name;
    }

    /** {@return the declared audience of the use case} */
    public Optional<com.cae.clean_ontology.UseCase.Boundary> getBoundary() {
        return Optional.ofNullable(this.useCaseRawDefinition.boundary());
    }

    /** {@return whether the use case declares an authorization mode} */
    public boolean autoauthIsEnabled(){
        return this.getAuthorizationMode().isPresent();
    }

    /** {@return the strategy for interpreting the authorization requirement} */
    public Optional<com.cae.clean_ontology.UseCase.Authorization> getAuthorizationMode() {
        return Optional.ofNullable(this.useCaseRawDefinition.authorization());
    }

    /** {@return the required scope expression or action identifier} */
    public Optional<String> getRequirement() {
        return Optional.ofNullable(this.useCaseRawDefinition.requirement());
    }

    /** {@return the declared resource owner types in declaration order} */
    public List<Class<?>> getAffectedOwnerTypes(){
        return Arrays.asList(this.useCaseRawDefinition.affectedOwnerTypes());
    }

    /** {@return the operation category, defaulting to unspecified} */
    public com.cae.clean_ontology.UseCase.OperationType getOperationType() {
        return this.useCaseRawDefinition.operationType();
    }

    /** {@return whether a cache declaration was found on this class or a superclass} */
    public boolean autocacheIsEnabled(){
        return this.autocacheRawDefinition != null;
    }

    /** {@return the cache entry lifetime, if configured} */
    public Optional<Integer> getAutocacheTtl(){
        return Optional.ofNullable(this.autocacheRawDefinition)
                .map(Autocache::ttl);
    }

    /** {@return the time unit of the entry lifetime, if configured} */
    public Optional<TimeUnit> getAutocacheTtlTimeUnit(){
        return Optional.ofNullable(this.autocacheRawDefinition)
                .map(Autocache::ttlTimeUnit);
    }

    /** {@return the interval between expiration checks, if configured} */
    public Optional<Integer> getAutocacheTtlBasedCleanupFrequency(){
        return Optional.ofNullable(this.autocacheRawDefinition)
                .map(Autocache::ttlBasedCleanupFrequency);
    }

    /** {@return the time unit of the expiration check interval, if configured} */
    public Optional<TimeUnit> getAutocacheTtlBasedCleanupFrequencyTimeUnit(){
        return Optional.ofNullable(this.autocacheRawDefinition)
                .map(Autocache::ttlBasedCleanupFrequencyTimeUnit);
    }

    /** {@return the configured maximum number of cache entries, if present} */
    public Optional<Integer> getAutocacheSize(){
        return  Optional.ofNullable(this.autocacheRawDefinition)
                .map(Autocache::size);
    }

    /** {@return the policy for selecting entries to evict, if configured} */
    public Optional<AutocacheEvictionTypes> getAutocacheEvictionType(){
        return Optional.ofNullable(this.autocacheRawDefinition)
                .map(Autocache::evictionType);
    }

    /** {@return the interval for backends that check capacity periodically, if configured} */
    public Optional<Integer> getAutocacheEvictionBasedCleanupFrequency(){
        return Optional.ofNullable(this.autocacheRawDefinition)
                .map(Autocache::evictionBasedCleanupFrequency);
    }

    /** {@return the time unit of the capacity check interval, if configured} */
    public Optional<TimeUnit> getAutocacheEvictionBasedCleanupFrequencyTimeUnit(){
        return Optional.ofNullable(this.autocacheRawDefinition)
                .map(Autocache::evictionBasedCleanupFrequencyTimeUnit);
    }

    /** {@return whether at least one retry policy is configured} */
    public boolean autoretryIsEnabled(){
        return this.autoretryPoliciesPerExceptionType != null && !this.autoretryPoliciesPerExceptionType.isEmpty();
    }

    /**
     * Looks up a policy without traversing the exception hierarchy.
     * @param exception the failure to inspect, or null
     * @return the policy for the exact exception class, or empty if none matches
     */
    public Optional<RetryPolicy> getPolicyByException(Exception exception) {
        return this.getAutoretryPoliciesPerExceptionType()
                .flatMap(policies -> Optional.ofNullable(exception).map(cause -> policies.get(cause.getClass())));
    }

    /** {@return the policies indexed by exception class, or empty if no retry declaration exists} */
    public Optional<Map<Class<? extends Exception>, RetryPolicy>> getAutoretryPoliciesPerExceptionType() {
        return Optional.ofNullable(this.autoretryPoliciesPerExceptionType);
    }


    /** {@return the nearest cache declaration in the use-case hierarchy, if present} */
    public Optional<Autocache> getAutocacheDefinition() {
        return Optional.ofNullable(this.autocacheRawDefinition);
    }
}
