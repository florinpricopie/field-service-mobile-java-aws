package io.fieldservice.api.workorders.application.complete;

import io.fieldservice.api.shared.RequestText;
import io.fieldservice.api.workorders.contract.WorkOrderFailure;
import io.fieldservice.api.workorders.domain.WorkOrderStatus;

import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.INVALID_INPUT;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.STATE_CONFLICT;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.IN_PROGRESS;

public final class ReportCompletionRules {
    public String validateAndTrim(String note) {
        String trimmed = note == null ? "" : RequestText.trim(note);
        if (trimmed.isEmpty() || trimmed.codePointCount(0, trimmed.length()) > 1_000) {
            throw new WorkOrderFailure(INVALID_INPUT, "The note must contain 1 to 1,000 characters");
        }
        return trimmed;
    }

    void requirePhoto(byte[] photo) {
        if (photo == null || photo.length == 0) {
            throw new WorkOrderFailure(INVALID_INPUT, "The report photo is required");
        }
    }

    void requireInProgress(WorkOrderStatus status) {
        if (status != IN_PROGRESS) {
            throw cannotComplete();
        }
    }

    WorkOrderFailure workOrderNotFound() {
        return new WorkOrderFailure(NOT_FOUND, "Work order not found");
    }

    WorkOrderFailure completionMiss(boolean visible) {
        return visible ? cannotComplete() : workOrderNotFound();
    }

    private static WorkOrderFailure cannotComplete() {
        return new WorkOrderFailure(STATE_CONFLICT, "Work order cannot be completed");
    }
}
