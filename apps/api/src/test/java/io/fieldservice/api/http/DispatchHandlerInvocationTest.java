package io.fieldservice.api.http;

import com.fasterxml.jackson.databind.JsonNode;
import io.fieldservice.api.http.company.CompanyHandler;
import io.fieldservice.api.http.technician.TechnicianHandler;
import io.fieldservice.api.company.application.query.StateCompanyWorkOrderQuery;
import io.fieldservice.api.company.application.query.ListCompanyWorkQuery;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DispatchHandlerInvocationTest extends HandlerInvocationFixture {
    @Test
    void dispatchGetRoutesEachRequestAndChecksTheManagerBeforeReading() throws IOException {
        var handler = workOrderHandler();
        var company = new CompanyHandler(access, new ListCompanyWorkQuery(companyReads), new StateCompanyWorkOrderQuery(companyReads, directory));
        var technicians = new TechnicianHandler(access, directory);

        var denied = invoke(handler, event("GET /api/v1/dispatch/inbox", "technician"));
        assertEquals("This account cannot access this resource", payload(denied, 403).path("message").asText());
        assertEquals(403, invoke(company, event("GET /api/v1/dispatch/company", "technician")).getStatusCode());
        assertEquals(403, invoke(technicians, event("GET /api/v1/dispatch/technicians", "technician")).getStatusCode());
        assertTrue(operations.isEmpty());

        JsonNode inbox = payload(invoke(handler, event("GET /api/v1/dispatch/inbox", "manager")), 200);
        assertEquals(ORDER_ID, inbox.path("requests").get(0).path("id").asText());
        assertEquals(DATE.toString(), inbox.path("requests").get(0).path("receivedAt").asText());
        assertFalse(inbox.has("workOrders"));
        JsonNode work = payload(invoke(company, event("GET /api/v1/dispatch/company", "manager")), 200);
        assertEquals("Northline", work.path("companyName").asText());
        assertEquals("assigned", work.path("workOrders").get(0).path("status").asText());
        JsonNode detail = payload(invoke(company, orderEvent("GET /api/v1/dispatch/company/{id}", "manager")), 200);
        assertEquals(TECHNICIAN_ID, detail.path("technician").path("id").asText());
        assertFalse(detail.has("technicianId"));
        JsonNode roster = payload(invoke(technicians, event("GET /api/v1/dispatch/technicians", "manager")), 200);
        assertEquals("Alex", roster.path("technicians").get(0).path("displayName").asText());

        assertEquals("Not found", payload(invoke(company, event("GET /api/v1/dispatch/unknown", "manager")), 404)
                .path("message").asText());
        assertEquals(List.of("inbox", "company list", "company detail", "technician lookup", "roster"), operations);
    }

    @Test
    void dispatchPostRoutesClaimAndAssignAndRejectsAnInvalidTargetBeforeAnyWrite() throws IOException {
        var handler = workOrderHandler();

        var assign = orderEvent("POST /api/v1/dispatch/{id}/assign", "manager");
        assign.setBody("{\"technicianId\":\"invalid\"}");
        assertEquals("Invalid technicianId", payload(invoke(handler, assign), 400).path("message").asText());
        assertTrue(operations.isEmpty());

        JsonNode claimed = payload(invoke(handler, orderEvent("POST /api/v1/dispatch/{id}/claim", "manager")), 200);
        assertEquals("claimed", claimed.path("status").asText());
        assertTrue(claimed.path("technician").isNull());

        assign.setBody("{\"technicianId\":\"" + TECHNICIAN_ID + "\"}");
        JsonNode assigned = payload(invoke(handler, assign), 200);
        assertEquals("assigned", assigned.path("status").asText());
        assertEquals(TECHNICIAN_ID, assigned.path("technician").path("id").asText());
        assertEquals(List.of("claim", "technician lookup", "assign"), operations);
    }
}
