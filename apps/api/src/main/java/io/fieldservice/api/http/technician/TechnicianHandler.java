package io.fieldservice.api.http.technician;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import io.fieldservice.api.auth.application.port.in.AuthorizationUseCase;
import io.fieldservice.api.composition.LambdaComposition;
import io.fieldservice.api.http.common.HttpApi;
import io.fieldservice.api.http.common.HttpErrors;
import io.fieldservice.api.technician.contract.TechnicianDirectory;

import java.util.Map;

public final class TechnicianHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final AuthorizationUseCase access;
    private final TechnicianDirectory technicians;

    public TechnicianHandler() {
        this(LambdaComposition.technician());
    }

    private TechnicianHandler(LambdaComposition.Technician ports) {
        this(ports.access(), ports.technicians());
    }

    public TechnicianHandler(AuthorizationUseCase access, TechnicianDirectory technicians) {
        this.access = access;
        this.technicians = technicians;
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        return HttpErrors.respond(message -> context.getLogger().log(message), () -> {
            var manager = access.requireManager(HttpApi.bearerToken(event));
            return switch (event.getRouteKey()) {
                case "GET /api/v1/dispatch/technicians" -> HttpApi.json(200, Map.of("technicians", technicians.list(manager)));
                case null, default -> HttpErrors.notFound();
            };
        });
    }
}
