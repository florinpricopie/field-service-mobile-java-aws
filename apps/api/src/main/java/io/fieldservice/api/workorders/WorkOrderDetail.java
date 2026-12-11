package io.fieldservice.api.workorders;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.List;

import static io.fieldservice.api.workorders.WorkOrderSummary.isoDate;

public record WorkOrderDetail(@JsonUnwrapped WorkOrderSummary summary, String address, String description,
                              String startedAt, List<HistoryEntry> history, Report report) {
    public static WorkOrderDetail fromDocument(Document order) {
        WorkOrderSummary summary = WorkOrderSummary.fromDocument(order);
        List<HistoryEntry> history = order.getList("history", Document.class, List.of()).stream()
                .map(HistoryEntry::fromDocument).toList();
        Document report = order.get("report", Document.class);
        return new WorkOrderDetail(summary, order.getString("address"), order.getString("description"),
                isoDate(order.getDate("startedAt")), history,
                report == null ? null : Report.fromDocument(report, summary.id()));
    }

    public record HistoryEntry(String status, String at, String actorId) {
        private static HistoryEntry fromDocument(Document entry) {
            ObjectId actor = entry.getObjectId("actorId");
            return new HistoryEntry(entry.getString("status"), isoDate(entry.getDate("at")),
                    actor == null ? null : actor.toHexString());
        }
    }

    public record Report(String note, String completedAt, String photoPath) {
        private static Report fromDocument(Document report, String orderId) {
            return new Report(report.getString("note"), isoDate(report.getDate("completedAt")),
                    "/api/v1/work-orders/" + orderId + "/report/photo");
        }
    }
}
