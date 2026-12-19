package io.fieldservice.api.http;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TechnicianHandlerInvocationTest extends HandlerInvocationFixture {
    @Test
    void technicianHandlersGateRolesAndRouteListDetailAndStart() throws IOException {
        var handler = workOrderHandler();

        assertEquals(403, invoke(handler, event("GET /api/v1/work-orders", "manager")).getStatusCode());
        var unauthenticated = invoke(handler, orderEvent("POST /api/v1/work-orders/{id}/start", null));
        assertEquals("Authentication required", payload(unauthenticated, 401).path("message").asText());
        assertEquals("Bearer", unauthenticated.getHeaders().get("WWW-Authenticate"));
        assertTrue(operations.isEmpty());

        var list = payload(invoke(handler, event("GET /api/v1/work-orders", "technician")), 200);
        assertEquals(ORDER_ID, list.path("workOrders").get(0).path("id").asText());
        assertTrue(list.path("requests").isMissingNode());
        var detail = payload(invoke(handler, orderEvent("GET /api/v1/work-orders/{id}", "technician")), 200);
        assertEquals("Main Street", detail.path("address").asText());
        var started = payload(invoke(handler, orderEvent("POST /api/v1/work-orders/{id}/start", "technician")), 200);
        assertEquals("in_progress", started.path("status").asText());
        assertEquals(TECHNICIAN_ID, started.path("history").get(0).path("actorId").asText());
        assertEquals(List.of("technician list", "technician detail", "start"), operations);
    }
}
