package io.fieldservice.api.workorders.domain;

import java.time.Instant;

public record DispatchOrder(WorkOrderHeader header, String address, String description, Instant claimedAt) {}
