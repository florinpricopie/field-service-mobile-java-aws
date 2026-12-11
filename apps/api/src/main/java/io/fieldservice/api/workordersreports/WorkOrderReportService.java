package io.fieldservice.api.workordersreports;

import com.mongodb.client.MongoCollection;
import io.fieldservice.api.ApiFailure;
import io.fieldservice.api.workorders.WorkOrderDetail;
import io.fieldservice.api.workordersreports.r2.R2PhotoStorage;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.util.Date;
import java.util.UUID;
import java.util.function.Supplier;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Projections.include;
import static com.mongodb.client.model.Updates.combine;
import static com.mongodb.client.model.Updates.push;
import static com.mongodb.client.model.Updates.set;
import static io.fieldservice.api.workorders.WorkOrderDocuments.ownedOrder;
import static io.fieldservice.api.workorders.WorkOrderDocuments.returnUpdatedDetail;
import static io.fieldservice.api.workorders.WorkOrderDocuments.visibleOrder;

final class WorkOrderReportService {
    private final MongoCollection<Document> orders;

    WorkOrderReportService(MongoCollection<Document> orders) {
        this.orders = orders;
    }

    WorkOrderDetail complete(ObjectId id, ObjectId technicianId, ReportUpload upload,
                             Supplier<R2PhotoStorage> photoStorage) {
        Bson visibleOrderFilter = visibleOrder(id, technicianId);
        Document current = orders.find(visibleOrderFilter).projection(include("status")).first();
        if (current == null) {
            throw new ApiFailure(404, "Work order not found");
        }
        if (!"in_progress".equals(current.getString("status"))) {
            throw new ApiFailure(409, "Work order cannot be completed");
        }

        R2PhotoStorage storage = photoStorage.get();
        String key = UUID.randomUUID() + ".jpg";
        storage.put(key, upload.photo());

        Date completedAt = new Date();
        Document report = new Document("note", upload.note()).append("photoKey", key).append("completedAt", completedAt);
        Document history = new Document("status", "completed").append("at", completedAt).append("actorId", technicianId);
        Document updated = orders.findOneAndUpdate(and(visibleOrderFilter, eq("status", "in_progress")),
                combine(set("status", "completed"), set("report", report), push("history", history)),
                returnUpdatedDetail());
        if (updated != null) {
            return WorkOrderDetail.fromDocument(updated);
        }

        // A MongoDB exception can follow a committed update. Only delete this attempt's key on a definite miss.
        storage.delete(key);
        if (orders.find(visibleOrderFilter).projection(include("_id")).first() == null) {
            throw new ApiFailure(404, "Work order not found");
        }
        throw new ApiFailure(409, "Work order cannot be completed");
    }

    String photoKey(ObjectId id, ObjectId technicianId) {
        Document order = orders.find(and(ownedOrder(id, technicianId), eq("status", "completed")))
                .projection(include("report.photoKey")).first();
        Document report = order == null ? null : order.get("report", Document.class);
        String key = report == null ? null : report.getString("photoKey");
        if (key == null || key.isBlank()) {
            throw new ApiFailure(404, "Report photo not found");
        }
        return key;
    }
}
