package io.fieldservice.api.http;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.MongoException;
import io.fieldservice.api.ApiFailure;
import org.bson.types.ObjectId;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.function.Supplier;

public final class HttpApi {
    private static final String JSON_CONTENT_TYPE = "application/json; charset=utf-8";
    private static final Map<String, String> JSON_HEADERS = Map.of("Content-Type", JSON_CONTENT_TYPE);
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private HttpApi() {}

    public static APIGatewayV2HTTPResponse respond(Context context, Supplier<APIGatewayV2HTTPResponse> action) {
        try {
            return action.get();
        } catch (ApiFailure failure) {
            Map<String, String> headers = failure.status() == 401
                    ? Map.of("Content-Type", JSON_CONTENT_TYPE, "WWW-Authenticate", "Bearer")
                    : JSON_HEADERS;
            return json(failure.status(), Map.of("message", failure.getMessage()), headers);
        } catch (MongoException failure) {
            context.getLogger().log("MongoDB request failed (" + failure.getClass().getSimpleName() + ")\n");
            return json(500, Map.of("message", "Internal Server Error"));
        }
    }

    public static String header(APIGatewayV2HTTPEvent event, String key) {
        if (event.getHeaders() != null) {
            for (var entry : event.getHeaders().entrySet()) {
                if (key.equalsIgnoreCase(entry.getKey())) {
                    return entry.getValue();
                }
            }
        }
        return null;
    }

    public static ObjectId pathId(APIGatewayV2HTTPEvent event) {
        var parameters = event.getPathParameters();
        return parseId(parameters == null ? null : parameters.get("id"), "id");
    }

    public static ObjectId parseId(String value, String name) {
        if (value == null || !ObjectId.isValid(value)) {
            throw new ApiFailure(400, "Invalid " + name);
        }
        return new ObjectId(value);
    }

    public static JsonNode readJson(APIGatewayV2HTTPEvent event) {
        JsonNode input;
        try {
            String payload = event.getBody();
            if (payload == null) {
                throw new ApiFailure(400, "JSON body is required");
            }
            byte[] body = Boolean.TRUE.equals(event.getIsBase64Encoded())
                    ? Base64.getDecoder().decode(payload)
                    : payload.getBytes(StandardCharsets.UTF_8);
            input = JSON.readTree(body);
        } catch (IOException | IllegalArgumentException failure) {
            throw new ApiFailure(400, "Invalid JSON body");
        }
        if (input == null || !input.isObject()) {
            throw new ApiFailure(400, "Invalid JSON body");
        }
        return input;
    }

    public static APIGatewayV2HTTPResponse json(int status, Object body) {
        return json(status, body, JSON_HEADERS);
    }

    public static APIGatewayV2HTTPResponse json(int status, Object body, Map<String, String> headers) {
        try {
            return APIGatewayV2HTTPResponse.builder()
                    .withStatusCode(status)
                    .withHeaders(headers)
                    .withBody(JSON.writeValueAsString(body))
                    .build();
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Could not serialize API response", failure);
        }
    }
}
