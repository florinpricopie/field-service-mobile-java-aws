package io.fieldservice.api.workorders.adapter.out.mongo;

import io.fieldservice.api.workorders.domain.DispatchOrder;
import io.fieldservice.api.workorders.domain.IncomingWorkOrder;
import io.fieldservice.api.workorders.domain.WorkOrderHeader;
import io.fieldservice.api.workorders.domain.WorkOrderState;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Date;
import java.util.List;

import static io.fieldservice.api.workorders.domain.WorkOrderStatus.CLAIMED;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.COMPLETED;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.IN_PROGRESS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class WorkOrderDocumentsTest {
    @Test
    void technicianProjectionKeepsStoredHistoryAndDecodesBsonDatesAtMillisecondPrecision() {
        var id = new ObjectId("100000000000000000000001");
        var startedAt = Instant.parse("2026-01-01T10:00:00.017Z");
        var document = new Document("_id", id).append("status", "in_progress")
                .append("startedAt", Date.from(startedAt))
                .append("history", List.of(
                        new Document("status", "legacy_status"),
                        new Document("status", "in_progress").append("at", Date.from(startedAt)).append("actorId", id)));

        var detail = WorkOrderDocuments.technicianState(document);

        assertEquals(id.toHexString(), detail.header().id());
        assertEquals(IN_PROGRESS, detail.header().status());
        assertEquals(startedAt, detail.startedAt());
        assertEquals(List.of(new WorkOrderState.HistoryEntry("legacy_status", null, null),
                new WorkOrderState.HistoryEntry("in_progress", startedAt, id.toHexString())), detail.history());
        assertNull(detail.report());
    }

    @Test
    void technicianStateCarriesTheSavedPhotoKeyAndAcceptsLegacyReportsWithoutOne() {
        var completedAt = Instant.parse("2026-01-01T10:30:00.007Z");
        var document = new Document("_id", new ObjectId()).append("status", "completed")
                .append("report", WorkOrderDocuments.savedReport("Done", "private.jpg", Date.from(completedAt)));

        var stored = WorkOrderDocuments.technicianState(document);

        assertEquals(COMPLETED, stored.header().status());
        assertEquals(new WorkOrderState.SavedReport("Done", completedAt, "private.jpg"), stored.report());
        assertEquals(List.of(), stored.history());

        document.get("report", Document.class).remove("photoKey");
        var legacy = WorkOrderDocuments.technicianState(document);
        assertEquals(new WorkOrderState.SavedReport("Done", completedAt, null), legacy.report());
    }

    @Test
    void mapsTheInboxAndDispatchOrderFromTheirBsonProjections() {
        var id = new ObjectId();
        var receivedAt = Instant.parse("2026-01-01T10:00:00.017Z");
        var scheduledStartAt = receivedAt.plusSeconds(60);
        var inboxRow = new Document("_id", id).append("title", "Repair")
                .append("receivedAt", Date.from(receivedAt)).append("scheduledStartAt", Date.from(scheduledStartAt));
        assertEquals(new IncomingWorkOrder(id.toHexString(), "Repair", receivedAt, scheduledStartAt, null),
                WorkOrderDocuments.incomingOrder(inboxRow));

        var claimedAt = receivedAt.plusSeconds(5);
        var dispatchRow = new Document("_id", id).append("title", "Repair").append("status", "claimed")
                .append("scheduledStartAt", Date.from(scheduledStartAt)).append("address", "Main Street")
                .append("description", "Replace valve").append("claimedAt", Date.from(claimedAt));
        var header = new WorkOrderHeader(id.toHexString(), "Repair", CLAIMED, scheduledStartAt, null);
        assertEquals(new DispatchOrder(header, "Main Street", "Replace valve", claimedAt),
                WorkOrderDocuments.dispatchOrder(dispatchRow));
    }
}
