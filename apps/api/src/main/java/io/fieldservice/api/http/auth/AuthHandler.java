package io.fieldservice.api.http.auth;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import io.fieldservice.api.auth.application.port.in.SignInUseCase;
import io.fieldservice.api.auth.contract.request.SignInRequest;
import io.fieldservice.api.composition.LambdaComposition;
import io.fieldservice.api.http.common.HttpApi;
import io.fieldservice.api.http.common.HttpErrors;

public final class AuthHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final SignInUseCase signIn;

    public AuthHandler() {
        this(LambdaComposition.signIn());
    }

    public AuthHandler(SignInUseCase signIn) {
        this.signIn = signIn;
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        return HttpErrors.respond(message -> context.getLogger().log(message), () -> switch (event.getRouteKey()) {
            case "POST /api/v1/auth/login" -> signIn(event);
            case null, default -> HttpErrors.notFound();
        });
    }

    private APIGatewayV2HTTPResponse signIn(APIGatewayV2HTTPEvent event) {
        var input = HttpApi.readJson(event);
        var request = new SignInRequest(input.path("email").textValue(), input.path("password").textValue());
        return HttpApi.json(200, LoginResponse.from(signIn.execute(request)));
    }
}
