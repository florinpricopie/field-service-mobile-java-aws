package io.fieldservice.api.auth.application.port.in;

import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.shared.ModuleApi;

@ModuleApi
public interface AuthorizationUseCase {
    ManagerIdentity requireManager(String token);

    TechnicianIdentity requireTechnician(String token);
}
