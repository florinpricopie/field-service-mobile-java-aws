package io.fieldservice.api.workorders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import io.fieldservice.api.ApiFailure;
import io.fieldservice.api.auth.TechnicianAccess;
import io.fieldservice.api.config.ApiConfiguration;
import io.fieldservice.api.http.HttpApi;
import org.bson.types.ObjectId;

import java.util.Map;

public final class WorkOrdersGetHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final TechnicianAccess access;
    private final WorkOrderService workOrders;

    public WorkOrdersGetHandler() {
        var database = ApiConfiguration.connectToMongo();
        access = new TechnicianAccess(database);
        workOrders = new WorkOrderService(database.getCollection("workOrders"));
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        return HttpApi.respond(context, () -> {
            ObjectId technicianId = access.requireTechnician(event);
            Object result = switch (event.getRouteKey()) {
                case "GET /api/v1/work-orders" -> Map.of("workOrders", workOrders.list(technicianId));
                case "GET /api/v1/work-orders/{id}" -> workOrders.detail(HttpApi.pathId(event), technicianId);
                default -> throw new ApiFailure(404, "Not found");
            };
            return HttpApi.json(200, result);
        });
    }
}
