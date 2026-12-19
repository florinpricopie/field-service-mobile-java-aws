package io.fieldservice.api.workorders.application.start;

import org.junit.jupiter.api.Test;

import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.STATE_CONFLICT;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class StartRulesTest {
    @Test
    void aStartMissOutsideTheTechnicianViewIsNotFound() {
        var failure = StartRules.startMiss(false);
        assertEquals(NOT_FOUND, failure.kind());
        assertEquals("Work order not found", failure.getMessage());
    }

    @Test
    void aStartMissForAVisibleOrderIsAConflict() {
        var failure = StartRules.startMiss(true);
        assertEquals(STATE_CONFLICT, failure.kind());
        assertEquals("Work order cannot be started", failure.getMessage());
    }
}
