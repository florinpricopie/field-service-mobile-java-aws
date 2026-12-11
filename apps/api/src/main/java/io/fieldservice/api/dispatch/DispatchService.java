package io.fieldservice.api.dispatch;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.ReturnDocument;
import io.fieldservice.api.ApiFailure;
import io.fieldservice.api.workorders.WorkOrderSummary;
import org.bson.BsonType;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Filters.ne;
import static com.mongodb.client.model.Filters.type;
import static com.mongodb.client.model.Projections.fields;
import static com.mongodb.client.model.Projections.include;
import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Updates.combine;
import static com.mongodb.client.model.Updates.push;
import static com.mongodb.client.model.Updates.set;
import static io.fieldservice.api.workorders.WorkOrderSummary.isoDate;

public final class DispatchService {
    private static final Bson INCOMING_REQUEST = type("receivedAt", BsonType.DATE_TIME);
    private static final Bson AVAILABLE = and(eq("status", "available"), eq("companyId", null),
            eq("technicianId", null), INCOMING_REQUEST);
    private static final Bson DETAIL_FIELDS = fields(WorkOrderSummary.FIELDS,
            include("address", "description", "claimedAt", "technicianId"));

    private final MongoCollection<Document> orders;
    private final MongoCollection<Document> companies;
    private final MongoCollection<Document> users;

    public DispatchService(MongoDatabase database) {
        orders = database.getCollection("workOrders");
        companies = database.getCollection("companies");
        users = database.getCollection("users");
    }

    public List<AvailableRequest> inbox() {
        return orders.find(AVAILABLE)
                .sort(ascending("receivedAt", "_id"))
                .projection(fields(WorkOrderSummary.FIELDS, include("receivedAt")))
                .map(order -> new AvailableRequest(order.getObjectId("_id").toHexString(), order.getString("title"),
                        isoDate(order.getDate("receivedAt")), isoDate(order.getDate("scheduledStartAt")),
                        isoDate(order.getDate("scheduledEndAt"))))
                .into(new ArrayList<>());
    }

    public List<Technician> technicians(ObjectId companyId) {
        return users.find(companyTechnician(companyId))
                .sort(ascending("displayName", "_id"))
                .projection(include("displayName"))
                .map(Technician::fromDocument)
                .into(new ArrayList<>());
    }

    public CompanyWork companyWork(ObjectId companyId) {
        Document company = companies.find(eq("_id", companyId)).projection(include("name")).first();
        List<WorkOrderSummary> workOrders = orders.find(companyOrder(companyId))
                .sort(WorkOrderSummary.SCHEDULE_ORDER)
                .projection(WorkOrderSummary.FIELDS)
                .map(WorkOrderSummary::fromDocument)
                .into(new ArrayList<>());
        return new CompanyWork(company == null ? null : company.getString("name"), workOrders);
    }

    public CompanyWorkDetail companyDetail(ObjectId id, ObjectId companyId) {
        Document order = orders.find(and(eq("_id", id), companyOrder(companyId))).projection(DETAIL_FIELDS).first();
        if (order == null) {
            throw new ApiFailure(404, "Work order not found");
        }
        ObjectId technicianId = order.getObjectId("technicianId");
        Technician technician = technicianId == null ? null : findTechnician(technicianId, companyId);
        return CompanyWorkDetail.fromDocument(order, technician);
    }

    public CompanyWorkDetail claim(ObjectId id, ObjectId managerId, ObjectId companyId) {
        Document order = orders.findOneAndUpdate(and(eq("_id", id), AVAILABLE),
                combine(set("status", "claimed"), set("companyId", companyId),
                        set("claimedBy", managerId), set("claimedAt", new Date())),
                detailAfterUpdate());
        if (order != null) {
            return CompanyWorkDetail.fromDocument(order, null);
        }
        if (orders.find(and(eq("_id", id), INCOMING_REQUEST)).projection(include("_id")).first() == null) {
            throw new ApiFailure(404, "Request not found");
        }
        throw new ApiFailure(409, "Request is no longer available");
    }

    public CompanyWorkDetail assign(ObjectId id, ObjectId managerId, ObjectId companyId, ObjectId technicianId) {
        Technician technician = findTechnician(technicianId, companyId);
        if (technician == null) {
            throw new ApiFailure(404, "Technician not found");
        }

        Document history = new Document("status", "assigned").append("at", new Date()).append("actorId", managerId);
        Document order = orders.findOneAndUpdate(
                and(eq("_id", id), eq("companyId", companyId), eq("status", "claimed"), eq("technicianId", null)),
                combine(set("status", "assigned"), set("technicianId", technicianId), push("history", history)),
                detailAfterUpdate());
        if (order != null) {
            return CompanyWorkDetail.fromDocument(order, technician);
        }
        if (orders.find(and(eq("_id", id), companyOrder(companyId))).projection(include("_id")).first() == null) {
            throw new ApiFailure(404, "Work order not found");
        }
        throw new ApiFailure(409, "Work order cannot be assigned");
    }

    private Technician findTechnician(ObjectId id, ObjectId companyId) {
        Document user = users.find(and(eq("_id", id), companyTechnician(companyId)))
                .projection(include("displayName")).first();
        return user == null ? null : Technician.fromDocument(user);
    }

    private static Bson companyTechnician(ObjectId companyId) {
        return and(eq("companyId", companyId), eq("role", "technician"));
    }

    private static Bson companyOrder(ObjectId companyId) {
        return and(eq("companyId", companyId), ne("status", "available"));
    }

    private static FindOneAndUpdateOptions detailAfterUpdate() {
        return new FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER).projection(DETAIL_FIELDS);
    }

    public record AvailableRequest(String id, String title, String receivedAt, String scheduledStartAt,
                                   String scheduledEndAt) {}

    public record Technician(String id, String displayName) {
        private static Technician fromDocument(Document user) {
            return new Technician(user.getObjectId("_id").toHexString(), user.getString("displayName"));
        }
    }

    public record CompanyWork(String companyName, List<WorkOrderSummary> workOrders) {}

    public record CompanyWorkDetail(@JsonUnwrapped WorkOrderSummary summary, String address, String description,
                                    String claimedAt, Technician technician) {
        private static CompanyWorkDetail fromDocument(Document order, Technician technician) {
            return new CompanyWorkDetail(WorkOrderSummary.fromDocument(order), order.getString("address"),
                    order.getString("description"), isoDate(order.getDate("claimedAt")), technician);
        }
    }
}
