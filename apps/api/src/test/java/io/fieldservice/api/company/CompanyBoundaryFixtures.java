package io.fieldservice.api.company;

import io.fieldservice.api.company.contract.dto.CompanyDetail;
import io.fieldservice.api.technician.application.TechnicianProfileMapper;
import io.fieldservice.api.technician.application.port.out.TechnicianReadRepository;
import io.fieldservice.api.technician.application.query.TechnicianDirectoryQuery;
import io.fieldservice.api.technician.contract.TechnicianDirectory;
import io.fieldservice.api.technician.contract.dto.Technician;
import io.fieldservice.api.technician.domain.TechnicianProfile;
import io.fieldservice.api.workorders.application.claim.ClaimWorkOrderCommand;
import io.fieldservice.api.workorders.application.port.out.WorkOrderWriteRepository;

public final class CompanyBoundaryFixtures {
    private CompanyBoundaryFixtures() {}

    public record ReadContracts(CompanyDetail detail, TechnicianDirectory directory, Technician technician) {}

    public record WorkOrderWriter(WorkOrderWriteRepository writes) {}

    public record WorkOrderCommand(ClaimWorkOrderCommand claim) {}

    public record RosterRepository(TechnicianReadRepository roster) {}

    public record Profiles(java.util.List<TechnicianProfile> profiles) {}

    public static final class ProfileMapping {
        Technician map() {
            return TechnicianProfileMapper.toDto(null);
        }
    }

    public record DirectoryImplementation(TechnicianDirectoryQuery query) {}
}
