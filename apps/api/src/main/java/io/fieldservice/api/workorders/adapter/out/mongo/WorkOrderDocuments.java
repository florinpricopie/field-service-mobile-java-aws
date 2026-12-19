package io.fieldservice.api.workorders.adapter.out.mongo;

import io.fieldservice.api.shared.PersistenceFailure;
import io.fieldservice.api.shared.adapter.mongo.WorkOrderFields;
import io.fieldservice.api.workorders.domain.DispatchOrder;
import io.fieldservice.api.workorders.domain.IncomingWorkOrder;
import io.fieldservice.api.workorders.domain.WorkOrderHeader;
import io.fieldservice.api.workorders.domain.WorkOrderState;
import io.fieldservice.api.workorders.domain.WorkOrderStatus;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.util.Date;
import java.util.List;

import static com.mongodb.client.model.Projections.fields;
import static com.mongodb.client.model.Projections.include;
import static io.fieldservice.api.shared.adapter.mongo.WorkOrderFields.SUMMARY;
import static io.fieldservice.api.shared.adapter.mongo.WorkOrderFields.instant;

final class WorkOrderDocuments {
    static final Bson INBOX = include("title", "receivedAt", "scheduledStartAt", "scheduledEndAt");
    static final Bson TECHNICIAN_DETAIL = fields(SUMMARY,
            include("address", "description", "startedAt", "history", "report.note", "report.completedAt"));
    static final Bson TECHNICIAN_STATE = fields(TECHNICIAN_DETAIL, include("report.photoKey"));

    private WorkOrderDocuments() {}

    static IncomingWorkOrder incomingOrder(Document order) {
        return new IncomingWorkOrder(id(order), order.getString("title"), instant(order.getDate("receivedAt")),
                instant(order.getDate("scheduledStartAt")), instant(order.getDate("scheduledEndAt")));
    }

    static WorkOrderHeader header(Document order) {
        var summary = WorkOrderFields.readSummary(order);
        return new WorkOrderHeader(summary.id(), summary.title(), currentStatus(summary.status()),
                summary.scheduledStartAt(), summary.scheduledEndAt());
    }

    static DispatchOrder dispatchOrder(Document order) {
        return new DispatchOrder(header(order), order.getString("address"), order.getString("description"),
                instant(order.getDate("claimedAt")));
    }

    static WorkOrderState technicianState(Document order) {
        var history = order.getList("history", Document.class, List.of()).stream()
                .map(WorkOrderDocuments::historyEntry).toList();
        Document storedReport = order.get("report", Document.class);
        var report = storedReport == null ? null : new WorkOrderState.SavedReport(storedReport.getString("note"),
                instant(storedReport.getDate("completedAt")), storedReport.getString("photoKey"));
        return new WorkOrderState(header(order), order.getString("address"), order.getString("description"),
                instant(order.getDate("startedAt")), history, report);
    }

    static WorkOrderStatus currentStatus(Document order) {
        return currentStatus(order.getString("status"));
    }

    private static WorkOrderStatus currentStatus(String value) {
        for (var status : WorkOrderStatus.values()) {
            if (status.value().equals(value)) {
                return status;
            }
        }
        throw new PersistenceFailure(new IllegalStateException("Invalid stored work-order status"));
    }

    static Document savedReport(String note, String photoKey, Date completedAt) {
        return new Document("note", note).append("photoKey", photoKey).append("completedAt", completedAt);
    }

    static Document historyEntry(WorkOrderStatus status, Date at, String actorId) {
        return new Document("status", status.value()).append("at", at).append("actorId", new ObjectId(actorId));
    }

    private static WorkOrderState.HistoryEntry historyEntry(Document entry) {
        return new WorkOrderState.HistoryEntry(entry.getString("status"), instant(entry.getDate("at")),
                nullableId(entry.getObjectId("actorId")));
    }

    private static String id(Document document) {
        return document.getObjectId("_id").toHexString();
    }

    private static String nullableId(ObjectId id) {
        return id == null ? null : id.toHexString();
    }
}
