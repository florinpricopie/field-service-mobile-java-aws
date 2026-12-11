package io.fieldservice.api.dispatch;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import io.fieldservice.api.ApiFailure;
import io.fieldservice.api.auth.AuthService;
import io.fieldservice.api.config.ApiConfiguration;
import io.fieldservice.api.http.HttpApi;
import org.bson.types.ObjectId;

public final class DispatchPostHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final AuthService auth;
    private final DispatchService dispatch;

    public DispatchPostHandler() {
        var database = ApiConfiguration.connectToMongo();
        auth = new AuthService(database.getCollection("users"), ApiConfiguration.jwtSecret());
        dispatch = new DispatchService(database);
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        return HttpApi.respond(context, () -> {
            AuthService.User manager = auth.requireRole(HttpApi.header(event, "Authorization"), "manager");
            ObjectId companyId = new ObjectId(manager.companyId());
            ObjectId managerId = new ObjectId(manager.id());
            ObjectId orderId = HttpApi.pathId(event);
            var result = switch (event.getRouteKey()) {
                case "POST /api/v1/dispatch/{id}/claim" -> dispatch.claim(orderId, managerId, companyId);
                case "POST /api/v1/dispatch/{id}/assign" -> {
                    String technicianId = HttpApi.readJson(event).path("technicianId").textValue();
                    yield dispatch.assign(orderId, managerId, companyId, HttpApi.parseId(technicianId, "technicianId"));
                }
                default -> throw new ApiFailure(404, "Not found");
            };
            return HttpApi.json(200, result);
        });
    }
}
