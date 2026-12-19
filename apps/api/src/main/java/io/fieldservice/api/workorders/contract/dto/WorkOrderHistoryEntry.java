package io.fieldservice.api.workorders.contract.dto;

import io.fieldservice.api.shared.ModuleApi;

import java.time.Instant;

@ModuleApi
public record WorkOrderHistoryEntry(String status, Instant at, String actorId) {}
