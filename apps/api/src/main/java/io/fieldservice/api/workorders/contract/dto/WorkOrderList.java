package io.fieldservice.api.workorders.contract.dto;

import io.fieldservice.api.shared.ModuleApi;

import java.util.List;

@ModuleApi
public sealed interface WorkOrderList {
    @ModuleApi
    record Inbox(List<IncomingRequest> requests) implements WorkOrderList {
        public Inbox {
            requests = List.copyOf(requests);
        }
    }

    @ModuleApi
    record Assigned(List<WorkOrderSummary> workOrders) implements WorkOrderList {
        public Assigned {
            workOrders = List.copyOf(workOrders);
        }
    }
}
