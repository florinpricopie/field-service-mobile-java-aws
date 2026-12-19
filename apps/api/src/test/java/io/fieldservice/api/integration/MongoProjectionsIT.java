package io.fieldservice.api.integration;

import com.mongodb.client.MongoClients;
import com.mongodb.event.CommandListener;
import com.mongodb.event.CommandStartedEvent;
import io.fieldservice.api.auth.adapter.out.mongo.MongoAccountReadRepository;
import io.fieldservice.api.company.adapter.out.mongo.MongoCompanyReadRepository;
import io.fieldservice.api.technician.adapter.out.mongo.MongoTechnicianReadRepository;
import io.fieldservice.api.workorders.adapter.out.mongo.MongoWorkOrderReadRepository;
import org.bson.BsonDocument;
import org.bson.BsonInt32;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class MongoProjectionsIT extends MongoFixture {
    @Test
    void repositoryFindsSendNarrowProjectionsToMongo() {
        List<BsonDocument> projections = new ArrayList<>();
        var settings = mongoSettings().addCommandListener(new CommandListener() {
            @Override
            public void commandStarted(CommandStartedEvent event) {
                if ("find".equals(event.getCommandName())) {
                    var projection = event.getCommand().getDocument("projection", new BsonDocument());
                    // Copy the projection while the driver still owns the command's BSON buffer.
                    projections.add(BsonDocument.parse(projection.toJson()));
                }
            }
        }).build();

        try (var observed = MongoClients.create(settings)) {
            var observedDatabase = observed.getDatabase(database.getName());
            var reader = new MongoWorkOrderReadRepository(observedDatabase);
            String id = new ObjectId().toHexString();
            reader.inbox();
            reader.technicianOrders(id);
            var companies = new MongoCompanyReadRepository(observedDatabase);
            companies.companyOrder(id, id);
            companies.companyWork(id);
            reader.technicianOrder(id, id);
            reader.technicianOrderStatus(id, id);
            var users = observedDatabase.getCollection("users");
            new MongoAccountReadRepository(users).findById(id);
            var roster = new MongoTechnicianReadRepository(users);
            roster.technicians(id);
            roster.find(id, id);
        }

        assertEquals(List.of(
                includedFields("title", "receivedAt", "scheduledStartAt", "scheduledEndAt"),
                includedFields("title", "status", "scheduledStartAt", "scheduledEndAt"),
                includedFields("title", "status", "scheduledStartAt", "scheduledEndAt", "address", "description",
                        "claimedAt", "technicianId"),
                includedFields("name"), includedFields("title", "status", "scheduledStartAt", "scheduledEndAt"),
                includedFields("title", "status", "scheduledStartAt", "scheduledEndAt", "address", "description",
                        "startedAt", "history", "report.note", "report.completedAt", "report.photoKey"),
                includedFields("status"),
                includedFields("displayName", "role", "companyId"), includedFields("displayName"),
                includedFields("displayName")), projections);
    }

    private static BsonDocument includedFields(String... fields) {
        var projection = new BsonDocument();
        for (String field : fields) {
            projection.append(field, new BsonInt32(1));
        }
        return projection;
    }
}
