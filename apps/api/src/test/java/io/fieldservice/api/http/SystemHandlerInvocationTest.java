package io.fieldservice.api.http;

import io.fieldservice.api.http.system.HealthHandler;
import io.fieldservice.api.http.system.NotFoundHandler;
import io.fieldservice.api.shared.PersistenceFailure;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class SystemHandlerInvocationTest extends HandlerInvocationFixture {
    @Test
    void healthUsesOnlyItsInjectedProbeAndFallbackNeedsNoDependencies() throws IOException {
        var health = new HealthHandler(() -> operations.add("ping"));
        var unavailable = new HealthHandler(() -> {
            throw new PersistenceFailure(new IllegalStateException("private details"));
        });
        assertEquals("ok", payload(invoke(health, event("GET /health", null)), 200).path("status").asText());
        assertEquals(List.of("ping"), operations);
        assertEquals("unavailable", payload(invoke(unavailable, event("GET /health", null)), 503).path("status").asText());
        assertEquals(List.of("MongoDB health check failed (IllegalStateException)\n"), logs);

        var fallback = invoke(new NotFoundHandler(), event("ANY /api/v1/{proxy+}", null));
        assertEquals("Not found", payload(fallback, 404).path("message").asText());
    }
}
