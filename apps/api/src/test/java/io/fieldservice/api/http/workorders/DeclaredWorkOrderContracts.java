package io.fieldservice.api.http.workorders;

import io.fieldservice.api.workorders.application.port.in.CompleteWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.in.ListWorkOrdersUseCase;
import io.fieldservice.api.workorders.contract.dto.WorkOrderList;
import io.fieldservice.api.workorders.contract.request.ListWorkOrdersRequest;

public interface DeclaredWorkOrderContracts {
    WorkOrderList list(ListWorkOrdersUseCase query, ListWorkOrdersRequest.Inbox filter);

    String reportNote(CompleteWorkOrderUseCase completion);
}
