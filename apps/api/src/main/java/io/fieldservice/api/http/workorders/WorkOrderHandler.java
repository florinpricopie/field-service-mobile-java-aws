package io.fieldservice.api.http.workorders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import io.fieldservice.api.auth.application.port.in.AuthorizationUseCase;
import io.fieldservice.api.composition.LambdaComposition;
import io.fieldservice.api.http.common.HttpApi;
import io.fieldservice.api.http.common.HttpErrors;
import io.fieldservice.api.http.common.WorkOrderResponses;
import io.fieldservice.api.workorders.application.port.in.AssignWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.in.ClaimWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.in.CompleteWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.in.GetWorkOrderUseCase;
import io.fieldservice.api.workorders.application.port.in.ListWorkOrdersUseCase;
import io.fieldservice.api.workorders.application.port.in.StartWorkOrderUseCase;
import io.fieldservice.api.workorders.contract.request.AssignWorkOrderRequest;
import io.fieldservice.api.workorders.contract.request.ClaimWorkOrderRequest;
import io.fieldservice.api.workorders.contract.request.ListWorkOrdersRequest;
import io.fieldservice.api.workorders.contract.request.StartWorkOrderRequest;

import java.util.function.Consumer;

public final class WorkOrderHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final AuthorizationUseCase access;
    private final ListWorkOrdersUseCase list;
    private final GetWorkOrderUseCase state;
    private final ClaimWorkOrderUseCase claim;
    private final AssignWorkOrderUseCase assign;
    private final StartWorkOrderUseCase start;
    private final CompleteWorkOrderEndpoint complete;

    public WorkOrderHandler() {
        this(LambdaComposition.workOrders());
    }

    private WorkOrderHandler(LambdaComposition.WorkOrders ports) {
        this(ports.access(), ports.list(), ports.state(), ports.claim(),
                ports.assign(), ports.start(), ports.complete());
    }

    public WorkOrderHandler(AuthorizationUseCase access, ListWorkOrdersUseCase list, GetWorkOrderUseCase state,
                            ClaimWorkOrderUseCase claim, AssignWorkOrderUseCase assign, StartWorkOrderUseCase start,
                            CompleteWorkOrderUseCase complete) {
        this.access = access;
        this.list = list;
        this.state = state;
        this.claim = claim;
        this.assign = assign;
        this.start = start;
        this.complete = new CompleteWorkOrderEndpoint(complete);
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        Consumer<String> log = message -> context.getLogger().log(message);
        return HttpErrors.respond(log, () -> switch (event.getRouteKey()) {
            case "GET /api/v1/dispatch/inbox" -> list(new ListWorkOrdersRequest.Inbox(
                    access.requireManager(HttpApi.bearerToken(event))));
            case "GET /api/v1/work-orders" -> list(new ListWorkOrdersRequest.Assigned(
                    access.requireTechnician(HttpApi.bearerToken(event))));
            case "GET /api/v1/work-orders/{id}" -> state(event);
            case "POST /api/v1/dispatch/{id}/claim" -> claim(event);
            case "POST /api/v1/dispatch/{id}/assign" -> assign(event);
            case "POST /api/v1/work-orders/{id}/start" -> start(event);
            case "POST /api/v1/work-orders/{id}/complete" ->
                    complete.handle(event, access.requireTechnician(HttpApi.bearerToken(event)), log);
            case null, default -> HttpErrors.notFound();
        });
    }

    private APIGatewayV2HTTPResponse list(ListWorkOrdersRequest request) {
        return HttpApi.json(200, WorkOrderResponses.list(list.execute(request)));
    }

    private APIGatewayV2HTTPResponse state(APIGatewayV2HTTPEvent event) {
        var technician = access.requireTechnician(HttpApi.bearerToken(event));
        var detail = state.execute(technician, HttpApi.pathId(event));
        return HttpApi.privateJson(200, WorkOrderResponses.technicianDetail(detail));
    }

    private APIGatewayV2HTTPResponse claim(APIGatewayV2HTTPEvent event) {
        var manager = access.requireManager(HttpApi.bearerToken(event));
        var detail = claim.execute(manager, new ClaimWorkOrderRequest(HttpApi.pathId(event)));
        return HttpApi.json(200, WorkOrderResponses.dispatchResult(detail));
    }

    private APIGatewayV2HTTPResponse assign(APIGatewayV2HTTPEvent event) {
        var manager = access.requireManager(HttpApi.bearerToken(event));
        String id = HttpApi.pathId(event);
        String target = HttpApi.readJson(event).path("technicianId").textValue();
        var detail = assign.execute(manager, new AssignWorkOrderRequest(id, HttpApi.parseId(target, "technicianId")));
        return HttpApi.json(200, WorkOrderResponses.dispatchResult(detail));
    }

    private APIGatewayV2HTTPResponse start(APIGatewayV2HTTPEvent event) {
        var technician = access.requireTechnician(HttpApi.bearerToken(event));
        var detail = start.execute(technician, new StartWorkOrderRequest(HttpApi.pathId(event)));
        return HttpApi.json(200, WorkOrderResponses.technicianDetail(detail));
    }
}
