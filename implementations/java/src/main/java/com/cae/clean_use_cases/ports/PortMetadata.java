package com.cae.clean_use_cases.ports;

import com.cae.clean_autofeatures.autocache.annotations.Autocache;
import com.cae.clean_autofeatures.autoretry.RetryPolicyConverter;
import com.cae.clean_autofeatures.autoretry.annotations.Autoretry;
import com.cae.clean_mapped_exceptions.specifics.InternalMappedException;
import com.cae.clean_ontology.Port.NecessityType;
import com.cae.clean_trier.retry.RetryPolicy;

import java.lang.annotation.Annotation;
import java.util.Map;
import java.util.Optional;

/** Describes the dependency contract and the policies resolved for its adapter. */
public final class PortMetadata {
    private final String name;
    private final NecessityType necessityType;
    private final Optional<Autocache> autocache;
    private final Optional<Map<Class<? extends Exception>, RetryPolicy>> retryPolicies;

    PortMetadata(Class<? extends Port> adapter) {
        var contract = declaration(adapter, com.cae.clean_ontology.Port.class)
                .orElseThrow(() -> new InternalMappedException("No @Port annotation found for " + adapter.getName()));
        this.name = contract.getSimpleName();
        this.necessityType = contract.getDeclaredAnnotation(com.cae.clean_ontology.Port.class).necessityType();
        this.autocache = declaration(adapter, Autocache.class).map(type -> type.getDeclaredAnnotation(Autocache.class));
        this.retryPolicies = declaration(adapter, Autoretry.class)
                .map(type -> type.getDeclaredAnnotation(Autoretry.class))
                .map(RetryPolicyConverter::convert);
    }

    private static Optional<Class<?>> declaration(Class<?> type, Class<? extends Annotation> annotation) {
        for (var current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            if (current.isAnnotationPresent(annotation)) {
                return Optional.of(current);
            }
            for (var contract : current.getInterfaces()) {
                var match = declaration(contract, annotation);
                if (match.isPresent()) {
                    return match;
                }
            }
        }
        return Optional.empty();
    }

    /** {@return the declared port name used for step tracking} */
    public String getName() {
        return this.name;
    }

    /** {@return the kind of dependency required by this port} */
    public NecessityType getNecessityType() {
        return this.necessityType;
    }

    /** {@return the cache declaration, if present} */
    public Optional<Autocache> getAutocacheDefinition() {
        return this.autocache;
    }

    /** {@return the retry policies for this dependency operation, if declared} */
    public Optional<Map<Class<? extends Exception>, RetryPolicy>> getAutoretryPoliciesPerExceptionType() {
        return this.retryPolicies;
    }
}
