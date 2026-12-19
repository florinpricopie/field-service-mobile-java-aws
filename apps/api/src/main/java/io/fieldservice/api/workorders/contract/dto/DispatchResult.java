package io.fieldservice.api.workorders.contract.dto;

import io.fieldservice.api.shared.ModuleApi;
import io.fieldservice.api.technician.contract.dto.Technician;

import java.time.Instant;

@ModuleApi
public record DispatchResult(WorkOrderSummary summary, String address, String description, Instant claimedAt,
                             Technician technician) {}
