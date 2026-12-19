package io.fieldservice.api.http.workorders;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.http.common.HttpApi;
import io.fieldservice.api.http.common.HttpErrors;
import io.fieldservice.api.http.common.WorkOrderResponses;
import io.fieldservice.api.workorders.application.port.in.CompleteWorkOrderUseCase;

import java.util.function.Consumer;

record CompleteWorkOrderEndpoint(CompleteWorkOrderUseCase command) {
    APIGatewayV2HTTPResponse handle(APIGatewayV2HTTPEvent event, TechnicianIdentity technician, Consumer<String> log) {
        var input = MultipartReportReader.read(HttpApi.pathId(event), HttpApi.header(event, "Content-Type"),
                event.getBody(), Boolean.TRUE.equals(event.getIsBase64Encoded()), command::validateAndTrimNote);
        return HttpErrors.completeReport(log,
                () -> HttpApi.privateJson(200, WorkOrderResponses.technicianDetail(command.execute(technician, input))));
    }
}
