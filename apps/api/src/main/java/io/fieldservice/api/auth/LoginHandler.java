package io.fieldservice.api.auth;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import io.fieldservice.api.config.ApiConfiguration;
import io.fieldservice.api.http.HttpApi;

import java.util.Map;

public final class LoginHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final AuthService auth;

    public LoginHandler() {
        String jwtSecret = ApiConfiguration.jwtSecret();
        var database = ApiConfiguration.connectToMongo();
        auth = new AuthService(database.getCollection("users"), jwtSecret);
    }

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        return HttpApi.respond(context, () -> {
            var input = HttpApi.readJson(event);
            String email = input.path("email").textValue();
            String password = input.path("password").textValue();
            if (!validLength(email, 254) || !validLength(password, 256)) {
                return HttpApi.json(400, Map.of("message", "Email and password are required"));
            }

            return auth.signIn(email, password)
                    .map(session -> HttpApi.json(200, session))
                    .orElseGet(() -> HttpApi.json(401, Map.of("message", "Invalid email or password")));
        });
    }

    private static boolean validLength(String value, int maxLength) {
        return value != null && !value.isEmpty() && value.codePointCount(0, value.length()) <= maxLength;
    }
}
