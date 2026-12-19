package io.fieldservice.api.workorders.application.assign;

import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.technician.contract.TechnicianDirectory;
import io.fieldservice.api.workorders.application.WorkOrderResultMapper;
import io.fieldservice.api.workorders.application.port.in.AssignWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.out.WorkOrderReadRepository;
import io.fieldservice.api.workorders.application.port.out.WorkOrderWriteRepository;
import io.fieldservice.api.workorders.contract.dto.DispatchResult;
import io.fieldservice.api.workorders.contract.request.AssignWorkOrderRequest;

public final class AssignWorkOrderCommand implements AssignWorkOrderUseCase {
    private final WorkOrderReadRepository orders;
    private final WorkOrderWriteRepository writes;
    private final TechnicianDirectory technicians;

    public AssignWorkOrderCommand(WorkOrderReadRepository orders, WorkOrderWriteRepository writes,
                                  TechnicianDirectory technicians) {
        this.orders = orders;
        this.writes = writes;
        this.technicians = technicians;
    }

    @Override
    public DispatchResult execute(ManagerIdentity manager, AssignWorkOrderRequest request) {
        String orderId = request.orderId();
        String technicianId = request.technicianId();
        String companyId = manager.companyId();
        var technician = AssignmentRules.assignmentTarget(technicians.find(manager, technicianId));
        var assigned = writes.assign(orderId, manager.id(), companyId, technicianId)
                .orElseThrow(() -> AssignmentRules.assignmentMiss(orders.companyOrderExists(orderId, companyId)));
        return WorkOrderResultMapper.dispatchResult(assigned, technician);
    }
}
