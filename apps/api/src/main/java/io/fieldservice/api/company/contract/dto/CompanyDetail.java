package io.fieldservice.api.company.contract.dto;

import io.fieldservice.api.shared.ModuleApi;
import io.fieldservice.api.technician.contract.dto.Technician;
import io.fieldservice.api.workorders.contract.dto.WorkOrderSummary;

import java.time.Instant;
import java.util.List;

@ModuleApi
public record CompanyDetail(WorkOrderSummary summary, String address, String description, Instant claimedAt,
                            Technician technician, List<Technician> eligibleTechnicians) {
    public CompanyDetail {
        if (eligibleTechnicians != null) {
            eligibleTechnicians = List.copyOf(eligibleTechnicians);
        }
    }

    public CompanyDetail(WorkOrderSummary summary, String address, String description, Instant claimedAt,
                         Technician technician) {
        this(summary, address, description, claimedAt, technician, null);
    }

    public CompanyDetail withTechnician(Technician assignee) {
        return new CompanyDetail(summary, address, description, claimedAt, assignee, eligibleTechnicians);
    }
}
