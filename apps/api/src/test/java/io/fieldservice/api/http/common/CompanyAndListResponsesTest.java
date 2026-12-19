package io.fieldservice.api.http.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.fieldservice.api.company.contract.dto.CompanyDetail;
import io.fieldservice.api.workorders.contract.dto.DispatchResult;
import io.fieldservice.api.company.contract.dto.CompanyWork;
import io.fieldservice.api.workorders.contract.dto.IncomingRequest;
import io.fieldservice.api.technician.contract.dto.Technician;
import io.fieldservice.api.workorders.contract.dto.WorkOrderList;
import io.fieldservice.api.workorders.contract.dto.WorkOrderSummary;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class CompanyAndListResponsesTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ID = "100000000000000000000001";
    private static final String NEXT_ID = "100000000000000000000002";
    private static final Instant SCHEDULED_AT = Instant.parse("2026-01-01T10:00:00Z");
    private static final Instant COMPLETED_AT = Instant.parse("2026-01-01T10:30:00.007Z");

    @Test
    void companyDetailKeepsFlatSummaryAndNullableFields() throws Exception {
        var summary = new WorkOrderSummary(ID, "Repair", "legacy_status", SCHEDULED_AT, null);
        var detail = new CompanyDetail(summary, "1 Test Street", "Inspect valve", null, null);

        var response = HttpApi.json(200, WorkOrderResponses.companyDetail(detail));
        assertEquals(JSON.readTree("""
                {
                  "id": "100000000000000000000001", "title": "Repair", "status": "legacy_status",
                  "scheduledStartAt": "2026-01-01T10:00:00.000Z", "scheduledEndAt": null,
                  "address": "1 Test Street", "description": "Inspect valve", "claimedAt": null, "technician": null
                }
                """), JSON.readTree(response.getBody()));
    }

    @Test
    void companyAndTechnicianListsKeepTheSummaryShapeAndOrder() throws Exception {
        var assigned = new WorkOrderSummary(ID, "Repair", "assigned", SCHEDULED_AT, COMPLETED_AT);
        var legacy = new WorkOrderSummary(NEXT_ID, "Inspect", "legacy_status", COMPLETED_AT, null);
        var company = WorkOrderResponses.companyWork(new CompanyWork(null, List.of(assigned, legacy)));
        var technician = WorkOrderResponses.list(new WorkOrderList.Assigned(List.of(assigned)));

        var companyJson = JSON.readTree(HttpApi.json(200, company).getBody());
        assertEquals(JSON.readTree("""
                {
                  "companyName": null,
                  "workOrders": [
                    { "id": "100000000000000000000001", "title": "Repair", "status": "assigned",
                      "scheduledStartAt": "2026-01-01T10:00:00.000Z", "scheduledEndAt": "2026-01-01T10:30:00.007Z" },
                    { "id": "100000000000000000000002", "title": "Inspect", "status": "legacy_status",
                      "scheduledStartAt": "2026-01-01T10:30:00.007Z", "scheduledEndAt": null }
                  ]
                }
                """), companyJson);
        var expectedTechnician = JSON.createObjectNode();
        expectedTechnician.putArray("workOrders").add(companyJson.get("workOrders").get(0));
        assertEquals(expectedTechnician, JSON.readTree(HttpApi.json(200, technician).getBody()));
    }

    @Test
    void inboxKeepsArrivalAndScheduleDates() throws Exception {
        var inboxItem = new IncomingRequest(ID, "Repair", SCHEDULED_AT, COMPLETED_AT, null);
        var response = HttpApi.json(200, WorkOrderResponses.list(new WorkOrderList.Inbox(List.of(inboxItem))));

        assertEquals(JSON.readTree("""
                { "requests": [
                  { "id": "100000000000000000000001", "title": "Repair", "receivedAt": "2026-01-01T10:00:00.000Z",
                    "scheduledStartAt": "2026-01-01T10:30:00.007Z", "scheduledEndAt": null }
                ] }
                """), JSON.readTree(response.getBody()));
    }

    @Test
    void rosterAndCompanyDetailUseTheSameTechnicianFields() throws Exception {
        var technician = new Technician(NEXT_ID, "Alex");
        var summary = new WorkOrderSummary(ID, "Repair", "assigned", SCHEDULED_AT, null);
        var detail = new CompanyDetail(summary, null, null, SCHEDULED_AT, technician);
        var roster = HttpApi.json(200, Map.of("technicians", List.of(technician)));
        var detailJson = JSON.readTree(HttpApi.json(200, WorkOrderResponses.companyDetail(detail)).getBody());
        var assignment = new DispatchResult(summary, null, null, SCHEDULED_AT, technician);
        assertEquals(detailJson, JSON.readTree(HttpApi.json(200, WorkOrderResponses.dispatchResult(assignment)).getBody()));

        assertEquals(JSON.readTree("""
                { "technicians": [{ "id": "100000000000000000000002", "displayName": "Alex" }] }
                """), JSON.readTree(roster.getBody()));
        assertEquals(JSON.readTree("""
                { "id": "100000000000000000000001", "title": "Repair", "status": "assigned",
                  "scheduledStartAt": "2026-01-01T10:00:00.000Z", "scheduledEndAt": null,
                  "address": null, "description": null, "claimedAt": "2026-01-01T10:00:00.000Z",
                  "technician": { "id": "100000000000000000000002", "displayName": "Alex" } }
                """), detailJson);
    }
}
