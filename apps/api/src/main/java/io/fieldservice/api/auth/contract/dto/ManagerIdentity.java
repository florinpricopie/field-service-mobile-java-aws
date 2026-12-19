package io.fieldservice.api.auth.contract.dto;

import io.fieldservice.api.shared.ModuleApi;

@ModuleApi
public record ManagerIdentity(String id, String companyId) {}
