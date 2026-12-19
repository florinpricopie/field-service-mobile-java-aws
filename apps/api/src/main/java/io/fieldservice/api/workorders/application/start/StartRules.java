package io.fieldservice.api.workorders.application.start;

import io.fieldservice.api.workorders.contract.WorkOrderFailure;

import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.STATE_CONFLICT;

final class StartRules {
    private StartRules() {}

    static WorkOrderFailure startMiss(boolean visibleOrderExists) {
        return visibleOrderExists
                ? new WorkOrderFailure(STATE_CONFLICT, "Work order cannot be started")
                : new WorkOrderFailure(NOT_FOUND, "Work order not found");
    }
}
