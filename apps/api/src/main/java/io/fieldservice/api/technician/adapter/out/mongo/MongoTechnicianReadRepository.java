package io.fieldservice.api.technician.adapter.out.mongo;

import com.mongodb.client.MongoCollection;
import io.fieldservice.api.technician.application.port.out.TechnicianReadRepository;
import io.fieldservice.api.technician.domain.TechnicianProfile;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Projections.include;
import static com.mongodb.client.model.Sorts.ascending;
import static io.fieldservice.api.shared.adapter.mongo.MongoAccess.call;

public final class MongoTechnicianReadRepository implements TechnicianReadRepository {
    private static final Bson NAME = include("displayName");
    private final MongoCollection<Document> users;

    public MongoTechnicianReadRepository(MongoCollection<Document> users) {
        this.users = users;
    }

    @Override
    public List<TechnicianProfile> technicians(String companyId) {
        return call(() -> users.find(inRoster(companyId)).sort(ascending("displayName", "_id"))
                .projection(NAME).map(MongoTechnicianReadRepository::technician).into(new ArrayList<>()));
    }

    @Override
    public Optional<TechnicianProfile> find(String companyId, String technicianId) {
        return call(() -> Optional.ofNullable(users.find(and(eq("_id", new ObjectId(technicianId)), inRoster(companyId)))
                .projection(NAME).first()).map(MongoTechnicianReadRepository::technician));
    }

    private static Bson inRoster(String companyId) {
        return and(eq("companyId", new ObjectId(companyId)), eq("role", "technician"));
    }

    private static TechnicianProfile technician(Document user) {
        return new TechnicianProfile(user.getObjectId("_id").toHexString(), user.getString("displayName"));
    }
}
