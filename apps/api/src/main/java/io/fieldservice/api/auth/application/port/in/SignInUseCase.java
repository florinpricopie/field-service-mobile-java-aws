package io.fieldservice.api.auth.application.port.in;

import io.fieldservice.api.auth.contract.dto.Session;
import io.fieldservice.api.auth.contract.request.SignInRequest;
import io.fieldservice.api.shared.ModuleApi;

@ModuleApi
public interface SignInUseCase {
    Session execute(SignInRequest request);
}
