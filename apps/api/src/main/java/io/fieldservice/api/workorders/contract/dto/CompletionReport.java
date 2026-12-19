package io.fieldservice.api.workorders.contract.dto;

import io.fieldservice.api.shared.ModuleApi;

import java.time.Instant;

@ModuleApi
public record CompletionReport(String note, Instant completedAt, String photoUrl) {}
