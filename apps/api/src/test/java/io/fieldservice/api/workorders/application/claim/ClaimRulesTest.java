package io.fieldservice.api.workorders.application.claim;

import org.junit.jupiter.api.Test;

import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.STATE_CONFLICT;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class ClaimRulesTest {
    @Test
    void aClaimMissUsesSharedRequestExistenceToDistinguishNotFoundAndConflict() {
        var missing = ClaimRules.claimMiss(false);
        assertEquals(NOT_FOUND, missing.kind());
        assertEquals("Request not found", missing.getMessage());

        var claimed = ClaimRules.claimMiss(true);
        assertEquals(STATE_CONFLICT, claimed.kind());
        assertEquals("Request is no longer available", claimed.getMessage());
    }
}
