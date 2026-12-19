package io.fieldservice.api.workorders.contract.dto;

import io.fieldservice.api.shared.ModuleApi;

import java.time.Instant;
import java.util.List;

@ModuleApi
public record TechnicianDetail(WorkOrderSummary summary, String address, String description, Instant startedAt,
                               List<WorkOrderHistoryEntry> history, CompletionReport report) {
    public TechnicianDetail {
        history = List.copyOf(history);
    }
}
