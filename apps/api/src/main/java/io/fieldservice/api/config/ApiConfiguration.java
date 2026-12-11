package io.fieldservice.api.config;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;

import java.util.concurrent.TimeUnit;

import static java.util.Objects.requireNonNull;

public final class ApiConfiguration {
    private ApiConfiguration() {}

    public static MongoDatabase connectToMongo() {
        ConnectionString uri = new ConnectionString(requireEnvironmentVariable("MONGODB_URI"));
        String databaseName = requireNonNull(uri.getDatabase(), "MONGODB_URI must include a database name");
        MongoClientSettings settings = MongoClientSettings.builder()
                .applyConnectionString(uri)
                .applyToClusterSettings(cluster -> cluster.serverSelectionTimeout(2, TimeUnit.SECONDS))
                .build();
        return MongoClients.create(settings).getDatabase(databaseName);
    }

    public static String jwtSecret() {
        return requireEnvironmentVariable("JWT_SECRET");
    }

    private static String requireEnvironmentVariable(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required");
        }
        return value;
    }
}
