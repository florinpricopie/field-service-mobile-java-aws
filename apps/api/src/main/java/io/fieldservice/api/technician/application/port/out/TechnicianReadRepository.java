package io.fieldservice.api.technician.application.port.out;

import io.fieldservice.api.technician.domain.TechnicianProfile;

import java.util.List;
import java.util.Optional;

public interface TechnicianReadRepository {
    List<TechnicianProfile> technicians(String companyId);

    Optional<TechnicianProfile> find(String companyId, String technicianId);
}
