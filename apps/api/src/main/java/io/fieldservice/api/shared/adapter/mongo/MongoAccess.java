package io.fieldservice.api.shared.adapter.mongo;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.MongoException;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import io.fieldservice.api.shared.PersistenceFailure;
import org.bson.Document;

import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static java.util.Objects.requireNonNull;

public final class MongoAccess {
    private static MongoDatabase database;

    private MongoAccess() {}

    public static synchronized MongoDatabase fromEnvironment() {
        if (database == null) {
            String uri = System.getenv("MONGODB_URI");
            if (uri == null || uri.isBlank()) {
                throw new IllegalStateException("MONGODB_URI is required");
            }
            database = connect(uri);
        }
        return database;
    }

    public static <T> T call(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (MongoException failure) {
            throw new PersistenceFailure(failure);
        }
    }

    public static MongoDatabase connect(String databaseUri) {
        var uri = new ConnectionString(databaseUri);
        String databaseName = requireNonNull(uri.getDatabase(), "MONGODB_URI must include a database name");
        var settings = MongoClientSettings.builder()
                .applyConnectionString(uri)
                .applyToClusterSettings(cluster -> cluster.serverSelectionTimeout(2, TimeUnit.SECONDS))
                .build();
        return call(() -> MongoClients.create(settings).getDatabase(databaseName));
    }

    public static MongoCollection<Document> collection(MongoDatabase database, String name) {
        return call(() -> database.getCollection(name));
    }

    public static void ping(MongoDatabase database) {
        call(() -> database.runCommand(new Document("ping", 1)));
    }
}
