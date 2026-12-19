package io.fieldservice.api.company.contract.dto;

import io.fieldservice.api.shared.ModuleApi;
import io.fieldservice.api.workorders.contract.dto.WorkOrderSummary;

import java.util.List;

@ModuleApi
public record CompanyWork(String companyName, List<WorkOrderSummary> workOrders) {
    public CompanyWork {
        workOrders = List.copyOf(workOrders);
    }
}
