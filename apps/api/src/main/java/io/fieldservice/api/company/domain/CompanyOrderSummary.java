package io.fieldservice.api.company.domain;

import java.time.Instant;

/** A company read model that retains legacy status values. */
public record CompanyOrderSummary(String id, String title, String status, Instant scheduledStartAt,
                                  Instant scheduledEndAt) {}
