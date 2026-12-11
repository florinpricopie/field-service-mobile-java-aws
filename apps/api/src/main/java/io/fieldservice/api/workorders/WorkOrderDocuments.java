package io.fieldservice.api.workorders;

import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.ReturnDocument;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Filters.in;
import static com.mongodb.client.model.Projections.fields;
import static com.mongodb.client.model.Projections.include;

public final class WorkOrderDocuments {
    private static final Bson TECHNICIAN_STATUSES = in("status", "assigned", "in_progress", "completed");
    static final Bson DETAIL_FIELDS = fields(WorkOrderSummary.FIELDS,
            include("address", "description", "startedAt", "history", "report.note", "report.completedAt"));

    private WorkOrderDocuments() {}

    static Bson visibleOrders(ObjectId technicianId) {
        return and(eq("technicianId", technicianId), TECHNICIAN_STATUSES);
    }

    public static Bson ownedOrder(ObjectId id, ObjectId technicianId) {
        return and(eq("_id", id), eq("technicianId", technicianId));
    }

    public static Bson visibleOrder(ObjectId id, ObjectId technicianId) {
        return and(ownedOrder(id, technicianId), TECHNICIAN_STATUSES);
    }

    public static FindOneAndUpdateOptions returnUpdatedDetail() {
        return new FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER).projection(DETAIL_FIELDS);
    }
}
