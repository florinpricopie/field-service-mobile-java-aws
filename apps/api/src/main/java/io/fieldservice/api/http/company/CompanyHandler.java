package io.fieldservice.api.http.company;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import io.fieldservice.api.auth.application.port.in.AuthorizationUseCase;
import io.fieldservice.api.company.application.port.in.GetCompanyWorkOrderUseCase;
import io.fieldservice.api.company.application.port.in.ListCompanyWorkUseCase;
import io.fieldservice.api.composition.LambdaComposition;
import io.fieldservice.api.http.common.HttpApi;
import io.fieldservice.api.http.common.HttpErrors;
import io.fieldservice.api.http.common.WorkOrderResponses;

public final class CompanyHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final AuthorizationUseCase access;
    private final ListCompanyWorkUseCase list;
    private final GetCompanyWorkOrderUseCase state;

    public CompanyHandler() {
        this(LambdaComposition.company());
    }

    private CompanyHandler(LambdaComposition.Company ports) {
        this(ports.access(), ports.list(), ports.state());
    }

    public CompanyHandler(AuthorizationUseCase access, ListCompanyWorkUseCase list, GetCompanyWorkOrderUseCase state) {
        this.access = access;
        this.list = list;
        this.state = state;
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        return HttpErrors.respond(message -> context.getLogger().log(message), () -> {
            var manager = access.requireManager(HttpApi.bearerToken(event));
            return switch (event.getRouteKey()) {
                case "GET /api/v1/dispatch/company" -> HttpApi.json(200, WorkOrderResponses.companyWork(list.execute(manager)));
                case "GET /api/v1/dispatch/company/{id}" ->
                        HttpApi.json(200, WorkOrderResponses.companyDetail(state.execute(manager, HttpApi.pathId(event))));
                case null, default -> HttpErrors.notFound();
            };
        });
    }
}
