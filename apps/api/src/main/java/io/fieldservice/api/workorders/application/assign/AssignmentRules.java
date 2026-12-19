package io.fieldservice.api.workorders.application.assign;

import io.fieldservice.api.workorders.contract.WorkOrderFailure;
import io.fieldservice.api.technician.contract.dto.Technician;

import java.util.Optional;

import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.STATE_CONFLICT;

final class AssignmentRules {
    private AssignmentRules() {}

    static Technician assignmentTarget(Optional<Technician> companyTechnician) {
        return companyTechnician.orElseThrow(() -> new WorkOrderFailure(NOT_FOUND, "Technician not found"));
    }

    static WorkOrderFailure assignmentMiss(boolean companyOrderExists) {
        return companyOrderExists
                ? new WorkOrderFailure(STATE_CONFLICT, "Work order cannot be assigned")
                : new WorkOrderFailure(NOT_FOUND, "Work order not found");
    }
}
