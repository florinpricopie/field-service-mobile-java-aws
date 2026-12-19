package io.fieldservice.api.company.application.query;

import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.company.application.CompanyWorkMapper;
import io.fieldservice.api.company.application.port.in.GetCompanyWorkOrderUseCase;
import io.fieldservice.api.company.application.port.out.CompanyReadRepository;
import io.fieldservice.api.company.contract.dto.CompanyDetail;
import io.fieldservice.api.technician.contract.TechnicianDirectory;
import io.fieldservice.api.workorders.contract.WorkOrderFailure;

import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;

public final class StateCompanyWorkOrderQuery implements GetCompanyWorkOrderUseCase {
    private final CompanyReadRepository orders;
    private final TechnicianDirectory technicians;

    public StateCompanyWorkOrderQuery(CompanyReadRepository orders, TechnicianDirectory technicians) {
        this.orders = orders;
        this.technicians = technicians;
    }

    @Override
    public CompanyDetail execute(ManagerIdentity manager, String orderId) {
        String companyId = manager.companyId();
        var order = orders.companyOrder(orderId, companyId)
                .orElseThrow(() -> new WorkOrderFailure(NOT_FOUND, "Work order not found"));
        var technician = order.technicianId() == null ? null
                : technicians.find(manager, order.technicianId()).orElse(null);
        var eligibleTechnicians = "claimed".equals(order.summary().status())
                ? technicians.list(manager) : null;
        return CompanyWorkMapper.toDetail(order, technician, eligibleTechnicians);
    }
}
