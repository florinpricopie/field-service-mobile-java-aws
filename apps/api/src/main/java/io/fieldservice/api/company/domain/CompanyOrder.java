package io.fieldservice.api.company.domain;

import java.time.Instant;

public record CompanyOrder(CompanyOrderSummary summary, String address, String description, Instant claimedAt,
                           String technicianId) {}
