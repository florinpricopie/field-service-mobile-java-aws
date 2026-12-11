package io.fieldservice.api.workorders;

import com.mongodb.client.MongoCollection;
import io.fieldservice.api.ApiFailure;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Projections.include;
import static com.mongodb.client.model.Updates.combine;
import static com.mongodb.client.model.Updates.push;
import static com.mongodb.client.model.Updates.set;
import static io.fieldservice.api.workorders.WorkOrderDocuments.DETAIL_FIELDS;
import static io.fieldservice.api.workorders.WorkOrderDocuments.ownedOrder;
import static io.fieldservice.api.workorders.WorkOrderDocuments.returnUpdatedDetail;
import static io.fieldservice.api.workorders.WorkOrderDocuments.visibleOrder;
import static io.fieldservice.api.workorders.WorkOrderDocuments.visibleOrders;

public final class WorkOrderService {
    private final MongoCollection<Document> orders;

    public WorkOrderService(MongoCollection<Document> orders) {
        this.orders = orders;
    }

    public List<WorkOrderSummary> list(ObjectId technicianId) {
        return orders.find(visibleOrders(technicianId))
                .sort(WorkOrderSummary.SCHEDULE_ORDER)
                .projection(WorkOrderSummary.FIELDS)
                .map(WorkOrderSummary::fromDocument)
                .into(new ArrayList<>());
    }

    public WorkOrderDetail detail(ObjectId id, ObjectId technicianId) {
        Document order = orders.find(visibleOrder(id, technicianId)).projection(DETAIL_FIELDS).first();
        if (order == null) {
            throw new ApiFailure(404, "Work order not found");
        }
        return WorkOrderDetail.fromDocument(order);
    }

    public WorkOrderDetail start(ObjectId id, ObjectId technicianId) {
        Date startedAt = new Date();
        Document history = new Document("status", "in_progress").append("at", startedAt).append("actorId", technicianId);
        Document order = orders.findOneAndUpdate(and(ownedOrder(id, technicianId), eq("status", "assigned")),
                combine(set("status", "in_progress"), set("startedAt", startedAt), push("history", history)),
                returnUpdatedDetail());
        if (order != null) {
            return WorkOrderDetail.fromDocument(order);
        }
        if (orders.find(visibleOrder(id, technicianId)).projection(include("_id")).first() == null) {
            throw new ApiFailure(404, "Work order not found");
        }
        throw new ApiFailure(409, "Work order cannot be started");
    }
}
