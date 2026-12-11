package io.fieldservice.api.auth;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.mongodb.client.MongoDatabase;
import io.fieldservice.api.config.ApiConfiguration;
import io.fieldservice.api.http.HttpApi;
import org.bson.types.ObjectId;

public final class TechnicianAccess {
    private final AuthService auth;

    public TechnicianAccess(MongoDatabase database) {
        auth = new AuthService(database.getCollection("users"), ApiConfiguration.jwtSecret());
    }

    public ObjectId requireTechnician(APIGatewayV2HTTPEvent event) {
        var account = auth.requireRole(HttpApi.header(event, "Authorization"), "technician");
        return new ObjectId(account.id());
    }
}
