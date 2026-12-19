package io.fieldservice.api.workorders.domain;

import java.time.Instant;
import java.util.Objects;

public record WorkOrderHeader(String id, String title, WorkOrderStatus status, Instant scheduledStartAt,
                              Instant scheduledEndAt) {
    public WorkOrderHeader {
        Objects.requireNonNull(status);
    }
}
