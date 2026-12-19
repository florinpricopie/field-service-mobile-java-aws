package io.fieldservice.api.workorders.contract.dto;

import io.fieldservice.api.shared.ModuleApi;

import java.time.Instant;

/** A read view that retains the stored status, including legacy values. */
@ModuleApi
public record WorkOrderSummary(String id, String title, String status, Instant scheduledStartAt,
                               Instant scheduledEndAt) {}
