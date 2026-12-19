package io.fieldservice.api.workorders.domain;

import java.time.Instant;

public record IncomingWorkOrder(String id, String title, Instant receivedAt, Instant scheduledStartAt,
                                Instant scheduledEndAt) {}
