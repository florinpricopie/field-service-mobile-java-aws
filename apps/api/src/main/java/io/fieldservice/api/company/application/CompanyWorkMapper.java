package io.fieldservice.api.company.application;

import io.fieldservice.api.company.contract.dto.CompanyWork;
import io.fieldservice.api.company.domain.CompanyOrder;
import io.fieldservice.api.company.domain.CompanyOrderSummary;
import io.fieldservice.api.company.domain.CompanyWorkView;
import io.fieldservice.api.technician.contract.dto.Technician;
import io.fieldservice.api.company.contract.dto.CompanyDetail;
import io.fieldservice.api.workorders.contract.dto.WorkOrderSummary;

import java.util.List;

public final class CompanyWorkMapper {
    private CompanyWorkMapper() {}

    public static CompanyWork toWork(CompanyWorkView work) {
        return new CompanyWork(work.companyName(), work.workOrders().stream().map(CompanyWorkMapper::toSummary).toList());
    }

    public static CompanyDetail toDetail(CompanyOrder order, Technician technician, List<Technician> eligibleTechnicians) {
        return new CompanyDetail(toSummary(order.summary()), order.address(), order.description(), order.claimedAt(),
                technician, eligibleTechnicians);
    }

    private static WorkOrderSummary toSummary(CompanyOrderSummary order) {
        return new WorkOrderSummary(order.id(), order.title(), order.status(), order.scheduledStartAt(), order.scheduledEndAt());
    }
}
