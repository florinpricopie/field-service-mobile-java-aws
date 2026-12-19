package io.fieldservice.api.workorders.contract;

import io.fieldservice.api.shared.ModuleApi;

@ModuleApi
public final class WorkOrderFailure extends RuntimeException {
    @ModuleApi
    public enum Kind { INVALID_INPUT, NOT_FOUND, STATE_CONFLICT }

    private final Kind kind;

    public WorkOrderFailure(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
