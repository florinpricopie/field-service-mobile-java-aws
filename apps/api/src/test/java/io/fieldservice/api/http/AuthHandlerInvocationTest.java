package io.fieldservice.api.http;

import com.fasterxml.jackson.databind.JsonNode;
import io.fieldservice.api.auth.application.port.out.PasswordVerifier;
import io.fieldservice.api.auth.application.port.out.TokenIssuer.IssuedToken;
import io.fieldservice.api.auth.application.signin.SignInCommand;
import io.fieldservice.api.auth.contract.dto.Session;
import io.fieldservice.api.auth.contract.request.SignInRequest;
import io.fieldservice.api.http.auth.AuthHandler;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class AuthHandlerInvocationTest extends HandlerInvocationFixture {
    @Test
    void loginDelegatesTheUnmodifiedCredentialsToTheInjectedPort() throws IOException {
        var handler = new AuthHandler(input -> {
            assertEquals(new SignInRequest(" MANAGER@example.test ", " password "), input);
            var account = new Session.AccountView("id", "Jamie", "manager", "company");
            return new Session("issued-token", 3600, account, null);
        });
        var request = event("POST /api/v1/auth/login", null);
        request.setBody("""
                {"email":" MANAGER@example.test ","password":" password "}
                """);

        var response = payload(invoke(handler, request), 200);
        assertEquals("issued-token", response.path("accessToken").asText());
        assertEquals("Jamie", response.path("user").path("displayName").asText());
        assertFalse(response.has("technician"));
    }

    @Test
    void loginParsesJsonAndKeepsBothSessionShapesAndTheInvalidCredentialsResponse() throws IOException {
        var handler = new AuthHandler(new SignInCommand(accounts, new TestPasswords(),
                accountId -> new IssuedToken("session-" + accountId, 3_600)));
        var request = event("POST /api/v1/auth/login", null);
        request.setBody("""
                {"email":" MANAGER@EXAMPLE.TEST ","password":"password"}
                """);
        JsonNode manager = payload(invoke(handler, request), 200);
        assertEquals("session-" + MANAGER_ID, manager.path("accessToken").asText());
        assertEquals(3_600, manager.path("expiresIn").asInt());
        assertEquals("manager", manager.path("user").path("role").asText());
        assertFalse(manager.has("technician"));

        request.setBody("""
                {"email":"alex@example.test","password":"password"}
                """);
        JsonNode technician = payload(invoke(handler, request), 200);
        assertEquals(TECHNICIAN_ID, technician.path("technician").path("id").asText());
        assertEquals("technician", technician.path("user").path("role").asText());

        request.setBody("""
                {"email":"alex@example.test","password":"wrong"}
                """);
        var unauthorized = invoke(handler, request);
        assertEquals("Invalid email or password", payload(unauthorized, 401).path("message").asText());
        assertFalse(unauthorized.getHeaders().containsKey("WWW-Authenticate"));

        request.setBody("{");
        assertEquals("Invalid JSON body", payload(invoke(handler, request), 400).path("message").asText());
        request.setBody("{\"email\":42,\"password\":\"password\"}");
        assertEquals("Email and password are required", payload(invoke(handler, request), 400).path("message").asText());
        assertEquals("Not found", payload(invoke(handler, event("GET /api/v1/auth/login", null)), 404).path("message").asText());
    }

    private static final class TestPasswords implements PasswordVerifier {
        @Override
        public boolean matches(String password, String hash) {
            return password.equals("password") && hash.equals("stored");
        }

        @Override
        public void verifyAgainstDummyHash(String password) {
            throw new AssertionError("These login cases use existing accounts");
        }
    }
}
