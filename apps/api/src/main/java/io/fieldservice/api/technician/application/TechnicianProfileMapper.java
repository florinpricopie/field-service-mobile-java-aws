package io.fieldservice.api.technician.application;

import io.fieldservice.api.technician.contract.dto.Technician;
import io.fieldservice.api.technician.domain.TechnicianProfile;

public final class TechnicianProfileMapper {
    private TechnicianProfileMapper() {}

    public static Technician toDto(TechnicianProfile profile) {
        return new Technician(profile.id(), profile.displayName());
    }
}
