package io.fieldservice.api.technician;

import io.fieldservice.api.company.contract.dto.CompanyWork;
import io.fieldservice.api.technician.application.port.out.TechnicianReadRepository;
import io.fieldservice.api.technician.application.query.TechnicianDirectoryQuery;
import io.fieldservice.api.technician.contract.TechnicianDirectory;

public final class TechnicianBoundaryFixtures {
    private TechnicianBoundaryFixtures() {}

    public record CompanyContract(CompanyWork work) {}

    public static final class ConstructsDirectory {
        TechnicianDirectory create(TechnicianReadRepository reads) {
            return new TechnicianDirectoryQuery(reads);
        }
    }
}
