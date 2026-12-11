package io.fieldservice.api.health;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.mongodb.MongoException;
import com.mongodb.client.MongoDatabase;
import io.fieldservice.api.config.ApiConfiguration;
import io.fieldservice.api.http.HttpApi;
import org.bson.Document;

import java.util.Map;

public final class HealthHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {
    private final MongoDatabase database = ApiConfiguration.connectToMongo();

    @Override
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        try {
            database.runCommand(new Document("ping", 1));
            return HttpApi.json(200, Map.of("status", "ok"));
        } catch (MongoException failure) {
            context.getLogger().log("MongoDB health check failed (" + failure.getClass().getSimpleName() + ")\n");
            return HttpApi.json(503, Map.of("status", "unavailable"));
        }
    }
}
