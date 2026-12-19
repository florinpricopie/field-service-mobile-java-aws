package io.fieldservice.api.http.company;

import io.fieldservice.api.http.auth.AuthHandler;
import io.fieldservice.api.workorders.application.claim.ClaimWorkOrderCommand;
import io.fieldservice.api.workorders.application.port.in.ClaimWorkOrderUseCase;

public record CrossFeatureHttpFixture(AuthHandler handler) {
    public record WorkOrderPort(ClaimWorkOrderUseCase claim) {}

    public record WorkOrderCommand(ClaimWorkOrderCommand claim) {}
}
