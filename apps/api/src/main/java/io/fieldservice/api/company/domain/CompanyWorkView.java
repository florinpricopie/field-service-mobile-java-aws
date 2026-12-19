package io.fieldservice.api.company.domain;

import java.util.List;

public record CompanyWorkView(String companyName, List<CompanyOrderSummary> workOrders) {
    public CompanyWorkView {
        workOrders = List.copyOf(workOrders);
    }
}
