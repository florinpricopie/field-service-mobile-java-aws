package io.fieldservice.api.workorders.application.query;

import io.fieldservice.api.workorders.application.WorkOrderResultMapper;
import io.fieldservice.api.workorders.application.port.in.ListWorkOrdersUseCase;
import io.fieldservice.api.workorders.application.port.out.WorkOrderReadRepository;
import io.fieldservice.api.workorders.contract.dto.WorkOrderList;
import io.fieldservice.api.workorders.contract.request.ListWorkOrdersRequest;

public final class ListWorkOrdersQuery implements ListWorkOrdersUseCase {
    private final WorkOrderReadRepository reads;

    public ListWorkOrdersQuery(WorkOrderReadRepository reads) {
        this.reads = reads;
    }

    @Override
    public WorkOrderList execute(ListWorkOrdersRequest request) {
        return switch (request) {
            case ListWorkOrdersRequest.Inbox ignored -> new WorkOrderList.Inbox(
                    reads.inbox().stream().map(WorkOrderResultMapper::incomingRequest).toList());
            case ListWorkOrdersRequest.Assigned assigned -> new WorkOrderList.Assigned(
                    reads.technicianOrders(assigned.technician().id()).stream().map(WorkOrderResultMapper::summary).toList());
        };
    }
}
