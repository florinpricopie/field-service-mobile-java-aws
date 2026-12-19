package io.fieldservice.api.http.common;

import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.fieldservice.api.http.common.HttpFailure.Kind.INVALID_INPUT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class HttpApiTest {
    @Test
    void acceptsCaseInsensitiveHeaderAndSchemeWithoutTrimmingTheToken() {
        var event = new APIGatewayV2HTTPEvent();
        event.setHeaders(Map.of("aUtHoRiZaTiOn", "bEaReR  token "));

        assertEquals(" token ", HttpApi.bearerToken(event));
    }

    @Test
    void missingHeaderAndOtherSchemesYieldNoToken() {
        var event = new APIGatewayV2HTTPEvent();
        assertNull(HttpApi.bearerToken(event));

        event.setHeaders(Map.of("Authorization", "Basic token"));
        assertNull(HttpApi.bearerToken(event));

        event.setHeaders(Map.of("Authorization", "Bearer"));
        assertNull(HttpApi.bearerToken(event));
    }

    @Test
    void idValidationAcceptsHexInEitherCaseAndKeepsFieldSpecificErrors() {
        String mixedCase = "ABCDEFabcdef0123456789AB";
        assertEquals(mixedCase, HttpApi.parseId(mixedCase, "id"));

        var invalidPath = assertThrows(HttpFailure.class, () -> HttpApi.parseId("f".repeat(23), "id"));
        assertEquals(INVALID_INPUT, invalidPath.kind());
        assertEquals("Invalid id", invalidPath.getMessage());

        var invalidTechnician = assertThrows(HttpFailure.class,
                () -> HttpApi.parseId("g".repeat(24), "technicianId"));
        assertEquals(INVALID_INPUT, invalidTechnician.kind());
        assertEquals("Invalid technicianId", invalidTechnician.getMessage());
    }
}
