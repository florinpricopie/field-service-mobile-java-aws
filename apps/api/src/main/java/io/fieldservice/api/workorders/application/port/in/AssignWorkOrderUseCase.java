package io.fieldservice.api.workorders.application.port.in;

import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.shared.ModuleApi;
import io.fieldservice.api.workorders.contract.dto.DispatchResult;
import io.fieldservice.api.workorders.contract.request.AssignWorkOrderRequest;

@ModuleApi
public interface AssignWorkOrderUseCase {
    DispatchResult execute(ManagerIdentity manager, AssignWorkOrderRequest request);
}
