package io.fieldservice.api.workorders.application.assign;

import io.fieldservice.api.workorders.contract.WorkOrderFailure;
import io.fieldservice.api.technician.contract.dto.Technician;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.STATE_CONFLICT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class AssignmentRulesTest {
    @Test
    void assignmentRequiresAnEligibleTechnicianFromTheCompanyRoster() {
        var technician = new Technician("technician-id", "Technician");
        assertEquals(technician, AssignmentRules.assignmentTarget(Optional.of(technician)));

        var missing = assertThrows(WorkOrderFailure.class, () -> AssignmentRules.assignmentTarget(Optional.empty()));
        assertFailure(missing, NOT_FOUND, "Technician not found");
    }

    @Test
    void anAssignmentMissReportsConflictOnlyForAnOrderVisibleToTheCompany() {
        assertFailure(AssignmentRules.assignmentMiss(false), NOT_FOUND, "Work order not found");
        assertFailure(AssignmentRules.assignmentMiss(true), STATE_CONFLICT, "Work order cannot be assigned");
    }

    private static void assertFailure(WorkOrderFailure failure, WorkOrderFailure.Kind kind, String message) {
        assertEquals(kind, failure.kind());
        assertEquals(message, failure.getMessage());
    }
}
