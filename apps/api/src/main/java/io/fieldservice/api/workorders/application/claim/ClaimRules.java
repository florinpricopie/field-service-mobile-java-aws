package io.fieldservice.api.workorders.application.claim;

import io.fieldservice.api.workorders.contract.WorkOrderFailure;

import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.STATE_CONFLICT;

final class ClaimRules {
    private ClaimRules() {}

    static WorkOrderFailure claimMiss(boolean incomingRequestExists) {
        return incomingRequestExists
                ? new WorkOrderFailure(STATE_CONFLICT, "Request is no longer available")
                : new WorkOrderFailure(NOT_FOUND, "Request not found");
    }
}
