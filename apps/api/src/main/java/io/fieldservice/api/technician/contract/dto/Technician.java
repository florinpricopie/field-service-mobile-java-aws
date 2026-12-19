package io.fieldservice.api.technician.contract.dto;

import io.fieldservice.api.shared.ModuleApi;

@ModuleApi
public record Technician(String id, String displayName) {}
