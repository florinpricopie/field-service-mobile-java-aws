package io.fieldservice.api.http.common;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

import static io.fieldservice.api.http.common.HttpFailure.Kind.INVALID_INPUT;

public final class HttpApi {
    private static final String JSON_CONTENT_TYPE = "application/json; charset=utf-8";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final Pattern ID = Pattern.compile("[0-9a-fA-F]{24}");
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private HttpApi() {}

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

    public static String bearerToken(APIGatewayV2HTTPEvent event) {
        String authorization = header(event, "Authorization");
        if (authorization == null || !authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return null;
        }
        return authorization.substring(BEARER_PREFIX.length());
    }

    public static String pathId(APIGatewayV2HTTPEvent event) {
        var parameters = event.getPathParameters();
        return parseId(parameters == null ? null : parameters.get("id"), "id");
    }

    public static String parseId(String value, String name) {
        if (value == null || !ID.matcher(value).matches()) {
            throw new HttpFailure(INVALID_INPUT, "Invalid " + name);
        }
        return value;
    }

    public static JsonNode readJson(APIGatewayV2HTTPEvent event) {
        JsonNode input;
        try {
            String payload = event.getBody();
            if (payload == null) {
                throw new HttpFailure(INVALID_INPUT, "JSON body is required");
            }
            byte[] body = Boolean.TRUE.equals(event.getIsBase64Encoded())
                    ? Base64.getDecoder().decode(payload)
                    : payload.getBytes(StandardCharsets.UTF_8);
            input = JSON.readTree(body);
        } catch (IOException | IllegalArgumentException failure) {
            throw new HttpFailure(INVALID_INPUT, "Invalid JSON body", failure);
        }
        if (input == null || !input.isObject()) {
            throw new HttpFailure(INVALID_INPUT, "Invalid JSON body");
        }
        return input;
    }

    public static APIGatewayV2HTTPResponse json(int status, Object body) {
        return json(status, body, Map.of());
    }

    public static APIGatewayV2HTTPResponse privateJson(int status, Object body) {
        return json(status, body, Map.of("Cache-Control", "private, no-store"));
    }

    public static APIGatewayV2HTTPResponse json(int status, Object body, Map<String, String> additionalHeaders) {
        Map<String, String> headers = new HashMap<>(additionalHeaders);
        headers.put("Content-Type", JSON_CONTENT_TYPE);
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
