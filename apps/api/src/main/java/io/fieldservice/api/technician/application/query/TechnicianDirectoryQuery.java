package io.fieldservice.api.technician.application.query;

import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.technician.application.TechnicianProfileMapper;
import io.fieldservice.api.technician.application.port.out.TechnicianReadRepository;
import io.fieldservice.api.technician.contract.TechnicianDirectory;
import io.fieldservice.api.technician.contract.dto.Technician;

import java.util.List;
import java.util.Optional;

public final class TechnicianDirectoryQuery implements TechnicianDirectory {
    private final TechnicianReadRepository reads;

    public TechnicianDirectoryQuery(TechnicianReadRepository reads) {
        this.reads = reads;
    }

    @Override
    public List<Technician> list(ManagerIdentity manager) {
        return reads.technicians(manager.companyId()).stream().map(TechnicianProfileMapper::toDto).toList();
    }

    @Override
    public Optional<Technician> find(ManagerIdentity manager, String technicianId) {
        return reads.find(manager.companyId(), technicianId).map(TechnicianProfileMapper::toDto);
    }
}
