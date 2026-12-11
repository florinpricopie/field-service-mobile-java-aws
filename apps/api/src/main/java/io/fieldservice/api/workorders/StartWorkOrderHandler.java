package io.fieldservice.api.workorders;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import io.fieldservice.api.auth.TechnicianAccess;
import io.fieldservice.api.config.ApiConfiguration;
import io.fieldservice.api.http.HttpApi;
import org.bson.types.ObjectId;

public final class StartWorkOrderHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final TechnicianAccess access;
    private final WorkOrderService workOrders;

    public StartWorkOrderHandler() {
        var database = ApiConfiguration.connectToMongo();
        access = new TechnicianAccess(database);
        workOrders = new WorkOrderService(database.getCollection("workOrders"));
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        return HttpApi.respond(context, () -> {
            ObjectId technicianId = access.requireTechnician(event);
            return HttpApi.json(200, workOrders.start(HttpApi.pathId(event), technicianId));
        });
    }
}
