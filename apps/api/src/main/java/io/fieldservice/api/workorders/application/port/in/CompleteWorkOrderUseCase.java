package io.fieldservice.api.workorders.application.port.in;

import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.shared.ModuleApi;
import io.fieldservice.api.workorders.contract.dto.TechnicianDetail;
import io.fieldservice.api.workorders.contract.request.CompleteWorkOrderRequest;

@ModuleApi
public interface CompleteWorkOrderUseCase {
    String validateAndTrimNote(String note);

    TechnicianDetail execute(TechnicianIdentity technician, CompleteWorkOrderRequest input);
}
