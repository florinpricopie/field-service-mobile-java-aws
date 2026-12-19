package io.fieldservice.api.workorders.contract.dto;

import io.fieldservice.api.shared.ModuleApi;

import java.time.Instant;

@ModuleApi
public record IncomingRequest(String id, String title, Instant receivedAt, Instant scheduledStartAt,
                              Instant scheduledEndAt) {}
