package io.fieldservice.api.integration;

import com.mongodb.MongoClientSettings;
import com.mongodb.ServerAddress;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import io.fieldservice.api.company.adapter.out.mongo.MongoCompanyReadRepository;
import io.fieldservice.api.technician.adapter.out.mongo.MongoTechnicianReadRepository;
import io.fieldservice.api.technician.application.query.TechnicianDirectoryQuery;
import io.fieldservice.api.technician.contract.TechnicianDirectory;
import io.fieldservice.api.workorders.adapter.out.mongo.MongoWorkOrderReadRepository;
import io.fieldservice.api.workorders.adapter.out.mongo.MongoWorkOrderWriteRepository;
import io.fieldservice.api.workorders.adapter.out.r2.R2StorageService;
import io.fieldservice.api.workorders.contract.WorkOrderFailure;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext.Namespace;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.function.Executable;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;

import static com.mongodb.client.model.Filters.eq;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.STATE_CONFLICT;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

abstract class MongoFixture {
    static final Instant SCHEDULED_AT = Instant.parse("2026-01-01T10:00:00.017Z");

    @RegisterExtension
    static final BeforeEachCallback MONGO = context -> {
        var fixture = (MongoFixture) context.getRequiredTestInstance();
        fixture.server = context.getRoot().getStore(Namespace.create(MongoFixture.class))
                .computeIfAbsent(MongoServer.class, key -> new MongoServer(), MongoServer.class);
        String databaseName = "field_service_it_" + UUID.randomUUID().toString().replace("-", "");
        fixture.database = fixture.server.client.getDatabase(databaseName);
        fixture.users = fixture.database.getCollection("users");
        fixture.orders = fixture.database.getCollection("workOrders");
        fixture.reads = new MongoWorkOrderReadRepository(fixture.database);
        fixture.writes = new MongoWorkOrderWriteRepository(fixture.orders);
        fixture.companyReads = new MongoCompanyReadRepository(fixture.database);
        fixture.directory = new TechnicianDirectoryQuery(new MongoTechnicianReadRepository(fixture.users));
    };

    private MongoServer server;
    MongoDatabase database;
    MongoCollection<Document> users;
    MongoCollection<Document> orders;
    MongoWorkOrderReadRepository reads;
    MongoWorkOrderWriteRepository writes;
    MongoCompanyReadRepository companyReads;
    TechnicianDirectory directory;

    @AfterEach
    void dropFixtures() {
        if (database != null) {
            database.drop();
        }
    }

    MongoClientSettings.Builder mongoSettings() {
        return server.settings();
    }

    Document stored(ObjectId id) {
        var document = orders.find(eq("_id", id)).first();
        assertNotNull(document);
        return document;
    }

    static String orderId(Document order) {
        return order.getObjectId("_id").toHexString();
    }

    static Document incoming(ObjectId id, Instant receivedAt) {
        return order(id, "available", SCHEDULED_AT, null, null).append("receivedAt", Date.from(receivedAt));
    }

    static Document order(ObjectId id, String status, Instant scheduledAt, ObjectId company, ObjectId technician) {
        return new Document("_id", id).append("status", status).append("companyId", company).append("technicianId", technician)
                .append("title", "Repair").append("address", "1 Test Street").append("description", "Inspect valve")
                .append("scheduledStartAt", Date.from(scheduledAt)).append("scheduledEndAt", Date.from(scheduledAt.plusSeconds(3_600)))
                .append("history", List.of());
    }

    static Document account(ObjectId id, String name, ObjectId company, String role) {
        return new Document("_id", id).append("displayName", name).append("companyId", company).append("role", role);
    }

    static Document historyEntry(String status, Instant at, ObjectId actor) {
        return new Document("status", status).append("at", Date.from(at)).append("actorId", actor);
    }

    static R2StorageService photoStorage() {
        return new R2StorageService(Map.of(
                "R2_PRESIGN_ENDPOINT", "https://photos.example.test",
                "R2_BUCKET", "reports-fixture",
                "R2_ACCESS_KEY_ID", "fixture-key",
                "R2_SECRET_ACCESS_KEY", "fixture-secret")::get);
    }

    static void assertFailure(WorkOrderFailure.Kind kind, String message, Executable operation) {
        var failure = assertThrows(WorkOrderFailure.class, operation);
        assertEquals(kind, failure.kind());
        assertEquals(message, failure.getMessage());
    }

    static <T> T oneWinner(Callable<T> first, Callable<T> second, String conflict) throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var pending = List.of(first, second).stream().map(operation -> executor.submit(() -> {
                barrier.await(10, SECONDS);
                return operation.call();
            })).toList();
            var winners = new ArrayList<T>();
            var failures = new ArrayList<WorkOrderFailure>();
            for (var result : pending) {
                try {
                    winners.add(result.get(25, SECONDS));
                } catch (ExecutionException exception) {
                    failures.add(assertInstanceOf(WorkOrderFailure.class, exception.getCause()));
                }
            }
            assertEquals(1, winners.size(), "exactly one operation must succeed");
            assertEquals(1, failures.size(), "exactly one operation must be rejected");
            assertEquals(STATE_CONFLICT, failures.getFirst().kind());
            assertEquals(conflict, failures.getFirst().getMessage());
            return winners.getFirst();
        }
    }

    private static final class MongoServer implements AutoCloseable {
        private static final int PORT = 27017;
        private final GenericContainer<?> container = new GenericContainer<>(DockerImageName.parse("mongo:8.0"))
                .withExposedPorts(PORT);
        private final MongoClient client;

        private MongoServer() {
            container.start();
            try {
                client = MongoClients.create(settings().build());
            } catch (RuntimeException failure) {
                container.stop();
                throw failure;
            }
        }

        private MongoClientSettings.Builder settings() {
            var address = new ServerAddress(container.getHost(), container.getMappedPort(PORT));
            return MongoClientSettings.builder()
                    .applyToClusterSettings(cluster -> cluster.hosts(List.of(address)).serverSelectionTimeout(10, SECONDS))
                    .applyToSocketSettings(socket -> socket.readTimeout(10, SECONDS));
        }

        @Override
        public void close() {
            try {
                client.close();
            } finally {
                container.stop();
            }
        }
    }
}
