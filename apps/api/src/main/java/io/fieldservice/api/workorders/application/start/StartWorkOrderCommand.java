package io.fieldservice.api.workorders.application.start;

import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.workorders.application.WorkOrderResultMapper;
import io.fieldservice.api.workorders.application.port.in.StartWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.out.WorkOrderReadRepository;
import io.fieldservice.api.workorders.application.port.out.WorkOrderWriteRepository;
import io.fieldservice.api.workorders.contract.dto.TechnicianDetail;
import io.fieldservice.api.workorders.contract.request.StartWorkOrderRequest;

public final class StartWorkOrderCommand implements StartWorkOrderUseCase {
    private final WorkOrderReadRepository reads;
    private final WorkOrderWriteRepository writes;

    public StartWorkOrderCommand(WorkOrderReadRepository reads, WorkOrderWriteRepository writes) {
        this.reads = reads;
        this.writes = writes;
    }

    @Override
    public TechnicianDetail execute(TechnicianIdentity technician, StartWorkOrderRequest request) {
        String orderId = request.orderId();
        String technicianId = technician.id();
        var started = writes.start(orderId, technicianId)
                .orElseThrow(() -> StartRules.startMiss(reads.technicianOrderExists(orderId, technicianId)));
        return WorkOrderResultMapper.technicianDetail(started, null);
    }
}
