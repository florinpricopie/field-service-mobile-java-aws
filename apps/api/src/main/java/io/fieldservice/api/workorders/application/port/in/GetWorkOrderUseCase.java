package io.fieldservice.api.workorders.application.port.in;

import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.shared.ModuleApi;
import io.fieldservice.api.workorders.contract.dto.TechnicianDetail;

@ModuleApi
public interface GetWorkOrderUseCase {
    TechnicianDetail execute(TechnicianIdentity technician, String orderId);
}
