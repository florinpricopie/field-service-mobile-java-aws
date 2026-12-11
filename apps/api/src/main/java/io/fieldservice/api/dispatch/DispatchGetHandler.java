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

import java.util.Map;

public final class DispatchGetHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final AuthService auth;
    private final DispatchService dispatch;

    public DispatchGetHandler() {
        var database = ApiConfiguration.connectToMongo();
        auth = new AuthService(database.getCollection("users"), ApiConfiguration.jwtSecret());
        dispatch = new DispatchService(database);
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        return HttpApi.respond(context, () -> {
            AuthService.User manager = auth.requireRole(HttpApi.header(event, "Authorization"), "manager");
            ObjectId companyId = new ObjectId(manager.companyId());
            Object result = switch (event.getRouteKey()) {
                case "GET /api/v1/dispatch/inbox" -> Map.of("requests", dispatch.inbox());
                case "GET /api/v1/dispatch/company" -> dispatch.companyWork(companyId);
                case "GET /api/v1/dispatch/company/{id}" -> dispatch.companyDetail(HttpApi.pathId(event), companyId);
                case "GET /api/v1/dispatch/technicians" -> Map.of("technicians", dispatch.technicians(companyId));
                default -> throw new ApiFailure(404, "Not found");
            };
            return HttpApi.json(200, result);
        });
    }
}
