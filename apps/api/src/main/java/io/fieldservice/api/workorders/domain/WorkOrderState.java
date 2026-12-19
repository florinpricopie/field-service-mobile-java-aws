package io.fieldservice.api.workorders.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record WorkOrderState(WorkOrderHeader header, String address, String description, Instant startedAt,
                             List<HistoryEntry> history, SavedReport report) {
    public WorkOrderState {
        Objects.requireNonNull(header);
        history = List.copyOf(history);
    }

    public record HistoryEntry(String status, Instant at, String actorId) {}

    public record SavedReport(String note, Instant completedAt, String photoKey) {}
}
