package io.fieldservice.api.workorders.application.claim;

import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.workorders.application.WorkOrderResultMapper;
import io.fieldservice.api.workorders.application.port.in.ClaimWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.out.WorkOrderReadRepository;
import io.fieldservice.api.workorders.application.port.out.WorkOrderWriteRepository;
import io.fieldservice.api.workorders.contract.dto.DispatchResult;
import io.fieldservice.api.workorders.contract.request.ClaimWorkOrderRequest;

public final class ClaimWorkOrderCommand implements ClaimWorkOrderUseCase {
    private final WorkOrderReadRepository incomingRequests;
    private final WorkOrderWriteRepository writes;

    public ClaimWorkOrderCommand(WorkOrderReadRepository incomingRequests, WorkOrderWriteRepository writes) {
        this.incomingRequests = incomingRequests;
        this.writes = writes;
    }

    @Override
    public DispatchResult execute(ManagerIdentity manager, ClaimWorkOrderRequest request) {
        String orderId = request.orderId();
        var claimed = writes.claim(orderId, manager.id(), manager.companyId())
                .orElseThrow(() -> ClaimRules.claimMiss(incomingRequests.incomingRequestExists(orderId)));
        return WorkOrderResultMapper.dispatchResult(claimed, null);
    }
}
