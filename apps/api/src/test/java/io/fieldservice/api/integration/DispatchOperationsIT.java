package io.fieldservice.api.integration;

import io.fieldservice.api.auth.contract.dto.ManagerIdentity;
import io.fieldservice.api.auth.contract.dto.TechnicianIdentity;
import io.fieldservice.api.workorders.application.assign.AssignWorkOrderCommand;
import io.fieldservice.api.workorders.application.claim.ClaimWorkOrderCommand;
import io.fieldservice.api.company.application.query.StateCompanyWorkOrderQuery;
import io.fieldservice.api.company.application.query.ListCompanyWorkQuery;
import io.fieldservice.api.workorders.application.query.ListWorkOrdersQuery;
import io.fieldservice.api.workorders.application.start.StartWorkOrderCommand;
import io.fieldservice.api.workorders.contract.dto.IncomingRequest;
import io.fieldservice.api.company.contract.dto.CompanyDetail;
import io.fieldservice.api.workorders.contract.dto.DispatchResult;
import io.fieldservice.api.technician.contract.dto.Technician;
import io.fieldservice.api.workorders.contract.dto.WorkOrderList;
import io.fieldservice.api.workorders.contract.dto.WorkOrderSummary;
import io.fieldservice.api.workorders.contract.request.AssignWorkOrderRequest;
import io.fieldservice.api.workorders.contract.request.ClaimWorkOrderRequest;
import io.fieldservice.api.workorders.contract.request.ListWorkOrdersRequest;
import io.fieldservice.api.workorders.contract.request.StartWorkOrderRequest;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Updates.unset;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.NOT_FOUND;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.STATE_CONFLICT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DispatchOperationsIT extends MongoFixture {
    @Test
    void competingClaimsAndAssignmentsHaveOneWinnerAndPersistTheRightActors() throws Exception {
        var id = new ObjectId();
        var firstCompany = new ObjectId();
        var secondCompany = new ObjectId();
        var firstManager = manager(firstCompany);
        var secondManager = manager(secondCompany);
        String orderId = id.toHexString();
        orders.insertOne(incoming(id, SCHEDULED_AT));

        var inbox = new ListWorkOrdersQuery(reads);
        var claim = new ClaimWorkOrderCommand(reads, writes);
        var claimRequest = new ClaimWorkOrderRequest(orderId);
        assertEquals(List.of(orderId), inboxIds(inbox, firstManager));
        var claimed = oneWinner(() -> claim.execute(firstManager, claimRequest), () -> claim.execute(secondManager, claimRequest),
                "Request is no longer available");
        var storedClaim = stored(id);
        var company = storedClaim.getObjectId("companyId");
        assertTrue(company.equals(firstCompany) || company.equals(secondCompany));
        var winner = company.equals(firstCompany) ? firstManager : secondManager;
        var actor = new ObjectId(winner.id());
        assertEquals("claimed", claimed.summary().status());
        assertNull(claimed.technician());
        assertEquals(actor, storedClaim.getObjectId("claimedBy"));
        assertEquals(claimed.claimedAt(), storedClaim.getDate("claimedAt").toInstant());
        assertEquals(List.of(), storedClaim.getList("history", Document.class));
        assertTrue(inboxIds(inbox, winner).isEmpty());

        var alex = new ObjectId();
        var zoe = new ObjectId();
        users.insertMany(List.of(account(alex, "Alex", company, "technician"), account(zoe, "Zoe", company, "technician")));
        var assign = new AssignWorkOrderCommand(reads, writes, directory);
        var assigned = oneWinner(
                () -> assign.execute(winner, new AssignWorkOrderRequest(orderId, alex.toHexString())),
                () -> assign.execute(winner, new AssignWorkOrderRequest(orderId, zoe.toHexString())),
                "Work order cannot be assigned");
        var storedAssignment = stored(id);
        var assignee = storedAssignment.getObjectId("technicianId");
        assertTrue(assignee.equals(alex) || assignee.equals(zoe));
        assertEquals(new Technician(assignee.toHexString(), assignee.equals(alex) ? "Alex" : "Zoe"), assigned.technician());
        assertEquals("assigned", assigned.summary().status());
        assertEquals("assigned", storedAssignment.getString("status"));
        assertEquals(company, storedAssignment.getObjectId("companyId"));
        assertEquals(actor, storedAssignment.getObjectId("claimedBy"));
        assertEquals(storedClaim.getDate("claimedAt"), storedAssignment.getDate("claimedAt"));
        var history = storedAssignment.getList("history", Document.class);
        assertEquals(1, history.size());
        assertEquals(historyEntry("assigned", history.getFirst().getDate("at").toInstant(), actor), history.getFirst());
        assertEquals(companyDetail(assigned), new StateCompanyWorkOrderQuery(companyReads, directory).execute(winner, orderId));
    }

    @Test
    void malformedRequestsAndOutOfScopeAssignmentsLeaveTheDocumentsUntouched() {
        var company = new ObjectId();
        var otherCompany = new ObjectId();
        var technician = new ObjectId();
        var outsider = new ObjectId();
        var legacy = new ObjectId();
        var manager = manager(company);
        var otherManager = manager(otherCompany);
        users.insertMany(List.of(account(technician, "Alex", company, "technician"),
                account(outsider, "Mara", otherCompany, "technician"), account(legacy, "Legacy", company, null)));

        var companyRequest = incoming(new ObjectId(), SCHEDULED_AT).append("companyId", company);
        var technicianRequest = incoming(new ObjectId(), SCHEDULED_AT).append("technicianId", technician);
        var invalidReceipt = incoming(new ObjectId(), SCHEDULED_AT).append("receivedAt", SCHEDULED_AT.toString());
        var claimed = order(new ObjectId(), "claimed", SCHEDULED_AT, company, null);
        var fixtures = List.of(companyRequest, technicianRequest, invalidReceipt, claimed);
        orders.insertMany(fixtures);

        var claim = new ClaimWorkOrderCommand(reads, writes);
        for (var request : List.of(companyRequest, technicianRequest)) {
            assertFailure(STATE_CONFLICT, "Request is no longer available",
                    () -> claim.execute(otherManager, new ClaimWorkOrderRequest(orderId(request))));
        }
        assertFailure(NOT_FOUND, "Request not found",
                () -> claim.execute(otherManager, new ClaimWorkOrderRequest(orderId(invalidReceipt))));

        var assign = new AssignWorkOrderCommand(reads, writes, directory);
        assertFailure(NOT_FOUND, "Work order not found",
                () -> assign.execute(otherManager, new AssignWorkOrderRequest(orderId(claimed), outsider.toHexString())));
        for (var target : List.of(outsider, legacy, new ObjectId())) {
            assertFailure(NOT_FOUND, "Technician not found",
                    () -> assign.execute(manager, new AssignWorkOrderRequest(orderId(claimed), target.toHexString())));
        }
        for (var fixture : fixtures) {
            assertEquals(fixture, stored(fixture.getObjectId("_id")), orderId(fixture));
        }
    }

    @Test
    void managerReadsSortTheInboxCompanyOrdersAndRosterWithinTheirScope() {
        var company = new ObjectId();
        var otherCompany = new ObjectId();
        var manager = manager(company);
        var alex = new ObjectId();
        var outsider = new ObjectId();
        var assigned = new ObjectId();
        var completed = new ObjectId();
        var claimed = new ObjectId();
        var legacyOrder = new ObjectId();
        var foreign = new ObjectId();
        var later = new ObjectId();
        var earlier = new ObjectId();
        database.getCollection("companies").insertOne(new Document("_id", company).append("name", "Northline"));
        users.insertMany(List.of(account(new ObjectId(), "Zoe", company, "technician"),
                account(alex, "Alex", company, "technician"), account(outsider, "Mara", otherCompany, "technician"),
                account(new ObjectId(), "Legacy", company, null)));
        orders.insertMany(List.of(
                incoming(later, SCHEDULED_AT.plusSeconds(1)), incoming(earlier, SCHEDULED_AT),
                incoming(new ObjectId(), SCHEDULED_AT).append("receivedAt", SCHEDULED_AT.toString()),
                incoming(new ObjectId(), SCHEDULED_AT).append("companyId", company),
                incoming(new ObjectId(), SCHEDULED_AT).append("technicianId", alex),
                order(assigned, "assigned", SCHEDULED_AT.plusSeconds(1), company, alex),
                order(completed, "completed", SCHEDULED_AT, company, alex),
                order(claimed, "claimed", SCHEDULED_AT.plusSeconds(2), company, null),
                order(legacyOrder, "legacy_status", SCHEDULED_AT.plusSeconds(3), company, null),
                order(foreign, "assigned", SCHEDULED_AT, otherCompany, outsider)));

        assertEquals(List.of(earlier.toHexString(), later.toHexString()),
                inboxIds(new ListWorkOrdersQuery(reads), manager));
        var companyWork = new ListCompanyWorkQuery(companyReads).execute(manager);
        assertEquals("Northline", companyWork.companyName());
        assertEquals(List.of(completed.toHexString(), assigned.toHexString(), claimed.toHexString(), legacyOrder.toHexString()),
                companyWork.workOrders().stream().map(WorkOrderSummary::id).toList());
        assertEquals("legacy_status", companyWork.workOrders().getLast().status());
        assertEquals(List.of("Alex", "Zoe"),
                directory.list(manager).stream().map(Technician::displayName).toList());
        var state = new StateCompanyWorkOrderQuery(companyReads, directory);
        var claimedDetail = state.execute(manager, claimed.toHexString());
        assertEquals(List.of("Alex", "Zoe"), claimedDetail.eligibleTechnicians().stream().map(Technician::displayName).toList());
        var legacyDetail = state.execute(manager, legacyOrder.toHexString());
        assertEquals("legacy_status", legacyDetail.summary().status());
        assertNull(legacyDetail.technician());
        assertNull(legacyDetail.eligibleTechnicians());
        assertFailure(NOT_FOUND, "Work order not found",
                () -> state.execute(manager, foreign.toHexString()));
    }

    @Test
    void claimedDetailIncludesAnEmptyListWhenTheCompanyHasNoTechnicians() {
        var company = new ObjectId();
        var id = new ObjectId();
        orders.insertOne(order(id, "claimed", SCHEDULED_AT, company, null));

        var detail = new StateCompanyWorkOrderQuery(companyReads, directory).execute(manager(company), id.toHexString());

        assertEquals(List.of(), detail.eligibleTechnicians());
    }

    @Test
    void removingTheAssigneeFromTheRosterHidesTheManagerViewNameWithoutClearingAssignment() {
        var company = new ObjectId();
        var assignee = new ObjectId();
        var id = new ObjectId();
        String orderId = id.toHexString();
        var manager = manager(company);
        users.insertOne(account(assignee, "Alex", company, "technician"));
        orders.insertOne(order(id, "claimed", SCHEDULED_AT, company, null));

        var assigned = new AssignWorkOrderCommand(reads, writes, directory)
                .execute(manager, new AssignWorkOrderRequest(orderId, assignee.toHexString()));
        var query = new StateCompanyWorkOrderQuery(companyReads, directory);
        assertEquals(new Technician(assignee.toHexString(), "Alex"), assigned.technician());
        assertEquals(companyDetail(assigned), query.execute(manager, orderId));

        users.updateOne(eq("_id", assignee), unset("role"));
        var withoutRosterEntry = query.execute(manager, orderId);
        assertEquals(assigned.summary(), withoutRosterEntry.summary());
        assertNull(withoutRosterEntry.technician());
        assertEquals(assignee.toHexString(), companyReads.companyOrder(orderId, manager.companyId()).orElseThrow().technicianId());

        var started = new StartWorkOrderCommand(reads, writes)
                .execute(new TechnicianIdentity(assignee.toHexString()), new StartWorkOrderRequest(orderId));
        assertEquals("in_progress", started.summary().status());
        assertEquals(assignee.toHexString(), started.history().getLast().actorId());
    }

    private static CompanyDetail companyDetail(DispatchResult result) {
        return new CompanyDetail(result.summary(), result.address(), result.description(), result.claimedAt(), result.technician());
    }

    private static ManagerIdentity manager(ObjectId company) {
        return new ManagerIdentity(new ObjectId().toHexString(), company.toHexString());
    }

    private static List<String> inboxIds(ListWorkOrdersQuery query, ManagerIdentity manager) {
        var result = assertInstanceOf(WorkOrderList.Inbox.class, query.execute(new ListWorkOrdersRequest.Inbox(manager)));
        return result.requests().stream().map(IncomingRequest::id).toList();
    }
}
