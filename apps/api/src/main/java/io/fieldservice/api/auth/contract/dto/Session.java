package io.fieldservice.api.auth.contract.dto;

import io.fieldservice.api.shared.ModuleApi;

@ModuleApi
public record Session(String accessToken, int expiresIn, AccountView account, TechnicianView technician) {
    @ModuleApi
    public record AccountView(String id, String displayName, String role, String companyId) {}

    @ModuleApi
    public record TechnicianView(String id, String displayName) {}
}
