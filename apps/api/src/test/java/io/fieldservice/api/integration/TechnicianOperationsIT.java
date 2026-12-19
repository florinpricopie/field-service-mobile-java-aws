package io.fieldservice.api.integration;

import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.workorders.application.query.ListWorkOrdersQuery;
import io.fieldservice.api.workorders.application.query.StateWorkOrderQuery;
import io.fieldservice.api.workorders.application.start.StartWorkOrderCommand;
import io.fieldservice.api.workorders.contract.dto.WorkOrderHistoryEntry;
import io.fieldservice.api.workorders.contract.dto.WorkOrderList;
import io.fieldservice.api.workorders.contract.dto.WorkOrderSummary;
import io.fieldservice.api.workorders.contract.request.ListWorkOrdersRequest;
import io.fieldservice.api.workorders.contract.request.StartWorkOrderRequest;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;

import static io.fieldservice.api.workorders.application.port.out.StubPhotoStorage.UNUSED;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

final class TechnicianOperationsIT extends MongoFixture {
    @Test
    void technicianReadsSortVisibleOrdersAndPreserveLegacyHistory() {
        var company = new ObjectId();
        var otherCompany = new ObjectId();
        var alex = new ObjectId();
        var zoe = new ObjectId();
        var assigned = new ObjectId();
        var completed = new ObjectId();
        var claimed = new ObjectId();
        var foreign = new ObjectId();
        var owner = new TechnicianIdentity(alex.toHexString());
        var colleague = new TechnicianIdentity(zoe.toHexString());
        orders.insertMany(List.of(
                order(assigned, "assigned", SCHEDULED_AT.plusSeconds(1), company, alex),
                order(completed, "completed", SCHEDULED_AT, company, alex)
                        .append("history", List.of(new Document("status", "assigned").append("at", Date.from(SCHEDULED_AT))))
                        .append("report", new Document("note", "Done").append("completedAt", Date.from(SCHEDULED_AT))
                                .append("photoKey", "private.jpg")),
                order(claimed, "claimed", SCHEDULED_AT.plusSeconds(2), company, alex),
                order(foreign, "assigned", SCHEDULED_AT, otherCompany, new ObjectId())));

        var result = assertInstanceOf(WorkOrderList.Assigned.class,
                new ListWorkOrdersQuery(reads).execute(new ListWorkOrdersRequest.Assigned(owner)));
        assertEquals(List.of(completed.toHexString(), assigned.toHexString()),
                result.workOrders().stream().map(WorkOrderSummary::id).toList());
        var query = new StateWorkOrderQuery(reads, photoStorage());
        assertFailure(NOT_FOUND, "Work order not found", () -> query.execute(owner, claimed.toHexString()));
        assertFailure(NOT_FOUND, "Work order not found", () -> query.execute(owner, foreign.toHexString()));
        assertFailure(NOT_FOUND, "Work order not found", () -> query.execute(colleague, completed.toHexString()));
        var detail = query.execute(owner, completed.toHexString());
        assertEquals(new WorkOrderHistoryEntry("assigned", SCHEDULED_AT, null), detail.history().getFirst());
        assertEquals("Done", detail.report().note());
        assertEquals(SCHEDULED_AT, detail.report().completedAt());
    }

    @Test
    void onlyTheAssigneeCanStartAndCompetingStartsPersistOneTimestampAndHistoryEntry() throws Exception {
        var company = new ObjectId();
        var technician = new ObjectId();
        var manager = new ObjectId();
        var id = new ObjectId();
        var owner = new TechnicianIdentity(technician.toHexString());
        var outsider = new TechnicianIdentity(new ObjectId().toHexString());
        var initial = order(id, "assigned", SCHEDULED_AT, company, technician)
                .append("history", List.of(historyEntry("assigned", SCHEDULED_AT, manager)));
        orders.insertOne(initial);
        var start = new StartWorkOrderCommand(reads, writes);
        var request = new StartWorkOrderRequest(id.toHexString());

        assertFailure(NOT_FOUND, "Work order not found", () -> start.execute(outsider, request));
        assertEquals(initial, stored(id));

        var started = oneWinner(() -> start.execute(owner, request), () -> start.execute(owner, request),
                "Work order cannot be started");
        var saved = stored(id);
        assertEquals("in_progress", started.summary().status());
        assertEquals("in_progress", saved.getString("status"));
        assertEquals(technician, saved.getObjectId("technicianId"));
        assertEquals(started.startedAt(), saved.getDate("startedAt").toInstant());
        assertNull(started.report());
        assertEquals(List.of(historyEntry("assigned", SCHEDULED_AT, manager),
                historyEntry("in_progress", started.startedAt(), technician)), saved.getList("history", Document.class));
        assertEquals(started, new StateWorkOrderQuery(reads, UNUSED).execute(owner, id.toHexString()));
    }
}
