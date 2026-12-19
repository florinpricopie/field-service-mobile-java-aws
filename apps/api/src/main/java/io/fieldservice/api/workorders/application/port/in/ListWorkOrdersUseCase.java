package io.fieldservice.api.workorders.application.port.in;

import io.fieldservice.api.shared.ModuleApi;
import io.fieldservice.api.workorders.contract.dto.WorkOrderList;
import io.fieldservice.api.workorders.contract.request.ListWorkOrdersRequest;

@ModuleApi
public interface ListWorkOrdersUseCase {
    WorkOrderList execute(ListWorkOrdersRequest request);
}
