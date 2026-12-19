package io.fieldservice.api.workorders;

import io.fieldservice.api.auth.application.signin.SignInCommand;
import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.company.application.query.ListCompanyWorkQuery;
import io.fieldservice.api.technician.application.TechnicianProfileMapper;
import io.fieldservice.api.technician.application.port.out.TechnicianReadRepository;
import io.fieldservice.api.technician.application.query.TechnicianDirectoryQuery;
import io.fieldservice.api.technician.contract.TechnicianDirectory;
import io.fieldservice.api.technician.contract.dto.Technician;
import io.fieldservice.api.technician.domain.TechnicianProfile;

public final class WorkOrderBoundaryFixtures {
    private WorkOrderBoundaryFixtures() {}

    public interface Identities {
        String check(ManagerIdentity manager, TechnicianIdentity technician);
    }

    public interface SignInSignature {
        SignInCommand signIn();
    }

    public record TechnicianContract(TechnicianDirectory directory, Technician technician) {}

    public record CompanyQuery(ListCompanyWorkQuery work) {}

    public record RosterRepository(TechnicianReadRepository roster) {}

    public record Profiles(java.util.List<TechnicianProfile> profiles) {}

    public static final class ProfileMapping {
        Technician map() {
            return TechnicianProfileMapper.toDto(null);
        }
    }

    public record DirectoryImplementation(TechnicianDirectoryQuery query) {}
}
