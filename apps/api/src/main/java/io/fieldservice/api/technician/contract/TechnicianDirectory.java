package io.fieldservice.api.technician.contract;

import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.shared.ModuleApi;
import io.fieldservice.api.technician.contract.dto.Technician;

import java.util.List;
import java.util.Optional;

@ModuleApi
public interface TechnicianDirectory {
    List<Technician> list(ManagerIdentity manager);

    Optional<Technician> find(ManagerIdentity manager, String technicianId);
}
