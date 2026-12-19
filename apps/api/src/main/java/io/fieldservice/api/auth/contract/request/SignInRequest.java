package io.fieldservice.api.auth.contract.request;

import io.fieldservice.api.shared.ModuleApi;

@ModuleApi
public record SignInRequest(String email, String password) {}
