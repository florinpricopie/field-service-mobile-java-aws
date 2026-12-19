package io.fieldservice.api.http;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.fasterxml.jackson.databind.JsonNode;
import io.fieldservice.api.shared.PersistenceFailure;
import io.fieldservice.api.shared.StorageFailure;
import io.fieldservice.api.workorders.application.port.out.StubPhotoStorage;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.List;

import static io.fieldservice.api.workorders.application.port.out.StubPhotoStorage.signingWith;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.ASSIGNED;
import static io.fieldservice.api.workorders.domain.WorkOrderStatus.IN_PROGRESS;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ReportHandlerInvocationTest extends HandlerInvocationFixture {
    private static final String SIGNED_URL = "https://photos.example.test/signed";

    @Test
    void completionKeepsStorageLazyUntilAnEligibleRequestAndReturnsAPrivateSignedUrl() throws IOException {
        byte[] jpeg = jpeg();
        var handler = workOrderHandler(new StubPhotoStorage() {
            @Override
            public void put(String key, byte[] content, String contentType) {
                assertTrue(key.endsWith(".jpg"));
                assertEquals("image/jpeg", contentType);
                assertArrayEquals(jpeg, content);
                operations.add("upload");
            }

            @Override
            public String presignRead(String key) {
                operations.add("signing");
                assertTrue(key.endsWith(".jpg"));
                return SIGNED_URL;
            }
        });

        assertEquals(403, invoke(handler, reportEvent("manager", "Done", jpeg)).getStatusCode());
        assertEquals("The note must contain 1 to 1,000 characters",
                payload(invoke(handler, reportEvent("technician", "  ", jpeg)), 400).path("message").asText());
        assertTrue(operations.isEmpty());
        orders.status = ASSIGNED;
        assertEquals("Work order cannot be completed",
                payload(invoke(handler, reportEvent("technician", "Done", jpeg)), 409).path("message").asText());
        assertEquals(List.of("status"), operations);

        orders.status = IN_PROGRESS;
        orders.writeFailure = new PersistenceFailure(new IllegalStateException("unknown write outcome"));
        operations.clear();
        assertEquals("The report could not be saved",
                payload(invoke(handler, reportEvent("technician", "Done", jpeg)), 503).path("message").asText());
        assertEquals(List.of("status", "upload", "complete"), operations);

        orders.writeFailure = null;
        operations.clear();
        var response = invoke(handler, reportEvent("technician", "  Done  ", jpeg));
        JsonNode completed = payload(response, 200);
        assertEquals("completed", completed.path("status").asText());
        assertEquals("Done", completed.path("report").path("note").asText());
        assertEquals(SIGNED_URL, completed.path("report").path("photoUrl").asText());
        assertEquals("private, no-store", response.getHeaders().get("Cache-Control"));
        assertFalse(completed.path("report").has("photoKey"));
        assertFalse(completed.path("report").has("photoPath"));
        assertEquals(List.of("status", "upload", "complete", "signing"), operations);
    }

    @Test
    void stateChecksScopeBeforeInitializingSigningAndReturnsNullableUrls() throws IOException {
        var handler = workOrderHandler(signingWith(key -> {
            operations.add("signing");
            assertEquals("private.jpg", key);
            return SIGNED_URL;
        }));
        var anonymous = invoke(handler, orderEvent("GET /api/v1/work-orders/{id}", null));
        assertEquals(401, anonymous.getStatusCode());
        assertEquals("Bearer", anonymous.getHeaders().get("WWW-Authenticate"));
        assertTrue(operations.isEmpty());

        var request = orderEvent("GET /api/v1/work-orders/{id}", "technician");
        orders.visible = false;
        var missing = invoke(handler, request);
        assertEquals("Work order not found", payload(missing, 404).path("message").asText());
        assertEquals(List.of("technician detail"), operations);

        orders.visible = true;
        orders.reportSaved = true;
        operations.clear();
        var legacy = invoke(handler, request);
        assertTrue(payload(legacy, 200).path("report").path("photoUrl").isNull());
        assertEquals("private, no-store", legacy.getHeaders().get("Cache-Control"));
        assertEquals(List.of("technician detail"), operations);

        orders.photoKey = "private.jpg";
        operations.clear();
        var detail = invoke(handler, request);
        assertEquals(SIGNED_URL, payload(detail, 200).path("report").path("photoUrl").asText());
        assertEquals("private, no-store", detail.getHeaders().get("Cache-Control"));
        assertEquals(List.of("technician detail", "signing"), operations);
    }

    @Test
    void stateReturnsAPrivateUnavailableResponseWhenStorageCannotSign() throws IOException {
        orders.reportSaved = true;
        orders.photoKey = "private.jpg";
        var handler = workOrderHandler(signingWith(key -> {
            throw new StorageFailure(new IllegalStateException("Signing failed"));
        }));

        var response = invoke(handler, orderEvent("GET /api/v1/work-orders/{id}", "technician"));
        assertEquals("The report photo is unavailable", payload(response, 503).path("message").asText());
        assertEquals("private, no-store", response.getHeaders().get("Cache-Control"));
        assertEquals(List.of("Report photo link failed (IllegalStateException)\n"), logs);
    }

    private static APIGatewayV2HTTPEvent reportEvent(String token, String note, byte[] photo) {
        var event = orderEvent("POST /api/v1/work-orders/{id}/complete", token);
        event.getHeaders().put("Content-Type", "multipart/form-data; boundary=report");
        var body = new ByteArrayOutputStream();
        body.writeBytes(("--report\r\nContent-Disposition: form-data; name=\"note\"\r\n\r\n" + note
                + "\r\n--report\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"photo.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes(UTF_8));
        body.writeBytes(photo);
        body.writeBytes("\r\n--report--\r\n".getBytes(UTF_8));
        event.setBody(Base64.getEncoder().encodeToString(body.toByteArray()));
        event.setIsBase64Encoded(true);
        return event;
    }

    private static byte[] jpeg() throws IOException {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "jpeg", bytes);
        return bytes.toByteArray();
    }
}
