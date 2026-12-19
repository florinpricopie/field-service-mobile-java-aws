package io.fieldservice.api.http.common;

import io.fieldservice.api.auth.contract.AuthFailure;
import io.fieldservice.api.http.system.NotFoundHandler;
import io.fieldservice.api.shared.PersistenceFailure;
import io.fieldservice.api.shared.StorageFailure;
import io.fieldservice.api.workorders.contract.ReportPhotoLinkFailure;
import io.fieldservice.api.workorders.contract.WorkOrderFailure;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static io.fieldservice.api.auth.contract.AuthFailure.Kind.ACCESS_DENIED;
import static io.fieldservice.api.auth.contract.AuthFailure.Kind.AUTHENTICATION_REQUIRED;
import static io.fieldservice.api.auth.contract.AuthFailure.Kind.INVALID_CREDENTIALS;
import static io.fieldservice.api.workorders.contract.WorkOrderFailure.Kind.STATE_CONFLICT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class HttpErrorsTest {
    private static final Consumer<String> IGNORE_LOG = message -> {};

    @Test
    void protectedRequestsChallengeWithBearerAndInvalidLoginDoesNot() {
        var protectedResponse = HttpErrors.respond(IGNORE_LOG, () -> {
            throw new AuthFailure(AUTHENTICATION_REQUIRED);
        });
        assertEquals(401, protectedResponse.getStatusCode());
        assertEquals("Bearer", protectedResponse.getHeaders().get("WWW-Authenticate"));
        assertEquals("{\"message\":\"Authentication required\"}", protectedResponse.getBody());
        assertFalse(protectedResponse.getHeaders().containsKey("Cache-Control"));

        var loginResponse = HttpErrors.respond(IGNORE_LOG, () -> {
            throw new AuthFailure(INVALID_CREDENTIALS);
        });
        assertEquals(401, loginResponse.getStatusCode());
        assertFalse(loginResponse.getHeaders().containsKey("WWW-Authenticate"));
        assertEquals("{\"message\":\"Invalid email or password\"}", loginResponse.getBody());

        var denied = HttpErrors.respond(IGNORE_LOG, () -> {
            throw new AuthFailure(ACCESS_DENIED);
        });
        assertEquals(403, denied.getStatusCode());
        assertEquals("{\"message\":\"This account cannot access this resource\"}", denied.getBody());
        assertFalse(denied.getHeaders().containsKey("WWW-Authenticate"));
    }

    @Test
    void persistenceFailuresUseTheResponseForTheirOperationAndLogOnlyTheCauseClass() {
        var log = new ArrayList<String>();
        var failure = new PersistenceFailure(new IllegalArgumentException("Connection details"));
        var request = HttpErrors.respond(log::add, () -> {
            throw failure;
        });
        var completion = HttpErrors.completeReport(log::add, () -> {
            throw failure;
        });
        var health = HttpErrors.health(log::add, () -> {
            throw failure;
        });

        assertEquals(500, request.getStatusCode());
        assertEquals("{\"message\":\"Internal Server Error\"}", request.getBody());
        assertFalse(request.getHeaders().containsKey("Cache-Control"));
        assertEquals(503, completion.getStatusCode());
        assertEquals("{\"message\":\"The report could not be saved\"}", completion.getBody());
        assertEquals(503, health.getStatusCode());
        assertEquals("{\"status\":\"unavailable\"}", health.getBody());
        assertEquals(List.of("MongoDB request failed (IllegalArgumentException)\n",
                "Report completion failed (IllegalArgumentException)\n",
                "MongoDB health check failed (IllegalArgumentException)\n"), log);
    }

    @Test
    void completionConflictsReachTheWorkOrderFailureMapper() {
        var response = HttpErrors.respond(IGNORE_LOG, () -> HttpErrors.completeReport(IGNORE_LOG, () -> {
            throw new WorkOrderFailure(STATE_CONFLICT, "Work order cannot be completed");
        }));
        assertEquals(409, response.getStatusCode());
        assertEquals("{\"message\":\"Work order cannot be completed\"}", response.getBody());
    }

    @Test
    void requestValidationKeepsTransportAndWorkOrderStatusesDistinct() {
        var transportFailures = Map.of(HttpFailure.Kind.INVALID_INPUT, 400, HttpFailure.Kind.PHOTO_TOO_LARGE, 413,
                HttpFailure.Kind.UNSUPPORTED_REPORT_FORMAT, 415);
        transportFailures.forEach((kind, status) -> {
            var response = HttpErrors.respond(IGNORE_LOG, () -> { throw new HttpFailure(kind, "Invalid request"); });
            assertEquals(status.intValue(), response.getStatusCode());
            assertEquals("{\"message\":\"Invalid request\"}", response.getBody());
        });

        var invalidNote = HttpErrors.respond(IGNORE_LOG, () -> {
            throw new WorkOrderFailure(WorkOrderFailure.Kind.INVALID_INPUT, "The note must contain 1 to 1,000 characters");
        });
        assertEquals(400, invalidNote.getStatusCode());
        assertEquals("{\"message\":\"The note must contain 1 to 1,000 characters\"}", invalidNote.getBody());
    }

    @Test
    void successfulPrivateJsonAndSigningFailuresKeepPrivateCacheHeaders() {
        var detail = HttpApi.privateJson(200, Map.of("photoUrl", "https://photos.example.test/signed.jpg"));
        var unavailable = HttpErrors.respond(IGNORE_LOG, () -> {
            throw new ReportPhotoLinkFailure(new IllegalStateException("Signing configuration unavailable"));
        });

        assertEquals(200, detail.getStatusCode());
        assertEquals("private, no-store", detail.getHeaders().get("Cache-Control"));
        assertEquals("{\"photoUrl\":\"https://photos.example.test/signed.jpg\"}", detail.getBody());
        assertEquals(503, unavailable.getStatusCode());
        assertEquals("private, no-store", unavailable.getHeaders().get("Cache-Control"));
        assertEquals("{\"message\":\"The report photo is unavailable\"}", unavailable.getBody());
    }

    @Test
    void photoProviderErrorsMapToTheExistingOperationSpecificResponses() {
        var failure = new StorageFailure(new RuntimeException("Provider details"));
        var log = new ArrayList<String>();
        var completion = HttpErrors.completeReport(log::add, () -> {
            throw failure;
        });
        var photo = HttpErrors.respond(log::add, () -> HttpErrors.completeReport(log::add, () -> {
            throw new ReportPhotoLinkFailure(failure);
        }));

        assertEquals(503, completion.getStatusCode());
        assertEquals("{\"message\":\"The report could not be saved\"}", completion.getBody());
        assertEquals(503, photo.getStatusCode());
        assertEquals("private, no-store", photo.getHeaders().get("Cache-Control"));
        assertEquals("{\"message\":\"The report photo is unavailable\"}", photo.getBody());
        assertEquals(List.of("Report completion failed (RuntimeException)\n",
                "Report photo link failed (RuntimeException)\n"), log);
    }

    @Test
    void fallbackAndHealthyProbeKeepTheirJsonShapes() {
        var fallback = new NotFoundHandler().handleRequest(null, null);
        var healthy = HttpErrors.health(IGNORE_LOG, () -> {});

        assertEquals(404, fallback.getStatusCode());
        assertEquals("{\"message\":\"Not found\"}", fallback.getBody());
        assertEquals("application/json; charset=utf-8", fallback.getHeaders().get("Content-Type"));
        assertEquals(200, healthy.getStatusCode());
        assertEquals("{\"status\":\"ok\"}", healthy.getBody());
    }
}
