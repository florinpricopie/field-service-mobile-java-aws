package io.fieldservice.api.workorders.domain;

public enum WorkOrderStatus {
    AVAILABLE("available"),
    CLAIMED("claimed"),
    ASSIGNED("assigned"),
    IN_PROGRESS("in_progress"),
    COMPLETED("completed");

    private final String value;

    WorkOrderStatus(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }
}
