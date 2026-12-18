package com.cae.clean_use_cases;

import com.cae.clean_autofeatures.autocache.AutocacheEvictionTypes;
import com.cae.clean_autofeatures.autocache.annotations.Autocache;
import com.cae.clean_autofeatures.autoretry.annotations.Autoretry;
import com.cae.clean_mapped_exceptions.specifics.InternalMappedException;
import com.cae.clean_ontology.UseCase;
import com.cae.clean_use_cases.specifics.FunctionUseCase;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class MetadataTest {
    @Test
    void inheritsContractAndUsesConcreteFlowName() {
        var metadata = Metadata.ofType(Lookup.class);
        assertEquals("Lookup", metadata.getName());
        assertEquals(UseCase.Boundary.EDGE, metadata.getBoundary().orElseThrow());
        assertTrue(metadata.autoauthIsEnabled());
        assertEquals(UseCase.Authorization.RBAC, metadata.getAuthorizationMode().orElseThrow());
        assertEquals("read", metadata.getRequirement().orElseThrow());
        assertEquals(List.of(Owner.class), metadata.getAffectedOwnerTypes());
        assertEquals(UseCase.OperationType.READ, metadata.getOperationType());
    }

    @Test
    void exposesCacheSettingsAndTheirIndependentTimeUnits() {
        var metadata = Metadata.ofType(Lookup.class);
        assertTrue(metadata.autocacheIsEnabled());
        assertEquals(2, metadata.getAutocacheTtl().orElseThrow());
        assertEquals(TimeUnit.HOURS, metadata.getAutocacheTtlTimeUnit().orElseThrow());
        assertEquals(3, metadata.getAutocacheTtlBasedCleanupFrequency().orElseThrow());
        assertEquals(TimeUnit.MINUTES, metadata.getAutocacheTtlBasedCleanupFrequencyTimeUnit().orElseThrow());
        assertEquals(40, metadata.getAutocacheSize().orElseThrow());
        assertEquals(AutocacheEvictionTypes.LRU, metadata.getAutocacheEvictionType().orElseThrow());
        assertEquals(5, metadata.getAutocacheEvictionBasedCleanupFrequency().orElseThrow());
        assertEquals(TimeUnit.SECONDS, metadata.getAutocacheEvictionBasedCleanupFrequencyTimeUnit().orElseThrow());
    }

    @Test
    void distinguishesAbsentEmptyAndPopulatedRetryDeclarations() {
        var plain = Metadata.ofType(Contract.class);
        assertFalse(plain.autocacheIsEnabled());
        assertTrue(plain.getAutocacheTtl().isEmpty());
        assertFalse(plain.autoretryIsEnabled());
        assertTrue(plain.getAutoretryPoliciesPerExceptionType().isEmpty());
        var empty = Metadata.ofType(NoRetries.class);
        assertFalse(empty.autoretryIsEnabled());
        assertTrue(empty.getAutoretryPoliciesPerExceptionType().orElseThrow().isEmpty());
        var configured = Metadata.ofType(Lookup.class);
        assertTrue(configured.autoretryIsEnabled());
        assertTrue(configured.getPolicyByException(new IllegalStateException()).isPresent());
        assertTrue(configured.getPolicyByException(new IllegalArgumentException()).isEmpty());
        assertTrue(configured.getPolicyByException(null).isEmpty());
    }

    @Test
    void rejectsMissingUseCaseDeclaration() {
        var failure = assertThrows(InternalMappedException.class, () -> Metadata.ofType(Undeclared.class));
        assertTrue(failure.getMessage().contains(Undeclared.class.getName()));
    }

    private static class Owner {}

    private abstract static class Undeclared extends FunctionUseCase<String, String> {}

    @UseCase(boundary = UseCase.Boundary.EDGE, authorization = UseCase.Authorization.RBAC,
            requirement = "read", affectedOwnerTypes = Owner.class, operationType = UseCase.OperationType.READ)
    private abstract static class Contract extends FunctionUseCase<String, String> {}

    @Autoretry({})
    private abstract static class NoRetries extends Contract {}

    @Autocache(ttl = 2, ttlTimeUnit = TimeUnit.HOURS, size = 40, evictionType = AutocacheEvictionTypes.LRU,
            ttlBasedCleanupFrequency = 3, ttlBasedCleanupFrequencyTimeUnit = TimeUnit.MINUTES,
            evictionBasedCleanupFrequency = 5, evictionBasedCleanupFrequencyTimeUnit = TimeUnit.SECONDS)
    @Autoretry(@Autoretry.Policy(exceptionType = IllegalStateException.class, maxRetries = 1,
            baseTime = 0, timeUnit = TimeUnit.MILLISECONDS))
    private abstract static class Lookup extends Contract {}
}
